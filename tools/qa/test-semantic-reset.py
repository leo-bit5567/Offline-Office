#!/usr/bin/env python3
"""Host-only synthetic mock of exact reset and semantic proof runner. No actual ADB."""
import importlib.util,json,pathlib,re,subprocess,sys,tempfile,unittest,os
HERE=pathlib.Path(__file__).parent
spec=importlib.util.spec_from_file_location('reset',HERE/'reset-semantic-install.py');r=importlib.util.module_from_spec(spec);spec.loader.exec_module(r)
sp=importlib.util.spec_from_file_location('fx',HERE/'test-runtime-diagnostics.py');fx=importlib.util.module_from_spec(sp);sp.loader.exec_module(fx)
class Fake:
    def __init__(self,work,mode):
        self.work=work;self.mode=mode;self.present={r.APP,r.TEST};self.events=[];self.fail='';self.start='42';self.boot='a'*8+'-'+('a'*4+'-')*3+'a'*12
        self.hashes={r.APP:r.digest(work/'signing/app.apk'),r.TEST:r.digest(work/'signing/test.apk')}
    def identity(self):return self.fail!='identity'
    def offline(self,allow_airplane):
        assert allow_airplane is False;self.events.append('read_only_offline')
        if self.fail=='offline':raise r.post.Refused()
    def airplane_verify(self):
        self.events.append('read_only_airplane')
        if self.fail=='offline':raise r.post.Refused()
    def path(self,pkg):return f'/data/app/~~synthetic==/{pkg}-synthetic==/base.apk'
    def call(self,argv):
        assert argv[:3]==['/fake/adb','-s','emulator-5554'];a=argv[3:];good=lambda *s:r.post.Reply(0,'\n'.join(s)+'\n' if s else '')
        self.events.append(tuple(a))
        if a==['shell','am','get-current-user']:return good('1' if self.fail=='user' else '0')
        if a==['shell','cat','/proc/sys/kernel/random/boot_id']:return good(self.boot if self.fail!='boot' else 'b'*8+'-'+('b'*4+'-')*3+'b'*12)
        if a[:5]==['shell','pm','list','packages','--user']:
            pkg=a[-1];assert a[5]=='0' and pkg in self.hashes
            if self.fail=='extra-package':return good('package:'+pkg,'package:'+pkg+'.other')
            return good('package:'+pkg) if pkg in self.present else good()
        if a[:5]==['shell','pm','path','--user','0']:
            pkg=a[-1];assert pkg in self.present
            return good('package:'+self.path(pkg)) if self.fail!='path' else good('package:/data/app/foreign/base.apk')
        if a[:2]==['shell','sha256sum']:
            pkg=next(k for k in self.present if self.path(k)==a[2]);return good(('f'*64 if self.fail=='installed-hash' else self.hashes[pkg])+'  '+a[2])
        if a[:3]==['shell','am','force-stop']:assert a[3] in self.present;return good()
        if a[:2]==['shell','pidof']:return r.post.Reply(1,'','error' if self.fail=='pid' else '')
        if a[0]=='uninstall':
            pkg=a[1];assert pkg in self.present
            if self.fail=='uninstall':return r.post.Reply(124,'')
            if self.fail!='retained':self.present.remove(pkg)
            return good('Success')
        if a[0]=='install':
            apk=pathlib.Path(a[1]);pkg=r.APP if apk.name=='app.apk' else r.TEST;assert apk==self.work/'signing'/('app.apk' if pkg==r.APP else 'test.apk') and pkg not in self.present
            if self.fail=='install':return r.post.Reply(124,'')
            self.present.add(pkg);return good('Performing Streamed Install','Success')
        raise AssertionError(a)
