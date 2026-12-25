#!/usr/bin/env python3
"""Host-only tests of exact production shell function and bounded capture, fake ADB."""
import importlib.util,json,os,pathlib,subprocess,tempfile,unittest
HERE=pathlib.Path(__file__).parent
def load(name):
    s=importlib.util.spec_from_file_location(name,HERE/(name+".py"))
    mod=importlib.util.module_from_spec(s);s.loader.exec_module(mod);return mod
cap=load("capture-ax-diagnostic")
fixture=load("test-runtime-diagnostics")
axtest=load("test-verify-ax-summary")
v=fixture.v

def failure(stage="DOCUMENT_VISIBLE",reason="NODE_TIMEOUT"):
    a,b,c=v.SEQUENCES[v.DOCX]
    return fixture.case(v.DOCX,a)+fixture.case(v.DOCX,b)+fixture.case(v.DOCX,c,stage,reason)+"FAILURES!!!\nINSTRUMENTATION_CODE: -1\n"
def wire(phase="INITIAL"):
    return axtest.line(phase=phase)+axtest.line("UNCOMPRESSED","VISIBLE_LEAF_TEXT",phase=phase)

class Capture(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.root=pathlib.Path(self.temp.name)
        self.adb=self.root/"fake-adb";self.adb.write_text("""#!/bin/sh
case "$*" in
 *OfflineOfficeAX:I*) echo used >> "$AX_CALLS"; if [ "${AX_DELAY:-0}" = 1 ]; then exec sleep 4; fi; cat "$AX_RAW"; exit "${AX_RC:-0}";;
 *OfflineOfficeWeb:I*) printf 'I OfflineOfficeWeb: DOCX state=READY\\n';exit 0;;
 *) cat "$JUNIT_RAW";exit "${JUNIT_RC:-0}";;
esac
""");self.adb.chmod(0o700)
        self.axraw=self.root/"ax-wire"; self.axraw.write_text(wire())
        self.junitraw=self.root/"junit-wire";self.junitraw.write_text(failure())
        self.calls=self.root/"ax-calls"
        self.env=dict(os.environ,AX_RAW=str(self.axraw),AX_CALLS=str(self.calls),JUNIT_RAW=str(self.junitraw))
        self.old=dict(os.environ);os.environ.update(self.env)
    def tearDown(self):
        os.environ.clear();os.environ.update(self.old);self.temp.cleanup()
    def test_valid(self):
        s=cap.collect(str(self.adb),"INITIAL");self.assertEqual(s["status"],"OBSERVED")
        self.assertIn("VISIBLE_AGGREGATE_TEXT",cap.report(s));self.assertNotIn("PASS",cap.report(s))
        self.assertNotIn("EDIT-ME-001",cap.report(s))
    def test_missing_and_malformed(self):
        for raw,status in [(b"","UNAVAILABLE"),(wire().encode().splitlines()[0],"MALFORMED"),(wire("REOPEN").encode(),"MALFORMED"),(wire().encode()+b"secret-document-content","MALFORMED"),(b"\xff","MALFORMED")]:
            self.axraw.write_bytes(raw);s=cap.collect(str(self.adb),"INITIAL")
            self.assertEqual(s["status"],status);self.assertEqual(s["observations"],[]);self.assertNotIn("secret",cap.report(s))
    def test_overflow(self):
        self.axraw.write_bytes(b"private-data"*100)
        self.assertEqual(cap.collect(str(self.adb),"INITIAL",limit=32)["status"],"OVERFLOW")
    def test_timeout_and_adb_nonzero(self):
        os.environ["AX_DELAY"]="1";self.assertEqual(cap.collect(str(self.adb),"INITIAL",seconds=.15)["status"],"TIMEOUT")
        os.environ["AX_DELAY"]="0";os.environ["AX_RC"]="9";self.assertEqual(cap.collect(str(self.adb),"INITIAL")["status"],"ADB_ERROR")
    def test_exact_stage_and_protocol(self):
        p=self.root/"summary"
        for raw,scope in ((failure(),"INITIAL"),(failure("REOPEN_VISIBLE"),"INITIAL_OR_REOPEN"),(failure("REOPEN_VISIBLE","NODE_GEOMETRY"),"INITIAL_OR_REOPEN"),(failure("EDIT_VISIBLE"),"INITIAL"),(failure("EDITOR_READY"),"NONE"),(failure(reason="WEB_SURFACE_MISSING"),"INITIAL"),(fixture.good(v.DOCX),"INITIAL"),(failure()+fixture.trailer(v.DOCX),"NONE")):
            p.write_text(json.dumps(v.diagnose(raw,3,v.DOCX)))
            self.assertEqual(cap.eligible_scope(p),scope)
        p.unlink();self.assertEqual(cap.eligible_scope(p),"NONE")
    def test_reopen_scope_and_order(self):
        initial=wire();reopen=wire("REOPEN")
        for raw,scope,status in ((initial+reopen,"INITIAL_OR_REOPEN","OBSERVED"),(reopen,"INITIAL_OR_REOPEN","OBSERVED"),(initial,"INITIAL_OR_REOPEN","OBSERVED"),(reopen,"INITIAL","MALFORMED"),(reopen+initial,"INITIAL_OR_REOPEN","MALFORMED"),(initial+initial,"INITIAL_OR_REOPEN","MALFORMED"),(initial+reopen+reopen,"INITIAL_OR_REOPEN","MALFORMED")):
            self.assertEqual(cap.interpret(raw.encode(),scope)["status"],status)
        report=cap.report(cap.interpret((initial+reopen).encode(),"INITIAL_OR_REOPEN"))
        self.assertIn("INITIAL_DIAGNOSTIC",report);self.assertIn("REOPEN_FAILURE",report);self.assertNotIn("PASS",report)
    def test_reject_injected_summary(self):
        s=cap.interpret(wire().encode(),"INITIAL");s["observations"][0]["marker"]="private-path"
        with self.assertRaises(ValueError):cap.report(s)
    def test_real_shell_fallback_capture_preserves_gate(self):
        script=(HERE/"run-public-qa.sh").read_text()
        fn="run_runtime(){"+script.split("run_runtime(){",1)[1].split("\n}\nPHASE=visible_docx",1)[0]+"\n}\n"
        for raw,expected,passed,call,scope,axraw,status in [
            (failure(),1,2,True,"INITIAL",wire(),"OBSERVED"),
            (failure("REOPEN_VISIBLE"),1,2,True,"INITIAL_OR_REOPEN",wire()+wire("REOPEN"),"OBSERVED"),
            (failure("REOPEN_VISIBLE"),1,2,True,"INITIAL_OR_REOPEN",wire("REOPEN"),"OBSERVED"),
            (failure("EDIT_VISIBLE"),1,2,True,"INITIAL",wire(),"OBSERVED"),
            (failure("EDITOR_READY"),1,2,False,"NONE","","NOT_APPLICABLE"),
            (fixture.good(v.DOCX),0,3,True,"INITIAL",wire(),"OBSERVED"),
            (fixture.good(v.DOCX),0,3,True,"INITIAL","","UNAVAILABLE"),
            (fixture.good(v.DOCX),0,3,True,"INITIAL",wire()+"private content","MALFORMED"),
            (fixture.good(v.DOCX),0,3,True,"INITIAL",wire("REOPEN"),"MALFORMED")]:
            if self.calls.exists():self.calls.unlink()
            summary=self.root/"docx-ax-summary.json"
            if summary.exists():summary.unlink()
            self.junitraw.write_text(raw);self.axraw.write_text(axraw)
            env=dict(self.env,ADB=str(self.adb),WORK=str(self.root),LOG=str(self.root/"private-log"),APP_SHA="a"*64,APP_SIGNER="b"*64)
            p=subprocess.run(["bash","-c","set -uo pipefail\nsource tools/qa/qa-work-deadline.sh\nqa_work_start\n"+fn+"run_runtime docx qa.officeshell.labqa.DocxSmokeTest 3; rc=$?; printf '%s %s\\n' \"$rc\" \"$PASSED_DOCX\"; exit \"$rc\""],cwd=HERE.parent.parent,env=env,capture_output=True,text=True)
            self.assertEqual(p.returncode,expected,p.stderr);self.assertEqual(p.stdout.strip(),f"{expected} {passed}")
            self.assertEqual(self.calls.exists(),call)
            s=json.loads(summary.read_text());self.assertEqual(s["status"],status);self.assertEqual(s["scope"],scope)
            self.assertNotIn("private content",p.stdout+p.stderr+json.dumps(s))
    def test_finish_reports_only_finite_values_and_deletes_private_work(self):
        script=(HERE/"run-public-qa.sh").read_text();fn="finish(){"+script.split("finish(){",1)[1].split("\n}\ntrap finish EXIT",1)[0]+"\n}\n"
        for passed,raw,status,exitcode,scope in [(2,failure(),"FAILED",1,"INITIAL"),(3,fixture.good(v.DOCX),"PASS",0,"INITIAL")]:
            work=self.root/"work";work.mkdir()
            (work/"docx-summary.json").write_text(json.dumps(v.diagnose(raw,3,v.DOCX)))
            (work/"docx-ax-summary.json").write_text(json.dumps(cap.interpret(wire().encode(),scope)))
            (work/"raw-secret").write_text("PRIVATE_DO_NOT_EMIT")
            env=dict(os.environ,HERE=str(HERE),WORK=str(work),ADB="",EMU_PID="",PHASE="visible_docx" if exitcode else "complete",STATUS=status,ACCEL="1",PASSED_JVM="117",PASSED_DOCX=str(passed),PASSED_SAF="0" if exitcode else "6",PASSED_INDEPENDENT="0" if exitcode else "1",DOCX_COMMAND="OK",DOCX_PARSER="REFUSED" if exitcode else "PASS",SAF_COMMAND="not_run",SAF_PARSER="not_run",SUMMARY_PATH="")
            p=subprocess.run(["bash","-c","set -uo pipefail\nexec 3>&1\n"+fn+"trap finish EXIT\nexit "+str(exitcode)],env=env,capture_output=True,text=True)
            self.assertEqual(p.returncode,exitcode);self.assertIn("INITIAL / OBSERVED",p.stdout);self.assertIn("Outcome: "+status,p.stdout);self.assertNotIn("PRIVATE_DO_NOT_EMIT",p.stdout+p.stderr);self.assertFalse(work.exists())
if __name__=="__main__":unittest.main()
