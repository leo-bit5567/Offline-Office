#!/usr/bin/env python3
"""Host-only runner controls; fake ADB never invokes a device or creates an APK."""
import importlib.util,os,pathlib,shutil,subprocess,sys,tempfile,unittest,zipfile
HERE=pathlib.Path(__file__).resolve().parent
ROOT=HERE.parents[1]
sys.path[:0]=[str(ROOT/"host-test"),str(HERE)]
from EpubImageAndroidGateTest import sample_trace
import EpubImageAndroidGate as gate
def mod(name):
    s=importlib.util.spec_from_file_location(name,HERE/(name+".py"));m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
v=mod("verify-instrumentation");e=mod("verify-epub-image-instrumentation");a=mod("verify-native-runner-assets");g=mod("test-verify-notebook-geometry");f=mod("fetch-epubcheck-qa")
if len(sys.argv)<4:raise SystemExit("usage: test-native-supplemental.py GENERATED_FORMAT_DIR MODEL_EPUB CHECKER_ZIP")
FORMAT,MODEL,CHECKER=map(lambda x:pathlib.Path(x).absolute(),sys.argv[1:4]);del sys.argv[1:4]
def bundle(fields,code):return "".join(f"INSTRUMENTATION_STATUS: {k}={val}\n" for k,val in fields.items())+f"INSTRUMENTATION_STATUS_CODE: {code}\n"
K=v.NOTEBOOK_GEOMETRY
def trace(name,event,stage,reason="NONE"):return bundle(dict(office_protocol="OFFICE_QA1",office_group="NOTEBOOK_GEOMETRY",office_case=name,office_event=event,office_stage=stage,office_reason=reason),2)
def geometry():
    return "".join(bundle({"class":K,"test":n},1)+trace(n,"BEGIN",ss[0])+"".join(trace(n,"STAGE",s) for s in ss[1:])+trace(n,"PASS",ss[-1])+bundle({"class":K,"test":n},0) for n,ss in v.SEQUENCES[K].items())+"OK (2 tests)\nINSTRUMENTATION_CODE: -1\n"
