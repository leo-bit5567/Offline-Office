#!/usr/bin/env python3
"""Synthetic representative PDF reader inputs; no owner documents.
Generates 77 image-only pages (classic and compressed-object xref), an optional
>16 MiB scan, and verifies the actual pure 77-page image editing model separately.
Requires ReportLab, Pillow, PyMuPDF, pypdf, Poppler and JAVA_HOME on the test host.
"""
import argparse, hashlib, io, pathlib, subprocess
import fitz
from PIL import Image, ImageDraw, ImageChops
from pypdf import PdfReader,PdfWriter
from reportlab.pdfgen import canvas
from reportlab.lib.utils import ImageReader

ROOT=pathlib.Path(__file__).resolve().parents[1]
def synthetic_page(i,w=220,h=320):
    # Text printed into pixels, not a PDF text layer.
    im=Image.new("RGB",(w,h),(250,247,235))
    draw=ImageDraw.Draw(im)
    draw.rectangle((10,10,w-11,h-11),outline=(35,45,75),width=2)
    draw.text((23,26),f"Synthetic scan {i+1:02d} / 77",fill=(15,20,35))
    for j in range(12):draw.line((23,58+j*15,w-28-(i+j)%18,58+j*15),fill=(40,50,65),width=2)
    draw.rectangle((28,265,75+i%20,290),fill=(60+i,100,120))
    return im
def generate(out,large):
    out.mkdir(parents=True,exist_ok=True)
    name=out/"scan-77.pdf"
    c=canvas.Canvas(str(name),pagesize=(440,640),pageCompression=1)
    for i in range(77):
        c.drawImage(ImageReader(synthetic_page(i)),0,0,440,640);c.showPage()
    c.save()
    with fitz.open(name) as doc:doc.save(out/"scan-modern-77.pdf",garbage=4,deflate=True,use_objstms=1)
    replacement=synthetic_page(76);d=ImageDraw.Draw(replacement);d.rectangle((22,235,180,257),fill=(13,170,66));replacement.save(out/"replacement.png")
    (out/"not-pdf.pdf").write_text("synthetic non-PDF file")
    (out/"broken.pdf").write_bytes(b"%PDF-1.7\n1 0 obj\n<</Type/Catalog>>\nendobj\n")
    writer=PdfWriter(clone_from=name);writer.encrypt("synthetic-test-password")
    with (out/"protected.pdf").open("wb") as f:writer.write(f)
    if large:
        import random
        rng=random.Random(770)
        c=canvas.Canvas(str(out/"scan-large-77.pdf"),pagesize=(440,640),pageCompression=1)
        for i in range(77):
            # Distinct JPEG raster pages deliberately larger than edit byte cap.
            raw=rng.randbytes(640*900*3)
            im=Image.frombytes("RGB",(640,900),raw);buf=io.BytesIO();im.save(buf,format="JPEG",quality=93);buf.seek(0)
            c.drawImage(ImageReader(buf),0,0,440,640);c.showPage()
        c.save()
        assert (out/"scan-large-77.pdf").stat().st_size>16*1024*1024
    for p in out.glob("scan*77.pdf"):
        r=PdfReader(p);assert len(r.pages)==77
        for i in (0,1,38,76):assert not r.pages[i].extract_text().strip() and len(r.pages[i].images)>=1
        # Independent full-resolution sample pages, no platform Android claim.
        subprocess.run(["pdftoppm","-f","77","-l","77","-r","120","-png",str(p),str(out/p.stem)],check=True,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
        with Image.open(out/(p.stem+"-77.png")) as pix:
            assert pix.width>600 and pix.height>900 and pix.convert("RGB").getextrema()!=((255,255),)*3
        print(p.name,p.stat().st_size,"77 pages; first/second/middle/last are image-only; last rendered.")
def edit(out,java):
    classes=out/"classes";classes.mkdir(exist_ok=True)
    s=ROOT/"app/src/main/java/org/example/officeshell"
    subprocess.run([str(java/"javac"),"-d",str(classes),str(s/"EpubPng.java"),str(s/"PdfContentEditor.java"),str(s/"ModernPdfPreflight.java"),str(ROOT/"host-test/PdfReader77Host.java")],check=True)
    digest=hashlib.sha256((out/"scan-77.pdf").read_bytes()).digest()
    subprocess.run([str(java/"java"),"-cp",str(classes),"PdfReader77Host",str(out)],check=True)
    a=PdfReader(out/"scan-77.pdf");b=PdfReader(out/"scan-77-edited.pdf")
    assert hashlib.sha256((out/"scan-77.pdf").read_bytes()).digest()==digest and len(b.pages)==77
    for i in range(76):assert a.pages[i].images[0].image.convert("RGB").tobytes()==b.pages[i].images[0].image.convert("RGB").tobytes()
    assert b.pages[76].images[0].image.convert("RGB").tobytes()==Image.open(out/"replacement.png").convert("RGB").tobytes()
    print("Independent 77-page image edit: preceding 76 image pixel arrays unchanged; page 77 replacement exact.")
if __name__=="__main__":
    import os
    p=argparse.ArgumentParser();p.add_argument("out",type=pathlib.Path);p.add_argument("--large",action="store_true");p.add_argument("--generate-only",action="store_true")
    a=p.parse_args();generate(a.out,a.large)
    if not a.generate_only:edit(a.out,pathlib.Path(os.environ["JAVA_HOME"])/"bin")
