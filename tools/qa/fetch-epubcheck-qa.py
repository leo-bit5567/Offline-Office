#!/usr/bin/env python3
"""Host-only exact official EPUBCheck QA archive; no retry or product dependency."""
import hashlib,json,stat,subprocess,sys,zipfile
from pathlib import Path
EXPECTED={"version":"5.4.0","url":"https://github.com/w3c/epubcheck/releases/download/v5.4.0/epubcheck-5.4.0.zip","size":33093170,"sha256":"33350c61038e71dfb3d45a76aed04bf5481e6d5500cb780f6e98db8bbd15a28c","archive_root":"epubcheck-5.4.0"}
def need(ok):
    if not ok:raise ValueError("EPUBCheck QA receipt refused")
def verify(path):
    need(path.is_file() and not path.is_symlink() and path.stat().st_nlink==1 and path.stat().st_size==EXPECTED["size"] and hashlib.sha256(path.read_bytes()).hexdigest()==EXPECTED["sha256"])
    with zipfile.ZipFile(path) as z:
        infos=z.infolist();need(len(infos)==52 and len({i.filename for i in infos})==52 and sum(i.file_size for i in infos)==36285700)
        for i in infos:
            p=Path(i.filename);need(p.parts[0]==EXPECTED["archive_root"] and ".." not in p.parts and not p.is_absolute() and stat.S_IFMT(i.external_attr>>16) in (0,stat.S_IFREG,stat.S_IFDIR))
        need(z.testzip() is None)
def main():
    need(__debug__ and len(sys.argv)==2)
    receipt=Path(__file__).parent/"observed/EPUBCHECK-QA-RECEIPT.json"
    need(json.loads(receipt.read_text())==EXPECTED)
    p=Path(sys.argv[1]);need(p.name=="epubcheck-5.4.0.zip" and p.parent.is_dir() and not any(x.is_symlink() for x in p.parents) and not p.exists() and not p.is_symlink())
    with p.open("xb") as f:
        subprocess.run(["curl","--disable","--fail","--silent","--show-error","--location","--proto","=https","--proto-redir","=https","--max-time","110","--max-filesize",str(EXPECTED["size"]),EXPECTED["url"]],stdout=f,check=True,timeout=115)
    verify(p)
if __name__=="__main__":
    try:main()
    except Exception:sys.exit("EPUBCheck QA receipt refused")
