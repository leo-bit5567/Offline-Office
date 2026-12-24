#!/usr/bin/env python3
"""Synthetic output checked independently from instrumentation; no user documents."""
import hashlib,sys
from pathlib import Path
from zipfile import ZipFile
from docx import Document
from lxml import etree

if not __debug__:
    raise RuntimeError("Synthetic DOCX verifier requires active assertions")

TARGET="EDIT-ME-001: replace this sentence."
TOKEN="QAJUNITINSERT2026"

NS={"w":"http://schemas.openxmlformats.org/wordprocessingml/2006/main"}
W="{"+NS["w"]+"}"

def keyed_text(raw,expected):
    root=etree.fromstring(raw);runs=set();parts=[]
    for c in root.xpath("//w:color[translate(@w:val,'abcdef','ABCDEF')='D000A0']",namespaces=NS):
        props=c.getparent();run=props.getparent();para=run.getparent();body=para.getparent()
        if (props.tag,run.tag,para.tag,body.tag)!=(W+"rPr",W+"r",W+"p",W+"body") or "".join(para.xpath(".//w:t/text()",namespaces=NS))!=expected or run in runs:
            raise AssertionError("Synthetic color key outside unique target text")
        runs.add(run);part="".join(run.xpath(".//w:t/text()",namespaces=NS))
        if not part:raise AssertionError("Empty synthetic color-key run")
        parts.append(part)
    return "".join(parts)

def intended_paragraph(original,edited):
    p0=[p.text for p in original.paragraphs]
    p1=[p.text for p in edited.paragraphs]
    assert len(p0)==len(p1), "Synthetic paragraph count changed"
    assert p0.count(TARGET)==1, "Synthetic original marker paragraph not unique"
    assert all(TOKEN not in p for p in p0), "Synthetic original already contains inserted token"
    assert sum(p.count(TOKEN) for p in p1)==1, "Expected exactly one inserted token in body paragraphs"
    target=p0.index(TARGET)
    for i,(before,after) in enumerate(zip(p0,p1)):
        if i==target:
            assert after.count(TOKEN)==1, "Intended marker paragraph missing unique insertion"
            assert after.replace(TOKEN,"",1)==before, "Intended marker paragraph changed beyond token insertion"
        else:
            assert after==before, "Unrelated synthetic paragraph changed"

def verify(original,edited):
    assert original.stat().st_size<=2*1024*1024 and edited.stat().st_size<=2*1024*1024
    with ZipFile(original) as a,ZipFile(edited) as b:
        assert a.testzip() is None and b.testzip() is None
        # Fixed synthetic fixture only: the exact editor exports preserve every
        # package member except the primary document XML for this text insertion.
        an,bn=a.namelist(),b.namelist()
        if len(set(an))!=len(an) or len(set(bn))!=len(bn) or set(an)!=set(bn):
            raise AssertionError("Synthetic package inventory changed")
        if any(a.read(n)!=b.read(n) for n in an if n!="word/document.xml"):
            raise AssertionError("Unrelated synthetic package part changed")
        images=[n for n in a.namelist() if n.startswith("word/media/")]
        assert images and all(a.read(n)==b.read(n) for n in images)
        for z in (a,b):
            xml=z.read("word/document.xml")
            assert b"<!DOCTYPE" not in xml
            etree.fromstring(xml)
    d0=Document(original);d1=Document(edited)
    assert len(d0.tables)==len(d1.tables)==1
    assert len(d1.tables[0].rows)==3 and len(d1.tables[0].columns)==3
    for i in range(3):
        for j in range(3):assert d0.tables[0].cell(i,j).text==d1.tables[0].cell(i,j).text
    intended_paragraph(d0,d1)
    target=[p.text for p in d0.paragraphs].index(TARGET)
    with ZipFile(original) as a,ZipFile(edited) as b:
        c0=keyed_text(a.read("word/document.xml"),TARGET)
        c1=keyed_text(b.read("word/document.xml"),d1.paragraphs[target].text)
    if (not c0 and c1) or (c0 and (c0!=TARGET or c1!=d1.paragraphs[target].text)):
        raise AssertionError("Synthetic marker and insertion must retain exact unique color key")
    p0="\n".join(p.text for p in d0.paragraphs)
    p1="\n".join(p.text for p in d1.paragraphs)
    assert "QAJUNITINSERT2026" not in p0 and "QAJUNITINSERT2026" in p1
    assert "العربية" in p1 and "PRESERVE-002" in p1
    assert any(r.bold for p in d1.paragraphs for r in p.runs)
    assert any(r.italic for p in d1.paragraphs for r in p.runs)
    print("Independent synthetic DOCX export: PASS")
if __name__=="__main__":verify(Path(sys.argv[1]),Path(sys.argv[2]))
