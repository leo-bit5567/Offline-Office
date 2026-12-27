"""Near-8 MiB actual local DOCX/XLSX edit/snapshot/save/reopen over acked chunks.
Requires the generated candidate assets and reviewed Chromium; only synthetic docs."""
import base64, hashlib, io, mimetypes, random, sys
from pathlib import Path
from zipfile import ZipFile
from PIL import Image
from docx import Document
from docx.shared import Inches
from openpyxl import Workbook, load_workbook
from openpyxl.drawing.image import Image as SheetImage
from playwright.sync_api import sync_playwright
DOCX,SHEET,CHROME,OUT=map(Path,sys.argv[1:5]);OUT.mkdir(parents=True,exist_ok=True)
ORIGIN='https://appassets.androidplatform.net';CAP=8*1024*1024;SMALL=2*1024*1024;CHUNK=96*1024
CSP="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; child-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; worker-src 'none'; media-src 'none'"
# High entropy real PNG, ~7.8 MiB compressed. Small display dimensions are intentional.
image=Image.frombytes('RGB',(1600,1700),random.Random(172).randbytes(1600*1700*3));png=io.BytesIO();image.save(png,format='PNG');pixels=png.getvalue();image.close()
doc=Document();doc.add_paragraph('Original text');doc.add_picture(io.BytesIO(pixels),width=Inches(1));buf=io.BytesIO();doc.save(buf);docx=buf.getvalue()
wb=Workbook();a=wb.active;a['A1']='Original';a['B2']=3;im=SheetImage(io.BytesIO(pixels));im.width=100;im.height=100;a.add_image(im,'J10');buf=io.BytesIO();wb.save(buf);xlsx=buf.getvalue()
for kind,original in [('docx',docx),('xlsx',xlsx)]:
    assert 7.5*1024*1024<len(original)<=CAP,(kind,len(original));(OUT/f'original.{kind}').write_bytes(original)
    with ZipFile(io.BytesIO(original)) as z: assert sum(i.file_size for i in z.infolist())<24*1024*1024

