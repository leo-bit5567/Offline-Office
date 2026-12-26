#!/usr/bin/env python3
"""Synthetic exact terminal and shell sequencing tests; no Android/ADB dispatch."""
import hashlib,importlib.util,json,os,pathlib,subprocess,tempfile,unittest
from pathlib import Path
HERE=pathlib.Path(__file__).parent
SPEC=importlib.util.spec_from_file_location("gate",HERE/"allow-saf-after-docx.py");gate=importlib.util.module_from_spec(SPEC);SPEC.loader.exec_module(gate);v=gate.v
SPEC2=importlib.util.spec_from_file_location("fixtures",HERE/"test-runtime-diagnostics.py");fixtures=importlib.util.module_from_spec(SPEC2);SPEC2.loader.exec_module(fixtures)
A,B,C=gate.A,gate.B,gate.C
FAIL_END="FAILURES!!!\nTests run: 3,  Failures: 1\nINSTRUMENTATION_CODE: -1\n"
def fail(stage="DOCUMENT_VISIBLE",reason="NODE_TIMEOUT",method=C):
 return "".join(fixtures.case(v.DOCX,n,stage if n==method else None,reason) for n in (B,C,A))+FAIL_END
def report(raw,rc=0):return v.diagnose(raw,3,v.DOCX,rc)
class Eligibility(unittest.TestCase):
 def test_valid_visible_terminal_and_reopen_visual(self):
  for stage,reason in (("DOCUMENT_VISIBLE","NODE_TIMEOUT"),("EDIT_VISIBLE","NODE_GEOMETRY"),("SAVE_ENABLED","CONTROL_DISABLED"),("REOPEN_VISIBLE","WEB_SURFACE_MISSING")):
   raw=fail(stage,reason);self.assertTrue(gate.eligible(raw,report(raw)))
 def test_bad_terminal_never_continues(self):
  raw=fail();bad=[raw.replace("INSTRUMENTATION_CODE: -1","INSTRUMENTATION_CODE: 0"),raw.replace(FAIL_END,"INSTRUMENTATION_CODE: -1\n"),raw.replace("Failures: 1","Failures: 2"),raw.replace(FAIL_END,FAIL_END+FAIL_END),FAIL_END+raw.removesuffix(FAIL_END),raw+"extra\n",raw.replace("FAILURES!!!\n",""),raw.replace("Tests run: 3,  Failures: 1\n",""),raw.replace("STATUS_CODE: -2","STATUS_CODE: -1"),raw+"INSTRUMENTATION_FAILED\n",raw.replace("STATUS_CODE: -2","STATUS_CODE: -4")]
  for x in bad:
   with self.subTest(case=bad.index(x)),self.assertRaises((ValueError,AssertionError)):gate.eligible(x,report(x))
 def test_unsafe_stage_reason_and_identity_block(self):
  cases=[("LAUNCH_ORIGINAL","LAUNCH_SOURCE_GRANT_MISSING",C),("EDITOR_READY","EDITOR_READY_TIMEOUT",C),("SOURCE_READ","IO_FAILURE",C),("DOCUMENT_VISIBLE","UNEXPECTED_FAILURE",C),("OUTPUT_VERIFY","CONTENT_REJECTED",C),("ORIGINAL_UNCHANGED","ORIGINAL_CHANGED",C),("SAVE_VERIFIED","SAVE_STATUS_ABSENT",C),("CLEANUP","SECURITY_DENIED",C),("IDENTITY_APK","APK_HASH_MISMATCH",A),("RESOLVE_EXACT","RESOLVER_MISSING",B)]
  for stage,reason,method in cases:
   raw=fail(stage,reason,method)
   with self.subTest(stage=stage),self.assertRaises((ValueError,AssertionError)):gate.eligible(raw,report(raw))
 def test_transport_parser_or_summary_disagreement_block(self):
  raw=fail();valid=report(raw)
  for r in (report(raw,1),report(raw,124),report(raw.replace("office_protocol=OFFICE_QA1","office_protocol=WRONG",1)),dict(valid,passed=1)):
   with self.subTest(result=r["result"]),self.assertRaises((ValueError,AssertionError)):gate.eligible(raw,r)
  with self.assertRaises((ValueError,AssertionError)):gate.eligible(fixtures.good(v.DOCX),valid)

