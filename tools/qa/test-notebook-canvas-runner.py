#!/usr/bin/env python3
"""Exact sign-gate and install stanzas with synthetic resource-only fixtures/fake ADB."""
import hashlib,os,pathlib,subprocess,sys,tempfile,unittest
HERE=pathlib.Path(__file__).resolve().parent
if len(sys.argv)!=5:raise SystemExit("usage: test-notebook-canvas-runner.py PINNED_AAPT2 NORMAL COLLAPSED WRONG_NAMESPACE")
AAPT,NORMAL,COLLAPSED,WRONG=map(lambda s:pathlib.Path(s).absolute(),sys.argv[1:]);del sys.argv[1:]
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
class Gate(unittest.TestCase):
    def test_exact_post_sign_before_boot_and_install(self):
        s=(HERE/"run-native-public-qa.sh").read_text()
        marker="# Notebook geometry requires the stable native canvas ID"
        a=s.index(marker);b=s.index("# The exact APKs are already aligned/signed",a)
        gate=s[a:b]
        self.assertEqual(s.count("verify-notebook-canvas-resource.py"),1)
        self.assertLess(s.index('qa_bounded 120 python3 tools/qa/verify-apk-assets.py'),s.index('qa_substage sign native_fixture_assets'))
        self.assertLess(s.index('qa_substage sign native_fixture_assets'),s.index('[[ "$(sha256sum "$FIXTURE"'))
        self.assertEqual(s[s.index('[[ "$(sha256sum "$FIXTURE"'):a].strip(),'[[ "$(sha256sum "$FIXTURE" 3>&- |cut -d\' \' -f1 3>&-)" == "$ORIGINAL_SHA" ]]')
        boot=s.index("PHASE=emulator_tools\n",b);install=s.index("PHASE=install\n",boot);runtime=s.index("PHASE=native_runtime\n",install)
        self.assertLess(a,b);self.assertLess(b,boot);self.assertLess(boot,install);self.assertLess(install,runtime)
        self.assertEqual(gate.count('qa_bounded 30 python3 tools/qa/verify-notebook-canvas-resource.py "$BT/aapt2" "$APP" "$APP_SHA"'),1)
        self.assertIn('if [[ "$COHORT" == NOTEBOOK_GEOMETRY ]];then',gate)
        # Exact high-level install stanza is extracted, not reimplemented.
        install_stanza=s[install:runtime]
        self.assertEqual(install_stanza.count('"$ADB" -s emulator-5554 install '),2)
        for cohort,fixture,mode,expected in (
          ("NOTEBOOK_GEOMETRY",NORMAL,"normal",0),("NOTEBOOK_GEOMETRY",COLLAPSED,"collapsed",1),
          ("NOTEBOOK_GEOMETRY",WRONG,"wrong",1),("NOTEBOOK_GEOMETRY",NORMAL,"digest",1),
          ("NOTEBOOK_GEOMETRY",NORMAL,"timeout",124),
          *[(c,NORMAL,"skip",0) for c in ("NOTEBOOK","FORMAT","XLSX","XLSX_STRUCTURAL","EPUB_IMAGE")]):
            with self.subTest(cohort=cohort,mode=mode),tempfile.TemporaryDirectory() as td:
                d=pathlib.Path(td);calls=d/"calls";log=d/"private"
                prefix="""set -euo pipefail
NOTEBOOK_CANVAS_RESOURCE=not_run
trap 'rc=$?; printf "%s\\n" "$NOTEBOOK_CANVAS_RESOURCE"; exit "$rc"' EXIT
qa_phase(){ printf 'phase:%s\\n' "$1" >>"$CALLS"; }
qa_substage(){ printf 'substage:%s:%s\\n' "$1" "$2" >>"$CALLS"; }
qa_bounded(){
 local cap=$1;shift
 if [[ "$1" == python3 ]];then
  [[ "$cap" == 30 && "$#" == 5 && "$2" == tools/qa/verify-notebook-canvas-resource.py && "$3" == "$BT/aapt2" && "$4" == "$APP" && "$5" == "$APP_SHA" ]]
  echo gate >>"$CALLS"
  [[ "$MODE" != timeout ]] || return 124
  "$@";return
 fi
 [[ "$cap" == 120 && "$1" == /fake/adb && "$2" == -s && "$3" == emulator-5554 && "$4" == install && "$#" == 5 ]]
 [[ "$5" == "$APP" || "$5" == "$TEST" ]]
 echo install >>"$CALLS"
}
"""
                env=dict(os.environ,COHORT=cohort,BT=str(AAPT.parent),APP=str(fixture),APP_SHA="0"*64 if mode=="digest" else sha(fixture),TEST="/fake/test.apk",ADB="/fake/adb",LOG=str(log),CALLS=str(calls),MODE=mode,PYTHONDONTWRITEBYTECODE="1")
                self.assertEqual(AAPT.name,"aapt2")
                r=subprocess.run(["bash","-c",prefix+gate+install_stanza],cwd=HERE.parents[1],env=env,capture_output=True,text=True,timeout=30)
                self.assertEqual(r.returncode,expected,(r.stdout,r.stderr));self.assertEqual(r.stderr,"")
                seen=calls.read_text().splitlines()
                if cohort!="NOTEBOOK_GEOMETRY":
                    self.assertEqual(r.stdout,"not_run\n");self.assertNotIn("gate",seen);self.assertEqual(seen.count("install"),2)
                elif expected:
                    self.assertEqual(r.stdout,"refused\n");self.assertEqual(seen,["substage:sign:notebook_canvas_resource","gate"])
                    self.assertNotIn("install",seen)
                else:
                    self.assertEqual(r.stdout,"verified\n");self.assertEqual(seen,["substage:sign:notebook_canvas_resource","gate","phase:install","substage:install:app_install","install","substage:install:test_install","install"])
                self.assertNotIn(str(fixture),r.stdout);self.assertNotIn("notebook_ink_canvas",r.stdout)
if __name__=="__main__":unittest.main()
