
# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
from playwright.sync_api import sync_playwright,expect
from zipfile import ZipFile
from docx import Document
from openpyxl import load_workbook
from lxml import etree as E
import sys,base64,mimetypes,hashlib
ROOT=Path(sys.argv[1]).resolve();BROWSER=Path(sys.argv[2]).resolve();F=Path(sys.argv[3]).resolve();OUT=Path(sys.argv[4]).resolve();OUT.mkdir(parents=True,exist_ok=True)
ORIGIN='https://appassets.androidplatform.net';CSP="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; worker-src 'none'; media-src 'none'";MIX='Arabic العربية 123 English & <نص> 😀';
with sync_playwright() as p:
 b=p.chromium.launch(executable_path=str(BROWSER),headless=True,args=['--no-sandbox','--disable-dev-shm-usage']);
 for ext,folder,filename in [('docx','docx','complex.docx'),('xlsx','sheet','complex.xlsx'),('odt','odt','fixture.odt'),('ods','ods','fixture.ods')]:
  inp=F/filename;doc=inp.read_bytes();ctx=b.new_context(service_workers='block',viewport={'width':390,'height':660},is_mobile=True,has_touch=True);blocked=[];errors=[];requests=[]
  def route(r):
   u=r.request.url;requests.append(u);headers={'Content-Security-Policy':CSP,'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}
   if u==f'{ORIGIN}/document/current.{ext}':headers['Content-Length']=str(len(doc));r.fulfill(status=200,body=doc,headers=headers,content_type='application/octet-stream');return
   prefix=f'{ORIGIN}/assets/{folder}/'
   if u.startswith(prefix):
    path=ROOT/folder/u[len(prefix):];
    if path.is_file():r.fulfill(status=200,body=path.read_bytes(),headers=headers,content_type=mimetypes.guess_type(path)[0] or 'application/octet-stream');return
   blocked.append(u);r.fulfill(status=403,body='')
  ctx.route('**/*',route);ctx.add_init_script('Object.defineProperty(window,"localStorage",{get(){throw Error("storage disabled")}}); window.events=[]; window.AndroidDocChannel={postMessage:s=>events.push(JSON.parse(s))};');page=ctx.new_page();page.on('pageerror',lambda e:errors.append(str(e)));page.goto(f'{ORIGIN}/assets/{folder}/index.html');page.evaluate(f"OfficeDoc.open('{ORIGIN}/document/current.{ext}')")
  if ext=='docx':
   para=page.locator('.docxedit-doc td p').first;para.click();page.keyboard.press('Home');page.keyboard.press('Shift+End');page.keyboard.insert_text(MIX)
  elif ext=='odt':
   para=page.locator('.docxedit-doc p').filter(has_text='مرحبا بالعالم').first;para.click();page.keyboard.press('Home');page.keyboard.press('Shift+End');page.keyboard.insert_text(MIX)
  else:
   # Use a blank/ordinary cell away from existing formulas, to preserve formula graph.
   addr='B3' if ext=='ods' else 'G10';cell=page.get_by_role('textbox',name=addr,exact=True);cell.click();cell.fill(MIX);cell.press('Enter')
  page.wait_for_function("events.some(x=>x.type==='dirty')");page.evaluate("OfficeDoc.save('30000000-0000-0000-0000-000000000003')");out=base64.b64decode([x for x in page.evaluate('events') if x['type']=='saveBase64'][-1]['base64']);outp=OUT/f'edited.{ext}';outp.write_bytes(out);a=ZipFile(inp);z=ZipFile(outp);assert set(a.namelist()).issubset(z.namelist());print(ext,'changed existing', [n for n in a.namelist() if a.read(n)!=z.read(n)],'added',set(z.namelist())-set(a.namelist()));assert all(a.read(n)==z.read(n) for n in a.namelist() if '/media/' in n or n.startswith('Pictures/'))
  if ext=='docx':
   d=Document(outp);assert MIX in '\n'.join(c.text for t in d.tables for r in t.rows for c in r.cells);assert a.read('word/footnotes.xml')==z.read('word/footnotes.xml');assert a.read('word/comments.xml')==z.read('word/comments.xml');assert len(d.tables)==len(Document(inp).tables);print('DOCX mixed table Arabic & emoji, unchanged notes/comments, tables/media retained')
  elif ext=='xlsx':
   w=load_workbook(outp);orig=load_workbook(inp);assert w.active['G10'].value==MIX;assert w.sheetnames==orig.sheetnames;assert len(w.active._charts)==len(orig.active._charts);assert w.active.freeze_panes==orig.active.freeze_panes;assert w.active.auto_filter.ref==orig.active.auto_filter.ref;assert len(w.active.data_validations.dataValidation)==len(orig.active.data_validations.dataValidation);assert len(w.active.conditional_formatting)==len(orig.active.conditional_formatting);assert set(w.defined_names)==set(orig.defined_names);forms=lambda x:{(s.title,c.coordinate):c.value for s in x for row in s for c in row if c.data_type=='f'};assert forms(w)==forms(orig);print('XLSX mixed text, formula graph/validation/conditional/chart/filter/freeze/defined names retained')
  else:
   x=E.fromstring(z.read('content.xml'));assert MIX in ''.join(x.itertext()),repr(''.join(x.itertext()));assert a.read('styles.xml')==z.read('styles.xml');assert len(x.xpath('//*[local-name()="image"]'))==1;print(ext,'mixed Arabic Unicode, image ref and styles retained')
  doc=out;page.evaluate(f"OfficeDoc.open('{ORIGIN}/document/current.{ext}')");
  if ext=='docx':assert MIX in page.locator('.docxedit-doc td').first.inner_text()
  elif ext=='odt':assert MIX in page.locator('.docxedit-doc').first.inner_text()
  else:assert page.get_by_role('textbox',name=addr,exact=True).input_value()==MIX
  assert not blocked and not errors,(blocked,errors);print(ext,'reopened with exact mixed text; local-only',len(requests));ctx.close()
 b.close()
