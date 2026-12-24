#!/usr/bin/env python3
"""Distinct DOCX 3.5.2 candidate QA assets only. Strict allowlist; never stage into an existing directory."""
import argparse, hashlib, os, pathlib, re, stat, sys, shutil
MANIFEST=pathlib.Path(__file__).with_name('ASSET-SHA256SUMS')
FORMATS={'docx','sheet','odt','ods'}
def hashes(path=MANIFEST):
    wanted={}
    for line in path.read_text(encoding='utf-8').splitlines():
        m=re.fullmatch(r'([0-9a-f]{64})  ([A-Za-z0-9_@./-]+)',line)
        if not m: raise ValueError('Malformed asset manifest')
        h,name=m.groups();parts=name.split('/')
        if len(parts)<2 or parts[0] not in FORMATS or any(x in ('','.','..') for x in parts) or name in wanted: raise ValueError('Unsafe or duplicate manifest path')
        wanted[name]=h
    if len(wanted)!=68: raise ValueError('Candidate manifest must contain exactly 68 assets')
    return wanted

def real_path(p):
    # No symlink in any path component (including an ancestor); lexical absolute only.
    p=pathlib.Path(os.path.abspath(p))
    for parent in reversed([p,*p.parents]):
        if stat.S_ISLNK(parent.lstat().st_mode): raise ValueError('Symlink forbidden')
    return p

def read_regular(p):
    fd=os.open(p,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK)
    with os.fdopen(fd,'rb') as f:
        s=os.fstat(f.fileno())
        if not stat.S_ISREG(s.st_mode) or s.st_nlink!=1 or s.st_size>8*1024*1024: raise ValueError('Unsafe asset file')
        b=f.read(8*1024*1024+1)
    if len(b)>8*1024*1024: raise ValueError('Oversize asset')
    return b

def verified(root):
    want=hashes();root=real_path(root)
    if not root.is_dir():raise ValueError('Asset root missing')
    actual=set();dirs=set();expected_dirs={str(p) for name in want for p in pathlib.PurePosixPath(name).parents if str(p)!='.'}
    for path in root.rglob('*'):
        rel=path.relative_to(root).as_posix();mode=path.lstat().st_mode
        if stat.S_ISDIR(mode):dirs.add(rel)
        elif stat.S_ISREG(mode):actual.add(rel)
        else:raise ValueError('Non-regular asset forbidden')
    if actual!=set(want) or dirs!=expected_dirs:raise ValueError('Asset path set mismatch')
    result={}
    for name,h in sorted(want.items()):
        p=real_path(root/name);b=read_regular(p)
        if hashlib.sha256(b).hexdigest()!=h:raise ValueError('Asset SHA256 mismatch: '+name)
        result[name]=b
    return result

def stage(root,dest):
    files=verified(root);dest=pathlib.Path(os.path.abspath(dest));real_path(dest.parent)
    # Atomic directory creation refuses any existing path, file or symlink.
    dest.mkdir(mode=0o700)
    try:
        for name,b in files.items():
            target=dest/name;target.parent.mkdir(mode=0o700,parents=True,exist_ok=True)
            with target.open('xb') as f:f.write(b)
        verified(dest)
    except BaseException:
        shutil.rmtree(dest);raise

def main():
    p=argparse.ArgumentParser(description=__doc__);sub=p.add_subparsers(dest='command',required=True)
    v=sub.add_parser('verify');v.add_argument('source',type=pathlib.Path)
    v=sub.add_parser('stage');v.add_argument('source',type=pathlib.Path);v.add_argument('destination',type=pathlib.Path);v.add_argument('--acknowledge-candidate-qa',action='store_true',required=True)
    a=p.parse_args()
    try:
        if a.command=='verify':verified(a.source)
        else:stage(a.source,a.destination)
    except (OSError,ValueError) as e:print('FAILED:',e,file=sys.stderr);return 1
    print('Verified exactly 68 DOCX candidate web asset files')
    return 0
if __name__=='__main__':raise SystemExit(main())
