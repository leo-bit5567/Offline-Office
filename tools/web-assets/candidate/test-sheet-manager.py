"""Real touch workbook-authoring path with independent XLSX roundtrip."""
import base64, mimetypes, sys
from io import BytesIO
from pathlib import Path
from zipfile import ZipFile
from openpyxl import Workbook, load_workbook
from openpyxl.styles import Font, PatternFill
from openpyxl.chart import BarChart, Reference
from playwright.sync_api import sync_playwright

R, CHROME=map(Path,sys.argv[1:3]);O='https://appassets.androidplatform.net'
CSP="default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'; worker-src 'none'; media-src 'none'"
w=Workbook();s=w.active;s.title='Source';s.append(['Qty','Amount'])
for i in range(1,6):s.append([i,f'=A{i+1}*3'])
s['A2'].font=Font(bold=True,color='FF0000');s['A2'].fill=PatternFill('solid',fgColor='FFFF00')
s.column_dimensions['A'].width=16;s.row_dimensions[2].height=26
s.merge_cells('D3:E4');s['D3']='Merged';s.freeze_panes='B2';s.auto_filter.ref='A1:B6'
ch=BarChart();ch.add_data(Reference(s,min_col=2,min_row=1,max_row=6),titles_from_data=True);s.add_chart(ch,'H2')
o=w.create_sheet('Other');o['A1']='=Source!B2';o['A2']='keep';b=BytesIO();w.save(b);original=b.getvalue()
doc=original;blocked=[];errors=[]
with sync_playwright() as p:
 browser=p.chromium.launch(executable_path=str(CHROME),headless=True,args=['--no-sandbox','--disable-dev-shm-usage'])
 ctx=browser.new_context(service_workers='block',viewport={'width':390,'height':700},is_mobile=True,has_touch=True)
 def route(r):
  u=r.request.url;h={'Content-Security-Policy':CSP,'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}
  if u==O+'/document/current.xlsx':h['Content-Length']=str(len(doc));r.fulfill(status=200,body=doc,headers=h,content_type='application/octet-stream');return
  pre=O+'/assets/sheet/'
  if u.startswith(pre):
   f=R/'sheet'/u[len(pre):]
   if f.is_file():r.fulfill(status=200,body=f.read_bytes(),headers=h,content_type=mimetypes.guess_type(f)[0] or 'application/octet-stream');return
  blocked.append(u);r.fulfill(status=403,body='')
 ctx.route('**/*',route);ctx.add_init_script('window.events=[];window.AndroidDocChannel={postMessage:s=>events.push(JSON.parse(s))};Object.defineProperty(window,"localStorage",{get(){throw Error("storage disabled")}})')
 page=ctx.new_page();page.on('pageerror',lambda e:errors.append(str(e)))
 page.goto(O+'/assets/sheet/index.html');page.evaluate(f"OfficeDoc.open('{O}/document/current.xlsx')")
 def save():
  i='20000000-0000-0000-0000-000000000002';page.evaluate(f"OfficeDoc.save('{i}')")
  return base64.b64decode([e for e in page.evaluate('events') if e['type']=='saveBase64' and e.get('requestId')==i][-1]['base64'])
 assert save()==original
 def manage(action,name=None,refuse_delete=False):
  page.get_by_role('button',name='Manage worksheets',exact=True).tap()
  dlg=page.locator('.sheetedit-form-modal')
  sel=dlg.locator('[data-field=action]')
  if refuse_delete:assert not sel.locator('option[value=delete]').count()
  sel.select_option(action)
  if name is not None:dlg.locator('[data-field=name]').fill(name)
  dlg.get_by_role('button',name='Apply',exact=True).tap()
 def pick(addr):
  field=page.locator('.sheetedit-fxref');field.fill(addr);field.press('Enter')
  page.wait_for_function('(a)=>document.activeElement?.getAttribute("aria-label")===a',arg=addr,timeout=5000)
 def edit(addr,value):
  pick(addr);page.locator('.sheetedit-fxinput').fill(value);page.get_by_role('button',name='Apply',exact=True).tap()
 manage('copy',refuse_delete=True)
 copy=page.get_by_role('tab',name='Source (2)',exact=True)
 assert copy.get_attribute('aria-selected')=='true'
 manage('rename','Working copy')
 edit('A2','20')
 manage('add','Budget')
 edit('A1',"='Working copy'!B2")
 # Newly created sheet delete works, but source/saved ones stay protected.
 manage('add','Discard')
 manage('delete')
 assert not page.get_by_role('tab',name='Discard',exact=True).count()
 page.get_by_role('tab',name='Budget',exact=True).tap()
 manage('left')
 page.get_by_role('tab',name='Other',exact=True).tap()
 manage('hide',refuse_delete=True)
 # Unhide it again through touch manager on a different sheet.
 manage('show-0')
 out=save();assert out!=original
 old=ZipFile(BytesIO(original));new=ZipFile(BytesIO(out))
 assert set(new.namelist()).issuperset(old.namelist())
 assert all(old.read(n)==new.read(n) for n in old.namelist() if '/charts/' in n or '/drawings/' in n)
 w=load_workbook(BytesIO(out));data=load_workbook(BytesIO(out),data_only=True)
 assert w.sheetnames==['Source','Other','Budget','Working copy'],w.sheetnames
 a=w['Source'];c=w['Working copy']
 assert a['A2'].value==1 and c['A2'].value==20
 assert c['B2'].value=='=A2*3' and data['Working copy']['B2'].value==60
 assert data['Budget']['A1'].value==60 and data['Other']['A1'].value==3
 assert c['A2'].font.bold and c['A2'].font.color.rgb==a['A2'].font.color.rgb
 assert c['A2'].fill.fgColor.rgb==a['A2'].fill.fgColor.rgb
 assert abs(c.column_dimensions['A'].width-a.column_dimensions['A'].width)<.2
 assert abs(c.row_dimensions[2].height-a.row_dimensions[2].height)<1
 assert 'D3:E4' in c.merged_cells and c['D3'].value=='Merged'
 assert c.freeze_panes=='B2' and a.freeze_panes=='B2'
 assert len(a._charts)==1 and not c._charts and a.auto_filter.ref=='A1:B6' and c.auto_filter.ref is None
 assert w['Other'].sheet_state=='visible'
 doc=out;page.evaluate(f"OfficeDoc.open('{O}/document/current.xlsx')")
 assert page.get_by_role('tab',name='Working copy',exact=True).count()==1
 assert not blocked and not errors,(blocked,errors)
 print("Real touch worksheet manager: add, rename, move, hide/unhide, delete new draft, copy independent styled grid/merges/freeze/formulas, save/reopen and preserved original chart PASS")
 ctx.close();browser.close()
