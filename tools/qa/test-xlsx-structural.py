#!/usr/bin/env python3
"""Dedicated structural protocol and actual runner-tail mock. No real ADB or APK."""
import copy,importlib.util,json,os,pathlib,re,shutil,subprocess,sys,tempfile,unittest
HERE=pathlib.Path(__file__).resolve().parent
def mod(name):
    s=importlib.util.spec_from_file_location(name,HERE/(name+".py"));m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
p=mod("verify-xlsx-structural-instrumentation");a=mod("verify-native-runner-assets");prep=mod("prepare-xlsx-fixture");verify=mod("verify-xlsx-results")
if len(sys.argv)<4:raise SystemExit("usage: test-xlsx-structural.py EXACT_DOCX EXACT_XLSX ACTUAL_HOST_OUTPUT")
DOCX,SOURCE,OUTPUT=map(lambda x:pathlib.Path(x).absolute(),sys.argv[1:4]);del sys.argv[1:4]
verify.verify(SOURCE.read_bytes(),OUTPUT.read_bytes())
def bundle(fields,code,body=""):
    return "".join(f"INSTRUMENTATION_STATUS: {k}={v}\n" for k,v in fields.items())+body+f"INSTRUMENTATION_STATUS_CODE: {code}\n"
def std(n,code):
    klass,case=(p.old.XLSX,p.WORKBOOK_CASE) if n==1 else (p.CONTROL,p.CONTROL_CASE)
    fields={"id":"AndroidJUnitRunner","numtests":"2","current":str(n),"class":klass,"test":case,"stream":"" if code!=0 else "."}
    if code<0:
        fields["stack"]="synthetic private failure"
        # Exact source-backed InstrumentationResultPrinter failure bundle.
        return bundle({k:v for k,v in fields.items() if k!="stream"},code).replace(f"INSTRUMENTATION_STATUS_CODE: {code}\n",f"INSTRUMENTATION_STATUS: stream=\nError in {case}({klass}):\nsynthetic private failure\nINSTRUMENTATION_STATUS_CODE: {code}\n")
    return bundle(fields,code,klass+":\n" if code==1 else "")
def wb(e,s,r="NONE"):
    return bundle(dict(office_protocol="OFFICE_QA1",office_group="XLSX",office_case=p.WORKBOOK_CASE,office_event=e,office_stage=s,office_reason=r),2)
def ct(e,s):
    return bundle(dict(xlsx_host_protocol="XLSX_HOST_QA1",xlsx_host_case=p.CONTROL_CASE,xlsx_host_event=e,xlsx_host_stage=s),2)
def trace(w=True,c=True):
    ss=p.old.SEQUENCES[p.old.XLSX][p.WORKBOOK_CASE]
    a=std(1,1)+wb("BEGIN",ss[0])+"".join(wb("STAGE",x) for x in (ss[1:] if w else ss[1:ss.index("XLSX_READY")+1]))+(wb("PASS",ss[-1]) if w else wb("FAIL","XLSX_READY","XLSX_EDITOR_NOT_READY"))+std(1,0 if w else -2)
    b=std(2,1)+ct("BEGIN","BEGIN")+"".join(ct("STAGE",x) for x in (p.STAGES[1:] if c else p.STAGES[1:4]))+(ct("PASS","COMPLETE") if c else ct("FAIL","ZERO_SLOT"))+std(2,0 if c else -2)
    fails=int(not w)+int(not c)
    identities=[n for ok,n in ((w,f"{p.WORKBOOK_CASE}({p.old.XLSX})"),(c,f"{p.CONTROL_CASE}({p.CONTROL})")) if not ok]
    summary="OK (2 tests)\n" if not fails else ("There was 1 failure:\n" if fails==1 else "There were 2 failures:\n")+"".join(f"{i}) {name}\nsynthetic private failure\n" for i,name in enumerate(identities,1))+f"FAILURES!!!\nTests run: 2,  Failures: {fails}\n"
    return a+b+"INSTRUMENTATION_RESULT: stream=\nTime: 12.34\n\n"+summary+"\nINSTRUMENTATION_CODE: -1\n"
