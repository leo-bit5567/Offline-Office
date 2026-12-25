#!/usr/bin/env python3
"""Exact six synthetic fixtures only. No raw bytes or paths in diagnostics."""
import hashlib,json,sys
from pathlib import Path
EXPECTED=json.loads(Path(__file__).with_name('NATIVE-FORMAT-FIXTURE-SHA256.json').read_text())
def verify(root):
    if not root.is_dir() or root.is_symlink() or any(p.is_symlink() for p in root.parents):raise ValueError('Synthetic fixture root refused')
    actual={}
    for p in root.iterdir():
        if not p.is_file() or p.is_symlink() or p.stat().st_nlink!=1 or not 0<p.stat().st_size<=16*1024*1024:raise ValueError('Synthetic fixture refused')
        actual[p.name]=hashlib.sha256(p.read_bytes()).hexdigest()
    if actual!=EXPECTED:raise ValueError('Synthetic fixture inventory or digest mismatch')
if __name__=='__main__':
    try:
        if len(sys.argv)!=2 or not __debug__:raise ValueError()
        verify(Path(sys.argv[1]))
    except (OSError,ValueError):sys.exit('Native format fixture verification refused')
    print('Six exact native format fixtures verified')
