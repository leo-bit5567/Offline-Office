#!/usr/bin/env python3
"""Exercise trusted fixed live checkpoints with dummy shell operations only."""
import os,pathlib,re,signal,subprocess,tempfile,unittest
HERE=pathlib.Path(__file__).parent
SCRIPT=(HERE/"run-public-qa.sh").read_text()
HELPERS=SCRIPT.split("exec 3>&1\n",1)[1].split("finish(){",1)[0]
FORMAT=re.compile(r"QA_CHECKPOINT1 domain=([a-z_]+) stage=([a-z_]+) event=([a-z_]+) rc=([a-z0-9_]+)")
PATH=["review","kvm_preflight","provider_sdk_license","source_copy","verified_web_tools","fixture_generation","web_asset_build","deckcraft_build","pdf_build","stage_assets","android_build_tools","gradle_build","sign_disposable","emulator_tools","emulator_boot","emulator_display_profile","emulator_boot","emulator_display_profile","emulator_postboot","install","visible_docx"]
def shell(code,fd="exec 3>&1"):
    return subprocess.run(["bash","-c","set -euo pipefail\n"+fd+"\nSTATUS=FAILED\n"+HELPERS+code],capture_output=True,text=True,timeout=10)
def rows(out):
    result=[]
    for line in out.splitlines():
        m=FORMAT.fullmatch(line)
        if not m:raise AssertionError(line)
        result.append(m.groups())
    return result
def phases(path):
    return "".join("qa_phase "+x+"\n" for x in path)

