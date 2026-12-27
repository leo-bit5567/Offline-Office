#!/usr/bin/env python3
"""Generate distinct synthetic mixed PDFs, run actual Android Java source, independently
extract text, image bytes, exact untouched xref object spans and rendered page rasters.
Run at repository root with JAVA_HOME pointing to JDK17+, reportlab/pypdf/Pillow and Poppler."""
import hashlib, importlib.util, os, pathlib, re, subprocess, tempfile
from PIL import Image, ImageChops
from pypdf import PdfReader, PdfWriter
from pypdf.generic import NameObject, TextStringObject
from reportlab.pdfgen import canvas
from reportlab.lib.utils import ImageReader

ROOT=pathlib.Path(__file__).resolve().parents[1]
JAVA=pathlib.Path(os.environ["JAVA_HOME"])/"bin"
SRC=ROOT/"app/src/main/java/org/example/officeshell"
def run(*a):return subprocess.check_output(tuple(map(str,a)),text=True)
def object_chunks(path):
    b=path.read_bytes()
    x=int(re.search(rb"startxref\s+(\d+)\s+%%EOF\s*$",b).group(1))
    m=re.match(rb"xref\s+0\s+(\d+)\s+",b[x:]);n=int(m.group(1))
    entries=re.findall(rb"(\d{10}) (\d{5}) ([nf])",b[x:x+30*n+100])[:n]
    offsets=sorted((int(o),i) for i,(o,g,f) in enumerate(entries) if f==b"n")
    return {i:b[o:(offsets[k+1][0] if k+1<len(offsets) else x)] for k,(o,i) in enumerate(offsets)}
with tempfile.TemporaryDirectory() as tmp:
    d=pathlib.Path(tmp); classes=d/"classes";classes.mkdir()
    im=Image.new("RGB",(16,10));im.putdata([(x*15,y*20,(x+y)*8) for y in range(10) for x in range(16)])
    rep=Image.new("RGB",(16,10));rep.putdata([(255-x*15,240-y*20,(x+y)*7) for y in range(10) for x in range(16)])
    rep.save(d/"replacement.png");Image.new("RGB",(2,2)).save(d/"wrong.png");Image.new("RGBA",(16,10),(1,2,3,127)).save(d/"alpha.png")
    c=canvas.Canvas(str(d/"original.pdf"),pagesize=(400,400),pageCompression=1)
    c.setFont("Helvetica",14);c.drawString(30,350,"Original text (sample)")
    c.drawImage(ImageReader(im),30,100,100,70);c.setFont("Times-Roman",12);c.drawString(35,230,"Keep this object")
    c.showPage();c.drawString(30,350,"Preserve second page");c.save()
    original_digest=hashlib.sha256((d/"original.pdf").read_bytes()).digest()
    c=canvas.Canvas(str(d/"shared.pdf"),pagesize=(400,400));c.drawImage(ImageReader(im),30,100,100,70);c.drawImage(ImageReader(im),200,100,100,70);c.save()
    c=canvas.Canvas(str(d/"rotated.pdf"),pagesize=(400,400));c.setPageRotation(90);c.drawString(30,100,"Rotated");c.save()
    writer=PdfWriter(clone_from=d/"original.pdf");writer._root_object[NameObject("/AA")]=TextStringObject("Not executable; refusal marker")
    with open(d/"active-marker.pdf","wb") as f:writer.write(f)
    spec=importlib.util.spec_from_file_location("qa",ROOT/"tools/qa/generate-epub-pdf-fixtures.py");legacy=importlib.util.module_from_spec(spec);spec.loader.exec_module(legacy)
    (d/"legacy.pdf").write_bytes(legacy.pdf())
    run(JAVA/"javac","-d",classes,SRC/"EpubPng.java",SRC/"PdfContentEditor.java",SRC/"ModernPdfPreflight.java",ROOT/"host-test/PdfContentEditorHost.java")
    print(run(JAVA/"java","-cp",classes,"PdfContentEditorHost",d).strip())
    original=PdfReader(d/"original.pdf");edited=PdfReader(d/"edited.pdf");cold=PdfReader(d/"reedited.pdf")
    assert hashlib.sha256((d/"original.pdf").read_bytes()).digest()==original_digest
    assert len(edited.pages)==2 and edited.pages[0].extract_text().splitlines()==["Changed text (safe)","Keep this object"]
    assert cold.pages[0].extract_text().splitlines()==["Reopened and edited","Keep this object"]
    assert original.pages[1].extract_text()==edited.pages[1].extract_text()==cold.pages[1].extract_text()
    assert edited.pages[0].images[0].image.convert("RGB").tobytes()==rep.tobytes()
    before,after=object_chunks(d/"original.pdf"),object_chunks(d/"edited.pdf")
    assert before.keys()==after.keys();changed={k for k in before if before[k]!=after[k]}
    assert changed=={original.pages[0]["/Contents"].indirect_reference.idnum,original.pages[0]["/Resources"]["/XObject"].raw_get(next(iter(original.pages[0]["/Resources"]["/XObject"]))).idnum},changed
    for name in ("original","edited"):
        run("pdftoppm","-r","72","-png",d/(name+".pdf"),d/name)
    first_old=Image.open(d/"original-1.png").convert("RGB")
    first_new=Image.open(d/"edited-1.png").convert("RGB")
    assert ImageChops.difference(first_old,first_new).getbbox()
    assert first_new.getpixel((40,270))==(255,255,255) # old image area now blank
    assert first_new.getpixel((180,230))!=(255,255,255) # new actual image region
    assert ImageChops.difference(Image.open(d/"original-2.png").convert("RGB"),Image.open(d/"edited-2.png").convert("RGB")).getbbox() is None
    print("Independent pypdf text, PNG pixels, exact selected-object-only rewrite and Poppler unchanged-page rendering passed.")
