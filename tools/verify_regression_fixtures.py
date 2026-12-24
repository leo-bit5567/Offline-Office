#!/usr/bin/env python3
"""Independent structural/readback checks for generated fixtures (no source binaries)."""
import argparse, re
from pathlib import Path
from zipfile import ZipFile, ZIP_STORED
from io import BytesIO
from lxml import etree
from pptx import Presentation
from docx import Document
from openpyxl import load_workbook

def read(path):
    with ZipFile(path) as z:
        assert z.testzip() is None
        return {n:z.read(n) for n in z.namelist()}

def parts_equal_except(a,b,expected):
    a=read(a);b=read(b)
    assert a.keys()==b.keys()
    assert {k for k in a if a[k]!=b[k]}==set(expected)
    return a,b

def textmask(raw):
    return re.sub(rb'(<(?:[\w.-]+:)?t(?:\s[^<>]*)?>)[^<>]*(</(?:[\w.-]+:)?t\s*>)',rb'\1#TEXT#\2',raw)

def verify(root):
    p=root/"app/src/test/resources"
    for src,dst,changed in [
        ("adversarial.pptx","multi-edited.pptx",["ppt/slides/slide1.xml","ppt/slides/slide4.xml"]),
        ("adversarial.pptx","table-edited.pptx",["ppt/slides/slide2.xml"]),
        ("deck-rich-original.pptx","deck-rich-edited.pptx",["ppt/slides/slide1.xml"]),
        ("deck-reordered-original.pptx","deck-reordered-edited.pptx",["ppt/slides/slide4.xml"]),
        ("notes/fixtures/notes-reordered.pptx","notes/edited.pptx",["ppt/notesSlides/notesSlide4.xml"])
    ]:
        a,b=parts_equal_except(p/src,p/dst,changed)
        for n in changed: assert textmask(a[n])==textmask(b[n]),n
        assert len(Presentation(p/src).slides)==len(Presentation(p/dst).slides)==8
    for name in ["adversarial.pptx","deck-reordered-original.pptx"]:
        a=read(p/name); s=a["ppt/slides/slide4.xml"].decode()
        assert s.count("<a:t>Mixed العربية &amp; English</a:t>")==2
        for anchor in ['<a:t> Linked</a:t>','<a:t>4</a:t>','<a:off x="457200"','id="7" name="TextBox 6"',"PRESERVE-SLIDE-04"]:assert anchor in s,anchor
        assert len([n for n in a if n.startswith("ppt/embeddings/")])==1
        assert "<workbook" in read(BytesIO(next(v for n,v in a.items() if n.startswith("ppt/embeddings/"))))["xl/workbook.xml"].decode()
        pres=etree.fromstring(a["ppt/presentation.xml"])
        assert pres.xpath('//*[local-name()="sldId"]/@id')[0]=="259"
    for name,expected in [("merged-table.pptx","gridSpan"),("multirun-table.pptx","neighbor")]:
        s=read(p/name)["ppt/slides/slide3.xml"].decode()
        assert "Arabic العربية" in s and expected in s
    notes=read(p/"notes/fixtures/notes-reordered.pptx")
    n=notes["ppt/notesSlides/notesSlide4.xml"].decode()
    for anchor in ["<a:r><d:t>","<d:t>Mixed","</d:t></a:r>",'<a:t>Mixed note العربية &amp; English</a:t>','b="1"',"LINK-NEIGHBOR","FOREIGN-T","<a:t>4</a:t>",'type="sldNum"','sz="quarter"']:assert anchor in n,anchor
    assert b"https://example.invalid/never" in notes["ppt/notesSlides/_rels/notesSlide4.xml.rels"]
    assert b"../notesSlides/notesSlide1.xml" in notes["ppt/slides/_rels/slide1.xml.rels"]
    a,b=parts_equal_except(p/"complex.docx",p/"complex-edited.docx",["word/document.xml"])
    assert "word/comments.xml" in a and "word/footnotes.xml" in a and b"INSERT-PRESERVE" in a["word/document.xml"]
    assert len(Document(p/"complex.docx").tables)==len(Document(p/"complex-edited.docx").tables)==1
    a,b=parts_equal_except(p/"complex.xlsx",p/"complex-edited.xlsx",["xl/worksheets/sheet1.xml"])
    assert b'sqref="H2:H8"' in a["xl/worksheets/sheet1.xml"] and b"BenchmarkRange" in a["xl/workbook.xml"]
    for path in [p/"complex.xlsx",p/"complex-edited.xlsx"]:
        w=load_workbook(path,data_only=False);assert w["Data"]["D2"].value=="=B2*C2";assert len(w.sheetnames)==2
        assert "BenchmarkRange" in w.defined_names and len(w["Data"]._charts)==1
    for ext in ["odt","ods"]:
        a,b=parts_equal_except(p/f"odf/fixtures/fixture.{ext}",p/f"odf/edited.{ext}",["content.xml"])
        with ZipFile(p/f"odf/fixtures/fixture.{ext}") as z:assert z.infolist()[0].filename=="mimetype" and z.infolist()[0].compress_type==ZIP_STORED
        assert b"<draw:frame" in a["content.xml"] and b"Pictures/fixture.png" in a["content.xml"]
    with ZipFile(p/"book.epub") as z:
        assert z.infolist()[0].filename=="mimetype" and z.infolist()[0].compress_type==ZIP_STORED
        assert {"OEBPS/one.xhtml","OEBPS/two.xhtml","OEBPS/chart.png","OEBPS/style.css"}.issubset(z.namelist())
        assert "EPUB-EDIT-ME-001" in z.read("OEBPS/one.xhtml").decode() and "اللغة العربية — اختبار" in z.read("OEBPS/one.xhtml").decode()
    qa=root/"qa/standard-junit/app/src/main/assets/office-rich.docx"
    assert len(Document(qa).tables)==1
    ns={"w":"http://schemas.openxmlformats.org/wordprocessingml/2006/main"}
    q=etree.fromstring(read(qa)["word/document.xml"])
    keyed=q.xpath("//w:color[translate(@w:val,'abcdef','ABCDEF')='D000A0']",namespaces=ns)
    if len(keyed)!=1 or keyed[0].getparent().tag!="{"+ns["w"]+"}rPr" or keyed[0].getparent().getparent().tag!="{"+ns["w"]+"}r":
        raise ValueError("Synthetic QA marker color must be unique in a text run")
    colored=keyed[0].getparent().getparent()
    if "".join(colored.xpath(".//w:t/text()",namespaces=ns))!="EDIT-ME-001: replace this sentence.":
        raise ValueError("Synthetic QA marker color bound to wrong text")
    print("PASS: edited-pair exact part changes, PPTX lexical and relationship guards, notes/table adversaries, DOCX revisions/comment/footnote, XLSX formulas/chart/validation/name, ODF image/mimetype, EPUB baseline, QA DOCX")

if __name__=="__main__":
    arg=argparse.ArgumentParser();arg.add_argument("--root",type=Path,required=True)
    verify(arg.parse_args().root.resolve())