class ResetTests(unittest.TestCase):
    def setup_case(self,mode):
        t=tempfile.TemporaryDirectory();self.addCleanup(t.cleanup);d=pathlib.Path(t.name);(d/'signing').mkdir();(d/'signing/app.apk').write_bytes(b'synthetic app bytes');(d/'signing/test.apk').write_bytes(b'synthetic test bytes')
        (d/'postboot-status.txt').write_text('complete verified'+(r.post.RADIO_PROOF if mode=='airplane' else '')+'\n');f=Fake(d,mode);a=r.Reset(pathlib.Path('/fake/adb'),d,123,f.hashes[r.APP],f.hashes[r.TEST],run=f.call,process=lambda pid:f.start);a.gate=f;a.snapshot();f.events.clear();return a,f
    def test_fresh_exact_packages_both_modes(self):
        for mode in ('offline','airplane'):
            a,f=self.setup_case(mode);a.execute();self.assertEqual(f.present,{r.APP,r.TEST})
            actions=[x for x in f.events if isinstance(x,tuple) and x[0] in ('install','uninstall')];self.assertEqual(actions,[('uninstall',r.TEST),('uninstall',r.APP),('install',str(a.apk[r.APP])),('install',str(a.apk[r.TEST]))]);self.assertEqual(f.events.count('read_only_'+mode),3)
    def test_before_action_fail_closed(self):
        for fail in ('identity','user','boot','offline','extra-package','path','installed-hash','pid','host-hash','process','mode','missing-origin'):
            with self.subTest(fail=fail):
                a,f=self.setup_case('offline');f.fail=fail
                if fail=='host-hash':a.apk[r.APP].write_bytes(b'wrong')
                if fail=='process':f.start='99'
                if fail=='mode':(a.work/'postboot-status.txt').write_text('complete verified'+r.post.RADIO_PROOF+'\n')
                if fail=='missing-origin':a.origin.unlink()
                with self.assertRaises((r.Refused,r.post.Refused)):a.execute()
                self.assertFalse(any(isinstance(x,tuple) and x[0] in ('uninstall','install') for x in f.events))
    def test_no_retry_no_retained_data(self):
        for fail in ('uninstall','retained','install'):
            a,f=self.setup_case('offline');f.fail=fail
            with self.assertRaises(r.Refused):a.execute()
            actions=[x for x in f.events if isinstance(x,tuple) and x[0] in ('install','uninstall')]
            self.assertEqual(len(actions),3 if fail=='install' else 1)
            self.assertEqual(len(set(actions)),len(actions))
    def test_semantic_runner_fixed_case_real_parser(self):
        script=(HERE/'run-public-qa.sh').read_text();fn='run_semantic_runtime(){'+script.split('run_semantic_runtime(){',1)[1].split('\n}\nprepare_saf_group',1)[0]+'\n}\n';k=fx.v.SEMANTIC
        raw=fx.good(k);n=next(iter(fx.v.EXPECTED[k]))
        fake='''qa_bounded(){ shift; if [[ "$1" == /fake/adb ]];then [[ "$4" == shell && "$5" == am && "$6" == instrument && "${11}" == qa.officeshell.labqa.DocxSemanticRoundTripTest ]];printf 'instrument\\n' >>"$WORK/actions";cat "$WORK/raw";return "$FAKE_RC";fi; "$@"; }\n'''
        for text,rc,want in ((raw,0,1),(raw,124,0),(raw.replace('office_event=PASS','office_event=UNKNOWN'),0,0),(fx.good(fx.v.DOCX),0,0),(fx.case(k,n,'SEMANTIC_REPLACE_ONCE','SEMANTIC_ACTION_REJECTED')+'FAILURES!!!\nINSTRUMENTATION_CODE: -1\n',0,0)):
            with self.subTest(rc=rc,want=want),tempfile.TemporaryDirectory() as td:
                d=pathlib.Path(td);(d/'raw').write_text(text);env=dict(os.environ,WORK=td,LOG=str(d/'log'),ADB='/fake/adb',APP_SHA='a'*64,APP_SIGNER='b'*64,FAKE_RC=str(rc))
                p=subprocess.run(['bash','-c','set -uo pipefail\n'+fake+fn+'run_semantic_runtime; rc=$?; printf "%s:%s:%s\\n" "$PASSED_SEMANTIC" "$SEMANTIC_COMMAND" "$SEMANTIC_PARSER"; exit "$rc"'],cwd=HERE.parents[1],env=env,capture_output=True,text=True,timeout=20)
                self.assertEqual(p.returncode==0,bool(want),p.stdout+p.stderr);self.assertEqual(p.stdout.split(':')[0],str(want));self.assertEqual((d/'actions').read_text(),'instrument\n')
if __name__=='__main__':unittest.main()
