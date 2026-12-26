package qa.officeshell.labqa;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure bounded parser for the fixed, synthetic helper launch command. No raw text is reported. */
final class QaLaunchProtocol {
    static final int MAX_OUTPUT=16*1024;
    static final String COMPONENT="qa.officeshell.labqa.junit/qa.officeshell.labqa.HarnessActivity";
    enum ShellResult { ACCEPTED, PERMISSION_DENIED, COMPONENT_MISSING, COMMAND_REJECTED, RESULT_MALFORMED, OUTPUT_LIMIT }
    enum Receipt { NONE, STARTED, CONTROL_GRANT_READY, CONTROL_ONLY_READY, DISPATCHED, INVALID_REQUEST, SOURCE_PREPARE_FAILED, CONTROL_GRANT_DENIED, CONTROL_GRANT_FAILED, TARGET_START_DENIED, TARGET_START_FAILED }
    private static final Pattern EXIT=Pattern.compile("(?m)^OFFICE_QA_AM_EXIT=([0-9]{1,3})$");
    private QaLaunchProtocol(){}
    static boolean validId(String id){return "original".equals(id)||(id!=null&&id.matches("out-[0-9a-f]{32}\\.docx"));}
    static boolean validNonce(String nonce){return nonce!=null&&nonce.matches("[0-9a-f]{32}");}
    /** Sent to the stdin of an explicitly launched shell, not interpolated into Runtime.exec. */
    static String script(String id,boolean generic,String nonce){
        if(!validId(id)||!validNonce(nonce))throw new IllegalArgumentException("Invalid synthetic launch request");
        return "am start -n "+COMPONENT+" --activity-clear-task --es fixture "+id+" --ez generic "+generic+" --es launchNonce "+nonce+"\n"+
                "qa_rc=$?\nprintf '\\nOFFICE_QA_AM_EXIT=%d\\n' \"$qa_rc\"\nexit \"$qa_rc\"\n";
    }
    /** Fixed separate SAF control-only launch; no document URI, target launch or caller supplied command. */
    static String controlOnlyScript(String nonce){
        if(!validNonce(nonce))throw new IllegalArgumentException("Invalid synthetic control request");
        return "am start -n "+COMPONENT+" --activity-clear-task --ez controlOnly true --es launchNonce "+nonce+"\n"+
                "qa_rc=$?\nprintf '\\nOFFICE_QA_AM_EXIT=%d\\n' \"$qa_rc\"\nexit \"$qa_rc\"\n";
    }
    static boolean validFormatId(String id){return id!=null&&(id.matches("(?:book|epub2|drm)\\.epub|(?:edit-supported|read-only-rotated|fake)\\.pdf")||id.matches("format-[0-9a-f]{32}\\.(epub|pdf)"));}
    static String formatScript(String id,String nonce){
        if(!validFormatId(id)||!validNonce(nonce))throw new IllegalArgumentException("Invalid synthetic format request");
        return "am start -n "+COMPONENT+" --activity-clear-task --es formatFixture "+id+" --es launchNonce "+nonce+"\n"+
                "qa_rc=$?\nprintf '\\nOFFICE_QA_AM_EXIT=%d\\n' \"$qa_rc\"\nexit \"$qa_rc\"\n";
    }
    static boolean validXlsxId(String id){return id!=null&&(id.equals("complex.xlsx")||id.matches("xlsx-[0-9a-f]{32}\\.xlsx"));}
    static String xlsxScript(String id,String nonce){
        if(!validXlsxId(id)||!validNonce(nonce))throw new IllegalArgumentException("Invalid synthetic XLSX request");
        return "am start -n "+COMPONENT+" --activity-clear-task --es xlsxFixture "+id+" --es launchNonce "+nonce+"\n"+
                "qa_rc=$?\nprintf '\\nOFFICE_QA_AM_EXIT=%d\\n' \"$qa_rc\"\nexit \"$qa_rc\"\n";
    }
    static ShellResult shellResult(String stdout,String stderr){
        if(stdout==null||stderr==null)return ShellResult.RESULT_MALFORMED;
        if(stdout.length()>MAX_OUTPUT||stderr.length()>MAX_OUTPUT)return ShellResult.OUTPUT_LIMIT;
        // Explicit finite system rejection categories, never exception or path text.
        String both=stdout+"\n"+stderr;
        if(both.contains("Permission Denial")||both.contains("SecurityException")||both.contains("do not have permission to access it"))return ShellResult.PERMISSION_DENIED;
        if(both.contains("Error type 3")||(both.contains("Activity class")&&both.contains("does not exist"))||both.contains("unable to resolve"))return ShellResult.COMPONENT_MISSING;
        if(both.contains("Error:")||both.contains("Exception"))return ShellResult.COMMAND_REJECTED;
        int sentinels=0;for(String line:stdout.split("\\R"))if(line.startsWith("OFFICE_QA_AM_EXIT="))sentinels++;
        if(sentinels!=1)return ShellResult.RESULT_MALFORMED;
        String finalOutput=stdout.replaceAll("[\\r\\n]+$","");Matcher m=EXIT.matcher(finalOutput);if(!m.find())return ShellResult.RESULT_MALFORMED;
        int rc=Integer.parseInt(m.group(1));int last=m.end();if(m.find()||last!=finalOutput.length()||rc>255)return ShellResult.RESULT_MALFORMED;
        if(rc!=0)return ShellResult.COMMAND_REJECTED;
        // `am start` without -W prints Starting: Intent on stdout; no Status wait result.
        // A system warning on stderr (e.g. task already front) is not success: require receipt next.
        int starts=0;
        for(String line:stdout.split("\\R"))if(line.startsWith("Starting: Intent ")){
            starts++;
            if(!line.contains("cmp="+COMPONENT))return ShellResult.RESULT_MALFORMED;
        }
        if(starts>1||stdout.contains("Status: timeout")||stdout.contains("Status: ok"))return ShellResult.RESULT_MALFORMED;
        for(String line:stderr.split("\\R"))if(!line.trim().isEmpty()&&!line.startsWith("Warning: Activity not started"))return ShellResult.RESULT_MALFORMED;
        return ShellResult.ACCEPTED;
    }
    /** One slot, request-bound; never accept an earlier nonce, arbitrary state or malformed input. */
    static Receipt receiptFor(String expected,String storedNonce,String storedState){
        if(!validNonce(expected)||!expected.equals(storedNonce)||storedState==null)return Receipt.NONE;
        try{return Receipt.valueOf(storedState);}catch(IllegalArgumentException unknown){return Receipt.NONE;}
    }
    static boolean canAdvance(Receipt prior,Receipt next){
        if(prior==Receipt.STARTED)return next==Receipt.CONTROL_GRANT_READY||next==Receipt.INVALID_REQUEST||next==Receipt.SOURCE_PREPARE_FAILED||next==Receipt.CONTROL_GRANT_DENIED||next==Receipt.CONTROL_GRANT_FAILED;
        if(prior==Receipt.CONTROL_GRANT_READY)return next==Receipt.CONTROL_ONLY_READY||next==Receipt.DISPATCHED||next==Receipt.TARGET_START_DENIED||next==Receipt.TARGET_START_FAILED;
        return false;
    }
}
