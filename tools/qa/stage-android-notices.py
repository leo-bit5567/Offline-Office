#!/usr/bin/env python3
"""Stage exact reviewed UTF-8 notice text only, into a new private asset directory."""
# Reject optimized interpreter for uniform QA policy, even though checks below are explicit.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")
from pathlib import Path
import hashlib,json,sys

def need(ok):
    if not ok:
        raise ValueError("notice stage verification failed")

def no_links(p):
    q=p.absolute()
    return all(not x.is_symlink() for x in (q,*q.parents))

def stage(output,lockfile):
    source=Path(__file__).parent/'android-runtime-notices'
    need(no_links(source) and source.is_dir())
    need(no_links(lockfile) and lockfile.is_file())
    need(no_links(output) and not output.exists() and output.parent.is_dir())
    lock=json.loads(lockfile.read_text('utf-8'))
    expected=lock['outputs']['android_notices']
    need(isinstance(expected,dict) and len(expected)==9)
    actual={}
    for f in source.iterdir():
        need(f.is_file() and not f.is_symlink() and f.stat().st_nlink==1 and f.stat().st_size<=128*1024)
        data=f.read_bytes();data.decode('utf-8')
        need(len(data)<=128*1024 and b'\x00' not in data)
        actual['android-runtime-notices/'+f.name]=data
    need(len(actual)==9 and set(actual)==set(expected))
    need(all(hashlib.sha256(d).hexdigest()==expected[n] for n,d in actual.items()))
    # Create output only after all input/path/hash validation has passed.
    output.mkdir(exist_ok=False)
    for n,data in actual.items(): (output/Path(n).name).write_bytes(data)

if __name__=="__main__":
    try:
        need(len(sys.argv)==3)
        stage(Path(sys.argv[1]),Path(sys.argv[2]))
        print('Verified nine pinned Android runtime notice/index text assets.')
    except (ValueError,TypeError,KeyError,OSError):
        sys.exit("Android notice stage BLOCKED: invalid or mismatched reviewed input")
