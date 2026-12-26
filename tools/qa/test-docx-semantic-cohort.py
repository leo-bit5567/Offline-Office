#!/usr/bin/env python3
"""Private host-only mocks of exact separate fresh semantic cohort; never ADB/CI."""
import hashlib,importlib.util,json,os,pathlib,subprocess,sys,tempfile,unittest
HERE=pathlib.Path(__file__).parent
sp=importlib.util.spec_from_file_location('fixtures',HERE/'test-runtime-diagnostics.py');fx=importlib.util.module_from_spec(sp);sp.loader.exec_module(fx);v=fx.v
sp=importlib.util.spec_from_file_location('cleanup',HERE/'test-runner-cleanup.py');cleanup=importlib.util.module_from_spec(sp);sp.loader.exec_module(cleanup)
if len(sys.argv)!=3:raise SystemExit('usage: test-docx-semantic-cohort.py EXACT_SYNTHETIC_DOCX ACTUAL_HOST_EDITED_DOCX')
SOURCE,OUTPUT=map(lambda x:pathlib.Path(x).absolute(),sys.argv[1:]);del sys.argv[1:]
ORIGINAL_SHA='6ddfdcd0bf94b4ba8a5f39d6f5f8abe57c056f16b6752dde23604323dbf0adbf';assert hashlib.sha256(SOURCE.read_bytes()).hexdigest()==ORIGINAL_SHA
# Real existing host output is independently accepted; the mocked transport is
# not Android evidence and never fabricates an edited positive document.
subprocess.run([sys.executable,str(HERE/'verify-docx-export.py'),str(SOURCE),str(OUTPUT)],check=True,stdout=subprocess.DEVNULL)
SCRIPT=(HERE/'run-public-qa.sh').read_text()
class Cohort(unittest.TestCase):
    def test_exact_source_branch_and_full_path_no_reset_in_semantic(self):
        fn='run_semantic_runtime(){'+SCRIPT.split('run_semantic_runtime(){',1)[1].split('\n}\n# The existing full proof remains mandatory',1)[0]+'\n}\n'
        start=SCRIPT.index('if [[ "$COHORT" == DOCX_SEMANTIC ]];then\n [[ "$PASSED_DOCX"');end=SCRIPT.index('\nprepare_saf_group(){',start);branch=SCRIPT[start:end]
        self.assertLess(SCRIPT.index('qa_bounded 120 "$ADB" -s emulator-5554 install "$TEST"'),start)
        self.assertLess(start,SCRIPT.index('PHASE=visible_docx\n'))
        self.assertIn('if [[ "$COHORT" == FULL ]];then\nqa_bounded 60 python3 tools/qa/reset-semantic-install.py snapshot',SCRIPT)
        for forbidden in ('reset-semantic-install.py','prepare_semantic_group','prepare_saf_group','install "$','run_runtime docx','run_runtime saf','PHASE=visible_docx'):self.assertNotIn(forbidden,branch)
        self.assertEqual(branch.count('run_semantic_runtime'),1);self.assertEqual(branch.count('verify-docx-export.py'),1)
        self.assertIn('local klass=qa.officeshell.labqa.DocxSemanticRoundTripTest',fn);self.assertEqual(fn.count(' shell am instrument '),1)
        for cohort in ('FULL','DOCX_SEMANTIC'):
            env=dict(os.environ,COHORT=cohort);cmd='set -euo pipefail\nexec 3>&1\n'+cleanup.CHECKPOINT+'CHECKPOINT_PHASE=install\nqa_phase semantic_runtime\n'
            p=subprocess.run(['bash','-c',cmd],env=env,capture_output=True,text=True,timeout=10);self.assertEqual(p.returncode,0,p.stderr)
            self.assertEqual('stage=semantic_runtime event=enter' in p.stdout,cohort=='DOCX_SEMANTIC')
    def test_legacy_default_and_exact_semantic_event_input(self):
        self.assertIn('"${GITHUB_WORKFLOW_REF:-}" == leo-bit5567/Offline-Office/.github/workflows/public-android-qa.yml@refs/heads/qa/integrated-runtime',SCRIPT)
        ref_gate=SCRIPT.split('# The new supplemental-only option is scoped',1)[1].split('python3 - "$GITHUB_EVENT_PATH"',1)[0];ref_gate=ref_gate[ref_gate.index('if [['):]
        wf='leo-bit5567/Offline-Office/.github/workflows/public-android-qa.yml@refs/heads/qa/integrated-runtime'
        for mode,ref,workflow,want in (('FULL','refs/heads/main','anything',True),('FULL','refs/heads/qa/integrated-runtime','anything',True),('DOCX_SEMANTIC','refs/heads/qa/integrated-runtime',wf,True),('DOCX_SEMANTIC','refs/heads/main',wf,False),('DOCX_SEMANTIC','refs/heads/qa/integrated-runtime','foreign-workflow',False)):
            e=dict(os.environ,COHORT=mode,GITHUB_REF=ref,GITHUB_WORKFLOW_REF=workflow);p=subprocess.run(['bash','-c','set -euo pipefail\n'+ref_gate],env=e,capture_output=True,text=True);self.assertEqual(p.returncode==0,want)
        gate=SCRIPT.split('python3 - "$GITHUB_EVENT_PATH" "$COHORT" "$COMMIT" "$ACK" "$LOCK_SHA" 3>&- <<\'PY\'\n',1)[1].split('\nPY\n',1)[0]
        target='a'*40;lock='b'*64;ack='SYNTHETIC-QA-ONLY-FREE-RUNNER';base={'reviewed_commit':target,'review_lock_sha256':lock,'acknowledgment':ack}
        for mode,values,private,want in (('FULL',base,False,True),('FULL',base|{'cohort':'FULL'},False,True),('DOCX_SEMANTIC',base|{'cohort':'DOCX_SEMANTIC'},False,True),('FULL',base|{'cohort':'DOCX_SEMANTIC'},False,False),('DOCX_SEMANTIC',base,False,False),('DOCX_SEMANTIC',base|{'cohort':'DOCX_SEMANTIC','extra':'x'},False,False),('DOCX_SEMANTIC',base|{'cohort':'DOCX_SEMANTIC','reviewed_commit':'wrong'},False,False),('DOCX_SEMANTIC',base|{'cohort':'DOCX_SEMANTIC'},True,False)):
            with self.subTest(mode=mode,values=values),tempfile.TemporaryDirectory() as td:
                f=pathlib.Path(td)/'event.json';f.write_text(json.dumps({'repository':{'private':private},'inputs':values}));p=subprocess.run([sys.executable,'-c',gate,str(f),mode,target,ack,lock],capture_output=True,text=True);self.assertEqual(p.returncode==0,want)
    def test_actual_separate_branch_mock_real_parser_and_host_output(self):
        fn='run_semantic_runtime(){'+SCRIPT.split('run_semantic_runtime(){',1)[1].split('\n}\n# The existing full proof remains mandatory',1)[0]+'\n}\n'
        start=SCRIPT.index('if [[ "$COHORT" == DOCX_SEMANTIC ]];then\n [[ "$PASSED_DOCX"');end=SCRIPT.index('\nprepare_saf_group(){',start);branch=SCRIPT[start:end]
        prefix='''set -euo pipefail
exec 3>/dev/null
qa_phase(){ :; };qa_substage(){ :; };qa_budget_check(){ :; }
qa_bounded(){ shift; if [[ "$1" == /fake/adb ]];then
 if [[ "$4" == shell && "$5" == am && "$6" == instrument ]];then
  [[ "${11}" == qa.officeshell.labqa.DocxSemanticRoundTripTest ]];printf 'instrument\\n' >>"$WORK/actions";cat "$WORK/raw";return "$FAKE_RC";fi
 if [[ "$4" == pull ]];then
  [[ "$5" == /sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/semantic-edited-output.docx && "$6" == "$WORK/semantic-edited-output.docx" ]];printf 'pull\\n' >>"$WORK/actions"
  case "$MODE" in bad-output)printf 'malformed' >"$6";;missing-output):;;pull-refused)return 1;;symlink-output)ln -s "$REAL_OUTPUT" "$6";;hardlink-output)ln "$REAL_OUTPUT" "$6";;*)cp "$REAL_OUTPUT" "$6";;esac
  return 0;fi
 return 99;fi; "$@"; }
trap 'rc=$?;printf "%s:%s:%s:%s:%s:%s\\n" "$STATUS" "$PASSED_DOCX" "$PASSED_SAF" "$PASSED_SEMANTIC" "$PASSED_SEMANTIC_INDEPENDENT" "$rc"' EXIT
'''
        case=next(iter(v.EXPECTED[v.SEMANTIC]));valid=fx.good(v.SEMANTIC);fail=fx.case(v.SEMANTIC,case,'SEMANTIC_REPLACE_ONCE','SEMANTIC_ACTION_REJECTED')+'FAILURES!!!\nINSTRUMENTATION_CODE: -1\n'
        for mode in ('valid','bad-trace','semantic-fail','other-class','timeout','nonzero','bad-output','missing-output','pull-refused','symlink-output','hardlink-output','old-jvm','wrong-source','prior-pointer','prior-saf'):
            with self.subTest(mode=mode),tempfile.TemporaryDirectory() as td:
                w=pathlib.Path(td);src=w/'fixture.docx';src.write_bytes(b'wrong' if mode=='wrong-source' else SOURCE.read_bytes());raw=valid if mode not in ('bad-trace','semantic-fail','other-class') else valid.replace('office_event=PASS','office_event=UNKNOWN',1) if mode=='bad-trace' else fail if mode=='semantic-fail' else fx.good(v.DOCX);(w/'raw').write_text(raw)
                rc=124 if mode=='timeout' else 1 if mode=='nonzero' else 0
                env=dict(os.environ,COHORT='DOCX_SEMANTIC',WORK=td,LOG=str(w/'private-log'),ADB='/fake/adb',APP_SHA='a'*64,APP_SIGNER='b'*64,FAKE_RC=str(rc),MODE=mode,REAL_OUTPUT=str(OUTPUT),PY=sys.executable,FIXTURE=str(src),ORIGINAL_SHA=ORIGINAL_SHA,PASSED_JVM='120' if mode=='old-jvm' else '125',PASSED_DOCX='1' if mode=='prior-pointer' else '0',PASSED_SAF='1' if mode=='prior-saf' else '0',PASSED_INDEPENDENT='0',PASSED_SEMANTIC='0',PASSED_SEMANTIC_INDEPENDENT='0',STATUS='FAILED')
                p=subprocess.run(['bash','-c',prefix+fn+branch],cwd=HERE.parents[1],env=env,capture_output=True,text=True,timeout=20);actions=(w/'actions').read_text().splitlines() if (w/'actions').exists() else []
                if mode=='valid':self.assertEqual(p.returncode,0,p.stdout+p.stderr);self.assertEqual(p.stdout.strip(),'PASS:0:0:1:1:0');self.assertEqual(actions,['instrument','pull'])
                else:
                    self.assertNotEqual(p.returncode,0);self.assertNotIn('PASS:',p.stdout)
                    if mode in ('wrong-source','prior-pointer','prior-saf'):self.assertEqual(actions,[])
                    elif mode in ('bad-trace','semantic-fail','other-class','timeout','nonzero'):self.assertEqual(actions,['instrument'])
                    else:self.assertEqual(actions,['instrument','pull'])
    def test_distinct_report_and_old_full_report(self):
        for cohort in ('FULL','DOCX_SEMANTIC'):
            with tempfile.TemporaryDirectory() as td:
                root=pathlib.Path(td);work=root/'work';work.mkdir();output=root/'summary';env=dict(os.environ,HERE=str(HERE),WORK=str(work),ADB='',EMU_PID='',PHASE='complete',STATUS='PASS',ACCEL='1',DISPLAY_PROFILE='verified',GRADLE_SUBSTAGE='complete',GRADLE_FAILURE='not_applicable',COHORT=cohort,PASSED_JVM='125',PASSED_DOCX='3' if cohort=='FULL' else '0',PASSED_SAF='6' if cohort=='FULL' else '0',PASSED_INDEPENDENT='1' if cohort=='FULL' else '0',PASSED_SEMANTIC='1',PASSED_SEMANTIC_INDEPENDENT='1',DOCX_COMMAND='OK',DOCX_PARSER='PASS',SAF_COMMAND='OK',SAF_PARSER='PASS',SUMMARY_PATH=str(output))
                p=subprocess.run(['bash','-c',cleanup.shell_prefix()+'exit 0\n'],env=env,capture_output=True,text=True,timeout=30);self.assertEqual(p.returncode,0,p.stderr);r=output.read_text();self.assertIn('Supplemental DOCX semantic tests passed: 1 / 1',r)
                if cohort=='DOCX_SEMANTIC':
                    for wanted in ('Cohort: DOCX_SEMANTIC','Original mandatory DOCX pointer gate: NOT RUN','SAF faults: NOT RUN','Original pointer independent package gate: NOT RUN','cannot satisfy the original mandatory DOCX pointer/SAF release gate'):self.assertIn(wanted,r)
                    self.assertNotIn('DOCX tests passed:',r);self.assertNotIn('SAF tests passed:',r)
                else:self.assertIn('DOCX tests passed: 3 / 3',r);self.assertIn('SAF tests passed: 6 / 6',r);self.assertNotIn('NOT RUN',r)
if __name__=='__main__':unittest.main()
