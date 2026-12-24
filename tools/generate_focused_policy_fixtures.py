#!/usr/bin/env python3

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

# Synthetic fixtures only. Generate deliberately damaged exports to exercise fail-closed native gate.
from pathlib import Path
from zipfile import ZipFile
from lxml import etree as E
from openpyxl import load_workbook
from openpyxl.drawing.image import Image
from openpyxl.comments import Comment
from io import BytesIO
import shutil,sys
from generate_regression_fixtures import unpack,pack,normalized
from datetime import datetime
import argparse
parser=argparse.ArgumentParser();parser.add_argument('--root',type=Path,required=True);root=parser.parse_args().root.resolve()
source=root/'app/src/test/resources';r=source/'focused-office';r.mkdir(exist_ok=False)
(r/'fixtures').mkdir();out=r/'outputs';out.mkdir();media=r/'complex-media-fixture';media.mkdir()
for n in ('complex.docx','complex.xlsx'): shutil.copyfile(source/n,r/'fixtures'/n)
for n in ('fixture.odt','fixture.ods'): shutil.copyfile(source/'odf/fixtures'/n,r/'fixtures'/n)
w=load_workbook(r/'fixtures/complex.xlsx');s=w.active;pic=unpack(r/'fixtures/complex.docx')['word/media/image1.png'];s.add_image(Image(BytesIO(pic)),'K2');s['H2'].comment=Comment('Synthetic comment العربية','QA');s.merge_cells('M2:N3');s['M2']='Merged العربية';w.properties.created=datetime(2000,1,1);w.properties.modified=datetime(2000,1,1);tmp=BytesIO();w.save(tmp);pack(normalized(unpack(tmp)),media/'complex.xlsx')
cases=[('docx-image-reference-loss',r/'fixtures/complex.docx','word/document.xml','//*[local-name()="drawing"]'),('docx-table-loss',r/'fixtures/complex.docx','word/document.xml','//*[local-name()="tbl"]'),('xlsx-drawing-reference-loss',r/'fixtures/complex.xlsx','xl/worksheets/sheet1.xml','//*[local-name()="drawing"]'),('xlsx-chart-reference-loss',r/'fixtures/complex.xlsx','xl/drawings/drawing1.xml','//*[local-name()="graphicFrame"]'),('xlsx-merge-loss',media/'complex.xlsx','xl/worksheets/sheet1.xml','//*[local-name()="mergeCell"]'),('xlsx-comment-loss',media/'complex.xlsx','xl/comments/comment1.xml','//*[local-name()="comment"]')]
for label,file,part,xpath in cases:
 with ZipFile(file) as a,ZipFile(out/(label+file.suffix),'w') as b:
  for item in a.infolist():
   data=a.read(item.filename)
   if item.filename==part:
    x=E.fromstring(data);elems=x.xpath(xpath);assert elems,(label,xpath);elems[0].getparent().remove(elems[0]);data=E.tostring(x)
   b.writestr(item,data)
rel='word/_rels/document.xml.rels';doc='word/document.xml';R='http://schemas.openxmlformats.org/officeDocument/2006/relationships'
with ZipFile(r/'fixtures/complex.docx') as a,ZipFile(out/'docx-image-retarget.docx','w') as b:
 for item in a.infolist():
  data=a.read(item.filename)
  if item.filename==rel:
   x=E.fromstring(data);n=x.xpath('//*[local-name()="Relationship" and contains(@Type,"/image")]')[0];n.set('Target','../docProps/thumbnail.jpeg');data=E.tostring(x)
  b.writestr(item,data)
with ZipFile(r/'fixtures/complex.docx') as a,ZipFile(out/'docx-image-id-renumber.docx','w') as b:
 x=E.fromstring(a.read(rel));n=x.xpath('//*[local-name()="Relationship" and contains(@Type,"/image")]')[0];old=n.get('Id');new='rId999';assert not x.xpath('//*[@Id="rId999"]');n.set('Id',new);body=E.fromstring(a.read(doc));refs=body.xpath('//*[@r:embed=$old]',namespaces={'r':R},old=old);assert refs;[e.set('{'+R+'}embed',new)for e in refs]
 for item in a.infolist():b.writestr(item,E.tostring(x) if item.filename==rel else E.tostring(body) if item.filename==doc else a.read(item.filename))

# Normalize ZIP metadata after all negative control mutations; no browser output constructed here.
for f in sorted(out.iterdir()): pack(unpack(f),f)
print('Generated focused original and negative control fixtures; actual browser export fixtures intentionally absent.')
