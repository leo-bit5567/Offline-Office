"""Synthetic 77-page real vector/editable and modern raster QA PDFs."""
from pathlib import Path
import io
import fitz
from PIL import Image, ImageDraw,ImageFont
COLORS={1:(208,0,160),2:(224,112,16),77:(0,180,90)}
TEXT_COLOR=(105,25,210)
IMAGE_COLOR=(20,150,210)
OLD='DEVICE TEXT ORIGINAL'
NEW='DEVICE TEXT UPDATED'
def rgb(c):return tuple(x/255 for x in c)
def generate(out):
    doc=fitz.open()
    im=Image.new('RGB',(240,120),IMAGE_COLOR)
    ImageDraw.Draw(im).rectangle((12,12,35,35),fill=(255,240,30))
    buf=io.BytesIO();im.save(buf,format='PNG')
    for n in range(1,78):
        p=doc.new_page(width=612,height=792)
        p.draw_rect(fitz.Rect(80,45,532,95),color=None,fill=rgb(COLORS.get(n,(45,80,125))))
        p.insert_text((90,82),f'DEVICE PAGE {n:02d}',fontsize=22,color=(1,1,1))
        if n==1:
            p.insert_text((80,205),OLD,fontsize=31,color=rgb(TEXT_COLOR))
            p.insert_image(fitz.Rect(80,290,320,410),stream=buf.getvalue())
        else:p.insert_text((80,205),f'Device unchanged vector page {n}',fontsize=24)
    path=out/'device-pdfcraft-normal-77.pdf';doc.save(path,deflate=True,garbage=4);doc.close()
    doc=fitz.open();refs={};font=ImageFont.truetype('DejaVuSans-Bold.ttf',55)
    for n in range(1,78):
        key=n if n in COLORS else 0
        p=doc.new_page(width=612,height=792)
        if key in refs:p.insert_image(p.rect,xref=refs[key]);continue
        im=Image.new('RGB',(612,792),'white');canvas=ImageDraw.Draw(im)
        canvas.rectangle((80,45,532,95),fill=COLORS.get(n,(45,80,125)))
        canvas.text((80,150),f'SCAN PAGE {n:02d}' if key else 'SCAN PAGE',font=font,fill=(30,30,30))
        canvas.rectangle((80,290,320,410),fill=(80,80,80))
        buf=io.BytesIO();im.save(buf,format='PNG');refs[key]=p.insert_image(p.rect,stream=buf.getvalue())
    path=out/'device-pdfcraft-scan-77.pdf';doc.save(path,deflate=True,garbage=4,use_objstms=1);doc.close()
    for f in out.glob('device-pdfcraft-*.pdf'):
        assert f.stat().st_size < 4*1024*1024
        with fitz.open(f) as d:
            assert len(d)==77
            if 'scan' in f.name:
                assert all(not p.get_text().strip() and p.get_images() for p in d)
                b=f.read_bytes();assert b'/XRef' in b and b'/ObjStm' in b
            else:assert OLD in d[0].get_text() and len(d[0].get_images())==1
