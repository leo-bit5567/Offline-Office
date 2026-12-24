
# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
from playwright.sync_api import sync_playwright
from io import BytesIO
from zipfile import ZipFile
from lxml import etree as E
import os,mimetypes,sys
assetdir=Path(sys.argv[1]).resolve();browser=Path(sys.argv[2]).resolve();fixture=Path(sys.argv[3]).read_bytes(); prefix='https://appassets.androidplatform.net/assets/docx/'; doc='https://appassets.androidplatform.net/document/current.docx'
W='http://schemas.openxmlformats.org/wordprocessingml/2006/main';R='http://schemas.openxmlformats.org/officeDocument/2006/relationships'; P='http://schemas.openxmlformats.org/package/2006/relationships';A='http://schemas.openxmlformats.org/drawingml/2006/main'
buf=BytesIO()
with ZipFile(BytesIO(fixture)) as src, ZipFile(buf,'w') as dst:
 for f in src.infolist():
  data=src.read(f.filename)
  if f.filename=='word/document.xml':
   x=E.fromstring(data);p=x.find('.//{%s}p'%W);h=E.SubElement(p,'{%s}hyperlink'%W,{'{%s}id'%R:'rIdMaliciousLink'});r=E.SubElement(h,'{%s}r'%W);E.SubElement(r,'{%s}t'%W).text='External link'; blip=x.find('.//{%s}blip'%A);blip.attrib.pop('{%s}embed'%R,None);blip.set('{%s}link'%R,'rIdMaliciousImage');data=E.tostring(x)
  if f.filename=='word/_rels/document.xml.rels':
   x=E.fromstring(data);E.SubElement(x,'{%s}Relationship'%P,Id='rIdMaliciousLink',Type=R+'/hyperlink',Target='javascript:alert(123)',TargetMode='External');E.SubElement(x,'{%s}Relationship'%P,Id='rIdMaliciousImage',Type=R+'/image',Target='https://example.invalid/never-load.png',TargetMode='External');data=E.tostring(x)
  dst.writestr(f,data)
malicious=buf.getvalue(); current=fixture; violations=[]
with sync_playwright() as p:
 b=p.chromium.launch(executable_path=str(browser),headless=True,args=['--no-sandbox','--disable-dev-shm-usage']);c=b.new_context(service_workers='block',accept_downloads=True)
 def route(r):
  u=r.request.url
  if u==doc:r.fulfill(status=200,body=current,content_type='application/vnd.openxmlformats-officedocument.wordprocessingml.document');return
  if u.startswith(prefix):
   path=assetdir/u[len(prefix):];
   if path.is_file():r.fulfill(status=200,body=path.read_bytes(),content_type=mimetypes.guess_type(path)[0] or 'application/octet-stream');return
  violations.append(u);r.abort()
 c.route('**/*',route);c.add_init_script('Object.defineProperty(window,"localStorage",{get(){throw Error("storage disabled")}}); window.alert=()=>{throw Error("unexpected active script")};')
 page=c.new_page();page.goto(prefix+'index.html');page.wait_for_function('window.OfficeDoc');page.evaluate(f"OfficeDoc.open('{doc}')")
 with page.expect_download() as di:page.evaluate('OfficeDoc.save()')
 print('browser fallback filename',di.value.suggested_filename)
 assert di.value.suggested_filename=='edited-document.docx'
 for bad in ['https://example.invalid/document/current.docx','https://appassets.androidplatform.net/other.docx']:
  assert page.evaluate('(url)=>OfficeDoc.open(url).then(()=>false,()=>true)',bad),bad
 print('rejects external origin and wrong local path')
 current=b'x'*(2*1024*1024+1);assert page.evaluate('(url)=>OfficeDoc.open(url).then(()=>false,()=>true)',doc);print('rejects oversized document')
 current=b'not a zip';assert page.evaluate('(url)=>OfficeDoc.open(url).then(()=>false,()=>true)',doc);print('rejects malformed document')
 def bad_archive(change=None,extra=None):
  out=BytesIO()
  with ZipFile(BytesIO(fixture)) as a,ZipFile(out,'w') as b:
   for e in a.infolist():
    data=a.read(e.filename);b.writestr(e,change(data) if change and e.filename=='word/document.xml' else data)
   if extra:b.writestr(extra,b'unsupported')
  return out.getvalue()
 for label,current in [('case-collision',bad_archive(extra='Word/document.xml')),('active package',bad_archive(extra='word/vbaProject.bin')),('DTD/entity',bad_archive(change=lambda x:b'<!DOCTYPE w:document [<!ENTITY x SYSTEM "file:///no">]>'+x)),('unsafe path',bad_archive(extra='../escape.xml'))]:
  assert page.evaluate('(url)=>OfficeDoc.open(url).then(()=>false,()=>true)',doc),label;print('rejects',label)

 current=malicious;page.evaluate(f"OfficeDoc.open('{doc}')");links=page.locator('.docxedit-doc a').evaluate_all('(xs)=>xs.map(x=>[x.textContent,x.getAttribute("href")])');imgs=page.locator('.docxedit-doc img').evaluate_all('(xs)=>xs.map(x=>x.getAttribute("src"))');print('rendered imported link/image nodes',len(links),len(imgs))
 assert not any(h and h.startswith(('http','javascript:')) for _,h in links); assert not any(i and i.startswith('http') for i in imgs)
 assert not violations,violations;print('PASS: no off-origin requests; unsafe imported href/src absent; localStorage disabled; browser fallback works');b.close()