class Protocol(unittest.TestCase):
    def test_exact_two_real_case_protocols(self):
        for w,c in ((True,True),(True,False),(False,True),(False,False)):
            s=p.diagnose(trace(w,c),0);self.assertEqual(s["passed"],int(w)+int(c));self.assertEqual(s["result"],"PASS" if w and c else "TEST_FAILURE");self.assertEqual(s["workbook"]["passed"],int(w));self.assertEqual(s["control"]["state"],"PASSED" if c else "FAILED");self.assertNotIn("private failure",str(s))
    def test_invalid_transport_order_and_terminal(self):
        raw=trace()
        mutations=[raw.replace("numtests=2","numtests=1",1),raw.replace("current=2","current=1"),raw.replace("id=AndroidJUnitRunner","id=Other",1),raw.replace("class="+p.CONTROL,"class="+p.CLASS,1),raw.replace("test="+p.CONTROL_CASE,"test="+p.WORKBOOK_CASE,1),raw.replace("office_group=XLSX","office_group=FORMAT",1),raw.replace("office_stage=XLSX_READY","office_stage=XLSX_REOPEN",1),raw.replace("xlsx_host_stage=ZERO_SLOT","xlsx_host_stage=EXPAND",1),raw.replace("xlsx_host_protocol=XLSX_HOST_QA1","xlsx_host_protocol=OFFICE_QA1",1),raw.replace("xlsx_host_event=PASS","xlsx_host_event=FAIL"),raw.replace("xlsx_host_event=BEGIN","xlsx_host_event=STAGE"),raw.replace("xlsx_host_case="+p.CONTROL_CASE,"xlsx_host_case=foreign"),raw.replace("INSTRUMENTATION_STATUS: current=2","INSTRUMENTATION_STATUS: current=2\nINSTRUMENTATION_STATUS: current=2",1),raw.replace("INSTRUMENTATION_STATUS_CODE: 0","INSTRUMENTATION_STATUS_CODE: -3",1),raw.replace("OK (2 tests)","OK (1 test)"),raw.replace("INSTRUMENTATION_RESULT: stream=","INSTRUMENTATION_RESULT: shortMsg=Process crashed"),raw.replace("INSTRUMENTATION_CODE: -1","INSTRUMENTATION_CODE: 0"),raw+"INSTRUMENTATION_CODE: -1\n",raw+"private trailing output",raw[:raw.index("INSTRUMENTATION_RESULT")],raw.replace(std(1,1),"",1),raw.replace(std(2,0),"",1),raw.replace(std(1,0),std(1,0)*2,1),raw.replace("INSTRUMENTATION_STATUS_CODE: 2"," INSTRUMENTATION_STATUS_CODE: 2",1),trace(True,False).replace("Failures: 1","Failures: 2"),trace(True,False).replace("Error in ","Wrong error in ",1),trace(True,False).replace("synthetic private failure","unmatched stack",1),trace(True,False).replace("1) "+p.CONTROL_CASE,"1) "+p.WORKBOOK_CASE),trace(True,False).replace("xlsx_host_stage=ZERO_SLOT","xlsx_host_stage=CONTROL_READY",1)]
        for i,b in enumerate(mutations):
            with self.subTest(i=i):self.assertEqual(p.diagnose(b,0),p.blank(0))
        for rc in (1,124,137):self.assertEqual(p.diagnose(raw,rc),p.blank(rc))
    def test_final_throwable_header_matches_corresponding_standard_failure(self):
        # Mutate only final JUnit aggregate, leaving genuine prior status/trace
        # blocks intact. It cannot confer partial workbook eligibility.
        for w,c in ((True,False),(False,True),(False,False)):
            raw=trace(w,c);prefix,marker,aggregate=raw.partition("INSTRUMENTATION_RESULT: stream=")
            self.assertTrue(marker)
            for i,m in enumerate(re.finditer(r"(?m)^synthetic private failure$",aggregate)):
                for replacement in ("contradictory private throwable",""):
                    changed=aggregate[:m.start()]+replacement+aggregate[m.end():]
                    with self.subTest(w=w,c=c,i=i,replacement=replacement):self.assertEqual(p.diagnose(prefix+marker+changed,0),p.blank(0))
            # Only the first nonblank Throwable line is common to both
            # independent printers; trimmed frames may legitimately differ.
            changed=aggregate.replace("synthetic private failure\n","synthetic private failure\n  at different.Trimmed.frame(Other.java:12)\n")
            self.assertEqual(p.diagnose(prefix+marker+changed,0),p.diagnose(raw,0))
    def test_summary_mutations(self):
        good=p.diagnose(trace(True,False),0)
        for mutation in (lambda x:x.update(passed=2),lambda x:x.update(result="PASS"),lambda x:x.update(command="TIMEOUT"),lambda x:x["control"].update(stage="secret"),lambda x:x["workbook"].update(protocol="COMPLETE"),lambda x:x["workbook"].update(native_state="READY")):
            x=copy.deepcopy(good);mutation(x)
            with self.assertRaises((ValueError,AssertionError)):p.validate(x)
    def test_private_file_bounds(self):
        with tempfile.TemporaryDirectory() as td:
            d=pathlib.Path(td);a=d/"raw";a.write_text(trace());b=d/"link";b.symlink_to(a)
            with self.assertRaises(ValueError):p.read(b,p.MAX)
            b.unlink();os.link(a,b)
            with self.assertRaises(ValueError):p.read(a,p.MAX)
            b.unlink();a.write_bytes(b"x"*(p.MAX+1))
            with self.assertRaises(ValueError):p.read(a,p.MAX)
            a.write_bytes(b"\xff")
            with self.assertRaises(UnicodeError):p.read(a,p.MAX)
