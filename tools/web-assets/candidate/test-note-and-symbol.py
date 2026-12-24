
# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
from playwright.sync_api import sync_playwright,expect
from zipfile import ZipFile
from io import BytesIO
from lxml import etree as E
import sys,base64,mimetypes,copy
ASSET,BROWSER,INPUT,OUT=map(lambda x:Path(x).resolve(),sys.argv[1:]);OUT.mkdir(parents=True,exist_ok=True);W='http://schemas.openxmlformats.org/wordprocessingml/2006/main';q=lambda t:'{'+W+'}'+t;ns={'w':W};buf=BytesIO()
with ZipFile(INPUT) as a,ZipFile(buf,'w') as b:
 for item in a.infolist():
  raw=a.read(item.filename)
  if item.filename=='word/footnotes.xml':
   x=E.fromstring(raw);n=copy.deepcopy(x.xpath('//w:footnote[@w:id="1"]',namespaces=ns)[0]);n.set(q('id'),'2');n.xpath('.//w:t',namespaces=ns)[0].text='KEEP-SECOND-NOTE';x.append(n);raw=E.tostring(x)
  elif item.filename=='word/document.xml':
   x=E.fromstring(raw);ref=x.xpath('//w:footnoteReference[@w:id="1"]',namespaces=ns)[0];r=E.SubElement(ref.getparent().getparent(),q('r'));E.SubElement(r,q('footnoteReference'),{q('id'):'2'});r=E.SubElement(ref.getparent().getparent(),q('r'));E.SubElement(r,q('sym'),{q('font'):'Wingdings',q('char'):'F0FC'});raw=E.tostring(x)
  b.writestr(item,raw)
original=buf.getvalue();(OUT/'two-notes-wingdings.docx').write_bytes(original);doc=original;origin='https://appassets.androidplatform.net';blocked=[];errors=[];CSP="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; worker-src 'none'; media-src 'none'"
with sync_playwright() as p:
 b=p.chromium.launch(executable_path=str(BROWSER),headless=True,args=['--no-sandbox','--disable-dev-shm-usage']);ctx=b.new_context(service_workers='block',viewport={'width':390,'height':660},is_mobile=True,has_touch=True)
 def route(r):
  u=r.request.url;headers={'Content-Security-Policy':CSP,'X-Content-Type-Options':'nosniff','Cache-Control':'no-store'}
  if u==origin+'/document/current.docx':r.fulfill(status=200,body=doc,headers=headers,content_type='application/vnd.openxmlformats-officedocument.wordprocessingml.document');return
  prefix=origin+'/assets/docx/'
  if u.startswith(prefix):
   path=ASSET/u[len(prefix):];
   if path.is_file():r.fulfill(status=200,body=path.read_bytes(),headers=headers,content_type=mimetypes.guess_type(path)[0] or 'application/octet-stream');return
  blocked.append(u);r.fulfill(status=403,body='')
 ctx.route('**/*',route);ctx.add_init_script('window.events=[];window.AndroidDocChannel={postMessage:s=>events.push(JSON.parse(s))};Object.defineProperty(window,"localStorage",{get(){throw Error("storage disabled")}});');page=ctx.new_page();page.on('pageerror',lambda e: errors.append(str(e)));page.goto(origin+'/assets/docx/index.html');page.evaluate(f"OfficeDoc.open('{origin}/document/current.docx')");expect(page.locator('.docxedit-note').filter(has_text='FOOTNOTE-PRESERVE').first).to_be_visible();expect(page.locator('.docxedit-note').filter(has_text='KEEP-SECOND-NOTE').first).to_be_visible();page.wait_for_function("[...document.fonts].some(f=>f.family.includes('MaterialDings')&&f.status==='loaded')",timeout=15000);print('Wingdings local MaterialDings font loaded');
 def save(name):
  page.evaluate("OfficeDoc.save('30000000-0000-0000-0000-000000000003')");out=base64.b64decode([x for x in page.evaluate('events') if x['type']=='saveBase64'][-1]['base64']);(OUT/name).write_bytes(out);return out
 assert save('no-op.docx')==original
 para=page.locator('.docxedit-doc p').filter(has_text='EDIT-ME-001').first;para.click();page.keyboard.press('Home');page.keyboard.press('Shift+End');page.keyboard.insert_text('BODY EDIT العربية');body=save('body-edited.docx');a=ZipFile(BytesIO(original));z=ZipFile(BytesIO(body));assert a.read('word/footnotes.xml')==z.read('word/footnotes.xml');assert E.fromstring(z.read('word/document.xml')).xpath('//w:sym[@w:font="Wingdings"]',namespaces=ns);print('Body-only edit leaves both notes exact bytes and symbol retained')
 doc=body;page.evaluate(f"OfficeDoc.open('{origin}/document/current.docx')");note=page.locator('.docxedit-note').filter(has_text='FOOTNOTE-PRESERVE').first;note.click();page.keyboard.press('Home');page.keyboard.press('Shift+End');page.keyboard.insert_text('NOTE EDIT العربية');out=save('first-note-edited.docx');n=ZipFile(BytesIO(out));parse=lambda z:E.fromstring(z.read('word/footnotes.xml'));one=lambda z,id:parse(z).xpath(f'//w:footnote[@w:id="{id}"]',namespaces=ns)[0];assert ''.join(one(n,1).itertext())=='NOTE EDIT العربية';assert E.tostring(one(a,2),method='c14n')==E.tostring(one(n,2),method='c14n');assert E.fromstring(n.read('word/document.xml')).xpath('//w:sym[@w:font="Wingdings"]',namespaces=ns);print('Actual first-note edit preserved untouched second note XML, no leading marker space corruption')
 doc=out;page.evaluate(f"OfficeDoc.open('{origin}/document/current.docx')");expect(page.locator('.docxedit-note').filter(has_text='NOTE EDIT العربية').first).to_be_visible();assert not blocked and not errors,(blocked,errors);page.screenshot(path=str(OUT/'note-edited.png'));print('Reopen correct, zero off-origin requests and page errors');ctx.close();b.close()
