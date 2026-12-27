from pathlib import Path
from playwright.sync_api import sync_playwright
from urllib.parse import urlsplit
import mimetypes,base64,argparse,shutil
from pptx.util import Inches
from PIL import Image,ImageDraw
from zipfile import ZipFile
from pptx import Presentation
args=argparse.ArgumentParser()
args.add_argument('--deck-stage',type=Path,required=True,help='Directory containing verified deck asset folder')
args.add_argument('--fixtures',type=Path,required=True,help='Regenerated synthetic fixture directory')
args.add_argument('--chrome',type=Path,required=True,help='Verified Chromium headless executable')
args.add_argument('--out',type=Path,required=True,help='Fresh private output directory')
args.add_argument('--starter',type=Path,help='Optional generated synthetic starter PPTX')
a=args.parse_args()
root=a.out.resolve();root.mkdir(parents=True,exist_ok=False);stage=root/'stage';stage.mkdir()
browser=a.chrome.resolve()
shutil.copytree(a.deck_stage/'deck',stage/'deck')
shutil.copy2(a.fixtures/'adversarial.pptx',stage/'adversarial.pptx')
p=Presentation()
for i in range(2):
 slide=p.slides.add_slide(p.slide_layouts[6]);shape=slide.shapes.add_textbox(Inches(.5),Inches(.8),Inches(6),Inches(1));shape.text_frame.text='Simple '+str(i+1)
p.save(stage/'simple.pptx')
if a.starter:shutil.copy2(a.starter,stage/'starter.pptx')
img=Image.new('RGBA',(73,51),(0,0,0,0));draw=ImageDraw.Draw(img);draw.rectangle([0,0,30,50],fill=(240,20,60,255));draw.rectangle([31,0,72,23],fill=(0,200,50,128));img.save(stage/'insert.png')
img=Image.new('RGB',(96,64),(220,40,140));draw=ImageDraw.Draw(img);draw.rectangle([0,0,40,31],fill=(10,240,70));img.save(stage/'insert.jpg')

origin='https://appassets.androidplatform.net'
def journey(pw,name,actions):
 active=stage/name
 seen=[]; errors=[]
 b=pw.chromium.launch(executable_path=str(browser),args=['--no-sandbox','--disable-dev-shm-usage'])
 c=b.new_context(viewport={'width':430,'height':800},accept_downloads=True,service_workers='block')
 def route(r):
  u=urlsplit(r.request.url);seen.append(u.geturl())
  if u.scheme!='https' or u.netloc!='appassets.androidplatform.net': return r.abort()
  target=stage/'deck'/u.path.removeprefix('/assets/deck/') if u.path.startswith('/assets/deck/') else active if u.path=='/document/current.pptx' else None
  if target is None or not target.is_file(): return r.abort()
  mime={'.js':'text/javascript','.wasm':'application/wasm','.ttf':'font/ttf','.pptx':'application/vnd.openxmlformats-officedocument.presentationml.presentation'}.get(target.suffix,mimetypes.guess_type(target)[0] or 'application/octet-stream')
  r.fulfill(status=200,body=target.read_bytes(),content_type=mime,headers={'Cache-Control':'no-store'})
 c.route('**/*',route)
 c.add_init_script("""window.recorded=[];window.AndroidDocChannel={postMessage:s=>window.recorded.push(JSON.parse(s))}""")
 p=c.new_page();p.on('pageerror',lambda e:errors.append(str(e)))
 p.goto(origin+'/assets/deck/index.html',wait_until='load')
 p.evaluate(f"OfficeDoc.open('{origin}/document/current.pptx')")
 p.wait_for_function("document.getElementById('status').textContent==='Local preview ready'")
 def status(expected):
  p.wait_for_function("s=>document.getElementById('status').textContent.includes(s)",arg=expected,timeout=25000)
  print('STATUS',p.locator('#status').inner_text(),flush=True)
 def runlabel(pattern):
  p.locator('#runs button').filter(has_text=pattern).first.click()
 def save(n):
  p.evaluate("""async()=>{window.recorded=[];await OfficeDoc.save('abcde')}""")
  msgs=p.evaluate('window.recorded');m=[x for x in msgs if x['type']=='saveBase64'];assert len(m)==1,msgs
  out=root/n;out.write_bytes(base64.b64decode(m[0]['base64']));return out
 actions(p,status,runlabel,save)
 print('REQUESTS',len(seen),'off-origin',len([x for x in seen if not x.startswith(origin)]),'errors',errors,flush=True);assert not errors and all(x.startswith(origin) for x in seen)
 b.close()
