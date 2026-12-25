#!/usr/bin/env python3
"""Project-owned deterministic fixtures only; no external inputs required beyond generated public book.epub."""
import argparse,hashlib,io,json,zipfile
from pathlib import Path

EXPECTED_BOOK="97ec7ffff15c83367acadcf4f371549d82958830108a8d7319c1a6b04070cf12"
EXPECTED_SUPPORTED="efb5ff55623c612545e2f2d9d12fda497d8bc4ed2ab3de69656e03a03528cb16"
def pdf(rotated=False):
    # Reconstruct the exact historically host-verified project synthetic batch PDF
    # (three ordinary pages, base-14 Helvetica, separated text objects and one path).
    def stream(data):return f"<</Length {len(data)}>>\nstream\n".encode()+data+b"\nendstream"
    def text(x,y,size,label):
        return stream(f"\nq\nBT\n1 0 0 1 {x} {y} Tm\n/helv {size} Tf [<{label.encode().hex()}>]TJ\nET\nQ\n".encode())
    def page(res,contents,rot=0):
        return f"<</Type/Page/MediaBox[0 0 600 400]/Rotate {rot}/Resources {res} 0 R/Parent 2 0 R/Contents[{contents}]>>".encode()
    font=b"<</Font<</helv 5 0 R>>>>"
    objects=[b"<</Type/Catalog/Pages 2 0 R>>",b"<</Type/Pages/Count 3/Kids[4 0 R 11 0 R 15 0 R]>>",font,
             page(3,"6 0 R 7 0 R 8 0 R 9 0 R",90 if rotated else 0),
             b"<</Type/Font/Subtype/Type1/BaseFont/Helvetica/Encoding/WinAnsiEncoding>>",
             text(50,320,24,"First original"),text(50,220,24,"Second original"),text(50,140,20,"UNCHANGED"),
             stream(b"\nq\n450 70 50 60 re\nh\n0 0 1 RG S\nQ\n"),font,page(10,"12 0 R 13 0 R"),
             text(50,320,24,"Third original"),text(50,220,20,"KEEP PAGE TWO"),font,page(14,"16 0 R"),text(50,320,24,"KEEP PAGE THREE")]
    data=bytearray(b"%PDF-1.7\n%\xc2\xb5\xc2\xb6\n\n")
    offsets=[0]
    for i,body in enumerate(objects,1):
        offsets.append(len(data));data.extend(f"{i} 0 obj\n".encode()+body+b"\nendobj\n\n")
    start=len(data)
    data.extend(f"xref\n0 {len(offsets)}\n0000000000 65535 f \n".encode())
    for i in offsets[1:]:data.extend(f"{i:010d} 00000 n \n".encode())
    data.extend(b"\ntrailer\n<</Size 17/Root 1 0 R/ID[<C2B9C3A602C3B254C3B059C2A8C3B609><AF06A0D6B517F9D75633A246B6B7CA28>]>>\n")
    data.extend(f"startxref\n{start}\n%%EOF\n".encode())
    return bytes(data)

def epub_variant(source,kind):
    with zipfile.ZipFile(io.BytesIO(source)) as z:
        assert z.namelist()[0]=="mimetype" and z.infolist()[0].compress_type==zipfile.ZIP_STORED
        parts={n:z.read(n) for n in z.namelist()}
    if kind=="epub2":
        original=parts["OEBPS/content.opf"];assert original.count(b'version="3.0"')==1
        parts["OEBPS/content.opf"]=original.replace(b'version="3.0"',b'version="2.0"')
    elif kind=="drm":
        # Synthetic unsupported encryption marker only, not encrypted content or DRM circumvention.
        parts["META-INF/encryption.xml"]=b'<?xml version="1.0"?><encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"/>'
    else:raise ValueError(kind)
    buf=io.BytesIO()
    with zipfile.ZipFile(buf,"w") as z:
        for name,value in parts.items():
            entry=zipfile.ZipInfo(name,(2000,1,1,0,0,0));entry.compress_type=zipfile.ZIP_STORED if name=="mimetype" else zipfile.ZIP_DEFLATED
            z.writestr(entry,value)
    return buf.getvalue()

def generate(book,out):
    if not __debug__:raise ValueError("Assertions disabled")
    supported=pdf()
    if hashlib.sha256(supported).hexdigest()!=EXPECTED_SUPPORTED:
        raise ValueError("Supported synthetic PDF identity differs from actual historical host verified fixture")
    b=book.read_bytes()
    if hashlib.sha256(b).hexdigest()!=EXPECTED_BOOK:
        raise ValueError("Public regenerated synthetic book identity changed; review fixture before QA")
    outputs={"book.epub":b,"epub2.epub":epub_variant(b,"epub2"),"drm.epub":epub_variant(b,"drm"),
             "edit-supported.pdf":supported,"read-only-rotated.pdf":pdf(True),"fake.pdf":b"QA synthetic text, not a PDF.\n"}
    out.mkdir(parents=True,exist_ok=True)
    for name,value in outputs.items():
        dest=out/name
        if dest.exists():raise ValueError("Refuse to replace fixture")
        dest.write_bytes(value)
    print(json.dumps({name:hashlib.sha256(value).hexdigest() for name,value in outputs.items()},indent=2,sort_keys=True))
if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("book",type=Path);p.add_argument("new_output",type=Path);a=p.parse_args()
    generate(a.book,a.new_output)
