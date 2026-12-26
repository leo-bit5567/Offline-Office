#!/usr/bin/env python3
"""Independent host-only verification for future actual private synthetic ONB1 exports.
A generated control is not actual Android evidence; runner custody must be reviewed separately."""
import argparse, math, pathlib, struct, zlib
CAP=16*1024*1024
TOL=.01 # >=120px; one physical pixel plus Float rounding
WIDTH_MIN=struct.unpack(">f",struct.pack(">f",.0005))[0]
WIDTH_MAX=struct.unpack(">f",struct.pack(">f",.1))[0]
def need(ok):
    if not ok: raise ValueError("geometry evidence refused")
def book(path):
    p=pathlib.Path(path);need(p.is_file() and not p.is_symlink() and p.stat().st_nlink==1 and 16<=p.stat().st_size<=CAP)
    b=p.read_bytes();need(zlib.crc32(b[:-4])==struct.unpack(">I",b[-4:])[0]);pos=0
    def take(fmt):
        nonlocal pos
        n=struct.calcsize(fmt);need(pos+n<=len(b)-4)
        out=struct.unpack_from(fmt,b,pos);pos+=n;return out
    def text(cap):
        nonlocal pos
        n,=take(">i");need(0<=n<=cap and pos+n<=len(b)-4)
        q=b[pos:pos+n].decode("utf-8",errors="strict");pos+=n;return q
    need(take(">I")[0]==0x4f4e4231);title=text(1024);pages=[];n,=take(">i");need(1<=n<=100);strokes=points=0
    for _ in range(n):
        note=text(65536);m,=take(">i");need(0<=m<=25000-strokes);strokes+=m;ss=[]
        for _ in range(m):
            start=pos;col,w,k=take(">ifi");need(math.isfinite(w) and WIDTH_MIN<=w<=WIDTH_MAX and 1<=k<=20000 and k<=500000-points);points+=k
            pp=[take(">fff") for _ in range(k)]
            need(all(math.isfinite(v) and 0<=v<=1 for q in pp for v in q));ss.append((b[start:pos],pp))
        pages.append((note,ss))
    need(pos==len(b)-4)
    return title,pages
def line(s,x1,y1,x2,y2):
    q=s[1];near=lambda a,b:abs(a-b)<=TOL
    if not (len(q)>=2 and near(q[0][0],x1) and near(q[0][1],y1) and near(q[-1][0],x2) and near(q[-1][1],y2)):
        return False
    dx,dy=x2-x1,y2-y1;length=math.hypot(dx,dy);furthest=-math.inf
    if length==0:return False
    for x,y,p in q:
        if not (min(x1,x2)-TOL<=x<=max(x1,x2)+TOL and min(y1,y2)-TOL<=y<=max(y1,y2)+TOL):return False
        progress=((x-x1)*dx+(y-y1)*dy)/length
        if progress<furthest-TOL:return False
        furthest=max(furthest,progress)
    return True
def pair(a,b,rotation=False):
    ta,pa=book(a);tb,pb=book(b);need(ta==tb and len(pa)==len(pb)==2 and pa[1]==pb[1]==("",[]) and pa[0][0]==pb[0][0]=="")
    aa=pa[0][1];bb=pb[0][1]
    if rotation:
        need(ta.startswith("QA-rotate-") and len(aa)==1 and len(bb)==2 and line(aa[0],.2,.4,.78,.4) and aa[0][0]==bb[0][0] and line(bb[1],.25,.6,.75,.6))
    else:
        need(ta.startswith("QA-geometry-") and len(aa)==4 and len(bb)==2)
        for s,args in zip(aa,[(.3,.25,.3,.75),(.7,.25,.7,.75),(.15,.15,.85,.15),(.7,.9,1,.9)]):need(line(s,*args))
        need(abs(aa[-1][1][-1][0]-1)<.00001 and bb[0][0]==aa[2][0] and bb[1][0]==aa[3][0])
def main():
    ap=argparse.ArgumentParser();ap.add_argument("mode",choices=["erase","rotation"]);ap.add_argument("before");ap.add_argument("after");a=ap.parse_args()
    try:pair(a.before,a.after,a.mode=="rotation")
    except (ValueError,UnicodeError,struct.error,OSError):raise SystemExit("Independent synthetic notebook geometry: REFUSED")
    print("Independent synthetic notebook geometry: PASS")
if __name__=="__main__":main()