class Runner(unittest.TestCase):
    def test_actual_tail(self):
        shell=(HERE/"run-native-public-qa.sh").read_text();tail=shell[shell.index("PHASE=native_runtime\n"):]
        prefix="""set -euo pipefail
exec 3>/dev/null
qa_phase(){ :; }; qa_substage(){ :; }; qa_budget_check(){ :; }
sleep 120 & EMU_PID=$!
trap 'rc=$?; kill "$EMU_PID" 2>/dev/null || true; wait "$EMU_PID" 2>/dev/null || true; printf "%s:%s:%s\\n" "$STATUS" "$PASSED_NATIVE" "$NATIVE_INDEPENDENT"; exit "$rc"' EXIT
if [[ "$MODE" == unowned ]];then EMU_PID=1;fi
qa_bounded(){ local cap=$1;shift; if [[ "$1" == /fake/adb ]];then
 if [[ "$4" == shell && "$5" == am && "$6" == instrument ]];then
  [[ "$cap" == 900 && "${11}" == qa.officeshell.labqa.XlsxStructuralSuite ]]
  printf 'instrument\\n' >>"$WORK/calls";cat "$WORK/fake-raw";return "$FAKE_RC";fi
 if [[ "$4" == pull ]];then
  [[ "$cap" == 120 && "$5" == /sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/xlsx-output.xlsx && "$6" == "$WORK/native-exports/xlsx-output.xlsx" ]]
  printf 'pull\\n' >>"$WORK/calls"
  case "$MODE" in bad-output) printf 'malformed' >"$6";;missing-output) :;;extra-output) cp "$REAL_OUTPUT" "$6";printf 'x' >"$WORK/native-exports/extra";;*) cp "$REAL_OUTPUT" "$6";;esac
  return 0;fi
 return 9;fi; "$@"; }
"""
        # Keep fake-owned sleep cleanup separate from the claimed PID in the negative.
        prefix=prefix.replace("EMU_PID=$!","EMU_PID=$!; OWNED_SLEEP=$!").replace('kill "$EMU_PID"','kill "$OWNED_SLEEP"').replace('wait "$EMU_PID"','wait "$OWNED_SLEEP"')
        for mode in ("valid","control-fail","workbook-fail","both-fail","malformed","contradictory-header","timeout","nonzero","bad-output","missing-output","extra-output","wrong-source","wrong-docx","stale155","stale157","stale159","stale162","stale166","unowned"):
            with self.subTest(mode=mode),tempfile.TemporaryDirectory() as td:
                d=pathlib.Path(td);work=d/"work";work.mkdir();tools=d/"tools/qa";tools.mkdir(parents=True)
                for n in ("verify-xlsx-structural-instrumentation.py","verify-instrumentation.py","verify-native-runner-assets.py","verify-xlsx-results.py"):shutil.copyfile(HERE/n,tools/n)
                source=d/"xlsx-fixtures";prep.prepare(SOURCE,source)
                if mode=="wrong-source":(source/"complex.xlsx").write_bytes(b"wrong")
                raw=trace(mode not in ("workbook-fail","both-fail"),mode not in ("control-fail","both-fail","contradictory-header"))
                if mode=="malformed":raw=raw.replace("OK (2 tests)","OK (1 test)")
                if mode=="contradictory-header":
                    head,marker,rest=raw.partition("INSTRUMENTATION_RESULT: stream=")
                    assert marker
                    raw=head+marker+rest.replace("synthetic private failure","contradictory private throwable",1)
                (work/"fake-raw").write_text(raw)
                env=dict(os.environ,COHORT="XLSX_STRUCTURAL",NATIVE_CLASS=p.CLASS,NATIVE_TOTAL="2",NATIVE_CAP="900",APP_SHA="a"*64,APP_SIGNER="b"*64,WORK=str(work),LOG=str(work/"log"),ADB="/fake/adb",FAKE_RC="124" if mode=="timeout" else "1" if mode=="nonzero" else "0",PY=sys.executable,XLSX_FIXTURES=str(source),FIXTURE=str(DOCX),ORIGINAL_SHA="0"*64 if mode=="wrong-docx" else a.ORIGINAL,PASSED_JVM="155" if mode=="stale155" else "157" if mode=="stale157" else "159" if mode=="stale159" else "162" if mode=="stale162" else "166" if mode=="stale166" else "172",PASSED_NATIVE="0",NATIVE_INDEPENDENT="not_run",STATUS="FAILED",ACCEL="1",DISPLAY_PROFILE="verified",MODE=mode,REAL_OUTPUT=str(OUTPUT),PYTHONDONTWRITEBYTECODE="1")
                r=subprocess.run(["bash","-c",prefix+tail],cwd=d,env=env,capture_output=True,text=True,timeout=30)
                calls=(work/"calls").read_text().splitlines()
                self.assertEqual(calls,["instrument"] if mode in ("workbook-fail","both-fail","malformed","contradictory-header","timeout","nonzero","stale155","stale157","stale159","stale162","stale166","unowned") else ["instrument","pull"],(r.stdout,r.stderr))
                if mode=="valid":self.assertEqual(r.returncode,0,(r.stdout,r.stderr,(work/"log").read_text()));self.assertEqual(r.stdout.strip(),"PASS:2:host_export_verified")
                elif mode=="control-fail":self.assertEqual(r.returncode,1);self.assertEqual(r.stdout.strip(),"FAILED:1:host_export_verified")
                else:self.assertNotEqual(r.returncode,0);self.assertNotIn("host_export_verified",r.stdout);self.assertNotIn("PASS:",r.stdout)
if __name__=="__main__":unittest.main()
