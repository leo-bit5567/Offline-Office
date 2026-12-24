package qa.officeshell.labqa;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import static qa.officeshell.labqa.QaLaunchProtocol.Receipt;

/** Only the helper app process may persist a one-slot, request-bound launch receipt.
 * The candidate can read via the existing signer/UID-authenticated ControlProvider only. */
final class LaunchReceipt {
    private LaunchReceipt(){}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("synthetic-launch-receipt",Context.MODE_PRIVATE);}
    private static void owner(Context c){
        if(!"qa.officeshell.labqa.junit".equals(c.getPackageName())||c.getApplicationInfo().uid!=Process.myUid())throw new SecurityException("Receipt owner required");
    }
    static synchronized boolean begin(Context c,String nonce){
        owner(c);if(!QaLaunchProtocol.validNonce(nonce))return false;
        // A duplicate invocation must not reset or promote an existing terminal receipt.
        if(nonce.equals(prefs(c).getString("nonce",null)))return false;
        return prefs(c).edit().putString("nonce",nonce).putString("state",Receipt.STARTED.name()).commit();
    }
    static synchronized boolean advance(Context c,String nonce,Receipt next){
        owner(c);Receipt prior=read(c,nonce);if(!QaLaunchProtocol.canAdvance(prior,next))return false;
        return prefs(c).edit().putString("state",next.name()).commit();
    }
    static synchronized Receipt read(Context c,String nonce){
        owner(c);SharedPreferences p=prefs(c);return QaLaunchProtocol.receiptFor(nonce,p.getString("nonce",null),p.getString("state",null));
    }
}
