"""Actual Android AX + screenshot geometry. Imported only by gated device-smoke."""
import re,time
import fitz
from PIL import ImageChops
import runpy
from pathlib import Path
F=runpy.run_path(str(Path(__file__).with_name('pdfcraft-fixtures.py')))
C=F['COLORS']; OLD=F['OLD'];NEW=F['NEW']
def marker_bbox(im,b,color):
    crop=im.crop(b)
    masks=[ch.point(lambda p,v=v:255 if abs(p-v)<23 else 0) for ch,v in zip(crop.split(),color)]
    m=ImageChops.multiply(ImageChops.multiply(masks[0],masks[1]),masks[2])
    z=m.getbbox()
    if z is None or m.histogram()[255]<150:return None
    return (z[0]+b[0],z[1]+b[1],z[2]+b[0],z[3]+b[1])
# Geometry is pinned to the generated benign PDF banner: 452 x 50 points on
# a 612-point page; fitZoom uses 12 CSS px of padding on each side.
def page_marker(im,b,color):
    if not (0 <= b[0] < b[2] <= im.width and 0 <= b[1] < b[3] <= im.height):
        return None
    hit=marker_bbox(im,b,color)
    if hit is None:return None
    x,y,x2,y2=hit;w=x2-x;h=y2-y
    # Reject clipped markers and unrelated same-color UI pixels. The banner
    # is solid except for its white page-number label.
    if min(x-b[0],y-b[1],b[2]-x2,b[3]-y2)<2 or min(w,h)<8:return None
    if abs((w/h)/(452/50)-1)>0.16:return None
    crop=im.crop(hit).convert('RGB')
    fill=sum(1 for px in crop.getdata() if all(abs(a-c)<23 for a,c in zip(px,color)))/(w*h)
    if fill<0.70:return None
    return {'bbox':hit,'width':w,'height':h,'fill':fill,'page_width':w*612/452}

def fit_width_witness(marker,b,density):
    if not marker or not 0.5<=density<=5:return False
    w=b[2]-b[0]
    expected=w-24*density
    if expected<=0:return False
    tolerance=max(6*density, expected*0.05)
    x,_,x2,_=marker['bbox']
    centered=abs((x+x2)/2-(b[0]+b[2])/2)<=tolerance
    return centered and abs(marker['page_width']-expected)<=tolerance

def zoom_paint_witness(previous,current,old_percent,new_percent):
    if not previous or not current or old_percent<=0 or new_percent<=old_percent:return False
    ratio=new_percent/old_percent
    wr=current['width']/previous['width'];hr=current['height']/previous['height']
    return (wr>1.07 and hr>1.07 and abs(wr-ratio)<=0.10*ratio
            and abs(hr-ratio)<=0.12*ratio and abs(wr-hr)<=0.12*ratio)

def audit(source,dest,edited):
    if not edited:
        assert source.read_bytes()==dest.read_bytes(),'No-op Save Copy differs'
        return {'save_kind':'noop-byte-exact'}
    assert source.read_bytes()!=dest.read_bytes(),'No-op cannot count as actual edit'
    with fitz.open(source) as o,fitz.open(dest) as d:
        assert len(o)==len(d)==77
        assert OLD in o[0].get_text() and NEW in d[0].get_text() and OLD not in d[0].get_text(),'Real text edit not retained'
        def image(p):
            i=p.get_images();assert len(i)==1,'Image count changed'
            rects=p.get_image_rects(i[0][0]);assert len(rects)==1
            return rects[0],fitz.Pixmap(p.parent,i[0][0]).samples
        orig,raw=image(o[0]);changed,newraw=image(d[0])
        assert raw==newraw,'Image decoded pixels changed'
        assert abs(changed.x0-orig.x0)+abs(changed.y0-orig.y0)>20,'Image position not changed'
        for index in range(1,77):
            assert d[index].get_pixmap(matrix=fitz.Matrix(.5,.5)).samples==o[index].get_pixmap(matrix=fitz.Matrix(.5,.5)).samples,f'Unexpected untouched page {index+1} change'
    return {'save_kind':'actual-text-and-image-edit','untouched_pages_verified':76}
