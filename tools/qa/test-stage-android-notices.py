#!/usr/bin/env python3
"""Synthetic temporary copies only; validate exact success and fail-before-output for notice stage."""

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
import shutil,subprocess,sys,tempfile
here=Path(__file__).parent
with tempfile.TemporaryDirectory() as td:
    root=Path(td);source=root/'android-runtime-notices';script=root/'stage-android-notices.py';lock=root/'review-lock.example.json'
    shutil.copyfile(here/script.name,script);shutil.copyfile(here/lock.name,lock)
    def run(label,mutate=None):
        shutil.copytree(here/source.name,source);out=root/label
        if mutate:mutate()
        p=subprocess.run([sys.executable,str(script),str(out),str(lock)],capture_output=True)
        if mutate:assert p.returncode!=0 and not out.exists(),label
        else:assert p.returncode==0 and len(list(out.iterdir()))==9,label
        shutil.rmtree(source)
    run('valid')
    run('extra',lambda:(source/'unreviewed.txt').write_text('extra'))
    run('missing',lambda:(source/'README.md').unlink())
    run('changed',lambda:(source/'README.md').write_text('changed'))
    def link():
        f=source/'README.md';f.unlink();f.symlink_to(here/source.name/f.name)
    run('symlink',link)
print('Notice staging: 5/5 exact success/negative controls.')
