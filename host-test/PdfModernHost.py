#!/usr/bin/env python3
"""Host-only verification of modern xref/ObjStm sources and actual Java/JNI engine.
Provide JAVA_HOME, PDFIUM_LINUX (verified chromium/7999 extracted archive), HARFBUZZ (verified
12.3.2 extracted source). The host linker uses system HB for the unused legacy shaping
symbols; Android artifacts are built with the pinned HarfBuzz source using build-native.sh.
Requires PyMuPDF, ReportLab, Pillow, pypdf and Poppler on test host only.
"""
import hashlib, os, pathlib, subprocess, tempfile
import fitz
from PIL import Image, ImageChops
from pypdf import PdfReader
from reportlab.pdfgen import canvas
from reportlab.lib.utils import ImageReader

ROOT=pathlib.Path(__file__).resolve().parents[1]
JAVA=pathlib.Path(os.environ["JAVA_HOME"]).resolve()
PDFIUM=pathlib.Path(os.environ["PDFIUM_LINUX"]).resolve()
HB=pathlib.Path(os.environ["HARFBUZZ"]).resolve()
FONT=pathlib.Path(os.environ["PDF_TEST_FONT"])
SRC=ROOT/"app/src/main/java/org/example/officeshell"
def run(*a):return subprocess.check_output(tuple(map(str,a)),text=True)
with tempfile.TemporaryDirectory() as temp:
    d=pathlib.Path(temp);classes=d/"classes";classes.mkdir()
    source=Image.new("RGB",(16,10));source.putdata([(x*15,y*20,(x+y)*8) for y in range(10) for x in range(16)])
    replacement=Image.new("RGB",(16,10));replacement.putdata([(255-x*15,240-y*20,(x+y)*7) for y in range(10) for x in range(16)])
    assert source.tobytes()!=replacement.tobytes()
    source.save(d/"source.png");replacement.save(d/"replacement.png")
    c=canvas.Canvas(str(d/"first.pdf"),pagesize=(400,400),pageCompression=1)
    c.setFont("Helvetica",14);c.drawString(30,350,"Original text (sample)");c.drawImage(ImageReader(source),30,100,100,70)
    c.setFont("Times-Roman",12);c.drawString(35,230,"Keep this object");c.showPage();c.drawString(30,350,"Preserve second page");c.save()
    with fitz.open(d/"first.pdf") as f:f.save(d/"repacked.pdf",garbage=4,deflate=True,use_objstms=1)
    with fitz.open() as f:
        p=f.new_page(width=400,height=400);p.insert_font(fontname="Embedded",fontfile=str(FONT))
        p.insert_text((30,50),"Original text (sample)",fontname="Embedded",fontsize=14);p.insert_image(fitz.Rect(30,230,130,300),filename=d/"source.png")
        p.insert_text((35,175),"Keep this object",fontname="Embedded",fontsize=12)
        p=f.new_page(width=400,height=400);p.insert_text((30,50),"Preserve second page",fontsize=12)
        f.subset_fonts();f.save(d/"embedded.pdf",garbage=4,deflate=True,use_objstms=1)
    for name in ("repacked","embedded"):
        data=(d/(name+".pdf")).read_bytes();assert b"/Type/XRef" in data and b"/Type/ObjStm" in data
    run("g++","-std=c++17","-O1","-shared","-fPIC","-I",JAVA/"include","-I",JAVA/"include/linux","-I",PDFIUM/"include","-I",HB/"src",
        ROOT/"native/pdf/src/jni.cpp","-L",PDFIUM/"lib","-Wl,-rpath,"+str(PDFIUM/"lib"),"-lpdfium","-l:libharfbuzz.so.0","-o",d/"libofflinepdf.so")
    run(JAVA/"bin/javac","-d",classes,SRC/"EpubPng.java",SRC/"PdfContentEditor.java",SRC/"ModernPdfPreflight.java",SRC/"ModernPdfEditor.java",SRC/"pdf/NativePdf.java",ROOT/"host-test/PdfModernHost.java")
    print(run(JAVA/"bin/java","-Djava.library.path="+str(PDFIUM/"lib")+":"+str(d),"-cp",classes,"PdfModernHost",d).strip())
    for name in ("repacked","embedded"):
        old=PdfReader(d/(name+".pdf"));edited=PdfReader(d/(name+"-edited.pdf"));cold=PdfReader(d/(name+"-reedited.pdf"))
        assert len(edited.pages)==2 and edited.pages[0].extract_text().splitlines()==["Changed text (safe)","Keep this object"]
        assert cold.pages[0].extract_text().splitlines()==["Reopened and edited","Keep this object"]
        assert old.pages[1].extract_text()==edited.pages[1].extract_text()==cold.pages[1].extract_text()
        assert old.pages[0].images[0].image.convert("RGB").tobytes()==source.tobytes()
        assert edited.pages[0].images[0].image.convert("RGB").tobytes()==replacement.tobytes()
        for n in (name,name+"-edited"):run("pdftoppm","-r","72","-png",d/(n+".pdf"),d/n)
        assert ImageChops.difference(Image.open(d/(name+"-2.png")).convert("RGB"),Image.open(d/(name+"-edited-2.png")).convert("RGB")).getbbox() is None
        assert ImageChops.difference(Image.open(d/(name+"-1.png")).convert("RGB"),Image.open(d/(name+"-edited-1.png")).convert("RGB")).getbbox()
    print("Independent two-producer text/pixel/reopen/unchanged-page evidence PASS.")
