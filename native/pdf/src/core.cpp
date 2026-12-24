#include "fpdfview.h"
#include "fpdf_edit.h"
#include "fpdf_text.h"
#include "fpdf_save.h"
#include "fpdf_signature.h"
#include "fpdf_catalog.h"
#include "fpdf_formfill.h"
#include "fpdf_annot.h"
#include "fpdf_transformpage.h"
#include <cmath>
#include <set>
#include <memory>
#include "hb.h"
#include "hb-ot.h"
#include <vector>
#include <string>
#include <sstream>
#include <iomanip>
#include <stdexcept>
#include <mutex>
#include <algorithm>
#include <cstring>
#include <fstream>
#include <iostream>
using Bytes=std::vector<unsigned char>;
static std::mutex worker;
static void check(bool v,int line){if(!v){
#ifdef HOST_DEBUG
 std::cerr<<"native refusal line "<<line<<"\n";
#endif
 throw std::runtime_error("refused: validation or unsupported input");}}
#define require(v) check((v),__LINE__)
struct Doc{FPDF_DOCUMENT d;~Doc(){if(d)FPDF_CloseDocument(d);}};
struct Page{FPDF_PAGE p;~Page(){if(p)FPDF_ClosePage(p);}};
struct Text{FPDF_TEXTPAGE t;~Text(){if(t)FPDFText_ClosePage(t);}};
struct Font{FPDF_FONT f;~Font(){if(f)FPDFFont_Close(f);}};
struct HBFont{hb_font_t* f;~HBFont(){hb_font_destroy(f);}};
struct Buffer{hb_buffer_t* b=hb_buffer_create();~Buffer(){hb_buffer_destroy(b);}};
struct Glyph{unsigned gid;std::u16string cluster;double x,y;};
static std::vector<Glyph> shape(const Bytes& font, const std::u16string& value,float size){
 auto* blob=hb_blob_create((const char*)font.data(),font.size(),HB_MEMORY_MODE_READONLY,nullptr,nullptr);
 auto* face=hb_face_create(blob,0);hb_blob_destroy(blob);
 unsigned upem=hb_face_get_upem(face);HBFont hf{hb_font_create(face)};hb_face_destroy(face);require(upem>0);hb_ot_font_set_funcs(hf.f);hb_font_set_scale(hf.f,upem,upem);
 std::vector<Glyph> result;int cursor=0;
 // Supported replacement is ASCII, or Arabic (letters/marks/spaces)
 // with optional single terminal ASCII run. Complex bidi is refused.
 std::vector<std::pair<std::u16string,hb_direction_t>> runs;
 bool arabic=false; size_t split=value.size();
 for(size_t j=0;j<value.size();j++){
  auto c=value[j];bool ar=(c>=0x0621&&c<=0x064A)||(c>=0x064B&&c<=0x065F)||c==0x0670;
  bool ascii=(c>=32&&c<=126);
  require(ar||ascii);
  if(ar){require(split==value.size());arabic=true;}
  else if(arabic&&c!=u' '&&split==value.size()){require(j>0&&value[j-1]==u' ');split=j;}
 }
 if(arabic){
  require(value.front()>=0x0621&&value.front()<=0x064A);
  if(split<value.size()){for(size_t k=split;k<value.size();k++){auto c=value[k];require(c==u' '||(c>=u'0'&&c<=u'9')||(c>=u'A'&&c<=u'Z')||(c>=u'a'&&c<=u'z'));}runs.push_back({value.substr(split),HB_DIRECTION_LTR});}
  runs.push_back({value.substr(0,split),HB_DIRECTION_RTL});
 } else runs.push_back({value,HB_DIRECTION_LTR});
 for(auto run: runs){
  Buffer b;hb_buffer_add_utf16(b.b,(const uint16_t*)run.first.data(),run.first.size(),0,run.first.size());
  hb_buffer_guess_segment_properties(b.b);hb_buffer_set_direction(b.b,run.second);hb_shape(hf.f,b.b,nullptr,0);
  unsigned count;auto* info=hb_buffer_get_glyph_infos(b.b,&count);auto* pos=hb_buffer_get_glyph_positions(b.b,&count);require(count>0 && count<=100);
  std::vector<unsigned> cs;for(unsigned i=0;i<count;i++)cs.push_back(info[i].cluster);cs.push_back(run.first.size());std::sort(cs.begin(),cs.end());cs.erase(std::unique(cs.begin(),cs.end()),cs.end());
  std::vector<unsigned> seen;
  for(unsigned i=0;i<count;i++){
   auto c=info[i].cluster;require(info[i].codepoint>0 && info[i].codepoint<65536 && c<run.first.size());
   auto next=*std::upper_bound(cs.begin(),cs.end(),c);
   std::u16string v=std::find(seen.begin(),seen.end(),c)==seen.end()?run.first.substr(c,next-c):u"\uFEFF";seen.push_back(c);
   result.push_back({info[i].codepoint,v,(cursor+pos[i].x_offset)*size/upem,pos[i].y_offset*size/upem});cursor+=pos[i].x_advance;
  }
 }
 require(cursor*size/upem<1000 && result.size()<150);return result;
}
struct Writer:FPDF_FILEWRITE{Bytes data;Writer(){version=1;WriteBlock=write;}static int write(FPDF_FILEWRITE* p,const void* ptr,unsigned long n){auto* w=static_cast<Writer*>(p);if(n>8000000 || w->data.size()+n>8000000)return 0;auto* b=(const unsigned char*)ptr;w->data.insert(w->data.end(),b,b+n);return 1;}};
std::u16string extract(FPDF_PAGE p){Text t{FPDFText_LoadPage(p)};require(t.t);int n=FPDFText_CountChars(t.t);require(n>=0 && n<10000);std::vector<unsigned short> b(n+1);FPDFText_GetText(t.t,0,n,b.data());return std::u16string((const char16_t*)b.data());}
std::u16string normalized(std::u16string s){std::u16string out; bool space=false;for(auto c:s){if(c==u' '||c==u'\r'||c==u'\n'||c==u'\t'){space=!out.empty();continue;}if(space)out+=u' ';space=false;out+=c;}return out;}
struct Init{Init(){FPDF_InitLibrary();}~Init(){FPDF_DestroyLibrary();}};
struct Rect{float l,b,r,t;};
static bool overlap(Rect a,Rect b){return a.l<b.r&&a.r>b.l&&a.b<b.t&&a.t>b.b;}
static Rect bounds(FPDF_PAGEOBJECT o){Rect r{};require(FPDFPageObj_GetBounds(o,&r.l,&r.b,&r.r,&r.t)&&std::isfinite(r.l)&&std::isfinite(r.r)&&std::isfinite(r.b)&&std::isfinite(r.t));return r;}
static bool asciiText(std::u16string x){return !x.empty()&&x.size()<=80&&std::all_of(x.begin(),x.end(),[](auto c){return c>=32&&c<=126;});}
static std::u16string objtext(FPDF_PAGEOBJECT o,FPDF_TEXTPAGE t){auto n=FPDFTextObj_GetText(o,t,nullptr,0);require(n>0&&n<=4096);std::vector<unsigned short>b(n/2+1);require(FPDFTextObj_GetText(o,t,b.data(),n)==n);return std::u16string((const char16_t*)b.data());}
static std::string narrow(const std::u16string& s){return std::string(s.begin(),s.end());}
// This is an intentionally conservative container gate, not a general PDF parser.
// Reject escaped PDF names, structural features and unknown font mappings.
static void rawGuard(const Bytes& in){
 require(in.size()>=8&&in.size()<=16*1024*1024&&!memcmp(in.data(),"%PDF-",5));
 std::string x(in.begin(),in.end());
 for(const char* k:{"/ObjStm","/XRefStm","/Encrypt","/ToUnicode","/Differences","/ActualText","/StructTreeRoot","/ByteRange","/Sig","/Prev","/JavaScript","/JS","/Launch","/EmbeddedFile","/RichMedia","/XFA","/Type3","/CIDFontType0","/CIDFontType2","/Type0","/ExtGState","/Mask","/SMask"}) require(x.find(k)==std::string::npos);
 for(size_t i=0;i+3<x.size();i++)if(x[i]=='/'){
  size_t j=i+1;while(j<x.size()&&j-i<150&&(std::isalnum((unsigned char)x[j])||x[j]=='#'||x[j]=='_'||x[j]=='-')){require(x[j]!='#');j++;}
 }
}
static void docGuard(FPDF_DOCUMENT d){require(d&&FPDF_GetSecurityHandlerRevision(d)<0&&FPDF_GetSignatureCount(d)==0&&!FPDFCatalog_IsTagged(d)&&FPDF_GetFormType(d)==0);int n=FPDF_GetPageCount(d);require(n>0&&n<=16);}
static void pageGuard(FPDF_PAGE p){require(p&&FPDFPage_GetRotation(p)==0&&FPDF_GetPageWidthF(p)>0&&FPDF_GetPageHeightF(p)>0&&FPDF_GetPageWidthF(p)<=1600&&FPDF_GetPageHeightF(p)<=1600&&FPDFPage_CountObjects(p)>=0&&FPDFPage_CountObjects(p)<=800&&FPDFPage_GetAnnotCount(p)==0);}
struct Candidate{int page,object;Rect r;float size;FS_MATRIX m;std::u16string text;std::string font;unsigned rcol,gcol,bcol,acol;};
static Candidate inspect(FPDF_PAGE p,FPDF_TEXTPAGE tp,int page,int i){
 FPDF_PAGEOBJECT o=FPDFPage_GetObject(p,i);require(o&&FPDFPageObj_GetType(o)==FPDF_PAGEOBJ_TEXT&&FPDFPageObj_CountMarks(o)==0&&FPDFTextObj_GetTextRenderMode(o)==FPDF_TEXTRENDERMODE_FILL);
 Candidate c{};c.page=page;c.object=i;c.r=bounds(o);c.text=objtext(o,tp);require(asciiText(c.text));
 require(FPDFTextObj_GetFontSize(o,&c.size)&&c.size>=8&&c.size<=48&&FPDFPageObj_GetMatrix(o,&c.m));
 require(std::abs(c.m.a-1)<0.001&&std::abs(c.m.d-1)<0.001&&std::abs(c.m.b)<0.001&&std::abs(c.m.c)<0.001&&std::isfinite(c.m.e)&&std::isfinite(c.m.f));
 require(FPDFPageObj_GetFillColor(o,&c.rcol,&c.gcol,&c.bcol,&c.acol)&&c.acol==255);
 auto clip=FPDFPageObj_GetClipPath(o);require(!clip||FPDFClipPath_CountPaths(clip)<=0);
 auto f=FPDFTextObj_GetFont(o);require(f&&FPDFFont_GetIsEmbedded(f)==0);
 char base[128]={};auto n=FPDFFont_GetBaseFontName(f,base,sizeof base);require(n>0&&n<=sizeof base);
 c.font=base;require(c.font=="Helvetica"||c.font=="Times-Roman"||c.font=="Courier");
 // Exact object-level logical text must agree with per-character Unicode mapping without generated characters/errors.
 std::u16string chars;int count=FPDFText_CountChars(tp);require(count>=0&&count<=40000);
 for(int j=0;j<count;j++)if(FPDFText_GetTextObject(tp,j)==o&&!FPDFText_IsGenerated(tp,j)){require(FPDFText_HasUnicodeMapError(tp,j)==0);unsigned u=FPDFText_GetUnicode(tp,j);require(u>=32&&u<=126);chars+=char16_t(u);}
 require(chars==c.text);
 require(c.r.l>=0&&c.r.b>=0&&c.r.r<=FPDF_GetPageWidthF(p)&&c.r.t<=FPDF_GetPageHeightF(p));
 return c;
}
static void rejectComplex(FPDF_PAGE p){pageGuard(p);for(int i=0;i<FPDFPage_CountObjects(p);i++){auto o=FPDFPage_GetObject(p,i);require(o);int type=FPDFPageObj_GetType(o);require(type==FPDF_PAGEOBJ_TEXT||type==FPDF_PAGEOBJ_PATH||type==FPDF_PAGEOBJ_IMAGE);}}
static std::vector<Candidate> enumerateCore(const Bytes& in){
 std::lock_guard<std::mutex> lock(worker);rawGuard(in);Init init;Doc d{FPDF_LoadMemDocument64(in.data(),in.size(),nullptr)};docGuard(d.d);std::vector<Candidate> out;
 for(int page=0;page<FPDF_GetPageCount(d.d);page++){Page p{FPDF_LoadPage(d.d,page)};rejectComplex(p.p);Text tp{FPDFText_LoadPage(p.p)};require(tp.t);
 for(int i=0;i<FPDFPage_CountObjects(p.p);i++)try{auto c=inspect(p.p,tp.t,page,i);bool clean=true;for(int j=0;j<FPDFPage_CountObjects(p.p);j++)if(i!=j&&overlap(c.r,bounds(FPDFPage_GetObject(p.p,j))))clean=false;if(clean)out.push_back(c);}catch(const std::exception&){}
 }
 require(!out.empty());return out;
}
struct Bitmap{FPDF_BITMAP b;~Bitmap(){if(b)FPDFBitmap_Destroy(b);}};
static Bytes raster(FPDF_PAGE p,int& w,int& h){w=(int)std::ceil(FPDF_GetPageWidthF(p));h=(int)std::ceil(FPDF_GetPageHeightF(p));require(w>0&&h>0&&w<=1600&&h<=1600);Bitmap b{FPDFBitmap_Create(w,h,0)};require(b.b);FPDFBitmap_FillRect(b.b,0,0,w,h,0xFFFFFFFF);FPDF_RenderPageBitmap(b.b,p,0,0,w,h,0,FPDF_ANNOT);auto* ptr=(unsigned char*)FPDFBitmap_GetBuffer(b.b);int stride=FPDFBitmap_GetStride(b.b);require(ptr&&stride>=w*4);Bytes v;v.reserve(w*h*4);for(int i=0;i<h;i++)v.insert(v.end(),ptr+i*stride,ptr+i*stride+w*4);return v;}
struct EditRequest{int page,index;std::u16string expected,replacement;};
struct Plan{EditRequest request;Candidate candidate;Rect area;std::vector<Glyph> glyphs;unsigned cidStart;};
static Rect expanded(Rect r,float margin){return {r.l-margin,r.b-margin,r.r+margin,r.t+margin};}
static void pageCompare(FPDF_PAGE a,FPDF_PAGE b,const std::vector<Rect>& areas){
 int aw,ah,bw,bh;auto x=raster(a,aw,ah),y=raster(b,bw,bh);require(aw==bw&&ah==bh);std::vector<bool> changed(areas.size(),false);
 for(int j=0;j<ah;j++)for(int i=0;i<aw;i++)if(memcmp(x.data()+4*(j*aw+i),y.data()+4*(j*aw+i),4)){
  bool allowed=false;
  for(size_t k=0;k<areas.size();k++){auto r=areas[k];if(i>=std::floor(r.l)-4&&i<=std::ceil(r.r)+4&&ah-j>=std::floor(r.b)-4&&ah-j<=std::ceil(r.t)+4){allowed=true;changed[k]=true;}}
#ifdef HOST_DEBUG
  if(!allowed){std::cerr<<"unexpected pixel "<<i<<","<<j<<" in "<<aw<<"x"<<ah<<"; allowed";for(auto r:areas)std::cerr<<" ["<<r.l<<","<<r.b<<","<<r.r<<","<<r.t<<"]";std::cerr<<"\n";}
#endif
  require(allowed);
 }
 for(bool v:changed)require(v);
}
// A single CID font and global CID map is mandatory: independently embedding
// the same font name per edit caused visual glyph map aliasing in independent rendering.
static FPDF_FONT batchFont(FPDF_DOCUMENT d,const Bytes& font,std::vector<Plan>& plans){
 Bytes gids{0,0};std::ostringstream cmap;
 cmap<<"/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n/CMapName /BatchUnicode def\n/CMapType 2 def\n1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n";
 std::vector<std::u16string> mappings;
 for(auto& x:plans){x.cidStart=mappings.size()+1;for(auto& g:x.glyphs){gids.push_back(g.gid>>8);gids.push_back(g.gid&255);mappings.push_back(g.cluster);}}
 require(!mappings.empty()&&mappings.size()<=1200);
 for(size_t begin=0;begin<mappings.size();begin+=100){
  size_t end=std::min(begin+100,mappings.size());cmap<<std::dec<<(end-begin)<<" beginbfchar\n";
  for(size_t i=begin;i<end;i++){cmap<<"<"<<std::hex<<std::setw(4)<<std::setfill('0')<<i+1<<"> <";for(auto ch:mappings[i])cmap<<std::setw(4)<<(unsigned)ch;cmap<<">\n";}
  cmap<<"endbfchar\n";
 }
 cmap<<"endcmap\nCMapName currentdict /CMap defineresource pop\nend end\n";
 return FPDFText_LoadCidType2Font(d,font.data(),font.size(),cmap.str().c_str(),gids.data(),gids.size());
}
static Rect replaceObject(FPDF_DOCUMENT d,FPDF_PAGE p,FPDF_FONT f,const Plan& plan){
 const Candidate& c=plan.candidate;const auto& replacement=plan.request.replacement;
 auto target=FPDFPage_GetObject(p,plan.request.index);require(target);
 const auto& glyphs=plan.glyphs;
 require(FPDFPage_RemoveObject(p,target));FPDFPageObj_Destroy(target);
 FPDF_PAGEOBJECTMARK mark=nullptr;Bytes actual{254,255};for(auto ch:replacement+u" "){actual.push_back(ch>>8);actual.push_back(ch&255);}
 Rect area=c.r;std::vector<FPDF_PAGEOBJECT> unaffected;for(int z=0;z<FPDFPage_CountObjects(p);z++)unaffected.push_back(FPDFPage_GetObject(p,z));unsigned i=0;
 for(auto&g:glyphs){auto o=FPDFPageObj_CreateTextObj(d,f,c.size);require(o);unsigned cid=plan.cidStart+i++;FS_MATRIX m{1,0,0,1,(float)(c.m.e+g.x),(float)(c.m.f+g.y)};
  if(!FPDFText_SetCharcodes(o,&cid,1)||!FPDFPageObj_SetMatrix(o,&m)||!FPDFPageObj_SetFillColor(o,c.rcol,c.gcol,c.bcol,c.acol)){FPDFPageObj_Destroy(o);require(false);}
  if(!mark){mark=FPDFPageObj_AddMark(o,"Span");if(!mark||!FPDFPageObjMark_SetBlobParam(d,o,mark,"ActualText",actual.data(),actual.size())){FPDFPageObj_Destroy(o);require(false);}}
  else if(!FPDFPageObj_AddExistingMark(o,mark)){FPDFPageObj_Destroy(o);require(false);}
  auto r=bounds(o);area={std::min(area.l,r.l),std::min(area.b,r.b),std::max(area.r,r.r),std::max(area.t,r.t)};if(!FPDFPage_InsertObjectAtIndex(p,o,plan.request.index+i-1)){FPDFPageObj_Destroy(o);require(false);}
 }
 require(area.l>=0&&area.b>=0&&area.r<=FPDF_GetPageWidthF(p)&&area.t<=FPDF_GetPageHeightF(p));
 for(auto o:unaffected)require(!overlap(expanded(area,4),bounds(o)));
 return area;
}
static std::u16string fingerprint(FPDF_PAGEOBJECT o,FPDF_TEXTPAGE t){
 auto r=bounds(o);std::ostringstream s;s<<FPDFPageObj_GetType(o)<<":"<<std::fixed<<std::setprecision(2)<<r.l<<","<<r.b<<","<<r.r<<","<<r.t<<":";
 auto n=s.str();std::u16string out(n.begin(),n.end());if(FPDFPageObj_GetType(o)==FPDF_PAGEOBJ_TEXT)out+=objtext(o,t);return out;
}
static void verifyRegion(FPDF_TEXTPAGE t,Rect area,const std::u16string& expected){
 auto n=FPDFText_GetBoundedText(t,area.l-1,area.t+1,area.r+1,area.b-1,nullptr,0);
 require(n>0&&n<4096);std::vector<unsigned short> region(n+1);FPDFText_GetBoundedText(t,area.l-1,area.t+1,area.r+1,area.b-1,region.data(),n+1);
 require(normalized(std::u16string((const char16_t*)region.data()))==normalized(expected));
}
static void appendUnicode(std::u16string& s,unsigned u){if(u==0)return;require(u<=0x10ffff);if(u<=0xffff)s+=char16_t(u);else{u-=0x10000;s+=char16_t(0xd800+(u>>10));s+=char16_t(0xdc00+(u&0x3ff));}}
static std::u16string expectedPage(FPDF_PAGE p,FPDF_TEXTPAGE t,int page,const std::vector<Plan>& plans){
 std::vector<std::pair<FPDF_PAGEOBJECT,const Plan*>> selected;
 for(auto& x:plans)if(x.request.page==page)selected.push_back({FPDFPage_GetObject(p,x.request.index),&x});
 std::set<FPDF_PAGEOBJECT> seen;
 std::u16string original,expected;int n=FPDFText_CountChars(t);require(n>=0&&n<10000);
 for(int j=0;j<n;j++){
  unsigned u=FPDFText_GetUnicode(t,j);appendUnicode(original,u);auto o=FPDFText_GetTextObject(t,j);
  auto it=std::find_if(selected.begin(),selected.end(),[&](auto& x){return x.first==o;});
  if(it==selected.end()||FPDFText_IsGenerated(t,j)==1)appendUnicode(expected,u);
  else if(seen.insert(o).second)expected+=it->second->request.replacement;
 }
 require(seen.size()==selected.size()&&normalized(original)==normalized(extract(p)));
 return normalized(expected);
}
Bytes editBatchCore(const Bytes& in,const Bytes& font,std::vector<EditRequest> requests){
 std::lock_guard<std::mutex> lock(worker);rawGuard(in);require(font.size()==759720&&!requests.empty()&&requests.size()<=8);
 Init init;Doc d{FPDF_LoadMemDocument64(in.data(),in.size(),nullptr)};docGuard(d.d);int pages=FPDF_GetPageCount(d.d);
 std::sort(requests.begin(),requests.end(),[](auto&a,auto&b){return a.page==b.page?a.index>b.index:a.page<b.page;});
 std::set<std::pair<int,int>> identities;
 for(auto& q:requests){require(q.page>=0&&q.page<pages&&q.index>=0&&q.expected.size()>0&&q.expected.size()<=80&&q.replacement.size()>0&&q.replacement.size()<=80&&normalized(q.expected)!=normalized(q.replacement));require(identities.emplace(q.page,q.index).second);}
 std::vector<Plan> plans;plans.reserve(requests.size());
 // All source identities and shape eligibility are checked against the untouched document before mutation.
 for(int i=0;i<pages;i++){
  Page p{FPDF_LoadPage(d.d,i)};rejectComplex(p.p);Text tp{FPDFText_LoadPage(p.p)};require(tp.t);
  for(auto& q:requests)if(q.page==i){
   require(q.index<FPDFPage_CountObjects(p.p));auto c=inspect(p.p,tp.t,i,q.index);require(c.text==q.expected);
   for(int z=0;z<FPDFPage_CountObjects(p.p);z++)if(z!=q.index)require(!overlap(c.r,bounds(FPDFPage_GetObject(p.p,z))));
   auto shaped=shape(font,q.replacement,c.size);plans.push_back({q,c,c.r,std::move(shaped),0});
  }
 }
 require(plans.size()==requests.size());Font f{batchFont(d.d,font,plans)};require(f.f);
 // Mutation happens only in private memory. No bytes are returned on any invalid selection, collision or failed verification.
 for(int page=0;page<pages;page++){
  bool any=false;for(auto& x:plans)if(x.request.page==page)any=true;if(!any)continue;
  Page p{FPDF_LoadPage(d.d,page)};require(p.p);std::vector<Rect> areas;
  for(auto& x:plans)if(x.request.page==page){
   x.area=replaceObject(d.d,p.p,f.f,x);
   for(auto r:areas)require(!overlap(expanded(r,4),expanded(x.area,4)));
   areas.push_back(x.area);
  }
  require(FPDFPage_GenerateContent(p.p));
 }
 Writer writer;require(FPDF_SaveAsCopy(d.d,&writer,FPDF_NO_INCREMENTAL));require(!writer.data.empty());
 Doc original{FPDF_LoadMemDocument64(in.data(),in.size(),nullptr)},reopened{FPDF_LoadMemDocument64(writer.data.data(),writer.data.size(),nullptr)};docGuard(original.d);docGuard(reopened.d);require(FPDF_GetPageCount(original.d)==FPDF_GetPageCount(reopened.d));
 for(int page=0;page<pages;page++){
  Page a{FPDF_LoadPage(original.d,page)},b{FPDF_LoadPage(reopened.d,page)};require(a.p&&b.p);
  std::vector<Rect> areas;for(auto& x:plans)if(x.request.page==page)areas.push_back(x.area);
  pageCompare(a.p,b.p,areas);if(areas.empty()){require(extract(a.p)==extract(b.p));continue;}
  Text t1{FPDFText_LoadPage(a.p)},t2{FPDFText_LoadPage(b.p)};require(t1.t&&t2.t);
  auto after=normalized(extract(b.p));require(after==expectedPage(a.p,t1.t,page,plans));
  for(auto& x:plans)if(x.request.page==page){require(after.find(normalized(x.request.replacement))!=std::u16string::npos);verifyRegion(t2.t,x.area,x.request.replacement);}
  std::multiset<std::u16string> before,afterOther;
  for(int z=0;z<FPDFPage_CountObjects(a.p);z++)if(!identities.count({page,z}))before.insert(fingerprint(FPDFPage_GetObject(a.p,z),t1.t));
  for(int z=0;z<FPDFPage_CountObjects(b.p);z++){auto o=FPDFPage_GetObject(b.p,z);bool edited=false;for(auto r:areas)if(overlap(r,bounds(o)))edited=true;if(!edited)afterOther.insert(fingerprint(o,t2.t));}
  require(before==afterOther);
 }
 return writer.data;
}
Bytes editCore(const Bytes& in,const Bytes& font,int page,int index,const std::u16string& expected,const std::u16string& replacement){
 return editBatchCore(in,font,{{page,index,expected,replacement}});
}