class Test(unittest.TestCase):
    def test_strict_geometry_sequences_and_scopes(self):
        self.assertEqual(v.verify(geometry(),2,K)["passed"],2)
        for bad in (geometry().replace("NB_GEOMETRY_UNDO","NB_GEOMETRY_REDO",1),geometry().replace("office_group=NOTEBOOK_GEOMETRY","office_group=NOTEBOOK",1),geometry().replace("office_event=PASS","office_event=FAIL",1)):
            self.assertEqual(v.diagnose(bad,2,K)["passed"],0)
        n=v.GEOMETRY_ROTATION
        erase="actualContinuousWholeStrokeEraseAndExport"
        # The same awaitNotebookHome observer runs after rotating and after
        # restoring orientation; these finite reasons do not assert a launch.
        observed={r for r in v.NB_HOME_REASONS if r.startswith("NB_HOME_LAUNCH_")}
        self.assertEqual(len(observed),7)
        def prefix(case,stage):
            ss=v.SEQUENCES[K][case]
            return bundle({"class":K,"test":case},1)+trace(case,"BEGIN",ss[0])+"".join(trace(case,"STAGE",s) for s in ss[1:ss.index(stage)+1])
        for stage in ("NB_GEOMETRY_ROTATION","NB_REOPEN"):
            for reason in observed|{"NB_HOME_PRE_FOREIGN"}:
                raw=prefix(n,stage)+trace(n,"FAIL",stage,reason)+bundle({"class":K,"test":n},-2)
                summary=v.diagnose(raw,2,K)
                self.assertEqual(summary["passed"],0)
                self.assertEqual(summary["cases"][n],{"state":"FAILED","stage":stage,"reason":reason})
                self.assertIn(reason,v.public_report(summary,K))
        for case,stage in ((n,"NB_GEOMETRY_DRAW"),(erase,"NB_REOPEN")):
            for reason in observed|{"NB_HOME_PRE_FOREIGN"}:
                raw=prefix(case,stage)+trace(case,"FAIL",stage,reason)+bundle({"class":K,"test":case},-2)
                summary=v.diagnose(raw,2,K)
                self.assertEqual(summary["passed"],0)
                self.assertEqual(summary["protocol"],"INVALID")
                self.assertEqual(summary["cases"][case]["reason"],"PROTOCOL_INVALID")
        for stage in ("NB_GEOMETRY_ROTATION","NB_REOPEN","COMPLETE"):
            raw=prefix(n,stage)+trace(n,"PASS",stage,"NB_HOME_LAUNCH_FOREGROUND_CHANGED")+bundle({"class":K,"test":n},0)
            summary=v.diagnose(raw,2,K)
            self.assertEqual(summary["passed"],0)
            self.assertEqual(summary["protocol"],"INVALID")
        # Public summary gate retains the same scope; a forged success or
        # cross-case/stage diagnostic cannot become a verified result.
        for case,stage in ((n,"NB_GEOMETRY_DRAW"),(erase,"NB_REOPEN")):
            summary=v.empty(K,0)
            summary["cases"][case]={"state":"FAILED","stage":stage,"reason":"NB_HOME_LAUNCH_FOREGROUND_CHANGED"}
            with self.assertRaises(AssertionError):v.public_report(summary,K)
    def test_epub_trace_refused_never_counts(self):
        raw=sample_trace();self.assertEqual(e.diagnose(raw,0)["passed"],2)
        for r,rc in ((raw,124),(raw,1),(raw.replace("OK (2 tests)","OK (1 test)"),0),(raw.replace("current=2","current=1"),0),(raw.replace("epub_image_stage=APPLIED","epub_image_stage=SECRET"),0),(raw[:raw.index("epub_image_stage=APPLIED")],0)):
            s=e.validate(e.diagnose(r,rc));self.assertEqual(s["passed"],0);self.assertNotIn("SECRET",str(s))
    def test_epub_failure_prefix_and_asset_inventory(self):
        raw=sample_trace();n=next(iter(e.CASES))
        marker="INSTRUMENTATION_STATUS: epub_image_event=STAGE\nINSTRUMENTATION_STATUS: epub_image_stage=APPLIED\nINSTRUMENTATION_STATUS_CODE: 2\n"
        end=raw.index(marker)+len(marker)
        fail=raw[:end]+bundle(dict(epub_image_protocol="EPUB_IMAGE_QA1",epub_image_case=n,epub_image_event="FAIL",epub_image_stage="APPLIED"),2)+bundle(dict(id="AndroidJUnitRunner",numtests="2",current="1",**{"class":e.CLASS},test=n,stream="failure",stack="private detail"),-2)
        result=e.validate(e.diagnose(fail,0));self.assertEqual(result["passed"],0);self.assertEqual(result["cases"][n],{"state":"FAILED","stage":"APPLIED"});self.assertNotIn("private detail",str(result))
        with tempfile.TemporaryDirectory() as td:
            d=pathlib.Path(td);fixtures=d/"fixtures";gate.fixture(FORMAT/"format-fixtures/book.epub",fixtures);a.verify_epub_image_fixture(fixtures)
            p=d/"mock.zip"
            expected={"assets/office-rich.docx":(FORMAT/"office-rich.docx").read_bytes(),**{"assets/epub-image-fixtures/"+q.name:q.read_bytes() for q in fixtures.iterdir()}}
            for mode in ("valid","missing","extra","wrong","mixed"):
                with zipfile.ZipFile(p,"w") as z:
                    for name,data in expected.items():
                        if name.endswith("replacement.png") and mode=="missing":continue
                        z.writestr(name,b"wrong" if name.endswith("replacement.png") and mode=="wrong" else data)
                    if mode=="extra":z.writestr("assets/extra.txt",b"x")
                    if mode=="mixed":z.writestr("assets/format-fixtures/book.epub",b"x")
                if mode=="valid":a.verify_epub_image_apk(p)
                else:
                    with self.assertRaises(ValueError):a.verify_epub_image_apk(p)
                with self.assertRaises(ValueError):a.verify(p,HERE,True)
            (fixtures/"extra").write_bytes(b"x")
            with self.assertRaises(ValueError):a.verify_epub_image_fixture(fixtures)
    def test_output_inventory_missing_extra_link(self):
        names={"epub-image-output.epub","epub-image-refusal-output.epub"}
        with tempfile.TemporaryDirectory() as td:
            d=pathlib.Path(td);root=d/"exports";root.mkdir()
            for name in names:(root/name).write_bytes(b"host-only")
            a.exact_files(root,names,4*1024*1024)
            target=root/"epub-image-output.epub";outside=d/"other";target.rename(outside);target.symlink_to(outside)
            with self.assertRaises(ValueError):a.exact_files(root,names,4*1024*1024)
            target.unlink();os.link(outside,target)
            with self.assertRaises(ValueError):a.exact_files(root,names,4*1024*1024)
            target.unlink()
            with self.assertRaises(ValueError):a.exact_files(root,names,4*1024*1024)
            target.write_bytes(b"host-only");(root/"extra").write_bytes(b"x")
            with self.assertRaises(ValueError):a.exact_files(root,names,4*1024*1024)
    def test_checker_receipt(self):
        f.verify(CHECKER)
        with tempfile.TemporaryDirectory() as td:
            p=pathlib.Path(td)/CHECKER.name;p.write_bytes(b"x")
            with self.assertRaises(ValueError):f.verify(p)
    def run_tail(self,cohort,mode):
        with tempfile.TemporaryDirectory() as td:
            d=pathlib.Path(td);work=d/"work";work.mkdir();out=d/"given";out.mkdir();tools=d/"tools/qa";tools.mkdir(parents=True)
            for name in ("verify-instrumentation.py","verify-epub-image-instrumentation.py","verify-native-runner-assets.py","verify-notebook-geometry.py","verify-native-format-fixtures.py","NATIVE-FORMAT-FIXTURE-SHA256.json"):
                shutil.copyfile(HERE/name,tools/name)
            shutil.copytree(ROOT/"host-test",d/"host-test",ignore=shutil.ignore_patterns("__pycache__"))
            fixtures=d/"epub-image-fixtures"
            if cohort=="EPUB_IMAGE":
                gate.fixture(FORMAT/"format-fixtures/book.epub",fixtures)
                shutil.copyfile(MODEL,out/"epub-image-output.epub");shutil.copyfile(fixtures/"refusal-book.epub",out/"epub-image-refusal-output.epub")
                (work/"epubcheck").mkdir();shutil.copyfile(CHECKER,work/"epubcheck"/CHECKER.name)
                raw=sample_trace();klass=e.CLASS
            else:
                x=[[(.2,.4),(.78,.4)]];y=x+[[(.25,.6),(.75,.6)]]
                for name,b in (("original",g.enc("QA-geometry-mock",g.A)),("erased",g.enc("QA-geometry-mock",g.A[2:])),("rotation-before",g.enc("QA-rotate-mock",x)),("rotation",g.enc("QA-rotate-mock",y))):
                    (out/f"notebook-geometry-{name}.onb").write_bytes(b)
                raw=geometry();klass=K
            if mode=="bad-trace":raw=raw.replace("event=PASS","event=UNKNOWN",1)
            (work/"raw").write_text(raw)
            if mode=="bad-output":next(iter(out.iterdir())).write_bytes(b"invalid")
            if mode=="missing":next(iter(out.iterdir())).unlink()
            prefix="""set -euo pipefail
exec 3>/dev/null
qa_phase(){ :; }; qa_substage(){ :; }; qa_budget_check(){ :; }
qa_bounded(){ shift
 if [[ "$1" == /fake/adb ]];then
  if [[ "$4" == shell && "$5" == am && "$6" == instrument ]];then
   [[ "$*" == "/fake/adb -s emulator-5554 shell am instrument -w -r -e class $NATIVE_CLASS -e expectedSha $APP_SHA -e expectedSignerSha $APP_SIGNER qa.officeshell.labqa.junit/androidx.test.runner.AndroidJUnitRunner" ]]
   echo instrument >> "$WORK/calls";cat "$WORK/raw";return "$FAKE_RC"
  fi
  if [[ "$4" == pull ]];then
   name=${5##*/};[[ "$5" == "/sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/$name" && "$6" == "$WORK/native-exports/$name" ]]
   echo "$name" >> "$WORK/calls";cp "$GIVEN/$name" "$6";return
  fi
  return 9
 fi
 "$@"
}
"""
            script=(HERE/"run-native-public-qa.sh").read_text().split("PHASE=native_runtime\n",1)[1]
            env=dict(os.environ,COHORT=cohort,NATIVE_CLASS=klass,NATIVE_TOTAL="2",NATIVE_CAP="900",WORK=str(work),LOG=str(work/"log"),ADB="/fake/adb",APP_SHA="a"*64,APP_SIGNER="b"*64,FAKE_RC="124" if mode=="timeout" else "0",PY=sys.executable,NATIVE_FIXTURES=str(FORMAT/"format-fixtures"),EP_IMAGE_FIXTURES=str(fixtures),FIXTURE=str(FORMAT/"office-rich.docx"),ORIGINAL_SHA=a.ORIGINAL,PASSED_JVM={"old-inventory":"131","chain-inventory":"134","supplemental-inventory":"152","prior155-inventory":"155","prior159-inventory":"159","prior166-inventory":"166"}.get(mode,"172"),PASSED_NATIVE="0",NATIVE_INDEPENDENT="not_run",STATUS="FAILED",GIVEN=str(out),PYTHONDONTWRITEBYTECODE="1")
            p=subprocess.run(["bash","-c",prefix+"PHASE=native_runtime\n"+script+'\nprintf "%s:%s:%s\\n" "$STATUS" "$PASSED_NATIVE" "$NATIVE_INDEPENDENT"'],cwd=d,env=env,capture_output=True,text=True,timeout=330 if cohort=="EPUB_IMAGE" else 90)
            calls=(work/"calls").read_text().splitlines()
            self.assertEqual(calls.count("instrument"),1)
            if mode in ("bad-trace","timeout"):self.assertEqual(calls,["instrument"])
            if mode=="valid":
                self.assertEqual(p.returncode,0,(p.stdout,p.stderr,(work/"log").read_text()))
                self.assertEqual(set(calls[1:]),{x.name for x in out.iterdir()})
                self.assertEqual(len(calls),1+len(list(out.iterdir())))
                self.assertIn("PASS:2:host_"+("geometry_verified" if cohort=="NOTEBOOK_GEOMETRY" else "epub_image_verified"),p.stdout)
            else:
                self.assertNotEqual(p.returncode,0);self.assertNotIn("PASS:",p.stdout)
                if mode in {"old-inventory","chain-inventory","supplemental-inventory","prior155-inventory","prior159-inventory","prior166-inventory"}:
                    self.assertEqual(p.returncode,1)
                    self.assertEqual(set(calls[1:]),{x.name for x in out.iterdir()})
                    self.assertEqual(len(calls),1+len(list(out.iterdir())))
                    log=(work/"log").read_text()
                    if cohort=="EPUB_IMAGE":self.assertIn("EPUB_IMAGE_HOST_GATE_OK",log)
                    else:self.assertEqual(log.count("Independent synthetic notebook geometry: PASS"),2)
    def test_geometry_runner(self):
        for mode in ("valid","bad-output","missing","bad-trace","timeout","old-inventory","chain-inventory","supplemental-inventory","prior155-inventory","prior159-inventory","prior166-inventory"):
            with self.subTest(mode=mode):self.run_tail("NOTEBOOK_GEOMETRY",mode)
    def test_epub_runner(self):
        for mode in ("valid","bad-output","missing","bad-trace","timeout","old-inventory","chain-inventory","supplemental-inventory","prior155-inventory","prior159-inventory","prior166-inventory"):
            with self.subTest(mode=mode):self.run_tail("EPUB_IMAGE",mode)
if __name__=="__main__":unittest.main()
