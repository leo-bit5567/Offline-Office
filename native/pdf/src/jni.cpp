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