def run(browser,kind,asset,original):
    document=original;errors=[];blocked=[];folder='docx' if kind=='docx' else 'sheet'
    ctx=browser.new_context(service_workers='block',viewport={'width':590,'height':700},is_mobile=True,has_touch=True)
    def route(r):
        u=r.request.url;headers={'Content-Security-Policy':CSP,'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}
        if u==f'{ORIGIN}/document/current.{kind}':
            headers['Content-Length']=str(len(document));r.fulfill(status=200,body=document,headers=headers,content_type='application/octet-stream');return
        prefix=f'{ORIGIN}/assets/{folder}/'
        if u.startswith(prefix):
            f=asset/u.removeprefix(prefix)
            if f.is_file():r.fulfill(status=200,body=f.read_bytes(),headers=headers,content_type=mimetypes.guess_type(f)[0] or 'application/octet-stream');return
        blocked.append(u);r.fulfill(status=403,body='')
    ctx.route('**/*',route)
    # Emulate native one-outstanding-message and exact length/id/sequence ack.
    ctx.add_init_script('''window.transfers={};window.receive=null;window.inflight=false;window.maxWire=0;
      window.AndroidDocChannel={onmessage:null,postMessage(raw){const m=JSON.parse(raw);if(!m.type.startsWith('transfer'))return;
        if(inflight)throw Error('chunk queued before ack');inflight=true;maxWire=Math.max(maxWire,raw.length);if(raw.length>132096)throw Error('wire too large');let seq;
        if(m.type==='transferStart'){if(receive||m.size<1||m.size>8*1024*1024)throw Error('bad start');receive={id:m.requestId,bytes:new Uint8Array(m.size),off:0,seq:0,operation:m.operation};seq=-1;}
        else {if(!receive||receive.id!==m.requestId)throw Error('wrong transfer');
          if(m.type==='transferChunk'){if(m.index!==receive.seq)throw Error('bad sequence');const b=Uint8Array.from(atob(m.base64),c=>c.charCodeAt(0));if(b.length!==Math.min(96*1024,receive.bytes.length-receive.off))throw Error('bad chunk');receive.bytes.set(b,receive.off);receive.off+=b.length;seq=receive.seq++;}
          else {if(m.count!==receive.seq||receive.off!==receive.bytes.length)throw Error('bad finish');seq=m.count;transfers[receive.operation]=receive.bytes;receive=null;}}
        queueMicrotask(()=>{inflight=false;this.onmessage({data:m.requestId+':'+seq})});
      }};Object.defineProperty(window,'localStorage',{get(){throw Error('storage disabled')}});''')
    page=ctx.new_page();page.on('pageerror',lambda e:errors.append(str(e)));page.goto(f'{ORIGIN}/assets/{folder}/index.html')
    url=f'{ORIGIN}/document/current.{kind}'
    assert page.evaluate('''([url,cap])=>OfficeDoc.open(url,cap).then(()=>false,()=>true)''',[url,SMALL]),'low-memory limit bypassed'
    page.evaluate('''([url,cap])=>OfficeDoc.open(url,cap)''',[url,CAP])
    def export(op,ident):
        page.evaluate('''([op,id])=>OfficeDoc[op](id,true)''',[op,ident]);name='snapshot' if op=='snapshot' else 'save'
        n=page.evaluate('(name)=>transfers[name].length',name)
        # Test extraction in chunks; production native owns one final byte array.
        chunks=[base64.b64decode(page.evaluate('''([name,i])=>{let s='';for(const v of transfers[name].subarray(i,i+96*1024))s+=String.fromCharCode(v);return btoa(s)}''',[name,i])) for i in range(0,n,CHUNK)]
        page.evaluate('(name)=>{delete transfers[name]}',name)
        return b''.join(chunks)
    sid='20000000-0000-0000-0000-000000000002';vid='30000000-0000-0000-0000-000000000003'
    assert export('save',vid)==original,'no-op must be exact'
    if kind=='docx':
        p=page.locator('.docxedit-doc p').filter(has_text='Original text').first;p.click();page.keyboard.press('Home');page.keyboard.press('Shift+End');page.keyboard.insert_text('Edited العربية')
    else:
        target=page.locator('.sheetedit-fxref');target.fill('B2');target.press('Enter');page.locator('.sheetedit-fxinput').fill('17');page.get_by_role('button',name='Apply',exact=True).tap()
    snap=export('snapshot',sid);saved=export('save',vid)
    for candidate in (snap,saved):
        assert 7.5*1024*1024<len(candidate)<=CAP
        with ZipFile(io.BytesIO(original)) as a,ZipFile(io.BytesIO(candidate)) as b:
            media=[n for n in a.namelist() if '/media/' in n];assert media and all(a.read(n)==b.read(n) for n in media)
        if kind=='docx':assert any('Edited العربية' in p.text for p in Document(io.BytesIO(candidate)).paragraphs)
        else:assert load_workbook(io.BytesIO(candidate)).active['B2'].value==17
    document=saved;page.evaluate('''([url,cap])=>OfficeDoc.open(url,cap)''',[url,CAP]);(OUT/f'edited.{kind}').write_bytes(saved)
    with ZipFile(io.BytesIO(snap)) as a,ZipFile(io.BytesIO(saved)) as b: assert set(a.namelist())==set(b.namelist()) and all(a.read(n)==b.read(n) for n in a.namelist())
    assert not blocked and not errors,(blocked,errors)
    print(f'{kind}: {len(original)} input, {len(saved)} edited, max wire {page.evaluate("maxWire")} chars; real edit, independent media+content verification, snapshot, save, reopen, low-RAM refusal PASS',flush=True);ctx.close()
with sync_playwright() as pw:
    b=pw.chromium.launch(executable_path=str(CHROME),headless=True,args=['--no-sandbox','--disable-dev-shm-usage'])
    for kind,asset,data in [('docx',DOCX,docx),('xlsx',SHEET,xlsx)]:run(b,kind,asset,data)
    b.close()
