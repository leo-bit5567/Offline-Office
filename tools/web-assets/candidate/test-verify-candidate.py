#!/usr/bin/env python3

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

import pathlib,shutil,tempfile,subprocess,sys,os
script=pathlib.Path(__file__).with_name('verify-candidate.py');expected=pathlib.Path(sys.argv[1]).absolute()
def command(*args,ok):
 p=subprocess.run([sys.executable,str(script),*map(str,args)],capture_output=True,text=True)
 assert (p.returncode==0)==ok,(args,p.stdout,p.stderr)
with tempfile.TemporaryDirectory() as t:
 t=pathlib.Path(t);command('verify',expected,ok=True);command('stage',expected,t/'new','--acknowledge-candidate-qa',ok=True);command('verify',t/'new',ok=True);command('stage',expected,t/'new','--acknowledge-candidate-qa',ok=False);command('verify',t/'missing',ok=False)
 for label,mutation in [('missing-file',lambda p:(p/'docx/index.html').unlink()),('changed',lambda p:(p/'docx/index.html').write_bytes(b'changed')),('extra-file',lambda p:(p/'extra').write_text('extra')),('extra-dir',lambda p:(p/'empty').mkdir()),('symlink-file',lambda p:((p/'docx/index.html').unlink(),(p/'docx/index.html').symlink_to(expected/'docx/index.html'))),('symlink-dir',lambda p:(p/'fake').symlink_to(expected/'docx',target_is_directory=True)),('hardlink',lambda p:((p/'docx/index.html').unlink(),os.link(expected/'docx/index.html',p/'docx/index.html')) if p.stat().st_dev==expected.stat().st_dev else ((p/'docx/index.html').unlink(),os.link(p/'sheet/index.html',p/'docx/index.html')) )]:
  p=t/label;shutil.copytree(expected,p);mutation(p);command('verify',p,ok=False);command('stage',p,t/(label+'-out'),'--acknowledge-candidate-qa',ok=False);assert not (t/(label+'-out')).exists();shutil.rmtree(p)
 symlink=t/'alias';symlink.symlink_to(expected,target_is_directory=True);command('verify',symlink,ok=False);command('stage',expected,symlink/'new','--acknowledge-candidate-qa',ok=False);command('stage',expected,t/'noack',ok=False)
print('PASS: exact verify/stage, no-overwrite, missing/extra/change, symlink files/directories/ancestors, hardlinks, acknowledgment')
