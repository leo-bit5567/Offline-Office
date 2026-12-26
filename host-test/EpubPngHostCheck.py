#!/usr/bin/env python3
"""Generate independent ordinary PNG and EPUB negative controls; validate actual native model output."""
import argparse,hashlib,io,pathlib,struct,zipfile,zlib
from PIL import Image
from lxml import etree
SHA="97ec7ffff15c83367acadcf4f371549d82958830108a8d7319c1a6b04070cf12"
UNRELATED_SHA="f8c3afcc87cd705c970c28d9ad29c301f1265ced808b8d6ae8a6fd28e833c2d8"
CSS_OTHER_SHA="8f39f882be92bb05a09c3fb7f328ab97117509215cd5a496cf12c4f91e1222ba"
IMG="OEBPS/chart.png";OPF="OEBPS/content.opf";SIG=b"\x89PNG\r\n\x1a\n"
def chunk(tag,data):return struct.pack(">I",len(data))+tag+data+struct.pack(">I",zlib.crc32(tag+data)&0xffffffff)
def png(w,h,pixels,level=9,filter=0,channels=3,extra=b"",ancillary=b"",second=b"",badfilter=False):
    row=w*channels;filtered=bytearray()
    for y in range(h):
        f=filter if isinstance(filter,int) else filter[y%len(filter)];filtered.append(5 if badfilter and y==0 else f)
        for x in range(row):
            a=pixels[y*row+x-channels] if x>=channels else 0;b=pixels[(y-1)*row+x] if y else 0;c=pixels[(y-1)*row+x-channels] if y and x>=channels else 0
            p=a+b-c;pa,pb,pc=abs(p-a),abs(p-b),abs(p-c);pred=0 if f==0 else a if f==1 else b if f==2 else (a+b)//2 if f==3 else a if pa<=pb and pa<=pc else b if pb<=pc else c
            filtered.append((pixels[y*row+x]-pred)&255)
    comp=zlib.compress(bytes(filtered)+extra,level)+second
    return SIG+chunk(b"IHDR",struct.pack(">IIBBBBB",w,h,8,2 if channels==3 else 6,0,0,0))+ancillary+chunk(b"IDAT",comp)+chunk(b"IEND",b"")