def journey(g,ext):
    a=g['a'];out=g['out'];dump=g['dump'];nodes=g['tree_nodes'];bounds=g['bounds'];sh=g['sh'];tap=g['tap'];poll=g['poll'];visible=g['visible'];shot=g['screenshot'];record=g['record'];label=g['text'];err=g['StageError']
    def route(root):
        tags={n.get('resource-id','').split('/')[-1] for n in nodes(root) if n.get('package')==a.package}
        web=[n for n in nodes(root) if n.get('class')=='android.webkit.WebView' and n.get('package')==a.package and bounds(n)]
        if 'pdfcraft_route' not in tags or 'pdf_reader' in tags or len(web)!=1:return None
        return bounds(web[0])
    def control(root,pattern,kind=None):
        hit=[n for n in nodes(root) if n.get('package')==a.package and n.get('enabled')=='true' and bounds(n) and (kind is None or n.get('class','').endswith(kind)) and any(re.fullmatch(pattern,n.get(k,''),re.I) for k in ('text','content-desc'))]
        return hit[0] if len(hit)==1 else None
    def ready():
        root,_=dump()
        b=route(root)
        if b is None:return None
        txt=g['flat'](root)
        if 'Ready · 77 pages' not in txt or control(root,r'Edit this PDF','Button') is None:return None
        return b
    poll(ready,a.timeout,'Real PDFCraft route and ready status')
    def page_number(root):
        for n in nodes(root):
            if n.get('package')!=a.package or not bounds(n):continue
            for k in ('text','content-desc'):
                s=n.get(k,'')
                m=re.fullmatch(r'(?:Go to page: )?Page (\d+) of 77',s,re.I)
                if not m:m=re.fullmatch(r'(\d+) / 77',s)
                if m:return int(m.group(1))
        return None
    density_text=sh('wm','density')
    densities=re.findall(r'(?:Physical|Override) density:\s*(\d+)',density_text)
    if not densities:raise err('Actual effective Android density unavailable')
    density=int(densities[-1])/160
    def witness(n,color,tag,fit=False):
        def yes():
            root,_=dump();b=route(root)
            if b is None or page_number(root)!=n:return None
            marker=page_marker(shot(out/f'{ext}-{tag}.png'),b,color)
            if fit and not fit_width_witness(marker,b,density):return None
            return marker
        return poll(yes,a.timeout,f'PDFCraft page {n} with visible unique color and geometry')
    def jump(n):
        def button():
            root,_=dump();return control(root,r'Go to page: Page \d+ of 77','Button')
        tap(poll(button,25,'Web page-jump button'))
        tap(visible('Page number (1 to 77)',25,pkg=a.package))
        sh('input','keyevent','KEYCODE_MOVE_END');sh('input','keyevent',*(['KEYCODE_DEL']*4));sh('input','text',str(n))
        tap(visible('OK',25,True,True,a.package))
        # Dialog completion can leave Android IME temporarily visible; use page witness only.
    first=witness(1,C[1],'first',fit=True);record(ext+'-first')
    b=route(dump()[0]);x,y,x2,y2=b
    sh('input','swipe',str((x+x2)//2),str(int(y+(y2-y)*.82)),str((x+x2)//2),str(int(y+(y2-y)*.24)),'450')
    def second():
        root,_=dump();b=route(root);num=page_number(root)
        if b is None or num is None or num<=1:return None
        return page_marker(shot(out/f'{ext}-continuous.png'),b,C[2])
    # The first swipe can stay within page 1 at fit width. A second physical gesture is allowed.
    try:poll(second,12,'Continuous rendered second page')
    except err:
        sh('input','swipe',str((x+x2)//2),str(int(y+(y2-y)*.78)),str((x+x2)//2),str(int(y+(y2-y)*.39)),'450')
        poll(second,18,'Continuous rendered second page')
    jump(77);last=witness(77,C[77],'last',fit=True);record(ext+'-last')
    row={'pdfcraft_route':True,'continuous_scroll':True,'fit_width_painted':True,'page77_visible':True,'page77_fit_width_painted':True,'fit_width_estimated_page_px':round(first['page_width'],2)}
    # Test numeric zoom plus actual changed paint size, not a label-only change.
    def zoom_field(root=None):
        if root is None:root,_=dump()
        for n in nodes(root):
            if n.get('package')==a.package and n.get('enabled')=='true' and bounds(n) and n.get('class','').endswith('EditText') and 'zoom percentage' in label(n).casefold():
                return n
    z=poll(zoom_field,18,'Zoom percentage field')
    value=re.search(r'\d+',z.get('text',''))
    if value is None:raise err('Actual zoom value not visible')
    current=int(value.group());target=min(200,max(current+8,round(current*1.18)))
    if target<=current:raise err('No zoom range')
    tap(z);sh('input','keyevent','KEYCODE_MOVE_END');sh('input','keyevent',*(['KEYCODE_DEL']*5));sh('input','text',str(target));sh('input','keyevent','KEYCODE_ENTER')
    def zoomed():
        root,_=dump();b=route(root)
        if b is None or page_number(root)!=77:return None
        field=zoom_field(root)
        if field is None or not re.fullmatch(fr'{target}%?',field.get('text','').strip()):return None
        v=page_marker(shot(out/f'{ext}-zoom.png'),b,C[77])
        if zoom_paint_witness(last,v,current,target):return v
    poll(zoomed,25,'Zoom enlarged actual rendered marker');row['zoom_paint_verified']=True
    if ext=='pdfcraft-scan':return row
    # Restore fit and jump to page 1 to keep the editable objects on screen.
    root,_=dump();fit=control(root,r'Fit width|Fit page','Button')
    if fit is None:raise err('Fit control absent')
    tap(fit);jump(1);witness(1,C[1],'restored-first',fit=True)
    tap(visible('Edit this PDF',25,True,True,a.package))
    def object_tap(color,tag):
        def hit():
            root,_=dump();b=route(root)
            if b is None:return None
            return marker_bbox(shot(out/f'{ext}-{tag}.png'),b,color)
        x,y,x2,y2=poll(hit,25,'Real rendered object marker '+tag)
        sh('input','tap',str((x+x2)//2),str((y+y2)//2))
    object_tap(F['TEXT_COLOR'],'text-object')
    tap(visible('Edit text',25,True,True,a.package))
    def old_field():
        root,_=dump()
        return control(root,re.escape(OLD),'EditText')
    z=poll(old_field,25,'Existing object original text in actual editable control')
    tap(z);sh('input','keyevent','KEYCODE_MOVE_END');sh('input','keyevent',*(['KEYCODE_DEL']*len(OLD)));sh('input','text',NEW.replace(' ','%s'))
    tap(visible('Done',25,True,True,a.package))
    object_tap(F['IMAGE_COLOR'],'image-object')
    visible('Turn right',25,True,True,a.package)
    tap(visible('Position',25,True,True,a.package))
    tap(visible('Bottom right of the page',25,True,True,a.package))
    record(ext+'-actual-changes');row['edit_controls_applied']=True
    return row
