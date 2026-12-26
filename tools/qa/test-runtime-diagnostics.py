#!/usr/bin/env python3
"""Synthetic trace/result protocol and runner-control regression tests, no Android/ADB dispatch."""
import importlib.util,json,os,pathlib,re,subprocess,tempfile,unittest
HERE=pathlib.Path(__file__).parent
SPEC=importlib.util.spec_from_file_location("runtime",HERE/"verify-instrumentation.py")
v=importlib.util.module_from_spec(SPEC);SPEC.loader.exec_module(v)

def status(k,n,c):return f"INSTRUMENTATION_STATUS: class={k}\nINSTRUMENTATION_STATUS: test={n}\nINSTRUMENTATION_STATUS_CODE: {c}\n"
def trace(k,n,event,stage,reason="NONE"):
    fields={"office_protocol":"OFFICE_QA1","office_group":v.group(k),"office_case":n,"office_event":event,"office_stage":stage,"office_reason":reason}
    return "".join(f"INSTRUMENTATION_STATUS: {key}={value}\n" for key,value in fields.items())+"INSTRUMENTATION_STATUS_CODE: 2\n"
def case(k,n,fail_stage=None,reason="NODE_TIMEOUT"):
    s=v.SEQUENCES[k][n];raw=status(k,n,1)
    for i,stage in enumerate(s):
        raw+=trace(k,n,"BEGIN" if i==0 else "STAGE",stage)
        if stage==fail_stage:return raw+trace(k,n,"FAIL",stage,reason)+status(k,n,-2)
    return raw+trace(k,n,"PASS",s[-1])+status(k,n,0)
def trailer(k):return f"OK ({len(v.EXPECTED[k])} tests)\nINSTRUMENTATION_CODE: -1\n"
def good(k):return "".join(case(k,n) for n in reversed(list(v.SEQUENCES[k])))+trailer(k)