def image(w,h,kind):
    colors=((220,20,30),(20,220,30),(20,30,220),(220,180,20)) if kind==1 else ((130,10,190),(230,110,10),(10,160,200),(210,60,130))
    return bytes(c for y in range(h) for x in range(w) for c in colors[(y>=h//2)*2+(x>=w//2)])
def ebook(source,out,changes,extras=None):
    with zipfile.ZipFile(source) as a,zipfile.ZipFile(out,"x") as b:
        for item in a.infolist():b.writestr(item,changes.get(item.filename,a.read(item)))
        for name,data in (extras or {}).items():
            item=zipfile.ZipInfo(name,a.getinfo(IMG).date_time);item.compress_type=zipfile.ZIP_DEFLATED;b.writestr(item,data)
def prepare(source,out):
    assert hashlib.sha256(source.read_bytes()).hexdigest()==SHA;out.mkdir()
    with zipfile.ZipFile(source) as z:
        original=z.read(IMG);chapter=z.read("OEBPS/one.xhtml");two=z.read("OEBPS/two.xhtml");css=z.read("OEBPS/style.css");opf=z.read(OPF);nav=z.read("OEBPS/nav.xhtml")
    im=Image.open(io.BytesIO(original));im.load();assert im.mode=="RGB" and im.size==(800,480);w,h=im.size
    p1=image(w,h,1);p2=image(w,h,2);a=png(w,h,p1,filter=[0,1,2,3,4]);b=png(w,h,p2)
    (out/"first.png").write_bytes(a);(out/"final.png").write_bytes(b)
    # Same decoded pixels with a different deflate layout must refuse replacement.
    (out/"bad-same-pixels.png").write_bytes(png(w,h,im.tobytes(),level=1,filter=1))
    bad={"signature":b"not png","crc":a[:-1]+bytes([a[-1]^1]),"truncated":a[:-3],"trailing":a+b"x",
         "dimensions":png(1,1,b"\xff\x00\x00"),"type":png(w,h,bytes([1,2,3,255])*(w*h),channels=4),
         "oversize-dimension":SIG+chunk(b"IHDR",struct.pack(">IIBBBBB",1025,1,8,2,0,0,0))+chunk(b"IDAT",b"x")+chunk(b"IEND",b""),
         "oversize-encoded":b"x"*(2*1024*1024+1),"idat-extra":png(w,h,p2,extra=b"x"),"extra-zlib":png(w,h,p2,second=zlib.compress(b"x")),
         "bad-filter":png(w,h,p2,badfilter=True),"ancillary":png(w,h,p2,ancillary=chunk(b"tEXt",b"k\0v")),
         "animation":png(w,h,p2,ancillary=chunk(b"acTL",struct.pack(">II",1,0)))}
    inter=bytearray(a[16:29]);inter[-1]=1;bad["interlace"]=SIG+chunk(b"IHDR",bytes(inter))+a[33:]
    for name,data in bad.items():(out/f"bad-{name}.png").write_bytes(data)
    # Existing unsupported image stays a label; shared resource/CSS/cover refuse replacement.
    ebook(source,out/"bad-existing.epub",{IMG:bad["crc"]})
    ebook(source,out/"shared-chapter.epub",{"OEBPS/two.xhtml":two.replace(b"</body>",b'<img src="chart.png" alt="Shared"/></body>')})
    ebook(source,out/"shared-css.epub",{"OEBPS/style.css":css+b"\np { background-image: url('chart.png'); }"})
    # CSS Images 4 string URL references and unsupported functions: the
    # baseline CSS parser may open these, but ordinary PNG replacement may not.
    css_roles={
        "css-image-set":b'body { background-image: image-set("chart.png" 1x); }',
        "css-webkit-image-set":b'body { background-image: -webkit-image-set("chart.png" 1x); }',
        "css-image-function":b'body { background-image: image("chart.png"); }',
        "css-cross-fade":b'body { background-image: cross-fade(url("chart.png"),red); }',
        "css-bare-case":b'body::after { content: "CHART.PNG"; }',
        "css-dynamic-attr":b'body { background-image: attr(data-icon type(<url>)); }',
        "css-unknown-function":b'body { background-image: paint(example); }',
    }
    for name,value in css_roles.items():ebook(source,out/(name+".epub"),{"OEBPS/style.css":css+b"\n"+value+b"\n"})
    other_opf=opf.replace(b"</manifest>",b'<item id="otherimg" href="other.png" media-type="image/png"/></manifest>')
    other={"OEBPS/other.png":a}
    for name,value in {
        "css-image-set-other":b'body { background-image: image-set("other.png" 1x); }',
        "css-prefix-url-other":b'body { background-image: myurl("other.png"); }',
        "css-malformed-function":b'body { background-image: image-set("other.png" 1x; }',
        "css-url-other":b'body { background-image: url("other.png"); font-weight: bold; }'
    }.items():ebook(source,out/(name+".epub"),{OPF:other_opf,"OEBPS/style.css":css+b"\n"+value+b"\n"},other)
    # Already refused by unchanged baseline CSS policy; not new acceptance.
    ebook(source,out/"css-escaped.epub",{"OEBPS/style.css":css+b'\nbody { background-image: image-set("ch\\61rt.png" 1x); }'})
    ebook(source,out/"css-comment.epub",{"OEBPS/style.css":css+b'\nbody { background-image: image-/*x*/set("chart.png" 1x); }'})
    ebook(source,out/"special-cover.epub",{OPF:opf.replace(b'media-type="image/png"',b'media-type="image/png" properties="cover-image"')})
    ebook(source,out/"duplicate-reference.epub",{"OEBPS/one.xhtml":chapter.replace(b"</body>",b'<img src="chart.png" alt="Again"/></body>')})
    # OPF role refusals: the legacy cover, guide-to-chapter, fallback and
    # dcterms:title-refines target cases are valid EPUBCheck books.
    roles={
        "legacy-cover":opf.replace(b"</metadata>",b'<meta name="cover" content="img"/></metadata>'),
        "guide-cover-chapter":opf.replace(b"</package>",b'<guide><reference type="cover" title="Cover" href="one.xhtml"/></guide></package>'),
        "guide-direct-png":opf.replace(b"</package>",b'<guide><reference type="cover" href="chart.png"/></guide></package>'),
        "fallback-target":opf.replace(b'id="c1" href="one.xhtml" media-type="application/xhtml+xml"',b'id="c1" href="one.xhtml" media-type="application/xhtml+xml" fallback="img"'),
        "fallback-outgoing":opf.replace(b'id="img" href="chart.png" media-type="image/png"',b'id="img" href="chart.png" media-type="image/png" fallback="c2"'),
        "metadata-refines-image":opf.replace(b"</metadata>",b'<meta property="dcterms:title" refines="#img">Cover image title</meta></metadata>'),
        "metadata-refines-encoded":opf.replace(b"</metadata>",b'<meta property="dcterms:title" refines="#%69mg">Cover image title</meta></metadata>'),
        "metadata-refines-nonlocal":opf.replace(b"</metadata>",b'<meta property="title-type" refines="content.opf#img">main</meta></metadata>'),
        "metadata-refines-missing":opf.replace(b"</metadata>",b'<meta property="title-type" refines="#missing">main</meta></metadata>'),
        "metadata-unknown-role":opf.replace(b"</metadata>",b'<meta property="custom:role">unknown</meta></metadata>'),
        "metadata-value-id":opf.replace(b"</metadata>",b'<dc:description>img</dc:description></metadata>'),
        "metadata-value-path":opf.replace(b"</metadata>",b'<dc:description>chart.png</dc:description></metadata>'),
        "duplicate-opf-id":opf.replace(b"<dc:title>",b'<dc:title id="img">'),
        "unknown-manifest-role":opf.replace(b'id="c2" href="two.xhtml"',b'id="c2" href="two.xhtml" custom-role="img"'),
        "package-identifier-image":opf.replace(b'unique-identifier="id"',b'unique-identifier="img"'),
        "unknown-opf-structure":opf.replace(b"</package>",b'<collection role="unknown"/></package>'),
        "duplicate-spine":opf.replace(b"</spine>",b'<itemref idref="c1"/></spine>'),
    }
    for name,value in roles.items():ebook(source,out/(name+".epub"),{OPF:value})
    ebook(source,out/"landmark-cover.epub",{"OEBPS/nav.xhtml":nav.replace(b"</body>",b'<nav epub:type="landmarks"><ol><li><a epub:type="cover" href="one.xhtml">Cover</a></li></ol></nav></body>')})
    ebook(source,out/"ancestor-cover.epub",{"OEBPS/one.xhtml":chapter.replace(b'<html ',b'<html xmlns:epub="http://www.idpf.org/2007/ops" ').replace(b"<body>",b'<body epub:type="cover">')})
    unrelated=opf.replace(b"<dc:title>",b'<dc:title id="title1">').replace(b"</metadata>",b'<meta property="title-type" refines="#title1">main</meta></metadata>')
    ebook(source,out/"unrelated-refinement.epub",{OPF:unrelated})
    ebook(source,out/"inline-image.epub",{"OEBPS/one.xhtml":chapter.replace(b'<img src="chart.png" alt="Synthetic chart"/>','<p dir="rtl">قبل <img src="chart.png" alt="Synthetic chart"/> بعد</p>'.encode())})
    ebook(source,out/"crowded-preview.epub",{"OEBPS/one.xhtml":chapter.replace(b"</body>",b'<img src="chart.png" alt="Repeat"/>'*5+b"</body>")})
    ebook(source,out/"big-package.epub",{"OEBPS/style.css":css+b" "*(3*1024*1024)})
def verify(source,export,pngfile,expected_sha=SHA):
    assert expected_sha in (SHA,UNRELATED_SHA,CSS_OTHER_SHA) and hashlib.sha256(source.read_bytes()).hexdigest()==expected_sha
    image=pngfile.read_bytes()
    with zipfile.ZipFile(source) as a,zipfile.ZipFile(export) as b:
        assert a.namelist()==b.namelist() and b.infolist()[0].filename=="mimetype" and b.infolist()[0].compress_type==0 and b.testzip() is None
        assert all(a.read(n)==b.read(n) for n in a.namelist() if n not in (IMG,OPF))
        assert b.read(IMG)==image and b.read(IMG)!=a.read(IMG)
        x=etree.fromstring(a.read(OPF));y=etree.fromstring(b.read(OPF))
        for d in (x,y):
            n=d.xpath('//*[local-name()="meta" and @property="dcterms:modified"]');assert len(n)==1;n[0].text="timestamp"
        assert etree.tostring(x,method="c14n")==etree.tostring(y,method="c14n")
        old=Image.open(io.BytesIO(a.read(IMG)));new=Image.open(io.BytesIO(b.read(IMG)));expected=Image.open(io.BytesIO(image))
        old.load();new.load();expected.load()
        assert old.size==new.size==expected.size==(800,480) and old.mode==new.mode==expected.mode=="RGB"
        assert new.tobytes()==expected.tobytes() and old.tobytes()!=new.tobytes()
        d=etree.fromstring(b.read("OEBPS/one.xhtml"))
        assert d.xpath('//*[local-name()="img" and @src="chart.png" and @alt="Synthetic chart"]')
        assert d.xpath('//*[local-name()="p" and @dir="rtl" and contains(text(),"اللغة العربية")]')
    print("Independent EPUB package/XHTML/OPF/RTL and decoded PNG exact:",hashlib.sha256(export.read_bytes()).hexdigest())
if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("mode",choices=("prepare","verify","verify-ordinary-refinement","verify-ordinary-css"));p.add_argument("source",type=pathlib.Path);p.add_argument("output",type=pathlib.Path);p.add_argument("png",type=pathlib.Path,nargs="?");a=p.parse_args()
    if a.mode=="prepare":prepare(a.source,a.output)
    else:verify(a.source,a.output,a.png,{"verify":SHA,"verify-ordinary-refinement":UNRELATED_SHA,"verify-ordinary-css":CSS_OTHER_SHA}[a.mode])
