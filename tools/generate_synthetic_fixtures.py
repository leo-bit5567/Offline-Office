"""Synthetic, non-sensitive benchmark fixtures. Run from any path with the listed Python libraries."""

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
from zipfile import ZipFile, ZIP_STORED, ZIP_DEFLATED
from io import BytesIO
from PIL import Image, ImageDraw
from docx import Document
from docx.shared import Inches
from openpyxl import Workbook
from openpyxl.chart import BarChart, Reference
from pptx import Presentation
from pptx.util import Inches as PptInches
from reportlab.pdfgen import canvas
from reportlab.lib.utils import ImageReader
from pypdf import PdfReader
from lxml import etree
import csv, hashlib, json
p=Path(__file__).parent/'fixtures'; p.mkdir(exist_ok=True)
img=Image.new('RGB',(800,480),'white'); draw=ImageDraw.Draw(img)
for i in range(10): draw.rectangle((30+i*75,50,80+i*75,430-i*30), fill=(20+i*15,90,160))
draw.text((40,10),'Synthetic chart: preserve this image',fill='black')
mem=BytesIO(); img.save(mem,'PNG'); pic=mem.getvalue()
# Word: test rich text, table, Arabic, image, explicit page break.
d=Document(); d.add_heading('Fidelity fixture — Office suite',0); d.add_paragraph('EDIT-ME-001: replace this sentence.'); q=d.add_paragraph(); q.add_run('Bold').bold=True; q.add_run(' italic').italic=True
q=d.add_paragraph('العربية — اختبار اتجاه النص والأرقام 123')
# Explicit right-to-left marker for the Arabic paragraph.
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
bidi=OxmlElement('w:bidi'); bidi.set(qn('w:val'),'1');q._p.get_or_add_pPr().append(bidi)
t=d.add_table(rows=3,cols=3); t.style='Table Grid';
for i,row in enumerate(t.rows):
 for j,cell in enumerate(row.cells): cell.text=f'Cell {i+1},{j+1}'
d.add_picture(BytesIO(pic),width=Inches(4.5)); d.add_page_break(); d.add_heading('Second page',1); d.add_paragraph('PRESERVE-002');d.save(p/'office-rich.docx')
# Sheet: deterministic formula checks, freeze pane, chart.
w=Workbook();s=w.active;s.title='Data';s.append(['Index','Quantity','Unit price','Amount']);
for i in range(1,1001): s.append([i,i,3,f'=B{i+1}*C{i+1}'])
s['F1']='Total';s['F2']='=SUM(D2:D1001)';s['F3']='=SUM(B2:B1001)';s.freeze_panes='B2';s.auto_filter.ref='A1:D1001';s.column_dimensions['A'].width=14;s.column_dimensions['D'].width=18
c=BarChart();c.title='First ten rows';c.add_data(Reference(s,min_col=4,min_row=1,max_row=11),titles_from_data=True); c.set_categories(Reference(s,min_col=1,min_row=2,max_row=11));s.add_chart(c,'H2');w.save(p/'office-formulas.xlsx')
# Slides: labels, images, speaker notes.
r=Presentation();
for i in range(1,9):
 slide=r.slides.add_slide(r.slide_layouts[5]);slide.shapes.title.text=f'Fixture slide {i}';box=slide.shapes.add_textbox(PptInches(.5),PptInches(1.3),PptInches(4.0),PptInches(1.2));box.text_frame.text=f'PRESERVE-SLIDE-{i:02}';slide.shapes.add_picture(BytesIO(pic),PptInches(5),PptInches(1.6),width=PptInches(4.2));slide.notes_slide.notes_text_frame.text=f'NOTE-{i:02}: preserve this speaker note.'
r.save(p/'office-slides.pptx')
# Text-based PDF with an embedded image and a fillable form.
c=canvas.Canvas(str(p/'pdf-text-form.pdf')); c.setTitle('Synthetic content editing fixture');c.setFont('Helvetica',18);c.drawString(72,745,'PDF-EDIT-ME-001');c.setFont('Helvetica',11);c.drawString(72,715,'The original paragraph and image should remain unless deliberately edited.');c.drawImage(ImageReader(BytesIO(pic)),72,420,360,216);c.acroForm.textfield(name='fixture_name',tooltip='Fixture form',x=72,y=350,width=220,height=26,value='ORIGINAL');c.showPage();c.drawString(72,720,'PRESERVE-SECOND-PAGE');c.save()
# Image-only scanned PDF; no selectable text, 12 pages.
c=canvas.Canvas(str(p/'pdf-image-only.pdf'))
for i in range(12):
 page=Image.new('RGB',(1240,1754),'white');dr=ImageDraw.Draw(page);dr.text((90,80),f'Synthetic scan page {i+1}',fill='black')
 for j in range(40):dr.line((90,150+j*33,1040-(j%5)*60,150+j*33),fill=(45,45,45),width=4)
 c.drawImage(ImageReader(page),0,0,width=595,height=842);c.showPage()
