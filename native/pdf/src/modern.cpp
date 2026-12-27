// Included after the existing primitive helpers in core.cpp. This route is
// called exclusively after the separate bounded Java PDF structure preflight.
// No raw token rewriting, no incremental append, no page raster replacement.
#include "fpdf_doc.h"

struct ModernTarget {int page,index,type;Rect rect;FS_MATRIX matrix;std::u16string text;unsigned pixelWidth=0,pixelHeight=0;};
struct ModernRequest {int page,index,type;std::u16string expected,replacement;bool replace;float x,y,w,h;Bytes pixels;unsigned pixelWidth=0,pixelHeight=0;};
static bool nearf(float a,float b){return std::abs(a-b)<=0.025f;}
static bool nearRect(Rect a,Rect b){return nearf(a.l,b.l)&&nearf(a.r,b.r)&&nearf(a.b,b.b)&&nearf(a.t,b.t);}
static bool nearMatrix(FS_MATRIX a,FS_MATRIX b){return nearf(a.a,b.a)&&nearf(a.b,b.b)&&nearf(a.c,b.c)&&nearf(a.d,b.d)&&nearf(a.e,b.e)&&nearf(a.f,b.f);}
static FS_MATRIX matrixOf(FPDF_PAGEOBJECT o){FS_MATRIX m{};require(o&&FPDFPageObj_GetMatrix(o,&m));for(float f:{m.a,m.b,m.c,m.d,m.e,m.f})require(std::isfinite(f)&&std::abs(f)<=100000);return m;}
static Rect pageRect(FPDF_PAGE p,FPDF_PAGEOBJECT o){auto r=bounds(o);require(r.r>r.l&&r.t>r.b&&r.l>=0&&r.b>=0&&r.r<=FPDF_GetPageWidthF(p)&&r.t<=FPDF_GetPageHeightF(p));return r;}
static std::u16string modernText(FPDF_PAGEOBJECT o,FPDF_TEXTPAGE t){
 auto value=objtext(o,t);require(!value.empty()&&value.size()<=160);
 std::u16string extracted;int n=FPDFText_CountChars(t);require(n>=0&&n<=10000);
 for(int i=0;i<n;i++)if(FPDFText_GetTextObject(t,i)==o&&!FPDFText_IsGenerated(t,i)){
  require(FPDFText_HasUnicodeMapError(t,i)==0);unsigned u=FPDFText_GetUnicode(t,i);require(u>=32&&u!=127&&u!=0xfffd);appendUnicode(extracted,u);
 }
 require(extracted==value);return value;
}
static bool simpleReplacement(const std::u16string& text){
 // Preserve the existing embedded/standard font. No shaping guesses on
 // complex scripts; legacy verified shaping is retained as a distinct route.
 return !text.empty()&&text.size()<=160&&std::all_of(text.begin(),text.end(),[](char16_t c){return (c>=32&&c<=126)||(c>=0xa0&&c<=0xff);});
}
static void modernPageGuard(FPDF_PAGE p){
 rejectComplex(p);require(FPDFPage_CountObjects(p)<=400);
 int64_t pixels=0;
 for(int i=0;i<FPDFPage_CountObjects(p);i++){
  auto o=FPDFPage_GetObject(p,i);require(o);auto type=FPDFPageObj_GetType(o);
  if(type==FPDF_PAGEOBJ_IMAGE){unsigned w=0,h=0;require(FPDFImageObj_GetImagePixelSize(o,&w,&h)&&w>0&&h>0&&w<=1600&&h<=1600&&(pixels+=int64_t(w)*h)<=4000000);}
  if(type==FPDF_PAGEOBJ_PATH)require(FPDFPath_CountSegments(o)>=0&&FPDFPath_CountSegments(o)<=5000);
 }
}
static ModernTarget modernInspect(FPDF_PAGE p,FPDF_TEXTPAGE t,int page,int index){
 auto o=FPDFPage_GetObject(p,index);require(o);int kind=FPDFPageObj_GetType(o);require(kind==FPDF_PAGEOBJ_TEXT||kind==FPDF_PAGEOBJ_IMAGE);
 require(FPDFPageObj_CountMarks(o)==0);auto clip=FPDFPageObj_GetClipPath(o);require(!clip||FPDFClipPath_CountPaths(clip)<=0);
 auto m=matrixOf(o);require(m.a>0&&m.d>0&&std::abs(m.b)<0.0001&&std::abs(m.c)<0.0001);
 ModernTarget result{page,index,kind,pageRect(p,o),m,{}};
 if(kind==FPDF_PAGEOBJ_TEXT){
  require(FPDFTextObj_GetTextRenderMode(o)==FPDF_TEXTRENDERMODE_FILL);float size=0;require(FPDFTextObj_GetFontSize(o,&size)&&size>=4&&size<=144);
  unsigned r,g,b,a;require(FPDFPageObj_GetFillColor(o,&r,&g,&b,&a)&&a==255);
  result.text=modernText(o,t);
 }else require(FPDFImageObj_GetImagePixelSize(o,&result.pixelWidth,&result.pixelHeight));
 // Candidate must be independently movable without hiding existing content.
 for(int i=0;i<FPDFPage_CountObjects(p);i++)if(i!=index)require(!overlap(expanded(result.rect,2),bounds(FPDFPage_GetObject(p,i))));
 return result;
}
static std::vector<ModernTarget> modernEnumerateCore(const Bytes& in){
 std::lock_guard<std::mutex> guard(worker);require(in.size()>=40&&in.size()<=16*1024*1024);Init init;
 Doc d{FPDF_LoadMemDocument64(in.data(),in.size(),nullptr)};docGuard(d.d);
 std::vector<ModernTarget> out;
 for(int j=0;j<FPDF_GetPageCount(d.d);j++){
  Page p{FPDF_LoadPage(d.d,j)};modernPageGuard(p.p);Text t{FPDFText_LoadPage(p.p)};require(t.t&&FPDFText_CountChars(t.t)<=10000);
  for(int i=0;i<FPDFPage_CountObjects(p.p);i++){try{out.push_back(modernInspect(p.p,t.t,j,i));require(out.size()<=1024);}catch(const std::exception&){}}
 }
 require(!out.empty()&&out.size()<=1024);return out;
}
static Bytes imageRaw(FPDF_PAGEOBJECT o){auto n=FPDFImageObj_GetImageDataRaw(o,nullptr,0);require(n>0&&n<=4*1024*1024);Bytes b(n+1);require(FPDFImageObj_GetImageDataRaw(o,b.data(),b.size())==n);b.resize(n);return b;}
static std::string fontName(FPDF_PAGEOBJECT o){auto font=FPDFTextObj_GetFont(o);require(font);char buffer[512]={};auto n=FPDFFont_GetBaseFontName(font,buffer,sizeof buffer);require(n>0&&n<=sizeof buffer);return buffer;}
static void sameColor(FPDF_PAGEOBJECT a,FPDF_PAGEOBJECT b,bool stroke){
 unsigned ar,ag,ab,aa,br,bg,bb,ba;
 bool x=stroke?FPDFPageObj_GetStrokeColor(a,&ar,&ag,&ab,&aa):FPDFPageObj_GetFillColor(a,&ar,&ag,&ab,&aa);
 bool y=stroke?FPDFPageObj_GetStrokeColor(b,&br,&bg,&bb,&ba):FPDFPageObj_GetFillColor(b,&br,&bg,&bb,&ba);
 require(x==y);if(x)require(ar==br&&ag==bg&&ab==bb&&aa==ba);
}
static void samePath(FPDF_PAGEOBJECT a,FPDF_PAGEOBJECT b){
 int n=FPDFPath_CountSegments(a);require(n>=0&&n==FPDFPath_CountSegments(b));
 for(int i=0;i<n;i++){auto x=FPDFPath_GetPathSegment(a,i),y=FPDFPath_GetPathSegment(b,i);require(x&&y&&FPDFPathSegment_GetType(x)==FPDFPathSegment_GetType(y)&&FPDFPathSegment_GetClose(x)==FPDFPathSegment_GetClose(y));float ax,ay,bx,by;require(FPDFPathSegment_GetPoint(x,&ax,&ay)&&FPDFPathSegment_GetPoint(y,&bx,&by)&&nearf(ax,bx)&&nearf(ay,by));}
 int af,bf;FPDF_BOOL as,bs;require(FPDFPath_GetDrawMode(a,&af,&as)&&FPDFPath_GetDrawMode(b,&bf,&bs)&&af==bf&&as==bs);
 sameColor(a,b,false);sameColor(a,b,true);float x,y;require(FPDFPageObj_GetStrokeWidth(a,&x)&&FPDFPageObj_GetStrokeWidth(b,&y)&&nearf(x,y));
 require(FPDFPageObj_GetLineJoin(a)==FPDFPageObj_GetLineJoin(b)&&FPDFPageObj_GetLineCap(a)==FPDFPageObj_GetLineCap(b));
 int dn=FPDFPageObj_GetDashCount(a);require(dn>=0&&dn<=256&&dn==FPDFPageObj_GetDashCount(b));if(dn){std::vector<float> da(dn),db(dn);require(FPDFPageObj_GetDashArray(a,da.data(),dn)&&FPDFPageObj_GetDashArray(b,db.data(),dn)&&FPDFPageObj_GetDashPhase(a,&x)&&FPDFPageObj_GetDashPhase(b,&y)&&nearf(x,y));for(int i=0;i<dn;i++)require(nearf(da[i],db[i]));}
}
static Bytes bitmapRgb(FPDF_PAGEOBJECT o,unsigned w,unsigned h){
 Bitmap bitmap{FPDFImageObj_GetBitmap(o)};require(bitmap.b&&FPDFBitmap_GetWidth(bitmap.b)==int(w)&&FPDFBitmap_GetHeight(bitmap.b)==int(h));
 int format=FPDFBitmap_GetFormat(bitmap.b),channels=format==FPDFBitmap_BGR?3:4;
 require(format==FPDFBitmap_BGR||format==FPDFBitmap_BGRx||format==FPDFBitmap_BGRA);
 auto* src=(const unsigned char*)FPDFBitmap_GetBuffer(bitmap.b);int stride=FPDFBitmap_GetStride(bitmap.b);require(src&&stride>=int(w)*channels);Bytes result(size_t(w)*h*3);
 for(unsigned y=0;y<h;y++)for(unsigned x=0;x<w;x++){auto i=src+y*stride+x*channels;auto at=(y*w+x)*3;if(format==FPDFBitmap_BGRA)require(i[3]==255);result[at]=i[2];result[at+1]=i[1];result[at+2]=i[0];}
 return result;
}
static void replaceBitmap(FPDF_PAGE p,FPDF_PAGEOBJECT obj,const ModernRequest& q){
 unsigned w=0,h=0;require(FPDFImageObj_GetImagePixelSize(obj,&w,&h)&&w==q.pixelWidth&&h==q.pixelHeight&&w>0&&h>0&&w<=1024&&h<=1024&&q.pixels.size()==size_t(w)*h*3);
 Bitmap bitmap{FPDFBitmap_CreateEx(w,h,FPDFBitmap_BGR,nullptr,0)};require(bitmap.b);auto* dst=(unsigned char*)FPDFBitmap_GetBuffer(bitmap.b);int stride=FPDFBitmap_GetStride(bitmap.b);require(dst&&stride>=int(w)*3);
 for(unsigned y=0;y<h;y++)for(unsigned x=0;x<w;x++){auto at=(y*w+x)*3;auto i=dst+y*stride+x*3;i[0]=q.pixels[at+2];i[1]=q.pixels[at+1];i[2]=q.pixels[at];}
 FPDF_PAGE pages[]={p};require(FPDFImageObj_SetBitmap(pages,1,obj,bitmap.b));
}
static void sameObject(FPDF_PAGEOBJECT a,FPDF_TEXTPAGE at,FPDF_PAGEOBJECT b,FPDF_TEXTPAGE bt,bool selected,const std::u16string& expected,const ModernRequest* request){
 int kind=FPDFPageObj_GetType(a);require(kind==FPDFPageObj_GetType(b)&&FPDFPageObj_CountMarks(a)==FPDFPageObj_CountMarks(b));
 if(!selected)require(nearRect(bounds(a),bounds(b))&&nearMatrix(matrixOf(a),matrixOf(b)));
 if(kind==FPDF_PAGEOBJ_TEXT){float as,bs;require(FPDFTextObj_GetFontSize(a,&as)&&FPDFTextObj_GetFontSize(b,&bs)&&nearf(as,bs)&&fontName(a)==fontName(b)&&FPDFTextObj_GetTextRenderMode(a)==FPDFTextObj_GetTextRenderMode(b));sameColor(a,b,false);sameColor(a,b,true);
  if(selected)require(modernText(b,bt)==expected);else require(objtext(a,at)==objtext(b,bt));
 }else if(kind==FPDF_PAGEOBJ_IMAGE){unsigned aw,ah,bw,bh;require(FPDFImageObj_GetImagePixelSize(a,&aw,&ah)&&FPDFImageObj_GetImagePixelSize(b,&bw,&bh)&&aw==bw&&ah==bh);if(selected&&request&&!request->pixels.empty())require(bitmapRgb(b,bw,bh)==request->pixels);else require(imageRaw(a)==imageRaw(b));}
 else {require(kind==FPDF_PAGEOBJ_PATH&&!selected);samePath(a,b);}
}
static Bytes metadata(FPDF_DOCUMENT d,const char* k){auto n=FPDF_GetMetaText(d,k,nullptr,0);require(n<=65536);Bytes b(n);if(n)require(FPDF_GetMetaText(d,k,b.data(),n)==n);return b;}
struct ModernPlan {ModernRequest request;ModernTarget before;Rect after;FS_MATRIX afterMatrix;};
static bool safeRect(FPDF_PAGE p,Rect r){return r.l>=0&&r.b>=0&&r.r>r.l&&r.t>r.b&&r.r<=FPDF_GetPageWidthF(p)&&r.t<=FPDF_GetPageHeightF(p);}
static Bytes modernStageCore(const Bytes& in,const std::vector<ModernRequest>& requests){
 std::lock_guard<std::mutex> lock(worker);require(in.size()>=40&&in.size()<=16*1024*1024&&!requests.empty()&&requests.size()<=8);
 Init init;Doc d{FPDF_LoadMemDocument64(in.data(),in.size(),nullptr)};docGuard(d.d);int count=FPDF_GetPageCount(d.d);
 std::set<std::pair<int,int>> identities;std::vector<ModernPlan> plans;size_t pixelBytes=0;
 for(const auto& q:requests){require(q.page>=0&&q.page<count&&q.index>=0&&identities.insert({q.page,q.index}).second);
  for(float f:{q.x,q.y,q.w,q.h})require(std::isfinite(f)&&f>=0&&f<=1600);
  Page p{FPDF_LoadPage(d.d,q.page)};modernPageGuard(p.p);Text t{FPDFText_LoadPage(p.p)};require(t.t&&q.index<FPDFPage_CountObjects(p.p));
  auto target=modernInspect(p.p,t.t,q.page,q.index);require(target.type==q.type&&target.text==q.expected);
  if(q.type==FPDF_PAGEOBJ_TEXT){require(q.w==0&&q.h==0&&q.pixels.empty());if(q.replace)require(simpleReplacement(q.replacement)&&q.replacement!=q.expected);}
  else {require(q.type==FPDF_PAGEOBJ_IMAGE&&!q.replace&&q.w>0&&q.h>0);if(!q.pixels.empty())require(q.pixelWidth>0&&q.pixelHeight>0&&q.pixelWidth<=1024&&q.pixelHeight<=1024&&q.pixels.size()==size_t(q.pixelWidth)*q.pixelHeight*3&&(pixelBytes+=q.pixels.size())<=8*1024*1024);}
  require(q.replace||!q.pixels.empty()||!nearf(q.x,target.rect.l)||!nearf(q.y,target.rect.b)||(q.type==FPDF_PAGEOBJ_IMAGE&&(!nearf(q.w,target.rect.r-target.rect.l)||!nearf(q.h,target.rect.t-target.rect.b))));
  plans.push_back({q,target,target.rect,target.matrix});
 }
 for(int page=0;page<count;page++){
  bool any=false;for(auto& plan:plans)if(plan.request.page==page)any=true;if(!any)continue;
  Page p{FPDF_LoadPage(d.d,page)};modernPageGuard(p.p);
  for(auto& plan:plans)if(plan.request.page==page){
   auto& q=plan.request;auto o=FPDFPage_GetObject(p.p,q.index);require(o);
   FS_MATRIX m=matrixOf(o);
   if(q.replace){std::u16string u=q.replacement;u.push_back(0);require(FPDFText_SetText(o,reinterpret_cast<const unsigned short*>(u.data())));}
   auto r=bounds(o);
   if(q.type==FPDF_PAGEOBJ_IMAGE){
    if(!q.pixels.empty()){replaceBitmap(p.p,o,q);r=bounds(o);m=matrixOf(o);}
    require(r.r>r.l&&r.t>r.b);m.a*=q.w/(r.r-r.l);m.d*=q.h/(r.t-r.b);require(FPDFPageObj_SetMatrix(o,&m));r=bounds(o);
   }
   m.e+=q.x-r.l;m.f+=q.y-r.b;require(FPDFPageObj_SetMatrix(o,&m));r=bounds(o);require(safeRect(p.p,r)&&nearf(r.l,q.x)&&nearf(r.b,q.y));
   if(q.type==FPDF_PAGEOBJ_IMAGE)require(nearf(r.r-r.l,q.w)&&nearf(r.t-r.b,q.h));
   for(int i=0;i<FPDFPage_CountObjects(p.p);i++)if(i!=q.index)require(!overlap(expanded(r,2),bounds(FPDFPage_GetObject(p.p,i))));
   plan.after=r;plan.afterMatrix=m;
  }
  for(auto& x:plans)for(auto& y:plans)if(&x!=&y&&x.request.page==page&&y.request.page==page){require(!overlap(expanded(x.after,2),expanded(y.after,2))&&!overlap(expanded(x.before.rect,2),expanded(y.after,2)));}
  require(FPDFPage_GenerateContent(p.p));
 }
 Writer writer;require(FPDF_SaveAsCopy(d.d,&writer,FPDF_NO_INCREMENTAL)&&!writer.data.empty());
 Doc original{FPDF_LoadMemDocument64(in.data(),in.size(),nullptr)},after{FPDF_LoadMemDocument64(writer.data.data(),writer.data.size(),nullptr)};docGuard(original.d);docGuard(after.d);
 require(FPDF_GetPageCount(original.d)==FPDF_GetPageCount(after.d));
 for(const char* k:{"Title","Author","Subject","Keywords","Creator","Producer","CreationDate"})require(metadata(original.d,k)==metadata(after.d,k));
 for(int page=0;page<count;page++){
  Page a{FPDF_LoadPage(original.d,page)},b{FPDF_LoadPage(after.d,page)};modernPageGuard(a.p);modernPageGuard(b.p);
  Text at{FPDFText_LoadPage(a.p)},bt{FPDFText_LoadPage(b.p)};require(at.t&&bt.t&&FPDFPage_CountObjects(a.p)==FPDFPage_CountObjects(b.p));
  std::vector<Rect> areas;
  for(auto& p:plans)if(p.request.page==page){areas.push_back(p.before.rect);areas.push_back(p.after);}
  for(int i=0;i<FPDFPage_CountObjects(a.p);i++){
   auto ao=FPDFPage_GetObject(a.p,i),bo=FPDFPage_GetObject(b.p,i);
   auto sel=std::find_if(plans.begin(),plans.end(),[&](auto& p){return p.request.page==page&&p.request.index==i;});
   bool selected=sel!=plans.end();sameObject(ao,at.t,bo,bt.t,selected,selected?(sel->request.replace?sel->request.replacement:sel->request.expected):u"",selected?&sel->request:nullptr);
   if(selected)require(nearRect(bounds(bo),sel->after)&&nearMatrix(matrixOf(bo),sel->afterMatrix));
  }
  pageCompare(a.p,b.p,areas);
  if(areas.empty())require(extract(a.p)==extract(b.p));
 }
 return writer.data;
}
