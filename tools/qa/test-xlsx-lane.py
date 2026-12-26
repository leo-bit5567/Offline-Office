#!/usr/bin/env python3
"""Private source and mock-only tests. No real ADB, device or CI launch."""
import importlib.util,os,pathlib,shutil,subprocess,sys,tempfile,unittest,zipfile,warnings
HERE=pathlib.Path(__file__).parent
ROOT=HERE.parents[1]
def mod(name):
    s=importlib.util.spec_from_file_location(name,HERE/(name+'.py'));x=importlib.util.module_from_spec(s);s.loader.exec_module(x);return x
assets=mod('verify-native-runner-assets');preparer=mod('prepare-xlsx-fixture');verify=mod('verify-xlsx-results');parser=mod('verify-instrumentation')
if len(sys.argv)!=4:raise SystemExit('usage: test-xlsx-lane.py EXACT_DOCX EXACT_XLSX ACTUAL_HOST_OUTPUT')
DOCX,SOURCE,OUTPUT=map(lambda p:pathlib.Path(p).absolute(),sys.argv[1:]);del sys.argv[1:]
# No fabricated positive package. Exact independently verified host output only.
verify.verify(SOURCE.read_bytes(),OUTPUT.read_bytes())
class Gate(unittest.TestCase):
    def setUp(self):
        t=tempfile.TemporaryDirectory();self.addCleanup(t.cleanup);self.d=pathlib.Path(t.name);self.fixtures=self.d/'xlsx-fixtures';preparer.prepare(SOURCE,self.fixtures)
    def test_exact_apk_and_fixture(self):
        p=self.d/'test.apk';assets.verify_xlsx_fixture(self.fixtures)
        expected={'assets/office-rich.docx':DOCX.read_bytes(),assets.XLSX_NAME:SOURCE.read_bytes()}
        for bad in (None,'missing','extra-format','extra','wrong','duplicate','symlink'):
            with zipfile.ZipFile(p,'w') as z:
                z.writestr('classes.dex',b'host-only synthetic ZIP, not an APK')
                for name,data in expected.items():
                    if bad=='missing' and name==assets.XLSX_NAME:continue
                    if bad=='wrong' and name==assets.XLSX_NAME:data=b'wrong'
                    if bad=='symlink' and name==assets.XLSX_NAME:
                        info=zipfile.ZipInfo(name);info.create_system=3;info.external_attr=0o120777<<16;z.writestr(info,data)
                    else:z.writestr(name,data)
                if bad=='extra-format':z.writestr('assets/format-fixtures/fake.pdf',b'wrong')
                if bad=='extra':z.writestr('assets/extra.txt',b'wrong')
                if bad=='duplicate':
                    with warnings.catch_warnings():warnings.simplefilter('ignore');z.writestr(assets.XLSX_NAME,b'wrong')
            if bad is None:assets.verify(p,HERE,True)
            else:
                with self.assertRaises(ValueError):assets.verify(p,HERE,True)
            with self.assertRaises(ValueError):assets.verify(p,HERE) # Never FORMAT/NOTEBOOK inventory
    def test_fixture_and_export_fail_closed(self):
        p=self.fixtures/'complex.xlsx';p.write_bytes(b'wrong')
        with self.assertRaises(ValueError):assets.verify_xlsx_fixture(self.fixtures)
        p.write_bytes(SOURCE.read_bytes());(self.fixtures/'extra').write_bytes(b'x')
        with self.assertRaises(ValueError):assets.verify_xlsx_fixture(self.fixtures)
        exports=self.d/'exports';exports.mkdir();out=exports/'xlsx-output.xlsx';out.write_bytes(OUTPUT.read_bytes());assets.verify_xlsx_export(exports)
        for mode in ('extra','empty','hardlink','symlink','oversize','missing'):
            if out.exists():out.unlink()
            if mode=='extra':out.write_bytes(b'x');(exports/'extra').write_bytes(b'x')
            elif mode=='empty':out.touch()
            elif mode=='hardlink':os.link(OUTPUT,out)
            elif mode=='symlink':out.symlink_to(OUTPUT)
            elif mode=='oversize':out.write_bytes(b'x'*(2*1024*1024+1))
            with self.assertRaises(ValueError):assets.verify_xlsx_export(exports)
            if mode=='extra':(exports/'extra').unlink()
            if out.is_symlink():out.unlink()
    def test_fake_runtime_tail(self):
        # Real reviewed shell tail; synthetic protocol only checks wiring.
        k=parser.XLSX;n=next(iter(parser.SEQUENCES[k]));seq=parser.SEQUENCES[k][n]
        def bundle(v,code):return ''.join(f'INSTRUMENTATION_STATUS: {a}={b}\n' for a,b in v.items())+f'INSTRUMENTATION_STATUS_CODE: {code}\n'
        def record(e,s):return bundle(dict(office_protocol='OFFICE_QA1',office_group=parser.group(k),office_case=n,office_event=e,office_stage=s,office_reason='NONE'),2)
        raw=bundle({'class':k,'test':n},1)+record('BEGIN',seq[0])+''.join(record('STAGE',s) for s in seq[1:])+record('PASS',seq[-1])+bundle({'class':k,'test':n},0)+'OK (1 test)\nINSTRUMENTATION_CODE: -1\n'
        shell=(HERE/'run-native-public-qa.sh').read_text();tail=shell[shell.index('PHASE=native_runtime\n'):]
        prefix='''set -euo pipefail
exec 3>/dev/null
qa_phase(){ :; }; qa_substage(){ :; }; qa_budget_check(){ :; }
qa_bounded(){ shift; if [[ "$1" == /fake/adb ]];then
 if [[ "$4" == shell && "$5" == am && "$6" == instrument ]];then
  [[ "${11}" == "$NATIVE_CLASS" && "$NATIVE_CLASS" == qa.officeshell.labqa.XlsxUiTest ]]
  cat "$WORK/fake-raw";return "$FAKE_RC";fi
 if [[ "$4" == pull ]];then
  [[ "$5" == /sdcard/Android/data/org.example.officeshell.office.qa/files/qa-junit-results/xlsx-output.xlsx && "$6" == "$WORK/native-exports/xlsx-output.xlsx" ]]
  printf 'pull\\n' >>"$WORK/pulls"
  case "$MODE" in bad-output) printf 'malformed' >"$6";;missing-output) :;;extra-output) cp "$REAL_OUTPUT" "$6";printf 'x' >"$WORK/native-exports/extra";;*) cp "$REAL_OUTPUT" "$6";;esac
  return 0;fi
 return 9;fi; "$@"; }
'''
        for mode in ('valid','bad-output','missing-output','extra-output','bad-trace','timeout','old-jvm','prior-jvm','phase-jvm','surface-jvm','chain-jvm','supplemental-jvm','prior155-jvm','prior159-jvm','prior166-jvm','wrong-source'):
            with self.subTest(mode=mode),tempfile.TemporaryDirectory() as td:
                d=pathlib.Path(td);work=d/'work';work.mkdir();tools=d/'tools'/'qa';tools.mkdir(parents=True)
                for name in ('verify-instrumentation.py','verify-native-runner-assets.py','verify-xlsx-results.py'):shutil.copyfile(HERE/name,tools/name)
                source=d/'xlsx-fixtures';preparer.prepare(SOURCE,source)
                if mode=='wrong-source':(source/'complex.xlsx').write_bytes(b'wrong')
                (work/'fake-raw').write_text(raw.replace('office_event=PASS','office_event=UNKNOWN',1) if mode=='bad-trace' else raw)
                env=dict(os.environ,COHORT='XLSX',NATIVE_CLASS=k,NATIVE_TOTAL='1',NATIVE_CAP='900',APP_SHA='a'*64,APP_SIGNER='b'*64,WORK=str(work),LOG=str(work/'log'),ADB='/fake/adb',FAKE_RC='124' if mode=='timeout' else '0',PY=sys.executable,XLSX_FIXTURES=str(source),FIXTURE=str(DOCX),ORIGINAL_SHA=assets.ORIGINAL,PASSED_JVM='120' if mode=='old-jvm' else '125' if mode=='prior-jvm' else '128' if mode=='phase-jvm' else '131' if mode=='surface-jvm' else '134' if mode=='chain-jvm' else '152' if mode=='supplemental-jvm' else '155' if mode=='prior155-jvm' else '159' if mode=='prior159-jvm' else '166' if mode=='prior166-jvm' else '172',PASSED_NATIVE='0',NATIVE_INDEPENDENT='not_run',STATUS='FAILED',MODE=mode,REAL_OUTPUT=str(OUTPUT),PYTHONDONTWRITEBYTECODE='1')
                p=subprocess.run(['bash','-c',prefix+tail+'\nprintf "%s:%s:%s\\n" "$STATUS" "$PASSED_NATIVE" "$NATIVE_INDEPENDENT"'],cwd=d,env=env,capture_output=True,text=True,timeout=30)
                if mode=='valid':self.assertEqual(p.returncode,0,(p.stdout,p.stderr,(work/'log').read_text()));self.assertEqual(p.stdout.strip(),'PASS:1:host_export_verified')
                else:self.assertNotEqual(p.returncode,0);self.assertNotIn('PASS:',p.stdout)
                if mode in ('bad-trace','timeout'):self.assertFalse((work/'pulls').exists())
                else:self.assertEqual((work/'pulls').read_text(),'pull\n')
if __name__=='__main__':unittest.main()