def rich(p,status,runlabel,save):
 assert p.locator('#preview').evaluate('(x)=>x.width>20&&x.height>20')
 runlabel('PRESERVE-SLIDE-04')
 p.locator('#text').fill('Edited العربية')
 p.locator('#bold').select_option('1')
 p.locator('#italic').select_option('1')
 p.locator('#underline').select_option('sng')
 p.locator('#fontSize').fill('26')
 p.locator('#x').fill('0.9')
 p.locator('#cy').fill('1.6')
 p.locator('#apply').click();status('Edit applied')
 runlabel('Edited العربية')
 p.evaluate('window.recorded=[]')
 p.locator('#text').fill('Unapplied only')
 assert any(x['type']=='dirty' for x in p.evaluate('window.recorded'))
 p.evaluate("OfficeDoc.snapshot('12345678-1234-1234-1234-123456789012')")
 assert any(x['type']=='snapshotFailed' for x in p.evaluate('window.recorded'))
 p.locator('#next').click();status('Apply or discard')
 p.locator('#fontSize').fill('999')
 p.locator('#apply').click();status('Invalid formatting')
 assert p.locator('#text').input_value()=='Unapplied only'
 p.locator('#discard').click()
 p.evaluate("OfficeDoc.snapshot('12345678-1234-1234-1234-123456789012')")
 assert any(x['type']=='snapshot' for x in p.evaluate('window.recorded'))
 p.locator('#newBox').click();status('Text box added')
 runlabel('New text box');p.locator('#text').fill('New box العربية');p.locator('#apply').click();status('Edit applied')
 p.locator('#newSlide').click();status('New editable slide added')
 runlabel('New slide');p.locator('#text').fill('Added slide العربية');p.locator('#apply').click();status('Edit applied')
 p.locator('#moveEarlier').click();status('Slide order updated')
 p.locator('#undo').click();status('Last edit undone')
 p.locator('#moveLater').click();status('Slide order updated')
 save('rich-output.pptx')
 p.locator('#confirmDelete').check();p.locator('#deleteSlide').click();status('Slide removed')
 save('rich-removed.pptx')
def simple(p,status,runlabel,save):
 p.locator('#confirmDelete').check();p.locator('#deleteSlide').click();status('Slide removed')
 save('simple-removed.pptx')
 p.locator('#newSlide').click();status('New editable slide added')
 save('simple-add.pptx')
def starter(p,status,runlabel,save):
 p.locator('#runs button').first.click()
 p.locator('#text').fill('Created and edited العربية')
 p.locator('#apply').click();status('Edit applied')
 p.locator('#newSlide').click();status('New editable slide added')
 save('starter-output.pptx')
def objects(p,status,runlabel,save):
 # Change geometry of a genuine existing picture; bytes/relationship must not change.
 p.locator('#objects button').filter(has_text='Picture:').first.click()
 p.locator('#x').fill('4.7')
 p.locator('#cy').fill('2.1')
 p.locator('#apply').click();status('Edit applied')
 p.locator('#newRectangle').click();status('Shape added')
 p.locator('#objects button').filter(has_text='Rectangle').first.click()
 p.locator('#objectFill').select_option('B9E3CB')
 p.locator('#x').fill('1.4')
 p.locator('#apply').click();status('Edit applied')
 p.locator('#newEllipse').click();status('Shape added')
 p.locator('#objects button').filter(has_text='Ellipse').first.click()
 p.locator('#confirmObjectRemove').check();p.locator('#removeObject').click();status('Shape removed')
 p.locator('#tableRows').fill('3');p.locator('#tableCols').fill('2');p.locator('#newTable').click();status('Table added')
 runlabel('Cell 2,1');p.locator('#text').fill('جدول العربية');p.locator('#apply').click();status('Edit applied')
 save('object-output.pptx')
 # Remove a previously existing simple textbox, retain original picture+other objects.
 p.locator('#objects button').filter(has_text='TextBox 2').first.click()
 p.locator('#confirmObjectRemove').check();p.locator('#removeObject').click();status('Shape removed')
 save('object-removed.pptx')
def images(p,status,runlabel,save):
 with p.expect_file_chooser() as chooser:
  p.locator('#newImage').click()
 chooser.value.set_files(stage/'insert.png')
 status('Picture inserted')
 p.locator('#objects button').filter(has_text='Picture: Picture ').last.click()
 p.locator('#x').fill('1.1');p.locator('#apply').click();status('Edit applied')
 save('insert-original-slide.pptx')
 p.locator('#newSlide').click();status('New editable slide added')
 with p.expect_file_chooser() as chooser:
  p.locator('#newImage').click()
 chooser.value.set_files(stage/'insert.jpg')
 status('Picture inserted')
 save('insert-new-slide.pptx')
 p.locator('#undo').click();status('Last edit undone')
 save('undo-image.pptx')
