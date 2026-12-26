package qa.officeshell.labqa;
import android.app.*;import android.content.*;import android.content.pm.PackageManager;import android.database.Cursor;import android.net.Uri;import android.os.*;import android.provider.OpenableColumns;import androidx.test.runner.lifecycle.*;import java.io.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.AtomicReference;
import static qa.officeshell.labqa.QaTrace.Reason.*;
/** Native cohort only: exact authenticated source grants/receipts and normal home launch, no DOCX marker. */
final class QaNativeLaunch {
 private final DocxSmokeTest d;
 QaNativeLaunch(DocxSmokeTest d){this.d=d;}
 private static String nonce(){return UUID.randomUUID().toString().replace("-","");}
 boolean grant(Uri u,int flag){return d.ctx.checkUriPermission(u,android.os.Process.myPid(),android.os.Process.myUid(),flag)==PackageManager.PERMISSION_GRANTED;}
 private Bundle control(String method,String arg){Bundle b=d.ctx.getContentResolver().call(ControlProvider.BASE,method,arg,null);QaTrace.require(b!=null,HELPER_RECEIPT_FAILED);return b;}
 void controlOnly()throws Exception{
  String n=nonce();QaShellLaunch.runControlOnly(d.instr.getUiAutomation(),n);long end=SystemClock.elapsedRealtime()+20000;boolean acknowledged=false;
  while(SystemClock.elapsedRealtime()<end){Bundle b;try{b=control("launch-status",n);}catch(SecurityException|IllegalArgumentException notYetVisible){SystemClock.sleep(150);continue;}
   QaLaunchProtocol.Receipt r;try{r=QaLaunchProtocol.Receipt.valueOf(b.getString("state"));}catch(RuntimeException refused){QaTrace.require(false,HELPER_RECEIPT_FAILED);return;}
   if(r==QaLaunchProtocol.Receipt.CONTROL_ONLY_READY){acknowledged=true;break;}QaTrace.require(r==QaLaunchProtocol.Receipt.NONE||r==QaLaunchProtocol.Receipt.STARTED||r==QaLaunchProtocol.Receipt.CONTROL_GRANT_READY,HELPER_RECEIPT_FAILED);SystemClock.sleep(150);
  }
  QaTrace.require(acknowledged,HELPER_ACK_TIMEOUT);Uri nested=Uri.withAppendedPath(ControlProvider.BASE,"notebook-output");end=SystemClock.elapsedRealtime()+10000;
  while(SystemClock.elapsedRealtime()<end){if(grant(ControlProvider.BASE,Intent.FLAG_GRANT_READ_URI_PERMISSION)&&grant(nested,Intent.FLAG_GRANT_READ_URI_PERMISSION))return;SystemClock.sleep(100);}QaTrace.require(false,SAF_CONTROL_GRANT_MISSING);
 }
 void home(){Intent i=d.ctx.getPackageManager().getLaunchIntentForPackage(DocxSmokeTest.APP);QaTrace.require(i!=null&&i.getComponent()!=null&&DocxSmokeTest.APP.equals(i.getComponent().getPackageName())&&Intent.ACTION_MAIN.equals(i.getAction())&&i.getData()==null,LAUNCH_FAILED);d.ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
 /** On the existing normal-launch timeout only, classify actual candidate
  * lifecycle/window focus separately from UIAutomator foreground. No launch,
  * focus, dismissal, or retry is authorized by any diagnostic. */
 QaTrace.Reason homeForegroundReason(){
  String before=d.device.getCurrentPackageName();
  if(DocxSmokeTest.APP.equals(before))return NB_HOME_LAUNCH_FOREGROUND_CHANGED;
  AtomicReference<QaTrace.Reason> observed=new AtomicReference<>();CountDownLatch done=new CountDownLatch(1);
  new Handler(Looper.getMainLooper()).post(()->{
   try{
    int candidates=0;boolean focused=false;
    for(Activity a:ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)){
     if(DocxSmokeTest.APP.equals(a.getPackageName())&&"org.example.officeshell.MainActivity".equals(a.getClass().getName())){candidates++;focused|=a.hasWindowFocus();}
    }
    observed.set(candidates>1?NB_HOME_LAUNCH_RESUMED_AMBIGUOUS:candidates==1?
     (focused?NB_HOME_LAUNCH_RESUMED_FOCUS_FOREIGN:NB_HOME_LAUNCH_RESUMED_NO_FOCUS):
     ("qa.officeshell.labqa.junit".equals(before)?NB_HOME_LAUNCH_HARNESS_FOREGROUND:NB_HOME_LAUNCH_OTHER_FOREGROUND));
   }catch(RuntimeException refused){observed.set(NB_HOME_LAUNCH_LIFECYCLE_UNAVAILABLE);}finally{done.countDown();}
  });
  try{if(!done.await(2,TimeUnit.SECONDS))return NB_HOME_LAUNCH_LIFECYCLE_UNAVAILABLE;}
  catch(InterruptedException interrupted){Thread.currentThread().interrupt();return NB_HOME_LAUNCH_LIFECYCLE_UNAVAILABLE;}
  if(!Objects.equals(before,d.device.getCurrentPackageName()))return NB_HOME_LAUNCH_FOREGROUND_CHANGED;
  return observed.get()==null?NB_HOME_LAUNCH_LIFECYCLE_UNAVAILABLE:observed.get();
 }
 private Intent actual(Uri expected){long end=SystemClock.elapsedRealtime()+30000;while(SystemClock.elapsedRealtime()<end){AtomicReference<Intent> a=new AtomicReference<>();d.instr.runOnMainSync(()->{for(Activity x:ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)){if(!DocxSmokeTest.APP.equals(x.getPackageName())||!"org.example.officeshell.MainActivity".equals(x.getClass().getName()))continue;QaTrace.require(a.get()==null,LAUNCH_FAILED);a.set(new Intent(x.getIntent()));}});Intent i=a.get();if(i!=null&&Intent.ACTION_VIEW.equals(i.getAction())&&expected.equals(i.getData())&&DocxSmokeTest.APP.equals(d.device.getCurrentPackageName()))return i;SystemClock.sleep(150);}QaTrace.require(false,LAUNCH_FAILED);return null;}
 byte[] read(Uri u)throws IOException{try(InputStream in=d.ctx.getContentResolver().openInputStream(u)){if(in==null)throw new IOException("Synthetic source unavailable");return FormatIndependent.read(in,16*1024*1024);}}
 void format(String id,byte[] expectedOutput)throws Exception{
  QaTrace.require(QaLaunchProtocol.validFormatId(id),LAUNCH_FAILED);boolean source=FormatQaProvider.source(id);QaTrace.require(source==(expectedOutput==null),CONTENT_REJECTED);
  Uri u=FormatQaProvider.uri(id);String n=nonce();QaShellLaunch.runFormat(d.instr.getUiAutomation(),id,n);d.awaitDispatch(n);Intent incoming=actual(u);
  QaTrace.require(FormatQaProvider.mime(id).equals(incoming.getType())&&(incoming.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0&&grant(u,Intent.FLAG_GRANT_READ_URI_PERMISSION),LAUNCH_SOURCE_GRANT_MISSING);
  ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-native-source");t.setDaemon(true);return t;});Future<Boolean> read=worker.submit(()->{
   byte[] direct=read(u),independent=read(Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,source?"format-source":"format-output"),id));String name=source?id:control("format-output-name",id).getString("name");
   try(Cursor c=d.ctx.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c==null||!c.moveToFirst()||name==null||!name.equals(c.getString(0))||c.moveToNext())return false;}
   return direct.length>0&&Arrays.equals(direct,independent)&&(source?FormatQaProvider.SHA.get(id).equals(DocxSmokeTest.sha(direct)):Arrays.equals(expectedOutput,direct));});
  try{QaTrace.require(read.get(10,TimeUnit.SECONDS),LAUNCH_SOURCE_BYTES_MISMATCH);}catch(TimeoutException timeout){QaTrace.require(false,LAUNCH_SOURCE_READ_TIMEOUT);}catch(ExecutionException e){QaTrace.require(false,LAUNCH_SOURCE_READ_FAILED);}finally{read.cancel(true);worker.shutdownNow();}
 }
 byte[] xlsxRead(Uri u)throws IOException{try(InputStream in=d.ctx.getContentResolver().openInputStream(u)){if(in==null)throw new IOException("Synthetic XLSX unavailable");return XlsxIndependent.read(in,XlsxIndependent.CAP);}}
 void xlsx(String id,byte[] expectedOutput)throws Exception{
  QaTrace.require(QaLaunchProtocol.validXlsxId(id),LAUNCH_FAILED);boolean source=XlsxQaProvider.source(id);QaTrace.require(source==(expectedOutput==null),CONTENT_REJECTED);
  Uri u=XlsxQaProvider.uri(id);String n=nonce();QaShellLaunch.runXlsx(d.instr.getUiAutomation(),id,n);d.awaitDispatch(n);Intent incoming=actual(u);
  QaTrace.require(XlsxQaProvider.MIME.equals(incoming.getType())&&(incoming.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0&&grant(u,Intent.FLAG_GRANT_READ_URI_PERMISSION),LAUNCH_SOURCE_GRANT_MISSING);
  ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"qa-xlsx-source");t.setDaemon(true);return t;});Future<Boolean> read=worker.submit(()->{
   byte[] direct=xlsxRead(u),independent=xlsxRead(Uri.withAppendedPath(Uri.withAppendedPath(ControlProvider.BASE,source?"xlsx-source":"xlsx-output"),id));String name=source?id:control("xlsx-output-name",id).getString("name");
   try(Cursor c=d.ctx.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c==null||!c.moveToFirst()||name==null||!name.equals(c.getString(0))||c.moveToNext())return false;}
   return direct.length>0&&Arrays.equals(direct,independent)&&(source?XlsxIndependent.SOURCE_SHA.equals(XlsxIndependent.sha(direct)):Arrays.equals(expectedOutput,direct));});
  try{QaTrace.require(read.get(10,TimeUnit.SECONDS),LAUNCH_SOURCE_BYTES_MISMATCH);}catch(TimeoutException timeout){QaTrace.require(false,LAUNCH_SOURCE_READ_TIMEOUT);}catch(ExecutionException refused){QaTrace.require(false,LAUNCH_SOURCE_READ_FAILED);}finally{read.cancel(true);worker.shutdownNow();}
 }
}