class Tests(unittest.TestCase):
    def test_literal_source_phase_inventory_and_no_raw_children(self):
        names=re.findall(r"^\s*PHASE=([a-z_]+)$",SCRIPT,re.M)
        calls=re.findall(r"^\s*qa_phase ([a-z_]+)$",SCRIPT,re.M)
        self.assertEqual(names,calls)
        for name in re.findall(r"^GRADLE_SUBSTAGE=([a-z_]+)$",SCRIPT,re.M):
            if name!="not_applicable":self.assertIn("qa_substage gradle "+name,SCRIPT)
        self.assertNotIn("OFFICE_QA_CHECKPOINT_FD",SCRIPT)
        self.assertIn("exec 3>&1",SCRIPT)
    def test_ordinary_and_independent_failure_paths(self):
        for ending in (["independent_export","saf_initialization","saf_faults","semantic_initialization","semantic_runtime","semantic_independent_export","complete"],["saf_initialization","saf_faults","semantic_initialization","semantic_runtime","semantic_independent_export","docx_failure_saf_completed"]):
            allphases=PATH+ending
            last=allphases[-1]
            terminal="STATUS=PASS;qa_terminal 0" if last=="complete" else "qa_terminal 1"
            p=shell(phases(allphases)+terminal+"\n")
            self.assertEqual(p.returncode,0,p.stderr)
            items=rows(p.stdout)
            self.assertEqual([x[1] for x in items if x[2]=="enter"],allphases)
            self.assertEqual([x[1] for x in items if x[2]=="leave"],allphases[:-1])
            self.assertEqual(items[-1],("phase",last,"result_ready","zero") if last=="complete" else ("phase",last,"exit","failed"))
    def test_nested_substage_and_terminal_bucket(self):
        prefix=phases(PATH[:8])
        p=shell(prefix+"qa_substage deck deck_space\nqa_substage deck prepare_launch\nqa_substage deck prepare_launch\nqa_terminal 124\n")
        self.assertEqual(p.returncode,0);got=rows(p.stdout)
        self.assertEqual(got[-5:],[("deck","deck_space","enter","pending"),("deck","deck_space","leave","transition"),("deck","prepare_launch","enter","pending"),("deck","prepare_launch","exit","rc124"),("phase","deckcraft_build","exit","rc124")])
        p=shell(phases(PATH[:12])+"qa_substage gradle app_gradle\nqa_terminal 137\n")
        self.assertEqual(rows(p.stdout)[-2:],[("gradle","app_gradle","exit","rc137"),("phase","gradle_build","exit","rc137")])
    def test_unknown_and_illegal_transition_never_print(self):
        p=shell("""qa_phase review
qa_phase 'private-account-path'
qa_phase install
qa_phase "kvm_preflight
PRIVATE_DATA"
qa_substage deck prepare_launch
qa_emit phase review PRIVATE_DATA pending
qa_emit phase review enter private_value
qa_emit private_domain review enter pending
qa_emit phase 'private-path' enter pending
qa_phase kvm_preflight
qa_terminal 77
""")
        self.assertEqual(p.returncode,0,p.stderr)
        self.assertEqual(rows(p.stdout),[("phase","review","enter","pending"),("phase","review","leave","transition"),("phase","kvm_preflight","enter","pending"),("phase","kvm_preflight","exit","failed")])
        self.assertNotIn("PRIVATE",p.stdout+p.stderr);self.assertNotIn("private",p.stdout+p.stderr)
    def test_actual_bounded_gradle_child_cannot_access_public_fd(self):
        checked="checked_gradle(){"+SCRIPT.split("checked_gradle(){",1)[1].split("\n}\nGRADLE_SUBSTAGE=app_gradle",1)[0]+"\n}\n"
        with tempfile.TemporaryDirectory() as td:
            root=pathlib.Path(td);fake=root/"fake-gradle"
            fake.write_text('#!/bin/sh\nif [ -e /proc/$$/fd/3 ];then echo PRIVATE_FD_LEAK >&3;exit 98;fi\nprintf "PRIVATE_COMMAND_LOG\\n";exit 0\n');fake.chmod(0o700)
            env=dict(os.environ,WORK=str(root),LOG=str(root/"private-log"),G=str(fake))
            code="set -euo pipefail\nexec 3>&1\nSTATUS=FAILED\n"+HELPERS+"source tools/qa/qa-work-deadline.sh\nqa_work_start\n"+checked+phases(PATH[:12])+"qa_substage gradle app_gradle\nchecked_gradle --dependency-verification=strict\n"
            run=subprocess.run(["bash","-c",code],cwd=HERE.parent.parent,env=env,capture_output=True,text=True,timeout=10)
            self.assertEqual(run.returncode,0,run.stderr);self.assertEqual(rows(run.stdout)[-1],("gradle","app_gradle","enter","pending"))
            self.assertNotIn("PRIVATE_",run.stdout+run.stderr)
            self.assertIn("PRIVATE_COMMAND_LOG",(root/"private-log").read_text())
    def test_closed_fd_not_gate_failure(self):
        p=shell("qa_phase review\nqa_phase kvm_preflight\nqa_terminal 1\n",fd="exec 3>&-")
        self.assertEqual(p.returncode,0);self.assertEqual(p.stdout+p.stderr,"")
    def test_cancel_signals_before_terminal_summary(self):
        for sig,rc,bucket in ((signal.SIGINT,130,"cancel_int"),(signal.SIGTERM,143,"cancel_term")):
            # A bounded test-owned dummy child has started and the shell is
            # waiting before the signal. Close its fd3 so it cannot retain pipe.
            code="set -euo pipefail\nexec 3>&1\nSTATUS=FAILED\n"+HELPERS+"""
trap 'rc=$?;kill "$child" 2>/dev/null || true;qa_terminal "$rc";exit "$rc"' EXIT
trap 'CHECKPOINT_SIGNAL=int;exit 130' INT
trap 'CHECKPOINT_SIGNAL=term;exit 143' TERM
qa_phase review
sleep 30 3>&- >/dev/null 2>&1 & child=$!
printf 'SYNTHETIC_CHILD_READY\n'
wait "$child"
"""
            proc=subprocess.Popen(["bash","-c",code],start_new_session=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True)
            try:
                first=proc.stdout.readline();self.assertEqual(rows(first),[("phase","review","enter","pending")])
                self.assertEqual(proc.stdout.readline(),"SYNTHETIC_CHILD_READY\n")
                os.killpg(proc.pid,sig)
                out,err=proc.communicate(timeout=5)
                self.assertEqual(proc.returncode,rc,err);self.assertEqual(rows(out),[("phase","review","exit",bucket)])
            finally:
                if proc.poll() is None:os.killpg(proc.pid,signal.SIGKILL);proc.communicate(timeout=5)
        for rc in (130,143):
            p=shell("qa_phase review\nqa_terminal "+str(rc)+"\n")
            self.assertEqual(rows(p.stdout)[-1],("phase","review","exit","rc"+str(rc)))
    def test_entry_survives_abrupt_kill_without_exit_trap(self):
        code="set -euo pipefail\nexec 3>&1\nSTATUS=FAILED\n"+HELPERS+"qa_phase review\nsleep 30 >/dev/null 2>&1\n"
        with subprocess.Popen(["bash","-c",code],start_new_session=True,stdout=subprocess.PIPE,stderr=subprocess.PIPE,text=True) as proc:
            first=proc.stdout.readline();self.assertEqual(rows(first),[("phase","review","enter","pending")])
            os.killpg(proc.pid,signal.SIGKILL);out,err=proc.communicate(timeout=5)
            self.assertEqual(proc.returncode,-signal.SIGKILL);self.assertEqual(out,"")
if __name__=="__main__":unittest.main()
