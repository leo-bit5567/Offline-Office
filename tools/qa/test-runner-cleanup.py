#!/usr/bin/env python3
"""Synthetic exact finish/cleanup shell tests. No real ADB, guest or user device."""
import os,pathlib,signal,subprocess,tempfile,time,unittest
HERE=pathlib.Path(__file__).parent
SCRIPT=(HERE/"run-public-qa.sh").read_text()
CHECKPOINT=SCRIPT.split("exec 3>&1\n",1)[1].split("finish(){",1)[0]
FINISH="finish(){"+SCRIPT.split("finish(){",1)[1].split("\n}\ntrap finish EXIT",1)[0]+"\n}\n"
def shell_prefix():
    return "set -euo pipefail\nexec 3>&1\n"+CHECKPOINT+FINISH+"CHECKPOINT_PHASE=complete\ntrap finish EXIT\ntrap 'CHECKPOINT_SIGNAL=int;exit 130' INT\ntrap 'CHECKPOINT_SIGNAL=term;exit 143' TERM\n"

class Tests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.root=pathlib.Path(self.temp.name)
        self.work=self.root/"private";self.work.mkdir();(self.work/"private-log").write_text("PRIVATE_ADB_DATA")
        self.summary=self.root/"summary"
        self.env=dict(os.environ,HERE=str(HERE),WORK=str(self.work),ADB="",EMU_PID="",PHASE="complete",STATUS="PASS",ACCEL="1",DISPLAY_PROFILE="verified",GRADLE_SUBSTAGE="complete",GRADLE_FAILURE="not_applicable",PASSED_JVM="120",PASSED_DOCX="3",PASSED_SAF="6",PASSED_INDEPENDENT="1",DOCX_COMMAND="OK",DOCX_PARSER="PASS",SAF_COMMAND="OK",SAF_PARSER="PASS",SUMMARY_PATH=str(self.summary))
    def tearDown(self):self.temp.cleanup()
    def run_finish(self,code="exit 0",env=None):
        return subprocess.run(["bash","-c",shell_prefix()+code+"\n"],env=env or self.env,capture_output=True,text=True,timeout=35)
    def terminal(self,result):
        self.assertIn("## Provisional QA results (cleanup pending)",result.stdout)
        self.assertIn("Cleanup pending; this is not a terminal job result",result.stdout)
        self.assertIn("QA_CLEANUP1 event=enter state=pending",result.stdout)
        self.assertIn("## Synthetic Android QA",result.stdout)
        provisional,terminal=result.stdout.split("## Synthetic Android QA",1)
        self.assertNotIn("- Outcome:",provisional);self.assertNotIn("- Exit status:",provisional)
        self.assertIn("QA_CLEANUP1 event=leave",provisional)
        self.assertNotIn("PRIVATE_ADB_DATA",result.stdout+result.stderr)
        self.assertFalse("Provisional QA results" in self.summary.read_text())
        self.assertEqual(self.summary.read_text(), "## Synthetic Android QA"+terminal)
        return terminal
    def test_success_only_terminal_after_cleanup(self):
        result=self.run_finish();self.assertEqual(result.returncode,0,result.stderr)
        terminal=self.terminal(result);self.assertIn("- Outcome: PASS",terminal);self.assertIn("- Cleanup: complete",terminal)
        self.assertIn("- Pre-cleanup test exit status: 0",terminal);self.assertFalse(self.work.exists())
    def fake_timeout_refusal(self):
        f=self.root/"timeout";f.write_text('#!/bin/sh\n[ "$1" = -k ] && [ "$2" = 2 ] && [ "$3" = 20 ] && [ "$4" = rm ] || exit 99\nprintf PRIVATE_TIMEOUT >&2\nexit 124\n');f.chmod(0o700)
        return dict(self.env,PATH=str(self.root)+os.pathsep+os.environ["PATH"])
    def test_cleanup_incomplete_refuses_original_zero(self):
        result=self.run_finish(env=self.fake_timeout_refusal());self.assertEqual(result.returncode,1)
        terminal=self.terminal(result);self.assertIn("- Provisional result: PASS",result.stdout)
        self.assertIn("- Outcome: CLEANUP_INCOMPLETE",terminal);self.assertIn("- Exit status: 1",terminal);self.assertIn("- Pre-cleanup test exit status: 0",terminal)
        self.assertIn("- Cleanup: incomplete",terminal);self.assertIn("- Public JVM tests passed: 120 / 120",terminal);self.assertIn("- DOCX tests passed: 3 / 3",terminal)
        self.assertNotIn("PRIVATE_TIMEOUT",result.stdout+result.stderr);self.assertTrue(self.work.exists())
    def test_cleanup_incomplete_preserves_nonzero(self):
        result=self.run_finish("STATUS=FAILED;exit 20",self.fake_timeout_refusal());self.assertEqual(result.returncode,20)
        terminal=self.terminal(result);self.assertIn("- Outcome: FAILED",terminal);self.assertIn("- Exit status: 20",terminal);self.assertIn("- Pre-cleanup test exit status: 20",terminal)
        self.assertIn("- Cleanup: incomplete",terminal)
    def test_summary_refusal_before_terminal_never_prints_pass_or_raw_path(self):
        directory=self.root/"PRIVATE_SUMMARY_PATH"
        directory.mkdir()
        for code,expected_rc,expected_status in (("exit 0",1,"REPORT_INCOMPLETE"),("STATUS=FAILED;exit 20",20,"FAILED")):
            if not self.work.exists():self.work.mkdir()
            result=self.run_finish(code,dict(self.env,SUMMARY_PATH=str(directory)))
            self.assertEqual(result.returncode,expected_rc,result.stderr)
            provisional,terminal=result.stdout.split("## Synthetic Android QA",1)
            self.assertIn("Cleanup pending",provisional)
            self.assertNotIn("- Outcome: PASS",result.stdout)
            self.assertNotIn("- Exit status: 0",result.stdout)
            self.assertIn("- Outcome: "+expected_status,terminal)
            self.assertIn("- Exit status: "+str(expected_rc),terminal)
            self.assertIn("- Summary write: unavailable",terminal)
            self.assertIn("- Cleanup: complete",terminal)
            self.assertNotIn("PRIVATE_SUMMARY_PATH",result.stdout+result.stderr)
            self.assertNotIn(str(directory),result.stdout+result.stderr)
            self.assertFalse(self.work.exists())
    def test_owned_guest_wrong_or_correct_console_name(self):
        adb=self.root/"fake-adb";calls=self.root/"calls"
        adb.write_text("""#!/bin/sh
[ "$1" = -s ] && [ "$2" = emulator-5554 ] || exit 99
if [ -e /proc/$$/fd/3 ];then echo PRIVATE_FD_LEAK >&3;exit 98;fi
case "$*" in
 *'emu avd name') echo name >>"$CALLS";printf '%s\\nOK\\n' "$FAKE_NAME";;
 *'emu kill') echo kill >>"$CALLS";;
 *) exit 99;;
esac
""");adb.chmod(0o700)
        for name,expected in (("other-private-avd",["name"]),("office-synthetic",["name","kill"])):
            calls.write_text("")
            self.summary.unlink(missing_ok=True)
            if not self.work.exists():self.work.mkdir()
            env=dict(self.env,ADB=str(adb),CALLS=str(calls),FAKE_NAME=name)
            result=self.run_finish("sleep 30 3>&- >/dev/null 2>&1 & EMU_PID=$!; exit 0",env)
            self.assertEqual(result.returncode,0,result.stderr)
            terminal=self.terminal(result);self.assertIn("- Cleanup: complete",terminal)
            self.assertEqual(calls.read_text().splitlines(),expected);self.assertNotIn("PRIVATE_FD_LEAK",result.stdout+result.stderr);self.assertNotIn("other-private-avd",result.stdout+result.stderr)
    def test_unowned_pid_never_signaled(self):
        guest=subprocess.Popen(["sleep","30"],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        try:
            result=self.run_finish(env=dict(self.env,EMU_PID=str(guest.pid)))
            self.assertEqual(result.returncode,1);self.assertIsNone(guest.poll())
            terminal=self.terminal(result);self.assertIn("- Cleanup: incomplete",terminal);self.assertIn("- Outcome: CLEANUP_INCOMPLETE",terminal)
        finally:
            guest.terminate();guest.wait(timeout=5)
    def test_owned_unresponsive_guest_term_then_kill(self):
        ready=self.root/"ready"
        code='python3 -c \'import signal,time,pathlib,sys;signal.signal(signal.SIGTERM,signal.SIG_IGN);pathlib.Path(sys.argv[1]).touch();time.sleep(30)\' "$READY" 3>&- >/dev/null 2>&1 & EMU_PID=$!\nfor i in 1 2 3 4 5; do [[ -f "$READY" ]] && break; sleep .1; done\n[[ -f "$READY" ]]\nexit 0'
        result=self.run_finish(code,dict(self.env,READY=str(ready),ACCEL="0"));self.assertEqual(result.returncode,0,result.stderr)
        terminal=self.terminal(result);self.assertIn("- Cleanup: complete",terminal)
    def test_cancellation_during_cleanup_never_emits_terminal_pass(self):
        fake=self.root/"timeout";ready=self.root/"ready"
        fake.write_text('#!/bin/sh\n[ "$4" = rm ] || exit 99\n: >"$READY"\nexec sleep 30\n');fake.chmod(0o700)
        env=dict(self.env,PATH=str(self.root)+os.pathsep+os.environ["PATH"],READY=str(ready))
        p=subprocess.Popen(["bash","-c",shell_prefix()+"exit 0\n"],start_new_session=True,env=env,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True)
        try:
            deadline=time.monotonic()+5
            while not ready.exists() and time.monotonic()<deadline:time.sleep(.02)
            self.assertTrue(ready.exists())
            os.killpg(p.pid,signal.SIGTERM)
            stdout,stderr=p.communicate(timeout=5)
            self.assertEqual(p.returncode,143,stderr)
            self.assertIn("## Provisional QA results",stdout);self.assertNotIn("## Synthetic Android QA",stdout);self.assertNotIn("- Outcome: PASS",stdout)
            self.assertFalse(self.summary.exists())
        finally:
            if p.poll() is None:os.killpg(p.pid,signal.SIGKILL);p.communicate(timeout=5)
if __name__=="__main__":unittest.main()
