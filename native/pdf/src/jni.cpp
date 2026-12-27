#include <jni.h>
#include "core.cpp"
static Bytes bytes(JNIEnv* e,jbyteArray a,size_t max){require(a);auto n=e->GetArrayLength(a);require(n>0&&size_t(n)<=max);Bytes b(n);e->GetByteArrayRegion(a,0,n,(jbyte*)b.data());require(!e->ExceptionCheck());return b;}
static std::u16string str(JNIEnv* e,jstring s){require(s);auto n=e->GetStringLength(s);require(n>0&&n<=80);auto p=e->GetStringChars(s,nullptr);require(p);std::u16string v((const char16_t*)p,n);e->ReleaseStringChars(s,p);return v;}
static void fail(JNIEnv*e){if(!e->ExceptionCheck()){auto c=e->FindClass("java/lang/IllegalArgumentException");if(c)e->ThrowNew(c,"Unsupported PDF, selection, text or verification failure");}}
extern "C" JNIEXPORT jobjectArray JNICALL Java_org_example_officeshell_pdf_NativePdf_nativeEnumerate(JNIEnv*e,jclass,jbyteArray input){
 try{auto c=enumerateCore(bytes(e,input,16*1024*1024));auto cls=e->FindClass("java/lang/String");require(cls);auto arr=e->NewObjectArray(c.size(),cls,nullptr);require(arr);for(size_t i=0;i<c.size();i++){auto&v=c[i];std::ostringstream s;s<<v.page<<"\t"<<v.object<<"\t"<<v.r.l<<"\t"<<v.r.b<<"\t"<<v.r.r<<"\t"<<v.r.t<<"\t"<<narrow(v.text);auto j=e->NewStringUTF(s.str().c_str());require(j);e->SetObjectArrayElement(arr,i,j);e->DeleteLocalRef(j);}return arr;}catch(...){fail(e);return nullptr;}
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_org_example_officeshell_pdf_NativePdf_nativeStage(JNIEnv*e,jclass,jbyteArray input,jbyteArray font,jint page,jint index,jstring expected,jstring replacement){
 try{auto out=editCore(bytes(e,input,16*1024*1024),bytes(e,font,2000000),page,index,str(e,expected),str(e,replacement));auto a=e->NewByteArray(out.size());require(a);e->SetByteArrayRegion(a,0,out.size(),(jbyte*)out.data());return a;}catch(...){fail(e);return nullptr;}
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_org_example_officeshell_pdf_NativePdf_nativeStageBatch(JNIEnv*e,jclass,jbyteArray input,jbyteArray font,jintArray pages,jintArray indices,jobjectArray expected,jobjectArray replacement){
 try{
  require(pages&&indices&&expected&&replacement);jsize n=e->GetArrayLength(pages);require(n>0&&n<=8&&e->GetArrayLength(indices)==n&&e->GetArrayLength(expected)==n&&e->GetArrayLength(replacement)==n);
  jint p[8],i[8];e->GetIntArrayRegion(pages,0,n,p);e->GetIntArrayRegion(indices,0,n,i);require(!e->ExceptionCheck());
  std::vector<EditRequest> edits;
  for(jsize k=0;k<n;k++){auto old=(jstring)e->GetObjectArrayElement(expected,k),next=(jstring)e->GetObjectArrayElement(replacement,k);require(!e->ExceptionCheck()&&old&&next);edits.push_back({p[k],i[k],str(e,old),str(e,next)});e->DeleteLocalRef(old);e->DeleteLocalRef(next);}
  auto out=editBatchCore(bytes(e,input,16*1024*1024),bytes(e,font,2000000),std::move(edits));auto a=e->NewByteArray(out.size());require(a);e->SetByteArrayRegion(a,0,out.size(),(jbyte*)out.data());return a;
 }catch(...){fail(e);return nullptr;}
}

#include "modern.cpp"
static std::u16string modernString(JNIEnv* e,jstring s){require(s);auto n=e->GetStringLength(s);require(n>=0&&n<=160);const jchar* p=e->GetStringChars(s,nullptr);require(p);std::u16string v(reinterpret_cast<const char16_t*>(p),n);e->ReleaseStringChars(s,p);return v;}
extern "C" JNIEXPORT jobjectArray JNICALL Java_org_example_officeshell_pdf_NativePdf_nativeModernEnumerate(JNIEnv* e,jclass,jbyteArray input){
 try{
  auto targets=modernEnumerateCore(bytes(e,input,16*1024*1024));auto cls=e->FindClass("java/lang/String");require(cls);auto arr=e->NewObjectArray(targets.size()*10,cls,nullptr);require(arr);
  for(size_t i=0;i<targets.size();i++){auto&t=targets[i];std::string fields[]={std::to_string(t.page),std::to_string(t.index),std::to_string(t.type),std::to_string(t.rect.l),std::to_string(t.rect.b),std::to_string(t.rect.r-t.rect.l),std::to_string(t.rect.t-t.rect.b),std::to_string(t.pixelWidth),std::to_string(t.pixelHeight)};
   for(size_t k=0;k<9;k++){auto j=e->NewStringUTF(fields[k].c_str());require(j);e->SetObjectArrayElement(arr,i*10+k,j);e->DeleteLocalRef(j);}
   auto j=e->NewString(reinterpret_cast<const jchar*>(t.text.data()),t.text.size());require(j);e->SetObjectArrayElement(arr,i*10+9,j);e->DeleteLocalRef(j);
  }return arr;
 }catch(...){fail(e);return nullptr;}
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_org_example_officeshell_pdf_NativePdf_nativeModernStage(JNIEnv*e,jclass,jbyteArray input,jintArray identities,jfloatArray geometry,jobjectArray expected,jobjectArray replacements,jobjectArray pixelArrays,jintArray pixelDimensions){
 try{
  require(identities&&geometry&&expected&&replacements&&pixelArrays&&pixelDimensions);int n=e->GetArrayLength(expected);require(n>0&&n<=8&&e->GetArrayLength(replacements)==n&&e->GetArrayLength(identities)==3*n&&e->GetArrayLength(geometry)==4*n&&e->GetArrayLength(pixelArrays)==n&&e->GetArrayLength(pixelDimensions)==2*n);
  jint id[24],pixelsDim[16];jfloat geom[32];e->GetIntArrayRegion(identities,0,n*3,id);e->GetFloatArrayRegion(geometry,0,n*4,geom);e->GetIntArrayRegion(pixelDimensions,0,n*2,pixelsDim);require(!e->ExceptionCheck());std::vector<ModernRequest> requests;
  for(int i=0;i<n;i++){auto old=(jstring)e->GetObjectArrayElement(expected,i),next=(jstring)e->GetObjectArrayElement(replacements,i);require(old&&!e->ExceptionCheck());requests.push_back({id[i*3],id[i*3+1],id[i*3+2],modernString(e,old),next?modernString(e,next):u"",next!=nullptr,geom[i*4],geom[i*4+1],geom[i*4+2],geom[i*4+3]});auto pixels=(jbyteArray)e->GetObjectArrayElement(pixelArrays,i);require(!e->ExceptionCheck());if(pixels){require(pixelsDim[i*2]>0&&pixelsDim[i*2+1]>0);requests.back().pixels=bytes(e,pixels,3*1024*1024);requests.back().pixelWidth=pixelsDim[i*2];requests.back().pixelHeight=pixelsDim[i*2+1];e->DeleteLocalRef(pixels);}e->DeleteLocalRef(old);if(next)e->DeleteLocalRef(next);}
  auto output=modernStageCore(bytes(e,input,16*1024*1024),requests);auto a=e->NewByteArray(output.size());require(a);e->SetByteArrayRegion(a,0,output.size(),reinterpret_cast<const jbyte*>(output.data()));return a;
 }catch(...){fail(e);return nullptr;}
}