class Protocol(unittest.TestCase):
    def test_exact_good_non_alphabetical_both_classes(self):
        for k in (v.DOCX,v.SAF):
            s=v.verify(good(k),len(v.EXPECTED[k]),k);self.assertEqual(s["passed"],len(v.EXPECTED[k]));self.assertEqual(s["result"],"PASS")
    def test_docx_visible_failure_preserves_two_verified_cases(self):
        k=v.DOCX;a,b,c=v.SEQUENCES[k];raw=case(k,a)+case(k,c,"DOCUMENT_VISIBLE")+case(k,b)+"FAILURES!!!\nINSTRUMENTATION_CODE: -1\n"
        s=v.diagnose(raw,3,k);self.assertEqual(s["result"],"TEST_FAILURE");self.assertEqual(s["passed"],2);self.assertEqual(s["cases"][c],{"state":"FAILED","stage":"DOCUMENT_VISIBLE","reason":"NODE_TIMEOUT"})
    def test_setup_failure_prior_to_identity(self):
        k=v.DOCX;a,b,c=v.SEQUENCES[k];raw=case(k,a,"SETUP_EVIDENCE","EVIDENCE_UNAVAILABLE")+case(k,b)+case(k,c)+"FAILURES!!!\nINSTRUMENTATION_CODE: -1\n"
        s=v.diagnose(raw,3,k);self.assertEqual(s["passed"],2);self.assertEqual(s["cases"][a]["stage"],"SETUP_EVIDENCE");self.assertEqual(s["cases"][a]["reason"],"EVIDENCE_UNAVAILABLE")
    def test_adb_exit_timeout_distinct_even_with_same_raw(self):
        k=v.DOCX;a,b,c=v.SEQUENCES[k];raw=case(k,a)+status(k,b,1)+trace(k,b,"BEGIN","CASE_START")+trace(k,b,"STAGE","SETUP_CONTEXT")
        for rc,result in ((1,"ADB_COMMAND_EXIT"),(124,"TIMEOUT"),(0,"PARSER_REFUSAL")):
            s=v.diagnose(raw,3,k,rc);self.assertEqual(s["result"],result);self.assertEqual(s["passed"],1);self.assertEqual(s["cases"][b]["state"],"INCOMPLETE")
    def test_raw_runner_error_distinct(self):
        s=v.diagnose("INSTRUMENTATION_FAILED: private-data\n",3,v.DOCX);self.assertEqual(s["result"],"RUNNER_ERROR");self.assertNotIn("private-data",v.public_report(s,v.DOCX))
    def test_forged_trace_or_terminal_never_pass(self):
        k=v.DOCX;a,b,c=v.SEQUENCES[k];text=good(k)
        bad=[text+trailer(k),text.replace(status(k,a,1),"",1),text.replace(trace(k,a,"PASS","COMPLETE"),"",1),text.replace("office_reason=NONE","office_reason=secret-private-path",1),text.replace("office_group=DOCX","office_group=SAF",1),text.replace("office_stage=SETUP_CONTEXT","office_stage=SETUP_EVIDENCE",1),text.replace(status(k,a,0),status(k,b,0),1),trailer(k)+text.removesuffix(trailer(k)),text.replace("office_protocol=OFFICE_QA1","office_protocol=OFFICE_QA2",1)]
        for raw in bad:
            with self.subTest(raw_len=len(raw)):
                s=v.diagnose(raw,3,k);self.assertNotEqual(s["result"],"PASS");self.assertEqual(s["passed"],0);self.assertNotIn("secret-private-path",v.public_report(s,k))
    def test_legacy_exit_zero_missing_all_trace_refused(self):
        k=v.DOCX;raw="".join(status(k,n,1)+status(k,n,0) for n in v.SEQUENCES[k])+trailer(k)
        s=v.diagnose(raw,3,k);self.assertEqual(s["result"],"PARSER_REFUSAL");self.assertEqual(s["passed"],0)
    def test_optional_progress_no_false_count(self):
        k=v.DOCX;a=next(iter(v.SEQUENCES[k]));raw=good(k).replace(status(k,a,1),status(k,a,1)+status(k,a,2),1)
        self.assertEqual(v.verify(raw,3,k)["passed"],3)
    def test_untraced_standard_failure_not_pass(self):
        k=v.DOCX;a,b,c=v.SEQUENCES[k];raw=status(k,a,1)+status(k,a,-1)+case(k,b)+case(k,c)+"FAILURES!!!\nINSTRUMENTATION_CODE: -1\n"
        s=v.diagnose(raw,3,k);self.assertEqual(s["result"],"TEST_FAILURE");self.assertEqual(s["passed"],2);self.assertEqual(s["cases"][a]["reason"],"UNTRACED_FAILURE")
    def test_launch_repair_fixed_failure_categories(self):
        k=v.DOCX;a,b,c=v.SEQUENCES[k]
        for reason in ("LAUNCH_SHELL_PERMISSION","LAUNCH_SHELL_COMPONENT","LAUNCH_SHELL_REJECTED","LAUNCH_SHELL_RESULT","LAUNCH_SHELL_TIMEOUT","LAUNCH_SHELL_OUTPUT_LIMIT","HELPER_RECEIPT_DENIED","HELPER_RECEIPT_UNAVAILABLE","HELPER_ACK_TIMEOUT","HELPER_SOURCE_PREPARE_FAILED","HELPER_CONTROL_GRANT_DENIED","HELPER_TARGET_START_FAILED","LAUNCH_SOURCE_GRANT_MISSING","LAUNCH_SOURCE_READ_FAILED","LAUNCH_SOURCE_READ_TIMEOUT","LAUNCH_SOURCE_BYTES_MISMATCH"):
            raw=case(k,a)+case(k,b)+case(k,c,"LAUNCH_ORIGINAL",reason)+"FAILURES!!!\nINSTRUMENTATION_CODE: -1\n"
            s=v.diagnose(raw,3,k);self.assertEqual(s["passed"],2);self.assertEqual(s["result"],"TEST_FAILURE");self.assertEqual(s["cases"][c]["reason"],reason);self.assertIn(reason,v.public_report(s,k))
    def test_native_allowlist_never_forwards_untrusted(self):
        raw="I OfflineOfficeWeb: DOCX state=LOADING_MODULE\nW OfflineOfficeWeb: DOCX failure=LOCAL_HTTP_403\nI OfflineOfficeWeb: DOCX state=FAILED\nI OfflineOfficeWeb: DOCX failure=private/filename\n"
        s=v.diagnose(None,3,v.DOCX,1,raw);self.assertEqual((s["native_state"],s["native_failure"]),("FAILED","LOCAL_HTTP"));self.assertNotIn("403",v.public_report(s,v.DOCX));self.assertNotIn("private",v.public_report(s,v.DOCX))
    def test_summary_rejects_injected_arbitrary_values(self):
        s=v.verify(good(v.DOCX),3,v.DOCX);a=next(iter(s["cases"]));s["cases"][a]["reason"]="untrusted"
        with self.assertRaises(AssertionError):v.public_report(s,v.DOCX)
    def test_case_sequence_matches_java_enum_inventory(self):
        source=HERE.parent.parent/"qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaTrace.java"
        text=source.read_text();stages=set(re.findall(r"\b[A-Z][A-Z_]+\b",text.split("enum Stage {",1)[1].split("}",1)[0]));reasons=set(re.findall(r"\b[A-Z][A-Z_]+\b",text.split("enum Reason {",1)[1].split("}",1)[0]));self.assertEqual(stages,{s for cases in v.SEQUENCES.values() for seq in cases.values() for s in seq});self.assertEqual(reasons,v.REASONS)
    def test_semantic_isolated_group_and_exact_sequence(self):
        k=v.SEMANTIC;n=next(iter(v.SEQUENCES[k]));s=v.verify(good(k),1,k)
        self.assertEqual(s["group"],"DOCX_SEMANTIC")
        self.assertEqual(s["passed"],1)
        self.assertEqual(len(v.EXPECTED[v.DOCX]),3)
        with self.assertRaises(AssertionError):v.verify(good(k),3,v.DOCX)
        with self.assertRaises(AssertionError):v.verify(good(v.DOCX),1,k)
        self.assertNotEqual(v.diagnose(good(k),1,k,1)["result"],"PASS")
        for stage in ("SEMANTIC_REPLACE_ONCE","SEMANTIC_RECOVERY","SEMANTIC_OUTPUT_GRANTS","SEMANTIC_REOPEN_READONLY","SEMANTIC_REOPEN_VISIBLE"):
            raw=good(k).replace(trace(k,n,"STAGE",stage),"",1)
            self.assertEqual(v.diagnose(raw,1,k)["protocol"],"INVALID")
        for reason in ("SEMANTIC_AX_UNAVAILABLE","SEMANTIC_CONTROL_AMBIGUOUS","SEMANTIC_ACTION_REJECTED","SEMANTIC_NATIVE_TARGET","SEMANTIC_IDENTITY_CHANGED","SEMANTIC_MODE_UNAVAILABLE","SEMANTIC_MODE_RESTORE"):
            raw=case(k,n,"SEMANTIC_REPLACE_ONCE",reason)+"FAILURES!!!\nINSTRUMENTATION_CODE: -1\n"
            s=v.diagnose(raw,1,k);self.assertEqual(s["result"],"TEST_FAILURE");self.assertEqual(s["passed"],0)
            self.assertEqual(s["cases"][n]["reason"],reason)
        a=next(iter(v.SEQUENCES[v.DOCX]))
        raw=case(v.DOCX,a,"SETUP_CONTEXT","SEMANTIC_AX_UNAVAILABLE")+"FAILURES!!!\nINSTRUMENTATION_CODE: -1\n"
        self.assertEqual(v.diagnose(raw,3,v.DOCX)["protocol"],"INVALID")
        report=v.diagnose(case(v.DOCX,a,"SETUP_CONTEXT","NODE_TIMEOUT"),3,v.DOCX)
        report["cases"][a]["reason"]="SEMANTIC_AX_UNAVAILABLE"
        with self.assertRaises(AssertionError):v.validate_summary(report,v.DOCX)
        runner=(HERE/"run-public-qa.sh").read_text()
        self.assertIn("run_runtime docx qa.officeshell.labqa.DocxSmokeTest 3",runner)
        self.assertEqual(runner.count('local klass=qa.officeshell.labqa.DocxSemanticRoundTripTest'),1)
        self.assertEqual(runner.count('\nrun_semantic_runtime\n'),1)
        self.assertIn('"$WORK/semantic-test.txt" 1 "$klass"',runner)
        source=HERE.parent.parent/"qa/standard-junit/app/src/main/java/qa/officeshell/labqa/DocxSemanticRoundTripTest.java"
        self.assertIn('"semantic-edited-output.docx"',source.read_text())
    def test_real_shell_function_with_fake_adb(self):
        script=(HERE/"run-public-qa.sh").read_text();fn=script.split("run_runtime(){",1)[1].split("\n}\nPHASE=visible_docx",1)[0];fn="run_runtime(){"+fn+"\n}\n"
        with tempfile.TemporaryDirectory() as td:
            root=pathlib.Path(td);adb=root/"fake-adb";adb.write_text('#!/bin/sh\ncase "$*" in *logcat*) printf "I OfflineOfficeWeb: DOCX state=READY\\n";exit 0;; esac\ncat "$FAKE_RAW";exit "$FAKE_RC"\n');adb.chmod(0o700)
            raw=root/"raw.txt";summary=root/"docx-summary.json";log=root/"log.txt"
            for expected,rc,text,passed in [(0,0,good(v.DOCX),3),(1,0,"INSTRUMENTATION_CODE: -1",0),(1,1,case(v.DOCX,next(iter(v.SEQUENCES[v.DOCX]))),1),(124,124,case(v.DOCX,next(iter(v.SEQUENCES[v.DOCX]))),1)]:
                raw.write_text(text)
                if summary.exists():summary.unlink()
                env=dict(os.environ,ADB=str(adb),WORK=str(root),LOG=str(log),FAKE_RAW=str(raw),FAKE_RC=str(rc),APP_SHA="a"*64,APP_SIGNER="b"*64)
                p=subprocess.run(["bash","-c","set -uo pipefail\nsource tools/qa/qa-work-deadline.sh\nqa_work_start\n"+fn+"run_runtime docx qa.officeshell.labqa.DocxSmokeTest 3; rc=$?; printf '%s %s\\n' \"$rc\" \"$PASSED_DOCX\"; exit \"$rc\""],cwd=HERE.parent.parent,env=env,capture_output=True,text=True)
                self.assertEqual(p.returncode,expected,p.stderr);self.assertEqual(p.stdout.strip(),f"{expected} {passed}");self.assertTrue(summary.is_file());self.assertEqual(json.loads(summary.read_text())["passed"],passed)

if __name__=="__main__":unittest.main()
