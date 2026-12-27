"""Actual isolated XLSX editor UI: navigation, touch Apply/Cancel, recovery and roundtrip."""
import base64, mimetypes, sys
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
from openpyxl import Workbook, load_workbook
from openpyxl.chart import BarChart, Reference
from playwright.sync_api import sync_playwright

ASSETS, CHROME = map(Path, sys.argv[1:3])
ORIGIN = 'https://appassets.androidplatform.net'
CSP = "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; worker-src 'none'; media-src 'none'"
wb=Workbook(); a=wb.active; a.title='Data'
a.append(['Index','Quantity','Price','Amount'])
for i in range(1,21): a.append([i,i,3,f'=B{i+1}*C{i+1}'])
a['F1']='Total';a['F2']='=SUM(D2:D21)'
a['O21']='Distant';a.freeze_panes='B2';a.auto_filter.ref='A1:D21'
a.column_dimensions['A'].width=14; a.column_dimensions['D'].width=18
ch=BarChart();ch.add_data(Reference(a,min_col=4,min_row=1,max_row=5),titles_from_data=True);a.add_chart(ch,'H2')
q=wb.create_sheet('Second');q['A1']='Second original';q['A2']='keep'
io=BytesIO();wb.save(io);original=io.getvalue()

def exercise(browser,width,height,rtl=False):
    document=original; errors=[]; blocked=[]
    ctx=browser.new_context(service_workers='block', viewport={'width':width,'height':height}, is_mobile=True,has_touch=True)
    def route(r):
        u=r.request.url; headers={'Content-Security-Policy':CSP,'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}
        if u==ORIGIN+'/document/current.xlsx':
            headers['Content-Length']=str(len(document));r.fulfill(status=200,body=document,headers=headers,content_type='application/octet-stream');return
        if u.startswith(ORIGIN+'/assets/sheet/'):
            p=ASSETS/'sheet'/u.removeprefix(ORIGIN+'/assets/sheet/')
            if p.is_file():
                r.fulfill(status=200,body=p.read_bytes(),headers=headers,content_type=mimetypes.guess_type(p)[0] or 'application/octet-stream');return
        blocked.append(u);r.fulfill(status=403,body='')
    ctx.route('**/*',route)
    ctx.add_init_script('window.events=[];window.AndroidDocChannel={postMessage:s=>events.push(JSON.parse(s))};Object.defineProperty(window,"localStorage",{get(){throw Error("storage disabled")}})')
    page=ctx.new_page(); page.on('pageerror',lambda e:errors.append(str(e)))
    page.goto(ORIGIN+'/assets/sheet/index.html')
    if rtl: page.evaluate("document.documentElement.dir='rtl'")
    page.evaluate(f"OfficeDoc.open('{ORIGIN}/document/current.xlsx')")
    def pick(ref,visible=True):
        target=page.locator('.sheetedit-fxref')
        target.fill(ref);target.press('Enter')
        # No locator scroll into view for the target cell: verify the Name box
        # actually focused a visible real cell above the sticky frozen region.
        state=page.evaluate('''() => {
          const e=document.activeElement,p=e?.closest('td[data-rc]'),g=e?.closest('.sheetedit-grid');
          if(!g||!p)return {role:e?.outerHTML?.slice(0,120)};
          const r=e.getBoundingClientRect(), b=g.getBoundingClientRect();
          const h=g.querySelector('th.corner')?.getBoundingClientRect(), f=g.querySelector('td[data-rc="1:1"]')?.getBoundingClientRect();
          return {name:e.getAttribute('aria-label'),left:r.left,top:r.top,right:r.right,bottom:r.bottom,
            grid:[b.left,b.top,b.right,b.bottom],frozen:f?[f.right,f.bottom]:null,header:h?.bottom,scroll:[g.scrollLeft,g.scrollTop]};
        }''')
        assert state.get('name')==ref,(ref,state)
        if visible:
            l,t,r,b=state['grid'];assert state['left']>=l-2 and state['right']<=r+2 and state['top']>=t-2 and state['bottom']<=b+2,(ref,state)
            if state.get('frozen') and ref[0]!='A':assert state['left']>=state['frozen'][0]-2,(ref,state)
            if state.get('frozen') and not ref.endswith('1'):assert state['top']>=state['frozen'][1]-2,(ref,state)
        return state
    def get(kind,ident):
        events=page.evaluate('events')
        return base64.b64decode(next(e['base64'] for e in reversed(events) if e['type']==kind and e.get('requestId')==ident))
    def save():
        ident='30000000-0000-0000-0000-000000000003';page.evaluate(f"OfficeDoc.save('{ident}')");return get('saveBase64',ident)
    assert save()==original,'no-op must be byte-exact'
    pick('B2')
    fx=page.locator('.sheetedit-fxinput')
    fx.fill('10')
    page.get_by_role('button',name='Apply',exact=True).tap()
    assert page.evaluate("events.some(e=>e.type==='dirty')")
    # Formula entry via touch action follows the editor's standard history,
    # recalculation and chart-update path.
    pick('D2')
    fx.fill('=B2*C2+1')
    page.get_by_role('button',name='Apply',exact=True).tap()
    pick('O21')
    # Overscanned B2 remains in some windows but must be revealed again.
    pick('B2')
    fx.fill('999')
    page.get_by_role('button',name='Cancel',exact=True).tap()
    # Name box can reach beyond the initially rendered/modelled extents.
    pick('AA65')
    fx.fill('=SUM(B2:B3)')
    page.get_by_role('button',name='Apply',exact=True).tap()
    prior=pick('AA65')['scroll']
    page.get_by_role('tab',name='Second',exact=True).tap()
    pick('A1')
    fx.fill('اختبار العربية 123')
    page.get_by_role('button',name='Apply',exact=True).tap()
    # Native focus leaving the WebView must not lose a pending formula input.
    pick('A2')
    fx.fill('Draft retained')
    fx.evaluate('(e)=>e.blur()')
    page.get_by_role('tab',name='Data',exact=True).tap()
    current=page.locator('.sheetedit-grid').first.evaluate('(e)=>[e.scrollLeft,e.scrollTop]')
    assert abs(current[0]-prior[0])<2 and abs(current[1]-prior[1])<2,(current,prior)
    sid='20000000-0000-0000-0000-000000000002';page.evaluate(f"OfficeDoc.snapshot('{sid}')")
    snap=get('snapshot',sid);out=save()
    with ZipFile(BytesIO(original)) as z0,ZipFile(BytesIO(out)) as z,ZipFile(BytesIO(snap)) as zs:
        assert set(z.namelist())==set(z0.namelist())==set(zs.namelist())
        assert all(z.read(n)==zs.read(n) for n in z.namelist())
        assert all(z.read(n)==z0.read(n) for n in z.namelist() if '/charts/' in n or '/drawings/' in n)
    w=load_workbook(BytesIO(out)); data=load_workbook(BytesIO(out),data_only=True)
    assert w['Data']['B2'].value==10
    assert w['Data']['D2'].value=='=B2*C2+1'
    assert w['Data']['AA65'].value=='=SUM(B2:B3)' and data['Data']['AA65'].value==12
    assert data['Data']['D2'].value==31
    assert data['Data']['F2'].value==658
    assert w['Data'].freeze_panes=='B2' and w['Data'].auto_filter.ref=='A1:D21' and len(w['Data']._charts)==1
    assert w['Second']['A1'].value=='اختبار العربية 123'
    assert w['Second']['A2'].value=='Draft retained'
    document=out;page.evaluate(f"OfficeDoc.open('{ORIGIN}/document/current.xlsx')")
    assert page.locator('.sheetedit-grid').first.bounding_box()
    assert not blocked and not errors,(blocked,errors)
    print(f'{width}x{height} RTL={rtl}: actual UI, independent XLSX edits and formula caches, original package/chart preserved, snapshot/Save/reopen PASS')
    ctx.close()

with sync_playwright() as p:
    b=p.chromium.launch(executable_path=str(CHROME),headless=True,args=['--no-sandbox','--disable-dev-shm-usage'])
    for args in [(344,665,False),(344,665,True),(720,800,False)]:exercise(b,*args)
    b.close()
