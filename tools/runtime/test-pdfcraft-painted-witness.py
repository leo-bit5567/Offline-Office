"""Offline host controls for the Android geometric screenshot witness, not device evidence."""
import runpy
from pathlib import Path
import fitz
from PIL import Image,ImageDraw
m=runpy.run_path(str(Path(__file__).with_name('pdfcraft-device-smoke.py')))
marker=m['page_marker'];fit=m['fit_width_witness'];zoom=m['zoom_paint_witness'];C=m['C']
fixtures=Path(__file__).resolve().parents[2]/'synthetic-fixtures'
count=0
def check(x,label):
 global count
 assert x,label;count+=1
def screenshot(doc,page,b,density,scale=1,offset=0):
 w=b[2]-b[0];expected=w-24*density;pixel_width=expected*scale
 p=doc[page-1];pix=p.get_pixmap(matrix=fitz.Matrix(pixel_width/p.rect.width,pixel_width/p.rect.width),alpha=False)
 page_image=Image.frombytes('RGB',(pix.width,pix.height),pix.samples)
 im=Image.new('RGB',(b[2]+30,b[3]+30),'#ececec')
 view=Image.new('RGB',(w,b[3]-b[1]),'#ececec')
 view.paste(page_image,((w-pix.width)//2+offset,15))
 im.paste(view,(b[0],b[1]))
 return im
for name in ['device-pdfcraft-normal-77.pdf','device-pdfcraft-scan-77.pdf']:
 with fitz.open(fixtures/name) as d:
  for width,density in [(420,1.0),(720,2.0),(1080,3.0)]:
   b=(10,25,10+width,25+max(width,500))
   for page in [1,77]:
    first=screenshot(d,page,b,density);f=marker(first,b,C[page])
    check(fit(f,b,density),(name,width,page,'fit'))
    other=marker(screenshot(d,page,b,density,.50),b,C[page])
    check(not fit(other,b,density),(name,width,page,'half-width reject'))
    check(marker(first,b,C[2]) is None,(name,width,page,'wrong-page marker reject'))
    enlarged=marker(screenshot(d,page,b,density,1.18),b,C[page])
    check(zoom(f,enlarged,100,118),(name,width,page,'painted zoom'))
    check(not zoom(f,f,100,118),(name,width,page,'stale zoom reject'))
    clipped=marker(screenshot(d,page,b,density,1,offset=width//2),b,C[page])
    check(clipped is None,(name,width,page,'clipped reject'))
    check(marker(Image.new('RGB',first.size,'white'),b,C[page]) is None,'blank reject')
    check(not fit(f,b,0),'invalid density reject')
    check(marker(first,(0,0,first.width+1,first.height),C[page]) is None,'invalid bounds reject')
print(f'{count}/{count} host controls PASS; no Android runtime claim')
