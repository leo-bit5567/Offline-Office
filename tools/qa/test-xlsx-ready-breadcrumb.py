#!/usr/bin/env python3
"""Offline fake guest/read-only parser controls for failure-only XLSX breadcrumb."""
import contextlib,importlib.util,io,json,os,pathlib,subprocess,sys,tempfile,unittest
HERE=pathlib.Path(__file__).parent

def mod(n,f):
    s=importlib.util.spec_from_file_location(n,HERE/f);m=importlib.util.module_from_spec(s);sys.modules[s.name]=m;s.loader.exec_module(m);return m
c=mod('bc','capture-xlsx-ready-breadcrumb.py');d=mod('diag','test-xlsx-ready-diagnostic.py');v=c.v;PID='321';BOOT='aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa'
def state(x,pid=PID):return f'12-26 12:00:00.001 {pid} 654 I OfflineOfficeWeb: XLSX state={x}\n'
def fail(x,pid=PID):return f'12-26 12:00:00.002 {pid} 654 W OfflineOfficeWeb: XLSX failure={x}\n'
READY=state('OPENING_DOCUMENT')+state('WAITING_FOR_SURFACE')+state('READY')
class Checks(unittest.TestCase):
    def work(self,raw=None,rc=0):
        t=tempfile.TemporaryDirectory();self.addCleanup(t.cleanup);w=pathlib.Path(t.name);raw=d.failure() if raw is None else raw
        (w/'native-test.txt').write_text(raw);(w/'native-summary.json').write_text(json.dumps(v.diagnose(raw,1,v.XLSX,rc)));return w
    def test_exact_finite_parser_and_no_prior_session_mix(self):
        for raw,pair in [(READY,('READY','NONE')),(state('OPENING_DOCUMENT'),('OPENING_DOCUMENT','NONE')),(state('OPENING_DOCUMENT')+state('WAITING_FOR_SURFACE'),('WAITING_FOR_SURFACE','NONE')),(state('OPENING_DOCUMENT')+fail('TIMEOUT')+state('FAILED'),('FAILED','TIMEOUT')),(fail('LOCAL_HTTP_403')+state('FAILED'),('FAILED','LOCAL_HTTP')),(fail('MAIN_LOAD_-6')+state('FAILED'),('FAILED','MAIN_LOAD')),('',('NO_EVENTS','NO_EVENTS'))]:self.assertEqual(c.parse(raw,PID),pair);self.assertTrue(c.valid_pair(*pair))
        for raw in (READY+state('OPENING_DOCUMENT'),READY+READY,state('READY'),state('WAITING_FOR_SURFACE'),state('FAILED'),fail('TIMEOUT'),fail('TIMEOUT')+fail('OPEN_FAILED')+state('FAILED'),fail('LOCAL_HTTP')+state('FAILED'),fail('unknown raw text')+state('FAILED'),state('OPENING_DOCUMENT','444')+READY,READY+state('OPENING_DOCUMENT','444'),READY.replace(' I ',' W '),READY.replace('state=READY','state=UNREVIEWED'),READY.replace('12-26','raw user content',1)):
            self.assertEqual(c.parse(raw,PID),('AMBIGUOUS','AMBIGUOUS'))
        self.assertEqual(c.parse('private unrelated string\n',PID),('NO_EVENTS','NO_EVENTS'))
        self.assertEqual(c.parse(READY,'bad'),('UNAVAILABLE','UNAVAILABLE'))
    def test_eligibility_precise_current_failure_only(self):
        self.assertTrue(c.eligible(self.work()))
        for raw,rc in ((d.full(d.K),0),(d.failure('XLSX_REOPEN_READY'),0),(d.failure(r='UNEXPECTED_FAILURE'),0),(d.failure(),124),(d.failure().replace('office_event=FAIL','office_event=UNKNOWN'),0)):
            with self.assertRaises((c.Refused,AssertionError)):c.eligible(self.work(raw,rc))
        w=self.work();(w/'native-test.txt').write_text(d.full(d.K))
        with self.assertRaises(c.Refused):c.eligible(w)
    def test_one_same_guest_same_pid_read_only_capture(self):
        for scenario in ('valid','wrong-owner','wrong-guest','wrong-user','wrong-boot','ambiguous-pid','changed-pid','changed-boot','changed-owner','bad-summary','log-failed','foreign-pid'):
            with self.subTest(scenario=scenario):
                w=self.work(d.full(d.K) if scenario=='bad-summary' else None);calls=[];logs=[];owners=[];pids=[];boots=[]
                def proc(pid):
                    self.assertEqual(pid,123);owners.append(pid)
                    if scenario=='wrong-owner':raise c.Refused()
                    return '2' if scenario=='changed-owner' and logs else '1'
                def run(argv):
                    self.assertEqual(argv[:3],['/fake/adb','-s','emulator-5554']);a=tuple(argv[3:]);calls.append(a)
                    if a==('shell','am','get-current-user'):return c.post.Reply(0,'1\n' if scenario=='wrong-user' else '0\n')
                    if a==('shell','cat','/proc/sys/kernel/random/boot_id'):
                        boots.append(a);return c.post.Reply(0,'invalid\n' if scenario=='wrong-boot' else ('bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb\n' if scenario=='changed-boot' and logs else BOOT+'\n'))
                    if a==('shell','pidof',c.APP):
                        pids.append(a);return c.post.Reply(0,'321 322\n' if scenario=='ambiguous-pid' else '322\n' if scenario=='changed-pid' and logs else PID+'\n')
                    raise AssertionError(a)
                def log(argv,work):
                    self.assertEqual(work,w);self.assertEqual(argv,['/fake/adb','-s','emulator-5554','logcat','--pid=321','-d','-v','threadtime','-s','OfflineOfficeWeb:I','*:S']);logs.append(argv)
                    if scenario=='log-failed':raise c.Refused()
                    return READY+state('OPENING_DOCUMENT','444') if scenario=='foreign-pid' else READY
                capture=c.Capture(pathlib.Path('/fake/adb'),w,123,run=run,process=proc,readlog=log);capture.gate=type('FakeGate',(),{'identity':lambda _:scenario!='wrong-guest'})()
                if scenario in ('valid','foreign-pid'):self.assertEqual(capture.execute(),('READY','NONE') if scenario=='valid' else ('AMBIGUOUS','AMBIGUOUS'))
                else:
                    with self.assertRaises((c.Refused,AssertionError)):capture.execute()
                self.assertEqual(len(logs),1 if scenario in ('valid','changed-pid','changed-boot','changed-owner','log-failed','foreign-pid') else 0)
    def test_report_only_enum_and_no_changed_gate(self):
        w=self.work();before=(w/'native-summary.json').read_bytes()
        with contextlib.redirect_stdout(io.StringIO()) as out:c.report(w)
        self.assertEqual(out.getvalue().strip(),'- XLSX native breadcrumb (diagnostic only): UNAVAILABLE / UNAVAILABLE')
        c.write_result(w,('FAILED','TIMEOUT'))
        with contextlib.redirect_stdout(io.StringIO()) as out:c.report(w)
        self.assertEqual(out.getvalue().strip(),'- XLSX native breadcrumb (diagnostic only): FAILED / TIMEOUT');self.assertEqual((w/'native-summary.json').read_bytes(),before)
        p=w/'xlsx-ready-breadcrumb.json';p.write_text(json.dumps({'state':'private raw text','failure':'NONE'}))
        with contextlib.redirect_stdout(io.StringIO()) as out:
            with self.assertRaises(c.Refused):c.report(w)
        self.assertEqual(out.getvalue(),'')
    def test_zero_height_layout_vector_same_session_and_visible_failure_only(self):
        vectors={
            'T:T:N:PPPPPP:PZPZ':'NATIVE','Z:Z:N:ZZZZZZ:PPPP':'VIEWPORT',
            'S:S:N:PPPPZZ:PPPP':'SHORT','T:T:N:ZZZZZZ:PPPP':'DOCUMENT',
            'T:T:N:PPZZZZ:STALE':'MOUNT','T:T:N:PPPZZZ:UNAVAILABLE':'WRAPPER',
            'C:C:Y:PPPPZZ:PPPP':'AREA','C:C:Y:PPPPPZ:PPPP':'COLUMN',
            'T:T:N:PPPPPP:PPPP':'','C:C:Y:PPXPZZ:PPPP':''}
        prefix='TIMEOUT_SURFACE_ZERO_HEIGHT'
        before=state('OPENING_DOCUMENT')+state('WAITING_FOR_SURFACE')
        after=fail('TIMEOUT')+state('FAILED')
        def log(layout,pid=PID):return f'12-26 12:00:00.001 {pid} 654 I OfflineOfficeWeb: XLSX zero_height_layout={layout}\n'
        for vector,suffix in vectors.items():
            message=prefix+('_'+suffix if suffix else '')
            raw=before+log(vector)+after
            pair=c.parse(raw,PID);self.assertEqual(pair,('FAILED','TIMEOUT'))
            self.assertEqual(c.layout_message(vector),message);self.assertEqual(c.parse_layout(raw,PID,pair,message),vector)
            self.assertIsNone(c.parse_layout(raw,PID,pair,'TIMEOUT'))
            for bad in (before+log(vector,'444')+after,before+log(vector)+log(vector)+after,before+after+log(vector),log(vector)+before+after,before+log(vector)+fail('OPEN_FAILED')+state('FAILED'),before+log(vector)+after+READY):
                self.assertIsNone(c.parse_layout(bad,PID,c.parse(bad,PID),message))
            w=self.work(d.failure(extra=d.W.replace('TIMEOUT',message)));old=(w/'native-summary.json').read_bytes()
            c.write_result(w,pair,vector)
            with contextlib.redirect_stdout(io.StringIO()) as out:c.report(w)
            self.assertIn('FAILED / TIMEOUT',out.getvalue());self.assertIn('primary=ZERO_HEIGHT',out.getvalue())
            self.assertNotIn(vector,out.getvalue());self.assertEqual((w/'native-summary.json').read_bytes(),old)
        for malformed in ('T:T:N:PPPPZZ:9999','T:T:N:PPPPZZ:PPPP:EXTRA','T:0:N:PPPPZZ:PPPP','T:T:N:raw text:PPPP','T:T:N:PPPPZZ:raw'):
            raw=before+log(malformed)+after;self.assertIsNone(c.parse_layout(raw,PID,c.parse(raw,PID),prefix));self.assertIsNone(c.layout_message(malformed))
            with self.assertRaises(c.Refused):c.write_result(self.work(),('FAILED','TIMEOUT'),malformed)
        with self.assertRaises(c.Refused):c.write_result(self.work(),('FAILED','TIMEOUT'),'T:T:N:PPPPPP:PPPP')
    def test_real_tail_optional_capture_never_changes_failure_or_pull(self):
        script=(HERE/'run-native-public-qa.sh').read_text();tail=script[script.index('PHASE=native_runtime\n'):];prefix='''set -euo pipefail
exec 3>/dev/null
qa_phase(){ :; };qa_substage(){ :; };qa_budget_check(){ :; }
jobs(){ printf '123\\n'; }
qa_bounded(){ shift; if [[ "$1" == /fake/adb ]];then
 if [[ "$4" == shell && "$5" == am && "$6" == instrument ]];then cat "$WORK/fake-raw";return "$FAKE_RC";fi
 if [[ "$4" == pull ]];then printf 'pull\\n' >>"$WORK/events"; return 9;fi
 return 9;fi
 if [[ "$2" == tools/qa/capture-xlsx-ready-breadcrumb.py && "$3" == capture ]];then
  printf 'optional-helper\\n' >>"$WORK/events";return 1;fi
 "$@"; }
'''
        for raw,rc,accel,expected in ((d.failure(),0,'1',True),(d.failure(),124,'1',False),(d.failure(),0,'0',False),(d.failure(r='UNEXPECTED_FAILURE'),0,'1',True)):
            # Helper invocation for wrong-stage raw is safe: its eligibility
            # check refuses before any guest access (covered above).
            with self.subTest(rc=rc,accel=accel),tempfile.TemporaryDirectory() as td:
                w=pathlib.Path(td);(w/'fake-raw').write_text(raw);env=dict(os.environ,COHORT='XLSX',NATIVE_CLASS=v.XLSX,NATIVE_TOTAL='1',NATIVE_CAP='900',WORK=td,LOG=str(w/'log'),ADB='/fake/adb',APP_SHA='a'*64,APP_SIGNER='b'*64,FAKE_RC=str(rc),ACCEL=accel,DISPLAY_PROFILE='verified',EMU_PID='123',PASSED_NATIVE='0',NATIVE_INDEPENDENT='not_run')
                p=subprocess.run(['bash','-c',prefix+tail],cwd=HERE.parents[1],env=env,capture_output=True,text=True,timeout=20)
                self.assertNotEqual(p.returncode,0);events=(w/'events').read_text().splitlines() if (w/'events').exists() else [];self.assertEqual(events,['optional-helper'] if expected else [])
if __name__=='__main__':unittest.main()
