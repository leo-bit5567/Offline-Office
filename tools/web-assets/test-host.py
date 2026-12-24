
# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
from playwright.sync_api import sync_playwright
from zipfile import ZipFile
from docx import Document
from openpyxl import load_workbook
from lxml import etree
import mimetypes,base64,sys,hashlib
R=Path(sys.argv[1]).resolve();B=Path(sys.argv[2]).resolve();OUT=Path(sys.argv[3]).resolve();OUT.mkdir(parents=True,exist_ok=True);F=Path(sys.argv[4]).resolve();origin='https://appassets.androidplatform.net';CSP="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; worker-src 'none'; media-src 'none'"
with sync_playwright() as p:
 b=p.chromium.launch(executable_path=str(B),headless=True,args=['--no-sandbox','--disable-dev-shm-usage']);
 for ext,folder,filename in [('docx','docx','office-rich.docx'),('xlsx','sheet','office-formulas.xlsx'),('odt','odt','fixture.odt'),('ods','ods','fixture.ods')]:
  doc=(F/filename).read_bytes();original=doc;ctx=b.new_context(service_workers='block',viewport={'width':390,'height':660},is_mobile=True,has_touch=True);blocked=[];errors=[];requests=[];sel='.docxedit-doc' if ext in ('docx','odt') else '.sheetedit-grid'
  def route(r):
   u=r.request.url;requests.append(u);headers={'Content-Security-Policy':CSP,'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}
   if u==f'{origin}/document/current.{ext}':headers['Content-Length']=str(len(doc));r.fulfill(status=200,body=doc,headers=headers,content_type='application/octet-stream');return
   prefix=f'{origin}/assets/{folder}/'
   if u.startswith(prefix):
    path=R/folder/u[len(prefix):];
    if path.is_file():r.fulfill(status=200,body=path.read_bytes(),headers=headers,content_type=mimetypes.guess_type(path)[0] or 'application/octet-stream');return
   blocked.append(u);r.fulfill(status=403,body='')
  ctx.route('**/*',route);ctx.add_init_script('Object.defineProperty(window,"localStorage",{get(){throw Error("storage disabled")}}); window.events=[]; window.AndroidDocChannel={postMessage:s=>events.push(JSON.parse(s))};');page=ctx.new_page();page.on('pageerror',lambda e:errors.append(str(e)));page.goto(f'{origin}/assets/{folder}/index.html');page.evaluate(f"OfficeDoc.open('{origin}/document/current.{ext}')");assert page.locator(sel).first.bounding_box();page.evaluate("OfficeDoc.save('10000000-0000-0000-0000-000000000001')");assert base64.b64decode([x for x in page.evaluate('events') if x['type']=='saveBase64'][-1]['base64'])==doc
  if ext in ('docx','odt'):
   para=page.locator('.docxedit-doc p').filter(has_text='EDIT-ME-001').first;para.click();page.keyboard.press('Home');page.keyboard.press('Shift+End');page.keyboard.insert_text('REBUILT Arabic حفظ & test')
  else:
   cell=page.get_by_role('textbox',name='B2',exact=True);cell.click();cell.fill('10');cell.press('Enter')
  assert page.evaluate("events.some(x=>x.type==='dirty')");page.evaluate("OfficeDoc.snapshot('20000000-0000-0000-0000-000000000002')");page.evaluate("OfficeDoc.save('30000000-0000-0000-0000-000000000003')");ev=page.evaluate('events');out=base64.b64decode([x for x in ev if x['type']=='saveBase64'][-1]['base64']);snap=base64.b64decode([x for x in ev if x['type']=='snapshot'][-1]['base64']);assert out!=doc;outpath=OUT/f'edited.{ext}';outpath.write_bytes(out);(OUT/f'snapshot.{ext}').write_bytes(snap)
  with ZipFile(outpath) as z,ZipFile(F/filename) as a,ZipFile(OUT/f'snapshot.{ext}') as sn:
   assert set(z.namelist())==set(a.namelist())==set(sn.namelist());assert all(z.read(n)==sn.read(n) for n in z.namelist());assert all(z.read(n)==a.read(n) for n in a.namelist() if '/media/' in n or n.startswith('Pictures/'));print(ext,'snapshot/Save members same; changed', [n for n in a.namelist() if a.read(n)!=z.read(n)])
   if ext=='odt':assert 'REBUILT Arabic حفظ & test' in ''.join(etree.fromstring(z.read('content.xml')).itertext())
   if ext=='ods':root=etree.fromstring(z.read('content.xml'));assert root.xpath('//*[local-name()="table-cell"]')[4].get('{urn:oasis:names:tc:opendocument:xmlns:office:1.0}value')=='10';assert root.xpath('//*[local-name()="table-cell"]')[5].get('{urn:oasis:names:tc:opendocument:xmlns:office:1.0}value')=='30'
  if ext=='docx':assert any('REBUILT Arabic حفظ & test' in x.text for x in Document(outpath).paragraphs)
  if ext=='xlsx':w=load_workbook(outpath);assert w.active['B2'].value==10;assert load_workbook(outpath,data_only=True).active['D2'].value==30;assert len(w.active._charts)==1
  doc=out;page.evaluate(f"OfficeDoc.open('{origin}/document/current.{ext}')");assert page.locator(sel).first.bounding_box();assert not blocked and not errors,(blocked,errors);page.screenshot(path=str(OUT/f'{ext}.png'));print(ext,'positive actual edit/save/noop/reopen, independent format check, network local only',len(requests));ctx.close()
 b.close()
