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
EPUB_IMAGE_PIN={"book.epub":"97ec7ffff15c83367acadcf4f371549d82958830108a8d7319c1a6b04070cf12","refusal-book.epub":"97ec7ffff15c83367acadcf4f371549d82958830108a8d7319c1a6b04070cf12","replacement.png":"74d686c04b75f2fd44c2ff3f29edc5dde69c81d7d35516d4e1d3f78db4ffaa96","wrong-dimensions.png":"2e9b06dc65a4dec84a3eb3124553ec93ca27c78221e64ab2177d0f1412cfcb20"}
def exact_files(root,names,cap):
    need(root.is_dir() and not root.is_symlink() and not any(p.is_symlink() for p in root.parents))
    items=list(root.iterdir());need(len(items)==len(names) and {p.name for p in items}==set(names))
    for p in items:need(p.is_file() and not p.is_symlink() and p.stat().st_nlink==1 and 0<p.stat().st_size<=cap)
    return items
def verify_epub_image_fixture(root):
    for p in exact_files(root,EPUB_IMAGE_PIN,4*1024*1024):
        need(hashlib.sha256(p.read_bytes()).hexdigest()==EPUB_IMAGE_PIN[p.name])
def verify_epub_image_apk(apk):
    need(apk.is_file() and not apk.is_symlink() and 0<apk.stat().st_size<=64*1024*1024)
    want={'assets/office-rich.docx':ORIGINAL,**{'assets/epub-image-fixtures/'+k:v for k,v in EPUB_IMAGE_PIN.items()}};got={}
    with zipfile.ZipFile(apk) as z:
        info=z.infolist();need(len(info)<=20000 and len({x.filename for x in info})==len(info))
        for item in info:
            n=item.filename
            if not n.startswith('assets/'):continue
            kind=stat.S_IFMT(item.external_attr>>16)
            if item.is_dir():need(kind in (0,stat.S_IFDIR) and n in ('assets/','assets/epub-image-fixtures/') and item.file_size==0);continue
            need(kind in (0,stat.S_IFREG) and n in want and 0<item.file_size<=4*1024*1024)
            with z.open(item) as f:raw=f.read(4*1024*1024+1)
            need(len(raw)==item.file_size);got[n]=hashlib.sha256(raw).hexdigest()
    need(got==want)
if __name__=='__main__':
    try:
        need(__debug__)
        if len(sys.argv)==2:verify(Path(sys.argv[1]),Path(__file__).parent)
        elif len(sys.argv)==3 and sys.argv[1]=='exports':verify_exports(Path(sys.argv[2]))
        elif len(sys.argv)==3 and sys.argv[1]=='xlsx-apk':verify(Path(sys.argv[2]),Path(__file__).parent,True)
        elif len(sys.argv)==3 and sys.argv[1]=='xlsx-fixture':verify_xlsx_fixture(Path(sys.argv[2]))
        elif len(sys.argv)==3 and sys.argv[1]=='xlsx-export':verify_xlsx_export(Path(sys.argv[2]))
        elif len(sys.argv)==3 and sys.argv[1]=='epub-image-fixture':verify_epub_image_fixture(Path(sys.argv[2]))
        elif len(sys.argv)==3 and sys.argv[1]=='epub-image-apk':verify_epub_image_apk(Path(sys.argv[2]))
        elif len(sys.argv)==3 and sys.argv[1]=='epub-image-exports':exact_files(Path(sys.argv[2]),{'epub-image-output.epub','epub-image-refusal-output.epub'},4*1024*1024)
        elif len(sys.argv)==3 and sys.argv[1]=='geometry-exports':exact_files(Path(sys.argv[2]),{'notebook-geometry-original.onb','notebook-geometry-erased.onb','notebook-geometry-rotation-before.onb','notebook-geometry-rotation.onb'},16*1024*1024)
        else:need(False)
    except (OSError,ValueError,TypeError,KeyError,zipfile.BadZipFile,RuntimeError):sys.exit('Native runner asset or export inventory verification refused')
    print('Native synthetic inventory verified')
