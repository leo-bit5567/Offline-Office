#!/usr/bin/env python3
"""Synthetic local negative checks; no device, app install, or workflow execution."""
if not __debug__:
    raise SystemExit("QA tests require Python assertions enabled")
from pathlib import Path
from zipfile import ZipFile
import hashlib,importlib.util,json,os,shutil,subprocess,sys,tempfile
here=Path(__file__).parent
root=here.parent.parent
def run(script,args,optimized=False,envopt=False):
    env=dict(os.environ);env.pop("PYTHONOPTIMIZE",None)
    if envopt:env["PYTHONOPTIMIZE"]="1"
    return subprocess.run([sys.executable,*(['-O'] if optimized else []),str(script),*map(str,args)],env=env,capture_output=True)
with tempfile.TemporaryDirectory() as td:
    r=Path(td);source=r/'android-runtime-notices';stage=r/'stage-android-notices.py';lock=r/'lock.json'
    shutil.copyfile(here/stage.name,stage);shutil.copyfile(here/'review-lock.example.json',lock)
    shutil.copytree(here/source.name,source)
    assert run(stage,[r/'clean-stage',lock]).returncode==0
    assert len(list((r/'clean-stage').iterdir()))==9
    (source/'README.md').write_text('Synthetic altered notice')
    for label,kwargs in [('plain',{}),('flag',{'optimized':True}),('environment',{'envopt':True})]:
        out=r/('altered-'+label)
        result=run(stage,[out,lock],**kwargs)
        assert result.returncode!=0 and not out.exists(),label
    # Valid ZIP with deliberately wrong member and no reviewed assets.
    bad=r/'wrong-synthetic.apk'
    with ZipFile(bad,'w') as z:z.writestr('assets/invalid.txt','synthetic invalid inventory')
    for kwargs in ({},{'optimized':True},{'envopt':True}):
        assert run(here/'verify-apk-assets.py',[lock,bad],**kwargs).returncode!=0
    # Synthetic clean verifier unit: no original APK binaries; stand-in native dependency hash
    # is patched only inside this test process. Production reviewed dependency pin not mutable.
    spec=importlib.util.spec_from_file_location("apk_gate_test",here/'verify-apk-assets.py')
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
    data={'assets/docx/test.txt':b'a','assets/deck/test.txt':b'b','assets/android-runtime-notices/test.txt':b'c',
          'assets/pdf/test.txt':b'd','lib/x86_64/libofflinepdf.so':b'e','lib/x86_64/libpdfium.so':b'f',
          'lib/x86_64/libandroidx.graphics.path.so':b'g'}
    sha=lambda b:hashlib.sha256(b).hexdigest()
    module.GRADLE_NATIVE={'lib/x86_64/libandroidx.graphics.path.so':sha(data['lib/x86_64/libandroidx.graphics.path.so'])}
    synthetic={'outputs':{'web':{'docx/test.txt':sha(b'a')},'deck':{'deck/test.txt':sha(b'b')},
        'android_notices':{'android-runtime-notices/test.txt':sha(b'c')},
        'pdf':{'assets/pdf/test.txt':sha(b'd'),'jniLibs/x86_64/libofflinepdf.so':sha(b'e'),'jniLibs/x86_64/libpdfium.so':sha(b'f')}}}
    clean=r/'clean-synthetic.apk'
    with ZipFile(clean,'w') as z:
        for n,b in data.items():z.writestr(n,b)
    module.verify(synthetic,clean)
    # Optional generated-synthetic fixture root and genuine private QA APK, for local static verification only.
    if len(sys.argv)==3:
        fixtures=Path(sys.argv[1]).resolve();apk=Path(sys.argv[2]).resolve()
        gate=root/'tools/verify_regression_fixtures.py'
        assert run(gate,['--root',fixtures]).returncode==0
        assert run(here/'verify-apk-assets.py',[lock,apk]).returncode==0
        isolated=r/'synthetic-fixtures'
        shutil.copytree(fixtures/'app/src/test/resources',isolated/'app/src/test/resources')
        shutil.copytree(fixtures/'qa/standard-junit/app/src/main/assets',isolated/'qa/standard-junit/app/src/main/assets')
        target=isolated/'app/src/test/resources/multi-edited.pptx'
        with ZipFile(target,'a') as z:z.writestr('synthetic-extra.txt','invalid added file')
        for kwargs in ({},{'optimized':True},{'envopt':True}):
            assert run(gate,['--root',isolated],**kwargs).returncode!=0
    elif len(sys.argv)!=1:
        raise SystemExit("optional args: <generated synthetic fixture root> <private QA x86 APK>")
print("QA optimization negatives passed; normal synthetic success, altered notices/APK rejected with normal, -O, and PYTHONOPTIMIZE modes.")
