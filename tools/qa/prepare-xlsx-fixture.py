#!/usr/bin/env python3
"""Prepare only the exact generated synthetic XLSX, never add to FORMAT inventory."""
import hashlib,os,sys
from pathlib import Path
SHA="1ffea810d46f27456c4dc90e4f84c23046bf5d353d8ada69c164c295fd0b419a"
def prepare(source,dest):
    if source.is_symlink() or any(x.is_symlink() for x in source.parents) or not source.is_file() or source.stat().st_nlink!=1 or source.stat().st_size!=7870:
        raise ValueError("Synthetic XLSX source refused")
    data=source.read_bytes()
    if hashlib.sha256(data).hexdigest()!=SHA:raise ValueError("Synthetic XLSX digest refused")
    if dest.exists() or dest.is_symlink() or any(x.is_symlink() for x in dest.parents):raise ValueError("Synthetic XLSX destination refused")
    dest.mkdir()
    with (dest/"complex.xlsx").open("xb") as f:
        f.write(data);f.flush();os.fsync(f.fileno())
    if hashlib.sha256((dest/"complex.xlsx").read_bytes()).hexdigest()!=SHA:raise ValueError("Synthetic XLSX copy refused")
if __name__=="__main__":
    try:
        if len(sys.argv)!=3 or not __debug__:raise ValueError()
        prepare(Path(sys.argv[1]).absolute(),Path(sys.argv[2]).absolute())
    except (ValueError,OSError):sys.exit("Synthetic XLSX preparation refused")
    print("Exact synthetic XLSX fixture prepared")
