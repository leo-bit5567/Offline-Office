
# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
from playwright.sync_api import sync_playwright
from io import BytesIO
from zipfile import ZipFile
from openpyxl import load_workbook
import mimetypes,os,sys
asset=Path(sys.argv[1]).resolve();browser=Path(sys.argv[2]).resolve();fixture=Path(sys.argv[3]).read_bytes();prefix='https://appassets.androidplatform.net/assets/sheet/';doc='https://appassets.androidplatform.net/document/current.xlsx'
def add_part(name,bytes):
 b=BytesIO()
 with ZipFile(BytesIO(fixture)) as src, ZipFile(b,'w') as dst:
  for f in src.infolist():dst.writestr(f,src.read(f.filename))
  dst.writestr(name,bytes)
 return b.getvalue()
w=load_workbook(BytesIO(fixture));s=w.active;s['E2']='External link';s['E2'].hyperlink='https://example.invalid/never-load';s['E3']='<img src=https://example.invalid/x onerror=alert(1)>';s['E4']='=WEBSERVICE("https://example.invalid/data")';buf=BytesIO();w.save(buf);malicious=buf.getvalue()
current=fixture; violations=[]
with sync_playwright() as p:
 b=p.chromium.launch(executable_path=str(browser),headless=True,args=['--no-sandbox','--disable-dev-shm-usage']);c=b.new_context(service_workers='block',accept_downloads=True)
 def route(r):
  u=r.request.url
  if u==doc:r.fulfill(status=200,body=current,content_type='application/vnd.openxmlformats-officedocument.spreadsheetml.sheet');return
  if u.startswith(prefix):
   path=asset/u[len(prefix):];
   if path.is_file():r.fulfill(status=200,body=path.read_bytes(),content_type=mimetypes.guess_type(path)[0] or 'application/octet-stream');return
  violations.append(u);r.abort()
 c.route('**/*',route);c.add_init_script('Object.defineProperty(window,"localStorage",{get(){throw Error("storage disabled")}}); window.alert=()=>{throw Error("unexpected active script")};window.externalOpened=false;window.open=()=>{window.externalOpened=true;throw Error("unexpected link navigation")};')
 page=c.new_page();page.goto(prefix+'index.html');page.wait_for_function('window.OfficeDoc');page.evaluate(f"OfficeDoc.open('{doc}')")
 with page.expect_download() as di:page.evaluate('OfficeDoc.save()')
 print('browser fallback filename',di.value.suggested_filename);assert di.value.suggested_filename=='edited-document.xlsx'
 for bad in ['https://example.invalid/document/current.xlsx','https://appassets.androidplatform.net/other.xlsx']:
  assert page.evaluate('(url)=>OfficeDoc.open(url).then(()=>false,()=>true)',bad),bad
 print('rejects external origin and wrong local path')
 for name,data in [('oversized archive',b'x'*(2*1024*1024+1)),('malformed archive',b'not a zip'),('macro VBA part',add_part('xl/vbaProject.bin',b'not real VBA')),('Power Query part',add_part('customXml/item1.xml',b'<DataMashup>dummy</DataMashup>')),('external connection',add_part('xl/connections.xml',b'<connections/>')),('external link part',add_part('xl/externalLinks/externalLink1.xml',b'<externalLink/>'))]:
  current=data;assert page.evaluate('(url)=>OfficeDoc.open(url).then(()=>false,()=>true)',doc),name;print('rejects',name)
 current=malicious;page.evaluate(f"OfficeDoc.open('{doc}')");page.get_by_role('textbox',name='E2',exact=True).click();page.get_by_role('textbox',name='E3',exact=True).click();print('literal cell text',page.get_by_role('textbox',name='E3',exact=True).input_value());assert not page.evaluate('window.externalOpened');assert not violations,violations
 page.wait_for_timeout(200);assert not violations;print('PASS: no off-origin requests; blocked localStorage; browser fallback works; malformed/active/oversized packages rejected.');b.close()
