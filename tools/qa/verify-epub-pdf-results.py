#!/usr/bin/env python3
"""Independent host validation; run only on private synthetic fixture and exported copies."""
import hashlib,sys,zipfile
from pathlib import Path
from lxml import etree
from pypdf import PdfReader

SUPPORTED="efb5ff55623c612545e2f2d9d12fda497d8bc4ed2ab3de69656e03a03528cb16"
OLD="EPUB-EDIT-ME-001";NEW="QA EPUB edit العربية"
def need(ok):
    if not ok:raise ValueError("private synthetic output validation failed")
def package(path):
    need(path.stat().st_size<=4*1024*1024)
    with zipfile.ZipFile(path) as z:
        info=z.infolist();need(info and len(info)<=128 and info[0].filename=="mimetype" and info[0].compress_type==zipfile.ZIP_STORED)
        need(len({p.filename for p in info})==len(info) and sum(p.file_size for p in info)<=8*1024*1024 and all(not p.is_dir() and not p.filename.startswith("/") and ".." not in p.filename.split("/") for p in info))
        need(z.testzip() is None);d={p.filename:z.read(p) for p in info}
        need(d["mimetype"]==b"application/epub+zip");return d
def xml(data):
    need(b"<!DOCTYPE" not in data and b"<!ENTITY" not in data)
    return etree.fromstring(data,parser=etree.XMLParser(resolve_entities=False,no_network=True,remove_blank_text=False))
def normal_opf(data):
    root=xml(data)
    for node in root.xpath('//*[local-name()="meta" and @property="dcterms:modified"]'):node.text="timestamp"
    return etree.tostring(root,method="c14n")
def verify_epub(source,out):
    need(not source.is_symlink() and not out.is_symlink() and source.is_file() and out.is_file() and 0<source.stat().st_size<=4*1024*1024 and 0<out.stat().st_size<=4*1024*1024 and hashlib.sha256(source.read_bytes()).hexdigest()=="97ec7ffff15c83367acadcf4f371549d82958830108a8d7319c1a6b04070cf12")
    a=package(source);b=package(out);need(set(a)==set(b))
    changed={"OEBPS/content.opf","OEBPS/one.xhtml"}
    need(all(a[n]==b[n] for n in a if n not in changed))
    need(normal_opf(a["OEBPS/content.opf"])==normal_opf(b["OEBPS/content.opf"]))
    x=xml(a["OEBPS/one.xhtml"]);y=xml(b["OEBPS/one.xhtml"])
    candidates=[node for node in x.iter() if node.text and OLD in node.text]
    need(len(candidates)==1 and candidates[0].text.count(OLD)==1)
    candidates[0].text=candidates[0].text.replace(OLD,NEW)
    need(etree.tostring(x,method="c14n")==etree.tostring(y,method="c14n"))
    need(y.xpath('//*[local-name()="p" and @dir="rtl" and contains(text(),"اللغة العربية")]'))
    need("PRESERVE-CHAPTER-TWO" in "".join(xml(b["OEBPS/two.xhtml"]).itertext()))
def verify_pdf(source,out):
    need(source.is_file() and out.is_file() and not source.is_symlink() and not out.is_symlink() and 0<source.stat().st_size<=16*1024*1024 and 0<out.stat().st_size<=16*1024*1024)
    need(hashlib.sha256(source.read_bytes()).hexdigest()==SUPPORTED and source.read_bytes()!=out.read_bytes())
    a=PdfReader(source,strict=True);b=PdfReader(out,strict=True)
    need(not a.is_encrypted and not b.is_encrypted and len(a.pages)==len(b.pages)==3)
    p=[pg.extract_text().strip() for pg in a.pages];q=[pg.extract_text().strip() for pg in b.pages]
    need(p[0]=="First original\nSecond original\nUNCHANGED" and q[0]==p[0].replace("First original","Edited Latin"))
    need(p[1:]==q[1:] and p[1]=="Third original\nKEEP PAGE TWO" and p[2]=="KEEP PAGE THREE")
    need(all(x.mediabox==y.mediabox for x,y in zip(a.pages,b.pages)))
if __name__=="__main__":
    try:
        verify_epub(Path(sys.argv[1]),Path(sys.argv[2]))
        verify_pdf(Path(sys.argv[3]),Path(sys.argv[4]))
        print("Independent EPUB ZIP/XML and PDF logical text/pages verified")
    except Exception:sys.exit("Independent private EPUB/PDF output gate failed")
