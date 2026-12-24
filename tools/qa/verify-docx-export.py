#!/usr/bin/env python3
"""Synthetic output checked independently from instrumentation; no user documents."""

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

import hashlib,sys
from pathlib import Path
from zipfile import ZipFile
from docx import Document
from lxml import etree

def verify(original,edited):
    assert original.stat().st_size<=2*1024*1024 and edited.stat().st_size<=2*1024*1024
    with ZipFile(original) as a,ZipFile(edited) as b:
        assert a.testzip() is None and b.testzip() is None
        assert set(a.namelist())<=set(b.namelist())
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
    p0="\n".join(p.text for p in d0.paragraphs)
    p1="\n".join(p.text for p in d1.paragraphs)
    assert "QAJUNITINSERT2026" not in p0 and "QAJUNITINSERT2026" in p1
    assert "العربية" in p1 and "PRESERVE-002" in p1
    assert any(r.bold for p in d1.paragraphs for r in p.runs)
    assert any(r.italic for p in d1.paragraphs for r in p.runs)
    print("Independent synthetic DOCX export: PASS")
if __name__=="__main__":verify(Path(sys.argv[1]),Path(sys.argv[2]))