c.save()
# EPUB 3 reflowable with two chapters, image and nav.
files={'META-INF/container.xml':'''<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>''','OEBPS/content.opf':'''<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">urn:uuid:af5cb3a1-c4d2-48f0-aa87-3310032c1a8e</dc:identifier><dc:title>Fixture Book</dc:title><dc:language>en</dc:language><meta property="dcterms:modified">2026-12-23T00:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="c1" href="one.xhtml" media-type="application/xhtml+xml"/><item id="c2" href="two.xhtml" media-type="application/xhtml+xml"/><item id="img" href="chart.png" media-type="image/png"/><item id="css" href="style.css" media-type="text/css"/></manifest><spine><itemref idref="c1"/><itemref idref="c2"/></spine></package>''','OEBPS/nav.xhtml':'''<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><h1>Contents</h1><ol><li><a href="one.xhtml">One</a></li><li><a href="two.xhtml">Two</a></li></ol></nav></body></html>''','OEBPS/one.xhtml':'''<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="en"><head><title>One</title><link rel="stylesheet" href="style.css"/></head><body><h1>Chapter one</h1><p>EPUB-EDIT-ME-001</p><p dir="rtl" xml:lang="ar">اللغة العربية — اختبار</p><img src="chart.png" alt="Synthetic chart"/></body></html>''','OEBPS/two.xhtml':'''<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="en"><head><title>Two</title><link rel="stylesheet" href="style.css"/></head><body><h1>Chapter two</h1><p>PRESERVE-CHAPTER-TWO</p></body></html>''','OEBPS/style.css':'body { margin: 1em; } h1 { color: #234678; } img { max-width: 100%; }','OEBPS/chart.png':pic}
with ZipFile(p/'book.epub','w') as z:
 z.writestr('mimetype','application/epub+zip',compress_type=ZIP_STORED)
 for name,data in files.items(): z.writestr(name,data,compress_type=ZIP_DEFLATED)
with (p/'large-text.txt').open('w',encoding='utf-8',newline='\n') as f:
 for i in range(80000): f.write(f'Line {i:06}: benchmark deterministic text. العربية 123. preserve EOF marker.\n')
 f.write('END-OF-FILE-PRESERVE\n')
(p/'markdown.md').write_text('# Preview fixture\n\n**bold** and *italic*.\n\n| key | value |\n|---|---|\n| status | EDIT-ME |\n\n```json\n{"fixture": true}\n```\n',encoding='utf-8')
# Check readable package structures, not visual or app benchmarks.
Document(p/'office-rich.docx'); assert len(Document(p/'office-rich.docx').tables)==1
from openpyxl import load_workbook
ws=load_workbook(p/'office-formulas.xlsx',data_only=False).active;assert ws['F2'].value=='=SUM(D2:D1001)' and ws.freeze_panes=='B2'
assert len(Presentation(p/'office-slides.pptx').slides)==8
assert len(PdfReader(p/'pdf-text-form.pdf').pages)==2
assert PdfReader(p/'pdf-text-form.pdf').get_fields()['fixture_name']['/V']=='ORIGINAL'
assert len(PdfReader(p/'pdf-image-only.pdf').pages)==12
with ZipFile(p/'book.epub') as z:
 assert z.testzip() is None and z.infolist()[0].filename=='mimetype' and z.read('mimetype')==b'application/epub+zip'
 for name in z.namelist():
  if name.endswith(('.xml','.xhtml','.opf')): etree.fromstring(z.read(name))
assert (p/'large-text.txt').read_text(encoding='utf-8').endswith('END-OF-FILE-PRESERVE\n')
manifest={a.name:{'bytes':a.stat().st_size,'sha256':hashlib.sha256(a.read_bytes()).hexdigest()} for a in sorted(p.iterdir())}
(Path(__file__).parent/'fixture-manifest.json').write_text(json.dumps(manifest,indent=2)+'\n')
print(json.dumps(manifest,indent=2))