with sync_playwright() as pw:
 journey(pw,'adversarial.pptx',rich)
 journey(pw,'adversarial.pptx',objects)
 journey(pw,'adversarial.pptx',images)
 journey(pw,'simple.pptx',simple)
 if a.starter:journey(pw,'starter.pptx',starter)
for n in ['rich-output.pptx','rich-removed.pptx','simple-removed.pptx','simple-add.pptx']+(['starter-output.pptx'] if a.starter else []):
 p=Presentation(root/n);print(n,len(p.slides),[s.shapes[-1].text if s.shapes[-1].has_text_frame else '(object)' for s in p.slides])

# Independent OOXML reader and exact preservation of every unrelated original part.
with ZipFile(stage/'adversarial.pptx') as old,ZipFile(root/'rich-output.pptx') as output:
    a0,b0=set(old.namelist()),set(output.namelist())
    assert len(b0-a0)==2 and not a0-b0
    changed={n for n in a0&b0 if old.read(n)!=output.read(n)}
    assert changed=={'ppt/presentation.xml','ppt/_rels/presentation.xml.rels','[Content_Types].xml','ppt/slides/slide4.xml'}
r=Presentation(root/'rich-output.pptx')
assert len(r.slides)==9
shape=next(x for x in r.slides[0].shapes if x.has_text_frame and x.text=='Edited العربية')
run=shape.text_frame.paragraphs[0].runs[0]
assert run.font.bold and run.font.italic and run.font.underline and run.font.size.pt==26
assert abs(shape.left.inches-.9)<.0001 and abs(shape.height.inches-1.6)<.0001
assert r.slides[0].shapes[-1].text=='New box العربية'
if a.starter:
    p=Presentation(root/'starter-output.pptx')
    assert p.slides[0].shapes[0].text=='Created and edited العربية' and len(p.slides)==2
print('Actual visual editor and independent PPTX output verification PASS')

from pptx.enum.shapes import MSO_SHAPE_TYPE
source=Presentation(stage/'adversarial.pptx')
picture=next(x for x in source.slides[0].shapes if x.shape_type==MSO_SHAPE_TYPE.PICTURE)
for filename in ['object-output.pptx','object-removed.pptx']:
    p=Presentation(root/filename);slide=p.slides[0]
    pic=next(x for x in slide.shapes if x.shape_type==MSO_SHAPE_TYPE.PICTURE)
    assert pic.image.blob==picture.image.blob and abs(pic.left.inches-4.7)<.0001 and abs(pic.height.inches-2.1)<.0001
    rect=next(x for x in slide.shapes if x.name.startswith('Rectangle '))
    assert str(rect.fill.fore_color.rgb)=='B9E3CB' and abs(rect.left.inches-1.4)<.0001
    table=next(x.table for x in slide.shapes if x.has_table)
    assert len(table.rows)==3 and len(table.columns)==2 and table.cell(1,0).text=='جدول العربية'
    assert not any(x.name.startswith('Ellipse ') for x in slide.shapes)
    assert (not any(x.name=='TextBox 2' for x in slide.shapes))==(filename=='object-removed.pptx')
    with ZipFile(stage/'adversarial.pptx') as before,ZipFile(root/filename) as after:
        assert set(before.namelist())==set(after.namelist())
        assert {n for n in before.namelist() if before.read(n)!=after.read(n)}=={'ppt/slides/slide4.xml'}
print('Picture bytes, geometry, shape fill and removal, table text and unchanged package members PASS')

from io import BytesIO
for filename in ['insert-original-slide.pptx','insert-new-slide.pptx','undo-image.pptx']:
    p=Presentation(root/filename);pic=p.slides[0].shapes[-1]
    assert pic.image.content_type=='image/png' and pic.image.size==(73,51) and abs(pic.left.inches-1.1)<.0001
    with ZipFile(stage/'adversarial.pptx') as before,ZipFile(root/filename) as after:
        old,new=set(before.namelist()),set(after.namelist())
        changed={n for n in old&new if before.read(n)!=after.read(n)}
        inserted={n for n in new-old if n.startswith('ppt/media/officeImage')}
        expected={'ppt/slides/slide4.xml','ppt/slides/_rels/slide4.xml.rels','[Content_Types].xml'}
        if filename!='insert-original-slide.pptx':expected|={'ppt/presentation.xml','ppt/_rels/presentation.xml.rels'}
        assert changed==expected and not old-new
        assert len(inserted)==(2 if filename=='insert-new-slide.pptx' else 1)
        for n in inserted:
            im=Image.open(BytesIO(after.read(n)));im.load();assert im.mode=='RGBA'
    if filename=='insert-new-slide.pptx':assert p.slides[1].shapes[-1].image.size==(96,64)
    if filename=='undo-image.pptx':assert len(p.slides[1].shapes)==1
print('PNG/JPEG local insertion, move, undo and untouched package parts PASS')
