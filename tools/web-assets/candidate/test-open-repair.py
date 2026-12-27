"""Real pinned editor entry path and WebView-like read failures. Synthetic files only."""
import base64,mimetypes,sys
from pathlib import Path
from io import BytesIO
from zipfile import ZipFile
from docx import Document
from openpyxl import Workbook,load_workbook
from playwright.sync_api import sync_playwright
ROOT,CHROME=map(Path,sys.argv[1:3])
O='https://appassets.androidplatform.net';CAP=2*1024*1024;CHUNK=96*1024
CSP="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; worker-src 'none'; media-src 'none'"
D=Document();D.add_paragraph('Original text');q=BytesIO();D.save(q);docx=q.getvalue()
W=Workbook();W.active['A1']='Original';W.active['B2']=3;W.active['C2']='=B2*4';q=BytesIO();W.save(q);xlsx=q.getvalue()
UID='10000000-0000-0000-0000-000000000001';SID='20000000-0000-0000-0000-000000000002'
def exercise(browser,kind,original):
    folder='docx' if kind=='docx' else 'sheet';url=O+'/document/current.'+kind
    document=original;deny=False;blocked=[];errors=[]
    ctx=browser.new_context(service_workers='block',viewport={'width':390,'height':660},is_mobile=True,has_touch=True)
    def route(r):
        u=r.request.url;h={'Content-Security-Policy':CSP,'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}
        if u==url:
            if deny:r.fulfill(status=403,body='');return
            h['Content-Length']=str(len(document));r.fulfill(status=200,body=document,headers=h,content_type='application/octet-stream');return
        pre=O+'/assets/'+folder+'/'
        if u.startswith(pre):
            f=ROOT/folder/u[len(pre):]
            if f.is_file():r.fulfill(status=200,body=f.read_bytes(),headers=h,content_type=mimetypes.guess_type(f)[0] or 'application/octet-stream');return
        blocked.append((u,r.request.resource_type));r.fulfill(status=403,body='')
    ctx.route('**/*',route);ctx.add_init_script('window.events=[];window.AndroidDocChannel={postMessage:s=>events.push(JSON.parse(s))};Object.defineProperty(window,"localStorage",{get(){throw Error("storage disabled")}})')
    page=ctx.new_page();page.on('pageerror',lambda e:errors.append(str(e)));page.goto(O+'/assets/'+folder+'/index.html')
    assert page.evaluate('OfficeDoc.bindNative()')
    def open_normal():page.evaluate('([url,cap])=>OfficeDoc.open(url,cap)',[url,CAP])
    def save():
        page.evaluate("(id)=>OfficeDoc.save(id)",SID)
        return base64.b64decode(next(x['base64'] for x in reversed(page.evaluate('events')) if x['type']=='saveBase64' and x.get('requestId')==SID))
    open_normal();assert save()==original
    # Android intercepted fetch can lack a streaming body. Retain bounded exact
    # read by the immutable Content-Length via the normal ArrayBuffer API.
    page.evaluate("()=>{window.originalFetch=window.fetch;window.fetch=async(...args)=>{const r=await originalFetch(...args);Object.defineProperty(r,'body',{value:null});return r}}")
    open_normal();assert save()==original
    page.evaluate("()=>{window.fetch=window.originalFetch}")
    document=b'not a zip'
    reason=page.evaluate('([url,cap])=>OfficeDoc.open(url,cap).then(()=>null,e=>OfficeDoc.openFailureCode(e))',[url,CAP]);assert reason=='OPEN_ZIP',reason
    assert not page.evaluate("events.some(e=>e.type==='error')"),'untagged startup failure must not mask tagged promise'
    document=original;deny=True
    # The exact upstream local editor does not receive bytes through this
    # failing route. Native uses a new nonce and feeds one validated chunk at
    # a time; the existing openBytes path still validates the full package.
    reason=page.evaluate('([url,cap])=>OfficeDoc.open(url,cap).then(()=>null,e=>OfficeDoc.openFailureCode(e))',[url,CAP]);assert reason=='OPEN_FETCH',reason
    assert not page.evaluate("events.some(e=>e.type==='error')")
    assert page.evaluate('([id,n,cap])=>OfficeDoc.openStart(id,n,cap)',[UID,len(original),CAP])
    for i,off in enumerate(range(0,len(original),CHUNK)):
        assert page.evaluate('([id,index,b])=>OfficeDoc.openChunk(id,index,b)',[UID,i,base64.b64encode(original[off:off+CHUNK]).decode()])
    assert page.evaluate('([id,n])=>OfficeDoc.openEnd(id,n)',[UID,(len(original)+CHUNK-1)//CHUNK])
    page.wait_for_function('(id)=>events.some(e=>e.type==="opened"&&e.token===id)',arg=UID)
    assert save()==original
    if kind=='docx':
        p=page.locator('.docxedit-doc p').filter(has_text='Original text').first
        p.click();page.keyboard.press('Home');page.keyboard.press('Shift+End');page.keyboard.insert_text('Edited العربية')
    else:
        target=page.locator('.sheetedit-fxref');target.fill('B2');target.press('Enter')
        page.locator('.sheetedit-fxinput').fill('21');page.get_by_role('button',name='Apply',exact=True).tap()
    saved=save();assert saved!=original
    with ZipFile(BytesIO(original)) as a,ZipFile(BytesIO(saved)) as z:assert set(a.namelist()).issubset(z.namelist())
    if kind=='docx':assert Document(BytesIO(saved)).paragraphs[0].text=='Edited العربية'
    else:
        assert load_workbook(BytesIO(saved)).active['B2'].value==21
        assert load_workbook(BytesIO(saved),data_only=True).active['C2'].value==84
    document=saved;deny=False;open_normal()
    assert page.locator('.docxedit-doc' if kind=='docx' else '.sheetedit-grid').first.bounding_box()
    assert not blocked and not errors,(blocked,errors)
    print(kind,'normal open + intercepted no-stream bounded read + fixed ZIP refusal + actual exact native fallback + edit/save/independent verify/reopen PASS',flush=True)
    ctx.close()
with sync_playwright() as p:
    b=p.chromium.launch(executable_path=str(CHROME),headless=True,args=['--no-sandbox','--disable-dev-shm-usage'])
    exercise(b,'docx',docx);exercise(b,'xlsx',xlsx);b.close()
