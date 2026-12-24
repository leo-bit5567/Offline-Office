package qa.officeshell.labqa;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Process;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static qa.officeshell.labqa.QaLaunchProtocol.Receipt;
import static qa.officeshell.labqa.QaLaunchProtocol.ShellResult;

/** Host-only test using synthetic Android preference/UID stubs and mocked am command. */
public final class LaunchProtocolHostTest {
    static final String A="a".repeat(32),B="b".repeat(32),COMP=QaLaunchProtocol.COMPONENT;
    static int checks;
    static void check(boolean b){if(!b)throw new AssertionError("Host launch protocol test failed");checks++;}
    static void eq(Object a,Object b){check(Objects.equals(a,b));}
    static String started(){return "Starting: Intent { flg=0x10008000 cmp="+COMP+" (has extras) }\n";}
    static String rc(int code){return "\nOFFICE_QA_AM_EXIT="+code+"\n";}
    static void rejects(Runnable r){boolean denied=false;try{r.run();}catch(IllegalArgumentException|SecurityException expected){denied=true;}check(denied);}
    public static void main(String[] args)throws Exception{
        eq(QaLaunchProtocol.shellResult(started()+rc(0),""),ShellResult.ACCEPTED);
        eq(QaLaunchProtocol.shellResult(rc(0),""),ShellResult.ACCEPTED); // receipt still mandatory
        eq(QaLaunchProtocol.shellResult(started()+rc(0),"Warning: Activity not started, its current task has been brought to the front\n"),ShellResult.ACCEPTED);
        eq(QaLaunchProtocol.shellResult(started()+rc(1),"Error: Activity not started, you do not have permission to access it."),ShellResult.PERMISSION_DENIED);
        eq(QaLaunchProtocol.shellResult(started()+rc(1),"Error type 3\nError: Activity class does not exist."),ShellResult.COMPONENT_MISSING);
        eq(QaLaunchProtocol.shellResult(started()+rc(1),""),ShellResult.COMMAND_REJECTED);
        eq(QaLaunchProtocol.shellResult(started()+rc(0),"arbitrary warning"),ShellResult.RESULT_MALFORMED);
        eq(QaLaunchProtocol.shellResult(started(),""),ShellResult.RESULT_MALFORMED);
        eq(QaLaunchProtocol.shellResult(started()+rc(0)+rc(0),""),ShellResult.RESULT_MALFORMED);
        eq(QaLaunchProtocol.shellResult(started()+"OFFICE_QA_AM_EXIT=bad\n"+rc(0),""),ShellResult.RESULT_MALFORMED);
        eq(QaLaunchProtocol.shellResult(started()+rc(0)+"trailing text\n",""),ShellResult.RESULT_MALFORMED);
        eq(QaLaunchProtocol.shellResult("Starting: Intent { cmp=other/.Activity }\n"+rc(0),""),ShellResult.RESULT_MALFORMED);
        eq(QaLaunchProtocol.shellResult(started()+"Status: timeout\n"+rc(0),""),ShellResult.RESULT_MALFORMED);
        eq(QaLaunchProtocol.shellResult("x".repeat(QaLaunchProtocol.MAX_OUTPUT+1),""),ShellResult.OUTPUT_LIMIT);
        rejects(()->QaLaunchProtocol.script("original; evil",false,A));rejects(()->QaLaunchProtocol.script("original",false,A+";evil"));
        String script=QaLaunchProtocol.script("original",false,A);
        // Pinned Android 15 (android-15.0.0_r1) Intent.parseCommandArgs recognizes
        // -n, --activity-clear-task, --es, --ez. runStartActivity itself adds NEW_TASK.
        // Exact token inventory catches any accidental unsupported option before device QA.
        String[] expected={"am","start","-n",COMP,"--activity-clear-task","--es","fixture","original","--ez","generic","false","--es","launchNonce",A};
        check(Arrays.equals(script.split("\\n",2)[0].split(" "),expected));
        String output="out-"+B+".docx";String[] expectedOutput={"am","start","-n",COMP,"--activity-clear-task","--es","fixture",output,"--ez","generic","true","--es","launchNonce",B};
        check(Arrays.equals(QaLaunchProtocol.script(output,true,B).split("\\n",2)[0].split(" "),expectedOutput));
        check(!script.contains(" -W ")&&!script.contains("--activity-new-task"));
        String control=QaLaunchProtocol.controlOnlyScript(B);
        String[] expectedControl={"am","start","-n",COMP,"--activity-clear-task","--ez","controlOnly","true","--es","launchNonce",B};
        check(Arrays.equals(control.split("\\n",2)[0].split(" "),expectedControl));
        check(!control.contains("--es fixture")&&!control.contains("--ez generic")&&!control.contains("--activity-new-task"));
        rejects(()->QaLaunchProtocol.controlOnlyScript(B+";evil"));
        // Execute actual fixed script via local sh against mocked am command, no Android/ADB.
        for(String command:new String[]{script,control})for(int code:new int[]{0,1}){
            ProcessBuilder pb=new ProcessBuilder("/bin/sh");pb.environment().put("PATH",args[0]+File.pathSeparator+System.getenv("PATH"));pb.environment().put("MOCK_RC",Integer.toString(code));
            java.lang.Process proc=pb.start();try(OutputStream in=proc.getOutputStream()){in.write(command.getBytes(StandardCharsets.UTF_8));}
            String out=new String(proc.getInputStream().readAllBytes(),StandardCharsets.UTF_8),err=new String(proc.getErrorStream().readAllBytes(),StandardCharsets.UTF_8);
            check(proc.waitFor(5,TimeUnit.SECONDS));eq(proc.exitValue(),code);eq(QaLaunchProtocol.shellResult(out,err),code==0?ShellResult.ACCEPTED:ShellResult.PERMISSION_DENIED);
        }
        // Exercise actual LaunchReceipt class against mock same-process SharedPreferences and UID.
        FakeContext helper=new FakeContext("qa.officeshell.labqa.junit",20001),candidate=new FakeContext("org.example.officeshell.office.qa",20002);
        Process.setMockUid(20002);rejects(()->LaunchReceipt.begin(candidate,A));rejects(()->LaunchReceipt.begin(helper,A));
        Process.setMockUid(20001);check(LaunchReceipt.begin(helper,A));eq(LaunchReceipt.read(helper,A),Receipt.STARTED);eq(LaunchReceipt.read(helper,B),Receipt.NONE);
        check(!LaunchReceipt.advance(helper,A,Receipt.DISPATCHED));check(LaunchReceipt.advance(helper,A,Receipt.CONTROL_GRANT_READY));
        check(LaunchReceipt.advance(helper,A,Receipt.DISPATCHED));eq(LaunchReceipt.read(helper,A),Receipt.DISPATCHED);
        check(!LaunchReceipt.advance(helper,A,Receipt.TARGET_START_FAILED));check(!LaunchReceipt.begin(helper,A));
        check(LaunchReceipt.begin(helper,B));eq(LaunchReceipt.read(helper,A),Receipt.NONE);eq(LaunchReceipt.read(helper,B),Receipt.STARTED);
        check(LaunchReceipt.advance(helper,B,Receipt.CONTROL_GRANT_DENIED));check(!LaunchReceipt.advance(helper,B,Receipt.DISPATCHED));eq(LaunchReceipt.read(helper,B),Receipt.CONTROL_GRANT_DENIED);
        check(LaunchReceipt.begin(helper,A));check(LaunchReceipt.advance(helper,A,Receipt.SOURCE_PREPARE_FAILED));check(!LaunchReceipt.advance(helper,A,Receipt.DISPATCHED));
        check(LaunchReceipt.begin(helper,B));check(LaunchReceipt.advance(helper,B,Receipt.CONTROL_GRANT_READY));check(LaunchReceipt.advance(helper,B,Receipt.CONTROL_ONLY_READY));eq(LaunchReceipt.read(helper,B),Receipt.CONTROL_ONLY_READY);check(!LaunchReceipt.advance(helper,B,Receipt.DISPATCHED));
        eq(QaLaunchProtocol.receiptFor(A,B,"DISPATCHED"),Receipt.NONE);eq(QaLaunchProtocol.receiptFor(A,A,"arbitrary"),Receipt.NONE);
        System.out.println("Host launch protocol checks passed: "+checks);
    }
    static final class FakeContext extends Context {
        final String pkg;final ApplicationInfo app=new ApplicationInfo();final Map<String,String> values=new HashMap<>();
        FakeContext(String pkg,int uid){this.pkg=pkg;app.uid=uid;}
        public String getPackageName(){return pkg;}public ApplicationInfo getApplicationInfo(){return app;}
        public SharedPreferences getSharedPreferences(String name,int mode){return new SharedPreferences(){
            public String getString(String key,String def){return values.getOrDefault(key,def);}
            public Editor edit(){return new Editor(){final Map<String,String> staged=new HashMap<>();public Editor putString(String k,String v){staged.put(k,v);return this;}public boolean commit(){values.putAll(staged);return true;}};}
        };}
    }
}
