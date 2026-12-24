
# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
from io import BytesIO
from playwright.sync_api import sync_playwright
import mimetypes,sys
BASE=Path(sys.argv[1]).resolve();BROWSER=Path(sys.argv[2]).resolve();FIX=Path(sys.argv[3]).resolve();ORIGIN='https://appassets.androidplatform.net';CSP="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; child-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; worker-src 'none'; media-src 'none'"
def mutate(ext,changes={},add={},first_compressed=False):
 out=BytesIO();z=ZipFile(FIX/f'fixture.{ext}')
 with ZipFile(out,'w') as w:
  for info in z.infolist():
   b=z.read(info.filename);b=changes.get(info.filename,lambda x:x)(b);w.writestr(info,b,compress_type=ZIP_DEFLATED if first_compressed and info.filename=='mimetype' else info.compress_type)
  for n,b in add.items():w.writestr(n,b)
 return out.getvalue()
with sync_playwright() as p:
 b=p.chromium.launch(executable_path=str(BROWSER),headless=True,args=['--no-sandbox','--disable-dev-shm-usage'])
 for ext in ['odt','ods']:
  module=BASE/ext;doc=b'';ctx=b.new_context(service_workers='block',viewport={'width':390,'height':660},is_mobile=True,has_touch=True);blocked=[]
  def route(r):
   u=r.request.url;headers={'Content-Security-Policy':CSP,'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}
   if u==f'{ORIGIN}/document/current.{ext}':headers['Content-Length']=str(len(doc));r.fulfill(status=200,body=doc,headers=headers,content_type='application/octet-stream');return
   prefix=f'{ORIGIN}/assets/{ext}/'
   if u.startswith(prefix):
    path=module/u[len(prefix):]
    if path.is_file():r.fulfill(status=200,body=path.read_bytes(),headers=headers,content_type=mimetypes.guess_type(path)[0] or 'application/octet-stream');return
   blocked.append(u);r.fulfill(status=403,body='')
  ctx.route('**/*',route);ctx.add_init_script('window.events=[]; window.AndroidDocChannel={postMessage:s=>events.push(JSON.parse(s))};');page=ctx.new_page();page.goto(f'{ORIGIN}/assets/{ext}/index.html');page.wait_for_function("typeof OfficeDoc==='object'")
  tests={'oversized':b'x'*(2*1024*1024+1),'malformed':b'not a zip','DTD':mutate(ext,{'content.xml':lambda x:b'<!DOCTYPE office:document-content [<!ENTITY x SYSTEM "file:///no">]>'+x}),'external image':mutate(ext,{'content.xml':lambda x:x.replace(b'Pictures/fixture.png',b'https://example.invalid/never')}),'script':mutate(ext,add={'Scripts/evil.js':b'no'}),'case-colliding':mutate(ext,add={'Content.xml':b'<x/>'}),'mimetype compressed':mutate(ext,first_compressed=True),'wrong MIME':mutate(ext,{'mimetype':lambda x:b'application/zip'}),'encrypted':mutate(ext,{'META-INF/manifest.xml':lambda x:x.replace(b'</manifest:manifest>',b'<manifest:encryption-data/></manifest:manifest>')})}
  if ext=='ods':tests['external formula']=mutate(ext,{'content.xml':lambda x:x.replace(b'of:=[.A2]*[.B2]',b'of:=WEBSERVICE(&quot;https://example.invalid/no&quot;)')})
  for name,doc in tests.items():
   ok=page.evaluate(f"OfficeDoc.open('{ORIGIN}/document/current.{ext}').then(()=>true).catch(()=>false)");assert not ok,(ext,name);print(ext,'REJECTED',name)
  if ext=='ods':
   doc=mutate(ext,{'content.xml':lambda x:x.replace(b'<draw:frame',b'<text:p><draw:frame').replace(b'</draw:frame>',b'</draw:frame></text:p>')});assert page.evaluate(f"OfficeDoc.open('{ORIGIN}/document/current.ods').then(()=>true).catch(()=>false)");cell=page.get_by_role('textbox',name='B2',exact=True);cell.click();cell.fill('10');cell.press('Enter');page.wait_for_function("events.some(x=>x.type==='dirty')");ok=page.evaluate("OfficeDoc.save('30000000-0000-0000-0000-000000000003').then(()=>true).catch(()=>false)");assert not ok;assert not page.evaluate("events.some(x=>x.type==='saveBase64')");print(ext,'REJECTED export dropping nested image reference')
  assert not blocked;ctx.close()
 b.close()
