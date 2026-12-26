#!/usr/bin/env python3
"""Exact generated runner-only synthetic asset identities; no app binary or output logging."""
import hashlib,json,stat,sys,zipfile
from pathlib import Path
MANIFEST='NATIVE-FORMAT-FIXTURE-SHA256.json'
ORIGINAL='6ddfdcd0bf94b4ba8a5f39d6f5f8abe57c056f16b6752dde23604323dbf0adbf'
XLSX_SHA='1ffea810d46f27456c4dc90e4f84c23046bf5d353d8ada69c164c295fd0b419a'
XLSX_NAME='assets/xlsx-fixtures/complex.xlsx'
EXPECTED_NAMES={'book.epub','epub2.epub','drm.epub','edit-supported.pdf','read-only-rotated.pdf','fake.pdf'}
def need(ok):
    if not ok:raise ValueError('Native runner asset gate refused')
def expected(root):
    p=root/MANIFEST;need(p.is_file() and not p.is_symlink() and p.stat().st_size<=4096)
    def strict(pairs):
        out={}
        for k,v in pairs:need(k not in out);out[k]=v
        return out
    with p.open() as f:d=json.load(f,object_pairs_hook=strict)
    need(type(d) is dict and set(d)==EXPECTED_NAMES and all(isinstance(v,str) and len(v)==64 and all(c in '0123456789abcdef' for c in v) for v in d.values()))
    return {'assets/office-rich.docx':ORIGINAL,**{'assets/format-fixtures/'+k:v for k,v in d.items()}}
def verify(apk,root,xlsx=False):
    need(apk.is_file() and not apk.is_symlink() and 0<apk.stat().st_size<=64*1024*1024)
    want={'assets/office-rich.docx':ORIGINAL,XLSX_NAME:XLSX_SHA} if xlsx else expected(root); got={}
    with zipfile.ZipFile(apk) as z:
        info=z.infolist();need(len(info)<=20000 and len({x.filename for x in info})==len(info))
        for item in info:
            n=item.filename
            if not n.startswith('assets/'):continue
            need(stat.S_IFMT(item.external_attr>>16)!=stat.S_IFLNK)
            if item.is_dir():need(n in ('assets/','assets/xlsx-fixtures/' if xlsx else 'assets/format-fixtures/') and item.file_size==0);continue
            need(n in want and 0<item.file_size<=16*1024*1024)
            with z.open(item) as f:raw=f.read(16*1024*1024+1)
            need(len(raw)==item.file_size);got[n]=hashlib.sha256(raw).hexdigest()
    need(got==want)
def verify_xlsx_fixture(root):
    need(root.is_dir() and not root.is_symlink() and not any(p.is_symlink() for p in root.parents))
    items=list(root.iterdir());need(len(items)==1 and items[0].name=='complex.xlsx')
    p=items[0];need(p.is_file() and not p.is_symlink() and p.stat().st_nlink==1 and p.stat().st_size==7870)
    need(hashlib.sha256(p.read_bytes()).hexdigest()==XLSX_SHA)
def verify_xlsx_export(root):
    need(root.is_dir() and not root.is_symlink() and not any(p.is_symlink() for p in root.parents))
    items=list(root.iterdir());need(len(items)==1 and items[0].name=='xlsx-output.xlsx')
    p=items[0];need(p.is_file() and not p.is_symlink() and p.stat().st_nlink==1 and 0<p.stat().st_size<=2*1024*1024)
def verify_exports(root):
    need(root.is_dir() and not root.is_symlink() and not any(p.is_symlink() for p in root.parents))
    want={'epub-output.epub','pdf-output.pdf'}
    items=list(root.iterdir());need({p.name for p in items}==want and len(items)==2)
    for p in items:need(p.is_file() and not p.is_symlink() and p.stat().st_nlink==1 and 0<p.stat().st_size<=(4*1024*1024 if p.suffix=='.epub' else 16*1024*1024))
if __name__=='__main__':
    try:
        need(__debug__)
        if len(sys.argv)==2:verify(Path(sys.argv[1]),Path(__file__).parent)
        elif len(sys.argv)==3 and sys.argv[1]=='exports':verify_exports(Path(sys.argv[2]))
        elif len(sys.argv)==3 and sys.argv[1]=='xlsx-apk':verify(Path(sys.argv[2]),Path(__file__).parent,True)
        elif len(sys.argv)==3 and sys.argv[1]=='xlsx-fixture':verify_xlsx_fixture(Path(sys.argv[2]))
        elif len(sys.argv)==3 and sys.argv[1]=='xlsx-export':verify_xlsx_export(Path(sys.argv[2]))
        else:need(False)
    except (OSError,ValueError,TypeError,KeyError,zipfile.BadZipFile,RuntimeError):sys.exit('Native runner asset or export inventory verification refused')
    print('Native synthetic inventory verified')
