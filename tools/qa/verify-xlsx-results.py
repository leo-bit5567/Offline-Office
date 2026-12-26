#!/usr/bin/env python3
"""Independent exact complex.xlsx output gate, separate from native FORMAT cases."""
import hashlib,io,sys,zipfile
from pathlib import Path
from openpyxl import load_workbook
from lxml import etree
SHA="1ffea810d46f27456c4dc90e4f84c23046bf5d353d8ada69c164c295fd0b419a"
SHEET="xl/worksheets/sheet1.xml"
S="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
NS={'s':S}
OLD="EDIT-XLSX-001";NEW="QA XLSX العربية 123"
PARTS={"[Content_Types].xml","_rels/.rels","docProps/app.xml","docProps/core.xml","xl/_rels/workbook.xml.rels","xl/charts/chart1.xml","xl/drawings/_rels/drawing1.xml.rels","xl/drawings/drawing1.xml","xl/styles.xml","xl/theme/theme1.xml","xl/workbook.xml","xl/worksheets/_rels/sheet1.xml.rels",SHEET,"xl/worksheets/sheet2.xml"}
def need(ok):
    if not ok:raise ValueError("Strict XLSX package proof refused")
def safe(path):
    need(path.is_file() and not path.is_symlink() and not any(p.is_symlink() for p in path.parents) and path.stat().st_nlink==1 and 0<path.stat().st_size<=2*1024*1024)
    return path.read_bytes()
def parts(blob):
    with zipfile.ZipFile(io.BytesIO(blob)) as z:
        info=z.infolist();need(len(info)==14 and {x.filename for x in info}==PARTS and all(not x.is_dir() and 0<x.file_size<=2*1024*1024 for x in info) and sum(x.file_size for x in info)<=8*1024*1024)
        need(z.testzip() is None)
        return {n:z.read(n) for n in PARTS}
def xml(data):
    need(b'<!DOCTYPE' not in data.upper() and b'<!ENTITY' not in data.upper() and b'\0' not in data)
    return etree.fromstring(data,etree.XMLParser(resolve_entities=False,no_network=True,remove_blank_text=True))
def cell(doc,ref):
    items=doc.xpath('//s:c[@r=$ref]',namespaces=NS,ref=ref);need(len(items)==1);return items[0]
def child(c,name):
    items=c.findall('{'+S+'}'+name);need(len(items)==1);return items[0]
def verify(before,after):
    need(hashlib.sha256(before).hexdigest()==SHA and before!=after)
    a,b=parts(before),parts(after)
    need(all(a[p]==b[p] for p in PARTS-{SHEET}))
    old,now=xml(a[SHEET]),xml(b[SHEET])
    old_b,new_b=cell(old,'B2'),cell(now,'B2')
    need(old_b.get('t','n')==new_b.get('t','n')=='n');old_b.attrib.pop('t',None);new_b.attrib.pop('t',None)
    need(child(old_b,'v').text=='1' and child(new_b,'v').text=='10');child(old_b,'v').text='10'
    old_f,new_f=cell(old,'F1'),cell(now,'F1')
    need(old_f.get('t')==new_f.get('t')=='inlineStr')
    t0,t1=child(child(old_f,'is'),'t'),child(child(new_f,'is'),'t')
    need(t0.text==OLD and t1.text==NEW);t0.text=NEW
    formulas={f'D{r}':(f'B{r}*C{r}',30 if r==2 else 3*(r-1)) for r in range(2,22)}
    formulas['G1']=('SUM(D2:D21)',657)
    for ref,(formula,cache) in formulas.items():
        c0,c1=cell(old,ref),cell(now,ref)
        need(child(c0,'f').text==child(c1,'f').text==formula and child(c0,'v').text in (None,'') and child(c1,'v').text==str(cache))
        child(c0,'v').text=str(cache)
    need(etree.tostring(old,method='c14n')==etree.tostring(now,method='c14n'))
    w0=load_workbook(io.BytesIO(before));w1=load_workbook(io.BytesIO(after));cached=load_workbook(io.BytesIO(after),data_only=True)
    need(w1.sheetnames==w0.sheetnames==['Data','Second'])
    for src in w0:
        got=w1[src.title];need((got.max_row,got.max_column)==(src.max_row,src.max_column))
        for row in src:
            for c in row:
                value={'B2':10,'F1':NEW}.get(c.coordinate,c.value) if src.title=='Data' else c.value
                need(got[c.coordinate].value==value and got[c.coordinate].style_id==c.style_id)
    sheet=w1['Data']
    need(sheet['B2'].data_type=='n' and all(cached['Data'][ref].value==cache for ref,(_,cache) in formulas.items()))
    need(sheet.freeze_panes=='B2' and sheet.auto_filter.ref=='A1:D21' and str(sheet.data_validations.dataValidation[0].sqref)=='H2:H8')
    need([str(x.sqref) for x in sheet.conditional_formatting]==['D2:D21'] and len(sheet._charts)==1)
    need(w1.defined_names['BenchmarkRange'].attr_text==w0.defined_names['BenchmarkRange'].attr_text and w1['Second']['A1'].value=='Keep this worksheet')
if __name__=='__main__':
    try:
        if len(sys.argv)!=3 or not __debug__:raise ValueError()
        src,out=map(lambda s:Path(s).absolute(),sys.argv[1:]);before=safe(src);after=safe(out)
        verify(before,after);need(safe(src)==before)
    except Exception:sys.exit("Independent XLSX package verification refused")
    print("Exact synthetic XLSX: 14 members, two actual edits, 21 cached formulas, unchanged unrelated parts and source verified")
