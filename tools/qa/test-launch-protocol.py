#!/usr/bin/env python3
"""Compile actual pure launch/receipt code against host-only mocked Android UID/preferences; mock am, no Android."""
import os,pathlib,subprocess,tempfile,unittest
HERE=pathlib.Path(__file__).parent
JAVA=HERE.parent.parent/"qa/standard-junit/app/src/main/java/qa/officeshell/labqa"
STUBS={
 "android/content/Context.java":"package android.content; public abstract class Context {public static final int MODE_PRIVATE=0; public abstract String getPackageName();public abstract android.content.pm.ApplicationInfo getApplicationInfo();public abstract SharedPreferences getSharedPreferences(String n,int m);}",
 "android/content/SharedPreferences.java":"package android.content; public interface SharedPreferences {String getString(String k,String d);Editor edit();interface Editor{Editor putString(String k,String v);boolean commit();}}",
 "android/content/pm/ApplicationInfo.java":"package android.content.pm; public class ApplicationInfo {public int uid;}",
 "android/os/Process.java":"package android.os; public class Process {private static int uid;public static int myUid(){return uid;}public static void setMockUid(int v){uid=v;}}"}
class Launch(unittest.TestCase):
 def test_actual_protocol_and_receipt_with_mocked_controls(self):
  jdk=pathlib.Path(os.environ["JAVA_HOME"])/"bin" if "JAVA_HOME" in os.environ else None
  javac=str(jdk/"javac") if jdk else "javac";java=str(jdk/"java") if jdk else "java"
  with tempfile.TemporaryDirectory() as td:
   root=pathlib.Path(td);stub=[]
   for name,src in STUBS.items():
    p=root/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(src);stub.append(str(p))
   bin=root/"mockbin";bin.mkdir();am=bin/"am";am.write_text('#!/bin/sh\n# Exact supported API35 am/Intent tokens, no permissive substring mock.\n[ "$1" = start ] && [ "$2" = -n ] && [ "$3" = qa.officeshell.labqa.junit/qa.officeshell.labqa.HarnessActivity ] && [ "$4" = --activity-clear-task ] || { echo "Error: Unsupported launch token" >&2; exit 8; }\nif [ "$#" -eq 13 ]; then\n [ "$5" = --es ] && [ "$6" = fixture ] && [ "$7" = original ] && [ "$8" = --ez ] && [ "$9" = generic ] && [ "${10}" = false ] && [ "${11}" = --es ] && [ "${12}" = launchNonce ] && [ "${13}" = aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa ] || { echo "Error: Unsupported launch token" >&2; exit 8; }\nelif [ "$#" -eq 10 ]; then\n [ "$5" = --ez ] && [ "$6" = controlOnly ] && [ "$7" = true ] && [ "$8" = --es ] && [ "$9" = launchNonce ] && [ "${10}" = bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb ] || { echo "Error: Unsupported control token" >&2; exit 8; }\nelse echo "Error: Unknown or missing option" >&2; exit 8; fi\nprintf "Starting: Intent { flg=0x10008000 cmp=qa.officeshell.labqa.junit/qa.officeshell.labqa.HarnessActivity (has extras) }\\n"\nif [ "$MOCK_RC" = 1 ]; then echo "Error: Activity not started, you do not have permission to access it." >&2; fi\nexit "$MOCK_RC"\n');am.chmod(0o700)
   output=root/"classes";output.mkdir();subprocess.run([javac,"-encoding","UTF-8","-d",str(output),*stub,str(JAVA/"QaLaunchProtocol.java"),str(JAVA/"LaunchReceipt.java"),str(HERE/"LaunchProtocolHostTest.java")],check=True,timeout=60)
   p=subprocess.run([java,"-cp",str(output),"qa.officeshell.labqa.LaunchProtocolHostTest",str(bin)],check=True,capture_output=True,text=True,timeout=30);self.assertRegex(p.stdout,r"Host launch protocol checks passed: [3-9][0-9]")
   print(p.stdout.strip())
 def test_independent_saf_setup_is_control_only_and_never_rebuilds_source(self):
  provider=(JAVA/"ControlProvider.java").read_text();prepare=provider.split("private static Bundle prepareSaf",1)[1].split("@Override public ParcelFileDescriptor",1)[0]
  self.assertIn("FixtureProvider.existingOriginal(c)",prepare);self.assertNotIn("FixtureProvider.prepareOriginal(c)",prepare);self.assertIn("Arrays.equals(bundled,stored)",prepare);self.assertIn("expected.equals(DocxSmokeTest.sha(stored))",prepare);self.assertIn("revokeUriPermission(CANDIDATE,FixtureProvider.SOURCE,flags)",prepare);self.assertNotIn("delete()",prepare);self.assertNotIn("grantUriPermission(CANDIDATE,FixtureProvider.SOURCE",prepare)
  helper=(JAVA/"HarnessActivity.java").read_text();control=helper.split('if(getIntent().getBooleanExtra("controlOnly",false)){',1)[1].split('String id=getIntent().getStringExtra("fixture");',1)[0];self.assertIn("CONTROL_ONLY_READY",control);self.assertIn("grantControl()",control);self.assertNotIn("startActivity",control)
  saf=(JAVA/"SafFaultTest.java").read_text();self.assertIn("QaShellLaunch.runControlOnly",saf);self.assertIn("CONTROL_ONLY_READY",saf);self.assertIn('call("prepare-saf",expected)',saf);self.assertIn("expected.equals(DocxSmokeTest.sha(original))",saf);self.assertIn("!grant(source,Intent.FLAG_GRANT_READ_URI_PERMISSION)",saf)
 def test_control_provider_receipt_is_read_only(self):
  provider=(JAVA/"ControlProvider.java").read_text();case=provider.split('case "launch-status":',1)[1].split('case "',1)[0]
  self.assertIn("LaunchReceipt.read(getContext(),arg)",case);self.assertNotIn("LaunchReceipt.begin",provider);self.assertNotIn("LaunchReceipt.advance",provider);self.assertIn("authorized();long own=Binder.clearCallingIdentity()",provider)
  helper=(JAVA/"HarnessActivity.java").read_text();self.assertIn("LaunchReceipt.begin(this,nonce)",helper);self.assertIn("FixtureProvider.prepareOriginal(this)",helper);self.assertIn("Arrays.equals(expected,actual)",helper);self.assertIn("LaunchReceipt.advance(this,nonce,Receipt.DISPATCHED)",helper);self.assertIn("new Intent(Intent.ACTION_VIEW)",helper);self.assertIn("setClipData",helper);self.assertIn("FLAG_GRANT_READ_URI_PERMISSION",helper);self.assertIn("setPackage(ControlProvider.CANDIDATE)",helper)
  fixture=(JAVA/"FixtureProvider.java").read_text();self.assertIn("file()throws IOException{return existingOriginal(getContext());}",fixture);self.assertLess(fixture.index("putBoolean(ATTEMPTED,true).commit()"),fixture.index("f.createNewFile()"));self.assertIn("FixtureProvider.existingOriginal(getContext())",provider);self.assertNotIn("FixtureProvider.prepareOriginal",provider)
  candidate=(JAVA/"DocxSmokeTest.java").read_text();self.assertIn("awaitDispatch(nonce);",candidate);self.assertIn("ctx.checkUriPermission(source",candidate);self.assertIn("ctx.getContentResolver().openInputStream(source)",candidate);self.assertNotIn("LaunchReceipt.begin",candidate);self.assertNotIn("LaunchReceipt.advance",candidate)
if __name__=="__main__":unittest.main()
