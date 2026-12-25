#!/usr/bin/env python3
"""Real Linux owned-group watchdog; synthetic commands only."""
from pathlib import Path
import os
import subprocess
import tempfile
import time
import unittest

HERE = Path(__file__).resolve().parent
HELPER = HERE/'qa-work-deadline.sh'

def shell(code, env=None, limit=20):
    start=time.monotonic()
    p=subprocess.run(['bash','-c','set -euo pipefail\nsource "$HELPER"\nqa_work_start\n'+code],
                     env=dict(os.environ,HELPER=str(HELPER),**(env or {})),
                     stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True, timeout=limit)
    return p,time.monotonic()-start

class DeadlineTests(unittest.TestCase):
    def test_exact_arguments_and_child_exit(self):
        for rc in (0,1,20,124,137):
            p,_=shell('qa_bounded 60 bash -c \'[[ "$1" == "two words" ]] || exit 99; exit "$2"\' _ "two words" '+str(rc))
            self.assertEqual(p.returncode,rc)

    def test_positive_deadline_no_zero_or_bad_cap(self):
        for cap in ('0','-1','abc','9999','01'):
            p,_=shell('qa_bounded '+cap+' bash -c \'echo BAD\'')
            self.assertEqual(p.returncode,125); self.assertEqual(p.stdout,'')
        p,_=shell('SECONDS=$QA_WORK_DEADLINE; qa_bounded 10 bash -c \'echo BAD\'')
        self.assertEqual(p.returncode,124); self.assertEqual(p.stdout,'')

    def test_uninitialized_refuses(self):
        p=subprocess.run(['bash','-c','set -euo pipefail; source "$HELPER"; unset QA_WORK_DEADLINE; qa_bounded 10 echo BAD'],
                         env=dict(os.environ,HELPER=str(HELPER)),capture_output=True,text=True)
        self.assertEqual(p.returncode,125); self.assertEqual(p.stdout,'')

    def test_inherited_sigchld_ignore_does_not_autoreap(self):
        p=subprocess.run(['bash','-c','trap "" CHLD; exec /usr/bin/python3 "$WATCHDOG" 2 -- bash -c "exit 20"'],
                         env=dict(os.environ,WATCHDOG=str(HERE/'qa-owned-timeout.py')),capture_output=True,text=True,timeout=5)
        self.assertEqual(p.returncode,20,p.stderr)

    def test_deadline_caps_larger_command(self):
        p,elapsed=shell('SECONDS=$((QA_WORK_DEADLINE-1)); qa_bounded 60 sleep 5')
        self.assertEqual(p.returncode,124); self.assertGreater(elapsed,9); self.assertLess(elapsed,16)

    def test_stage_cap(self):
        p,elapsed=shell('qa_bounded 1 sleep 5')
        self.assertEqual(p.returncode,124); self.assertGreater(elapsed,9); self.assertLess(elapsed,16)

    def test_closed_public_fd(self):
        p,_=shell('exec 3>&1; qa_bounded 30 bash -c \'if echo PRIVATE >&3 2>/dev/null; then exit 99; fi; echo local\'')
        self.assertEqual(p.returncode,0); self.assertEqual(p.stdout,'local\n'); self.assertNotIn('PRIVATE',p.stdout)

    def test_ignored_term_forces_owned_group_only(self):
        with tempfile.TemporaryDirectory() as td:
            out=Path(td)/'pids'
            # The process group contains two TERM-ignoring owned shells. A
            # harmless sibling process outside that group is not targeted.
            script=Path(td)/'stubborn.sh'
            script.write_text("""#!/bin/bash
trap '' TERM
echo "$$" >>"$PIDFILE"
bash -c 'trap "" TERM; echo "$$" >>"$PIDFILE"; while :; do sleep 0.1; done' &
wait
""")
            code="""sleep 15 & sibling=$!
trap 'kill "$sibling" 2>/dev/null || true; wait "$sibling" 2>/dev/null || true' EXIT
rc=0
qa_bounded 1 bash "$STUBBORN" || rc=$?
kill -0 "$sibling"
exit "$rc"
"""
            p,elapsed=shell(code,{'PIDFILE':str(out),'STUBBORN':str(script)},limit=18)
            self.assertEqual(p.returncode,137,p.stderr)
            self.assertGreater(elapsed,9); self.assertLess(elapsed,16)
            pids=out.read_text().splitlines(); self.assertEqual(len(pids),2)
            for pid in pids:
                path=Path('/proc')/pid/'stat'
                # Reparented zombie can remain until the test host reaps it;
                # a zombie is not executing.
                if path.exists():
                    self.assertEqual(path.read_text().rsplit(')',1)[1].split()[0],'Z')

    @staticmethod
    def owned_stopped(path):
        pids=path.read_text().splitlines()
        if len(pids)!=2: raise AssertionError('missing owned test PIDs')
        for pid in pids:
            stat=Path('/proc')/pid/'stat'
            if stat.exists() and stat.read_text().rsplit(')',1)[1].split()[0]!='Z':
                raise AssertionError('owned test descendant still running')

    def test_parent_exits_on_term_child_ignores(self):
        with tempfile.TemporaryDirectory() as td:
            out=Path(td)/'pids'; script=Path(td)/'stubborn.sh'
            script.write_text("""#!/bin/bash
trap 'exit 143' TERM
echo "$$" >>"$PIDFILE"
bash -c 'trap "" TERM; echo "$$" >>"$PIDFILE"; while :; do sleep 0.1; done' &
wait
""")
            p,elapsed=shell('qa_bounded 1 bash "$STUBBORN"',{'PIDFILE':str(out),'STUBBORN':str(script)},limit=18)
            self.assertEqual(p.returncode,124)
            self.assertGreater(elapsed,9);self.assertLess(elapsed,16)
            self.owned_stopped(out)

    def test_signal_cancellation_stops_owned_group_not_sibling(self):
        with tempfile.TemporaryDirectory() as td:
            for sig,code in ((15,143),(2,130)):
                out=Path(td)/('pids-'+str(sig)); script=Path(td)/('stubborn-'+str(sig)+'.sh')
                script.write_text("""#!/bin/bash
trap 'exit 143' TERM
echo "$$" >>"$PIDFILE"
bash -c 'trap "" TERM; echo "$$" >>"$PIDFILE"; while :; do sleep 0.1; done' &
wait
""")
                sibling=subprocess.Popen(['sleep','30'])
                watch=subprocess.Popen(['/usr/bin/python3',str(HERE/'qa-owned-timeout.py'),'60','--','bash',str(script)],
                                       env=dict(os.environ,PIDFILE=str(out)),stdout=subprocess.PIPE,stderr=subprocess.PIPE)
                try:
                    deadline=time.monotonic()+3
                    while time.monotonic()<deadline and (not out.exists() or len(out.read_text().splitlines())!=2):time.sleep(.02)
                    self.assertTrue(out.exists())
                    watch.send_signal(sig)
                    watch.communicate(timeout=16)
                    self.assertEqual(watch.returncode,code)
                    self.assertIsNone(sibling.poll())
                    self.owned_stopped(out)
                finally:
                    if watch.poll() is None:watch.terminate();watch.wait(timeout=16)
                    sibling.terminate();sibling.wait(timeout=5)

    def test_integrated_runner_wrapped_commands(self):
        s=(HERE/'run-public-qa.sh').read_text()
        for token in ('qa_bounded 1800 python3 tools/qa/install-tools.py',
                      'qa_bounded 1200 bash tools/web-assets/candidate/build-candidate.sh',
                      'qa_bounded 1200 bash tools/qa/prepare-deckcraft.sh',
                      'qa_bounded 1800 bash tools/deckcraft/build-local-qa.sh',
                      'qa_bounded 1200 sh native/pdf/prepare-dependencies.sh',
                      'qa_bounded 1200 sh native/pdf/build-local-qa.sh',
                      'qa_bounded 1800 "$G" "$@"',
                      'qa_bounded 240 "$ADB" -s emulator-5554 wait-for-device',
                      'qa_bounded "$boot_cap" "$ADB" -s emulator-5554 shell getprop sys.boot_completed',
                      'qa_bounded 600 python3 tools/qa/synthetic-avd-postboot.py',
                      'qa_bounded 480 "$ADB" -s emulator-5554 shell am instrument',
                      'qa_bounded 120 "$ADB" -s emulator-5554 pull',
                      'qa_budget_check\nSTATUS=PASS'):
            self.assertIn(token,s)
        self.assertIn('qa-owned-timeout.py',HELPER.read_text())
        self.assertIn('os.WNOWAIT',(HERE/'qa-owned-timeout.py').read_text())
        self.assertNotIn('timeout 10 qa_bounded',s)
        self.assertIn('trap finish EXIT',s)

if __name__=='__main__':unittest.main()