class ShellFlow(unittest.TestCase):
 def test_actual_bottom_sequence_and_init_with_fake_adb(self):
  script=(HERE/"run-public-qa.sh").read_text();init="prepare_saf_group(){"+script.split("prepare_saf_group(){",1)[1].split("\n}\nrun_runtime(){",1)[0]+"\n}\n";bottom="PHASE=visible_docx\n"+script.split("\n}\nPHASE=visible_docx\n",1)[1]
  checkpoint=script.split('exec 3>&1\n',1)[1].split('finish(){',1)[0]
  mock='''run_runtime(){
 if [[ "$1" == docx ]];then
   printf 'docx\\n' >>"$CALLS";DOCX_COMMAND="$DOCX_CMD";DOCX_PARSER="$DOCX_PARSE";PASSED_DOCX="$DOCX_COUNT";return "$DOCX_EXIT"
 fi
 printf 'saf\\n' >>"$CALLS";PASSED_SAF="$SAF_COUNT";return "$SAF_EXIT"
}
prepare_semantic_group(){ printf 'semantic-reset\\n' >>"$CALLS";return "$SEMANTIC_RESET_RC"; }
run_semantic_runtime(){ printf 'semantic\\n' >>"$CALLS";PASSED_SEMANTIC="$SEMANTIC_COUNT";return "$SEMANTIC_RC"; }
'''
  with tempfile.TemporaryDirectory() as td:
   root=Path(td);adb=root/"fake-adb";adb.write_text(r'''#!/bin/bash
case "$*" in
 *get-state*) if [[ "$INIT_FAIL" == device ]];then echo offline;exit 1;fi;echo device;;
 *getprop*sys.boot_completed*) echo 1;;
 *am\ force-stop*) echo "stop:$6" >>"$CALLS";exit 0;;
 *pidof*) if [[ "$INIT_FAIL" == pid ]];then echo "error: device offline" >&2;exit 1;fi;exit 1;;
 *pull*) if [[ "${@: -1}" == */semantic-edited-output.docx ]];then echo semantic-pull >>"$CALLS";if [[ "$SEMANTIC_EXPORT_FAIL" == pull ]];then exit 1;fi;else echo pull >>"$CALLS";if [[ "$EXPORT_FAIL" == pull ]];then exit 1;fi;fi;cp "$FIXTURE" "${@: -1}";;
 *) exit 99;;
esac
''');adb.chmod(0o700)
   py=root/"fake-independent";py.write_text('#!/bin/sh\ncase "$3" in */semantic-edited-output.docx) echo semantic-verify >>"$CALLS"; [ "$SEMANTIC_EXPORT_FAIL" != verify ];; *) echo verify >>"$CALLS"; [ "$EXPORT_FAIL" != verify ];; esac\n');py.chmod(0o700)
   fixture=root/"fixture";fixture.write_bytes(b"synthetic-only");calls=root/"calls";log=root/"log";rawpath=root/"docx-test.txt";summary=root/"docx-summary.json"
   def run(raw,docx_rc=1,command="OK",parser="REFUSED",docx_count=2,saf_rc=0,saf_count=6,init_fail="",export_fail="",hash_bad=False,jvm_count=125,semantic_reset=0,semantic_rc=0,semantic_count=1,semantic_export_fail=""):
    calls.write_text("");(root/"semantic-edited-output.docx").unlink(missing_ok=True);rawpath.write_text(raw);summary.write_text(json.dumps(report(raw,124 if command=="TIMEOUT" else 1 if command=="ADB_COMMAND_EXIT" else 0)))
    env=dict(os.environ,ADB=str(adb),PY=str(py),WORK=str(root),LOG=str(log),FIXTURE=str(fixture),ORIGINAL_SHA="f"*64 if hash_bad else hashlib.sha256(fixture.read_bytes()).hexdigest(),CALLS=str(calls),DOCX_CMD=command,DOCX_PARSE=parser,DOCX_COUNT=str(docx_count),DOCX_EXIT=str(docx_rc),SAF_COUNT=str(saf_count),SAF_EXIT=str(saf_rc),INIT_FAIL=init_fail,EXPORT_FAIL=export_fail,PASSED_JVM=str(jvm_count),SEMANTIC_RESET_RC=str(semantic_reset),SEMANTIC_RC=str(semantic_rc),SEMANTIC_COUNT=str(semantic_count),SEMANTIC_EXPORT_FAIL=semantic_export_fail)
    code='set -euo pipefail\nsource tools/qa/qa-work-deadline.sh\nqa_work_start\nSTATUS=FAILED; PASSED_DOCX=0; PASSED_INDEPENDENT=0; PASSED_SAF=0; PASSED_SEMANTIC=0; PASSED_SEMANTIC_INDEPENDENT=0\nsleep(){ :; }\ntrap \'rc=$?; printf "%s|%s|%s|%s|%s|%s|%s|%s\\n" "$STATUS" "$PHASE" "$PASSED_DOCX" "$PASSED_INDEPENDENT" "$PASSED_SAF" "$PASSED_SEMANTIC" "$PASSED_SEMANTIC_INDEPENDENT" "$rc"\' EXIT\nexec 3>/dev/null\n'+checkpoint+'CHECKPOINT_PHASE=install\n'+init+mock+bottom
    proc=subprocess.run(["bash","-c",code],cwd=HERE.parent.parent,env=env,capture_output=True,text=True,timeout=20)
    return proc.returncode,proc.stdout.strip(),calls.read_text().splitlines()
   successful=run(fixtures.good(v.DOCX),0,"OK","PASS",3);self.assertEqual(successful[0],0);self.assertEqual(successful[1],"PASS|complete|3|1|6|1|1|0");self.assertIn("saf",successful[2]);self.assertIn("pull",successful[2]);self.assertIn("verify",successful[2]);self.assertIn("semantic-verify",successful[2]);self.assertLess(successful[2].index("saf"),successful[2].index("semantic-reset"));self.assertLess(successful[2].index("verify"),successful[2].index("semantic-reset"))
   for jvm_count in (120,117,0):
    short=run(fixtures.good(v.DOCX),0,"OK","PASS",3,jvm_count=jvm_count);self.assertNotEqual(short[0],0);self.assertTrue(short[1].startswith("FAILED|complete|"))
   continued=run(fail());self.assertEqual(continued[0],1);self.assertEqual(continued[1],"FAILED|docx_failure_saf_completed|2|0|6|1|1|1");self.assertIn("saf",continued[2]);self.assertNotIn("pull",continued[2]);self.assertNotIn("verify",continued[2]);self.assertIn("semantic-verify",continued[2]);self.assertEqual([x for x in continued[2] if x.startswith("stop:")],["stop:org.example.officeshell.office.qa","stop:qa.officeshell.labqa.junit"])
   unsafe=[run(fail(),124,"TIMEOUT"),run(fail(),1,"ADB_COMMAND_EXIT"),run(fail().replace("INSTRUMENTATION_CODE: -1","INSTRUMENTATION_CODE: 0")),run(fail("LAUNCH_ORIGINAL","LAUNCH_SHELL_REJECTED")),run(fail("OUTPUT_VERIFY","CONTENT_REJECTED")),run(fail("IDENTITY_APK","APK_HASH_MISMATCH",A)),run(fail(),hash_bad=True),run(fixtures.good(v.DOCX),0,"OK","PASS",3,export_fail="verify"),run(fail(),init_fail="device"),run(fail(),init_fail="pid")]
   for rc,out,events in unsafe:
    self.assertNotEqual(rc,0);self.assertTrue(out.startswith("FAILED|"));self.assertNotIn("saf",events);self.assertNotIn("semantic-reset",events)
   saf_failed=run(fail(),saf_rc=1,saf_count=4);self.assertEqual(saf_failed[0],1);self.assertEqual(saf_failed[1],"FAILED|saf_faults|2|0|4|0|0|1");self.assertNotIn("semantic-reset",saf_failed[2])
   for failure in ({"semantic_reset":1},{"semantic_rc":124},{"semantic_count":0},{"semantic_export_fail":"pull"},{"semantic_export_fail":"verify"}):
    for original_pass in (True,False):
     args=(fixtures.good(v.DOCX),0,"OK","PASS",3) if original_pass else (fail(),)
     rc,out,events=run(*args,**failure);self.assertNotEqual(rc,0);self.assertTrue(out.startswith("FAILED|"));self.assertIn("semantic-reset",events)
     if "semantic_reset" in failure:self.assertNotIn("semantic",events)
     if "semantic_rc" in failure or "semantic_count" in failure:self.assertNotIn("semantic-pull",events)
if __name__=="__main__":unittest.main()
