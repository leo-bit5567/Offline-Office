package qa.officeshell.labqa;

import android.app.UiAutomation;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import static qa.officeshell.labqa.QaTrace.Reason.*;

/** API35 runner shell launch transport. Both output pipes are drained concurrently and bounded. */
final class QaShellLaunch {
    private QaShellLaunch(){}
    private static final long COMMAND_MS=15000;
    private static final class OutputLimitException extends IOException {}
    private static String read(ParcelFileDescriptor fd)throws IOException{
        try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buffer=new byte[2048];
            for(int n;(n=in.read(buffer))!=-1;){if(n==0)throw new IOException("Stalled shell output");if(out.size()+n>QaLaunchProtocol.MAX_OUTPUT)throw new OutputLimitException();out.write(buffer,0,n);}
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }
    }
    private static void close(ParcelFileDescriptor fd){if(fd!=null)try{fd.close();}catch(IOException ignored){}}
    private static String get(Future<String> f,long end)throws InterruptedException,ExecutionException,TimeoutException{
        return f.get(Math.max(1,end-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS);
    }
    static void run(UiAutomation automation,String id,boolean generic,String nonce)throws Exception{
        // Reviewed runner is API35. API34 supplied the stderr pipe; older APIs cannot prove this command protocol.
        QaTrace.require(Build.VERSION.SDK_INT>=34,LAUNCH_SHELL_API_UNSUPPORTED);
        if(Build.VERSION.SDK_INT>=34)runRwe(automation,QaLaunchProtocol.script(id,generic,nonce));
    }
    static void runControlOnly(UiAutomation automation,String nonce)throws Exception{
        QaTrace.require(Build.VERSION.SDK_INT>=34,LAUNCH_SHELL_API_UNSUPPORTED);
        if(Build.VERSION.SDK_INT>=34)runRwe(automation,QaLaunchProtocol.controlOnlyScript(nonce));
    }
    static void runFormat(UiAutomation automation,String id,String nonce)throws Exception{
        QaTrace.require(Build.VERSION.SDK_INT>=34,LAUNCH_SHELL_API_UNSUPPORTED);
        if(Build.VERSION.SDK_INT>=34)runRwe(automation,QaLaunchProtocol.formatScript(id,nonce));
    }
    static void runXlsx(UiAutomation automation,String id,String nonce)throws Exception{
        QaTrace.require(Build.VERSION.SDK_INT>=34,LAUNCH_SHELL_API_UNSUPPORTED);
        if(Build.VERSION.SDK_INT>=34)runRwe(automation,QaLaunchProtocol.xlsxScript(id,nonce));
    }
    @android.annotation.TargetApi(34)
    private static void runRwe(UiAutomation automation,String script)throws Exception{
        ParcelFileDescriptor[] fds=null;ExecutorService readers=Executors.newFixedThreadPool(2,r->{Thread t=new Thread(r,"qa-launch-pipe");t.setDaemon(true);return t;});
        Future<String> out=null,err=null;
        try{
            long deadline=SystemClock.elapsedRealtime()+COMMAND_MS;
            // Runtime.exec receives the literal shell executable; safe fixed script goes over stdin.
            fds=automation.executeShellCommandRwe("sh");
            QaTrace.require(fds!=null&&fds.length==3&&fds[0]!=null&&fds[1]!=null&&fds[2]!=null,LAUNCH_SHELL_IO);
            final ParcelFileDescriptor stdout=fds[0],stderr=fds[2];
            out=readers.submit(()->read(stdout));err=readers.submit(()->read(stderr));
            try(OutputStream input=new ParcelFileDescriptor.AutoCloseOutputStream(fds[1])){input.write(script.getBytes(StandardCharsets.UTF_8));input.flush();}
            QaLaunchProtocol.ShellResult result=QaLaunchProtocol.shellResult(get(out,deadline),get(err,deadline));
            switch(result){
                case ACCEPTED:return;
                case PERMISSION_DENIED:QaTrace.require(false,LAUNCH_SHELL_PERMISSION);break;
                case COMPONENT_MISSING:QaTrace.require(false,LAUNCH_SHELL_COMPONENT);break;
                case COMMAND_REJECTED:QaTrace.require(false,LAUNCH_SHELL_REJECTED);break;
                case OUTPUT_LIMIT:QaTrace.require(false,LAUNCH_SHELL_OUTPUT_LIMIT);break;
                default:QaTrace.require(false,LAUNCH_SHELL_RESULT);break;
            }
        }catch(TimeoutException timeout){QaTrace.require(false,LAUNCH_SHELL_TIMEOUT);}
        catch(ExecutionException readFailure){QaTrace.require(false,readFailure.getCause() instanceof OutputLimitException?LAUNCH_SHELL_OUTPUT_LIMIT:LAUNCH_SHELL_IO);}
        catch(SecurityException denied){QaTrace.require(false,LAUNCH_SHELL_PERMISSION);}
        catch(IOException|RuntimeException transportFailure){QaTrace.require(false,LAUNCH_SHELL_IO);}
        finally{
            if(fds!=null)for(ParcelFileDescriptor fd:fds)close(fd);
            if(out!=null)out.cancel(true);if(err!=null)err.cancel(true);readers.shutdownNow();
        }
    }
}
