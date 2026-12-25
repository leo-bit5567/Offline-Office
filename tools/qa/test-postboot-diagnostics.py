#!/usr/bin/env python3
"""Host-only fixed-stage reporting, strict active WebView gate and real shell control tests."""
import importlib.util,os,pathlib,subprocess,tempfile,unittest
HERE=pathlib.Path(__file__).parent
def load(name):
    sp=importlib.util.spec_from_file_location(name,HERE/(name+".py"))
    mod=importlib.util.module_from_spec(sp);sp.loader.exec_module(mod);return mod
web=load("verify-webview");report=load("report-postboot-status")
def active(version="124.1.2",name="com.android.webview"):
    return f"Current WebView package (name, version): ({name}, {version})\n"

class Tests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.root=pathlib.Path(self.temp.name)
    def tearDown(self):self.temp.cleanup()
    def test_exact_active_only_version_gate(self):
        cases=[(active("97.0.0"),"VERIFIED"),(active("96.999"),"VERSION_BELOW_MINIMUM"),(active("91.0"),"VERSION_BELOW_MINIMUM"),("Installed package: webview 133","ACTIVE_MISSING"),("Current WebView package (name, version): null","ACTIVE_MALFORMED"),("Current WebView package is null\n","ACTIVE_MISSING"),(active()+"Current WebView package is null\n","ACTIVE_AMBIGUOUS"),(active("133..1"),"ACTIVE_MALFORMED"),(active()+"\n"+active("91.0"),"ACTIVE_AMBIGUOUS"),(active()+active(),"ACTIVE_AMBIGUOUS"),(active("9"*100),"ACTIVE_MALFORMED"),("q"* (web.MAX_BYTES+1),"OUTPUT_LIMIT")]
        for raw,reason in cases:
            self.assertEqual(web.classify(raw),reason)
            if reason=="VERIFIED":self.assertTrue(web.enabled_version(raw))
            else:
                with self.assertRaises(AssertionError):web.enabled_version(raw)
    def test_file_bounded_and_no_raw_stdout_or_stderr(self):
        p=self.root/"private"
        for data,reason in [(active().encode(),"VERIFIED"),(b"private account package path","ACTIVE_MISSING"),(b"\xffsecret","DECODE_FAILED"),(b"x"*(web.MAX_BYTES+1),"OUTPUT_LIMIT")]:
            p.write_bytes(data);run=subprocess.run(["python3",str(HERE/"verify-webview.py"),"diagnose",str(p)],capture_output=True,text=True)
            self.assertEqual(run.returncode,0 if reason=="VERIFIED" else 1);self.assertEqual(run.stdout,reason+"\n");self.assertEqual(run.stderr,"")
        q=self.root/"link";q.symlink_to(p)
        self.assertEqual(web.read_classification(q),"INPUT_REFUSED");self.assertEqual(web.read_classification(self.root/"missing"),"INPUT_REFUSED")
        p.unlink();os.mkfifo(p);self.assertEqual(web.read_classification(p),"INPUT_REFUSED")
    def test_status_exact_stage_and_reason_inventory(self):
        for stage in report.STAGES-{"complete","airplane_enable","airplane_verify"}:
            for reason in report.GENERAL:
                self.assertEqual(report.parse(f"{stage} {reason}\n".encode()),(stage,reason))
        for reason in report.WEBVIEW:self.assertEqual(report.parse(f"webview_verify {reason}\n".encode()),("webview_verify",reason))
        self.assertEqual(report.parse(b"complete verified\n"),("complete","verified"))
        for raw in [b"private file\n",b"unlock private account\n",b"wifi_disable ACTIVE_MISSING\n",b"complete pending\n",b"unlock verified\n",b"complete verified\nreadiness pending\n",b"webview_verify VERIFIED\n",b"unlock command_failed",b"unlock command_failed\nsecret",b"\xff",b"x"*129]:
            with self.assertRaises(ValueError):report.parse(raw)
    def test_offline_details_strict_enum_mask_and_reason_validation(self):
        multi=b"offline_verify timeout identity=verified wifi_status=timeout wifi_setting=verified mobile_setting=command_failed sim_topology=verified convergence=none observation=last_attempt seen_failures=wifi_status,mobile_setting\n"
        previous=b"offline_verify verification_failed identity=verified wifi_status=verified wifi_setting=verified mobile_setting=setting_missing sim_topology=verified convergence=one_read observation=previous_failure seen_failures=wifi_status,mobile_setting\n"
        abort=b"offline_verify verification_failed identity=display_density_timeout wifi_status=not_checked wifi_setting=not_checked mobile_setting=not_checked sim_topology=not_checked convergence=none observation=identity_abort seen_failures=identity\n"
        for raw in (multi,previous,abort):
            stage,reason,d=report.parse_details(raw);self.assertEqual(stage,"offline_verify");self.assertIsNotNone(d)
            p=self.root/"status";p.write_bytes(raw)
            out=subprocess.run(["python3",str(HERE/"report-postboot-status.py"),str(p)],capture_output=True,text=True)
            self.assertEqual(out.returncode,0);self.assertIn("Synthetic radio settings observation",out.stdout)
            self.assertIn("seen_failures="+d["seen_failures"],out.stdout)
        for raw in (multi.replace(b"timeout identity",b"verification_failed identity"),multi.replace(b"wifi_status=timeout",b"wifi_status=PRIVATE_SSID"),multi.replace(b"seen_failures=wifi_status,mobile_setting",b"seen_failures=mobile_setting,wifi_status"),multi.replace(b"seen_failures=wifi_status,mobile_setting",b"seen_failures=wifi_status"),multi.replace(b"seen_failures=wifi_status,mobile_setting",b"seen_failures=wifi_status,wifi_status,mobile_setting"),multi.replace(b"identity=verified",b"identity=verified identity=verified"),multi.replace(b"offline_verify",b"wifi_disable"),previous.replace(b"convergence=one_read",b"convergence=none"),abort.replace(b"wifi_status=not_checked",b"wifi_status=verified"),multi.replace(b"observation=last_attempt",b"observation=identity_abort"),multi[:-1]+b" raw=PRIVATE_PATH\n",b"x"*(report.MAX_BYTES+1)):
            with self.assertRaises(ValueError):report.parse_details(raw)
    def test_airplane_report_strict_fixed_proof_and_failure(self):
        proof=("complete verified"+report.RADIO_PROOF+"\n").encode()
        fail=b"airplane_verify verification_failed identity=verified wifi_status=verified wifi_setting=verified mobile_setting=setting_nonzero sim_topology=verified airplane=verified telephony=radio_not_off network=verified legacy_state=not_checked precise_inventory=not_checked convergence=none observation=last_attempt\n"
        attempt=("airplane_enable pending"+report.RADIO_ATTEMPT+"\n").encode()
        unknown=("complete verified"+report.RADIO_UNKNOWN_PROOF+"\n").encode()
        for raw in (proof,unknown,fail,attempt):
            stage,reason,d=report.parse_details(raw);self.assertIsNotNone(d)
            path=self.root/"status";path.write_bytes(raw)
            run=subprocess.run(["python3",str(HERE/"report-postboot-status.py"),str(path)],capture_output=True,text=True)
            self.assertEqual(run.returncode,0);self.assertIn("Synthetic airplane/radio",run.stdout);self.assertEqual(run.stderr,"")
        for raw in (proof.replace(b"setting_nonzero",b"verified"),proof.replace(b"two_reads",b"one_read"),proof.replace(b"framework_empty",b"PRIVATE_SSID"),proof.replace(b"complete verified",b"airplane_verify verification_failed"),fail.replace(b"radio_not_off",b"verified"),fail.replace(b"radio_not_off",b"PRIVATE"),fail.replace(b"verification_failed",b"timeout"),fail.replace(b"convergence=none",b"convergence=one_read"),attempt.replace(b"airplane_enable pending",b"complete verified"),b"airplane_verify pending\n",proof[:-1]+b" raw=PRIVATE\n"):
            with self.assertRaises(ValueError):report.parse_details(raw)
    def test_precise_report_validation_and_distinct_unknown_proof(self):
        unknown=("complete verified"+report.RADIO_UNKNOWN_PROOF+"\n").encode()
        proof=report.parse_details(unknown)[2]
        self.assertEqual(proof['legacy'],'initial_unknown_with_empty_precise_inventory')
        self.assertEqual(proof['precise_inventory'],'empty')
        base=b"airplane_verify verification_failed identity=verified wifi_status=verified wifi_setting=verified mobile_setting=setting_nonzero sim_topology=verified airplane=verified telephony=precise_not_empty network=verified legacy_state=unknown precise_inventory=nonempty convergence=none observation=last_attempt\n"
        active=base.replace(b"precise_not_empty",b"data_not_disconnected").replace(b"legacy_state=unknown",b"legacy_state=connected")
        unstable=base.replace(b"precise_not_empty",b"verified").replace(b"precise_inventory=nonempty",b"precise_inventory=empty").replace(b"convergence=none observation=last_attempt",b"convergence=one_read observation=legacy_unstable")
        for raw in (base,active,unstable):self.assertIsNotNone(report.parse_details(raw)[2])
        for raw in (unknown.replace(b"precise_inventory=empty",b"precise_inventory=nonempty"),unknown.replace(b"initial_unknown_with_empty_precise_inventory",b"disconnected"),base.replace(b"precise_inventory=nonempty",b"precise_inventory=empty"),base.replace(b"legacy_state=unknown",b"legacy_state=connected"),active.replace(b"legacy_state=connected",b"legacy_state=unknown"),base.replace(b"precise_inventory=nonempty",b"precise_inventory=PRIVATE_APN"),unstable.replace(b"legacy_state=unknown",b"legacy_state=unrecognized"),unstable.replace(b"network=verified",b"network=agents_present"),unstable.replace(b"one_read",b"none"),base.replace(b"legacy_state=unknown ",b"")):
            with self.assertRaises(ValueError):report.parse_details(raw)

    def test_status_file_symlink_hardlink_and_missing(self):
        p=self.root/"status";p.write_bytes(b"wifi_disable command_failed\n")
        self.assertEqual(report.read(p),("wifi_disable","command_failed"))
        q=self.root/"link";q.symlink_to(p)
        with self.assertRaises(OSError):report.read(q)
        q.unlink();os.link(p,q)
        with self.assertRaises(ValueError):report.read(p)
        q.unlink();p.unlink()
        with self.assertRaises(OSError):report.read(p)
    def test_exact_runner_helper_before_install_and_no_old_unbounded_commands(self):
        text=(HERE/"run-public-qa.sh").read_text()
        helper='python3 tools/qa/synthetic-avd-postboot.py "$ADB" "$WORK/webview.txt" "$WORK/postboot-status.txt"'
        self.assertLess(text.index('DISPLAY_PROFILE=verified'),text.index(helper));self.assertLess(text.index(helper),text.index('PHASE=install\n'))
        self.assertNotIn('shell input keyevent 82',text);self.assertNotIn('shell svc wifi disable',text);self.assertNotIn('shell svc data disable',text)
        # Exact postdisplay shell stanza using a fake python executable. Nonzero
        # helper code must terminate before install and must not be hidden.
        stanza=text[text.index("PHASE=emulator_postboot\n"):text.index("PHASE=install\n",text.index("PHASE=emulator_postboot\n"))]
        checkpoint=text.split('exec 3>&1\n',1)[1].split('finish(){',1)[0]
        fake=self.root/"python3";fake.write_text('#!/bin/sh\n[ "$1" = tools/qa/synthetic-avd-postboot.py ] || exit 99\nprintf "wifi_disable command_failed\\n" > "$4"\nexit "$FAKE_RC"\n');fake.chmod(0o700)
        for rc in (0,20,124):
            env=dict(os.environ,PATH=str(self.root)+os.pathsep+os.environ["PATH"],ADB="fake-adb",WORK=str(self.root),LOG=str(self.root/"private-log"),FAKE_RC=str(rc))
            run=subprocess.run(["bash","-c","set -euo pipefail\nsource tools/qa/qa-work-deadline.sh\nqa_work_start\nexec 3>/dev/null\n"+checkpoint+"CHECKPOINT_PHASE=emulator_display_profile\n"+stanza+"printf 'INSTALL_REACHED\\n'"],cwd=HERE.parent.parent,env=env,capture_output=True,text=True)
            self.assertEqual(run.returncode,rc,run.stderr);self.assertEqual(run.stdout,"INSTALL_REACHED\n" if rc==0 else "")
    def test_actual_peer_helper_cli_with_fake_adb(self):
        sdk=self.root/"sdk";adb=sdk/"platform-tools"/"adb";adb.parent.mkdir(parents=True)
        adb.write_text("""#!/bin/sh
[ "$1" = -s ] && [ "$2" = emulator-5554 ] || exit 99
shift 2
case "$*" in
 "emu avd name") printf 'office-synthetic\\nOK\\n';;
 "get-state") echo device;;
 "shell getprop sys.boot_completed") echo 1;;
 "shell getprop ro.product.cpu.abi") echo x86_64;;
 "shell getprop ro.build.version.sdk") echo 35;;
 "shell wm size") echo 'Physical size: 944x1890';;
 "shell wm density") echo 'Physical density: 420';;
 "shell cmd -l") printf 'Currently running services:\\n input\\n wifi\\n phone\\n webviewupdate\\n settings\\n';;
 "shell input keyevent 82") if [ "$FAIL_AT" = unlock ];then echo PRIVATE_ADB_ERROR >&2;exit 20;fi;;
 "shell svc wifi disable") if [ "$FAIL_AT" = wifi_disable ];then echo PRIVATE_ADB_ERROR >&2;exit 20;fi;;
 "shell svc data disable") if [ "$FAIL_AT" = data_disable ];then echo PRIVATE_ADB_ERROR >&2;exit 20;fi;;
 "shell cmd wifi status") printf 'Wifi is disabled\\nWifi is not connected\\n';;
 "shell settings get global mobile_data") if [ "$FAIL_AT" = offline_verify ];then echo null;else echo 0;fi;;
 "shell settings get global wifi_on") if [ "$FAIL_AT" = offline_verify ];then echo 2;else echo 0;fi;;
 "shell getprop persist.radio.multisim.config") if [ "$FAIL_AT" = offline_verify ];then echo dsds;else echo "";fi;;
 "shell dumpsys webviewupdate")
  if [ "$FAIL_AT" = webview_dump ];then echo PRIVATE_ADB_ERROR >&2;exit 20;fi
  if [ "$FAIL_AT" = webview_verify ];then echo 'Current WebView package (name, version): (private.provider, 91.0)';else echo 'Current WebView package (name, version): (private.provider, 124.0)';fi;;
 *) exit 99;;
esac
""")
        adb.chmod(0o700)
        for stage,reason in [("unlock","command_failed"),("wifi_disable","command_failed"),("data_disable","command_failed"),("offline_verify","verification_failed"),("webview_dump","command_failed"),("webview_verify","VERSION_BELOW_MINIMUM"),("complete","verified")]:
            work=self.root/stage;work.mkdir()
            env=dict(os.environ,ANDROID_HOME=str(sdk),FAIL_AT=stage)
            run=subprocess.run(["python3",str(HERE/"synthetic-avd-postboot.py"),str(adb),str(work/"webview.txt"),str(work/"postboot-status.txt")],env=env,capture_output=True,text=True,timeout=35 if stage=="offline_verify" else 10)
            self.assertEqual(run.returncode,0 if stage=="complete" else 1);self.assertEqual(run.stdout+run.stderr,"")
            self.assertEqual(report.read(work/"postboot-status.txt"),(stage,reason))
            out=subprocess.run(["python3",str(HERE/"report-postboot-status.py"),str(work/"postboot-status.txt")],capture_output=True,text=True)
            if stage=="offline_verify":
                self.assertIn(f"- Synthetic postboot: {stage} / {reason}\n",out.stdout)
                self.assertIn("seen_failures=wifi_setting,mobile_setting,sim_topology",out.stdout)
                self.assertIn("mobile_setting=setting_missing",out.stdout)
                self.assertIn("sim_topology=multi_sim",out.stdout)
                self.assertFalse((work/"webview.txt").exists())
            else:self.assertEqual(out.stdout,f"- Synthetic postboot: {stage} / {reason}\n")
            self.assertNotIn("private.provider",out.stdout+out.stderr)
    def test_actual_finish_fixed_status_exit_and_cleanup(self):
        script=(HERE/"run-public-qa.sh").read_text();fn="finish(){"+script.split("finish(){",1)[1].split("\n}\ntrap finish EXIT",1)[0]+"\n}\n"
        offline=b"offline_verify verification_failed identity=verified wifi_status=verified wifi_setting=setting_nonzero mobile_setting=setting_missing sim_topology=multi_sim convergence=none observation=last_attempt seen_failures=wifi_setting,mobile_setting,sim_topology\n"
        radio=("complete verified"+report.RADIO_PROOF+"\n").encode()
        radio_unknown=("complete verified"+report.RADIO_UNKNOWN_PROOF+"\n").encode()
        for raw,expected,rc,phase in [(radio_unknown,"complete / verified",0,"complete"),(radio,"complete / verified",0,"complete"),(offline,"offline_verify / verification_failed",1,"emulator_postboot"),(b"unlock command_failed\n","unlock / command_failed",20,"emulator_postboot"),(b"wifi_disable timeout\n","wifi_disable / timeout",124,"emulator_postboot"),(b"data_disable command_failed\n","data_disable / command_failed",20,"emulator_postboot"),(b"webview_dump command_failed\n","webview_dump / command_failed",20,"emulator_postboot"),(b"webview_verify VERSION_BELOW_MINIMUM\n","webview_verify / VERSION_BELOW_MINIMUM",1,"emulator_postboot"),(b"complete verified\n","complete / verified",0,"complete"),(None,"unavailable",1,"emulator_postboot"),(None,"not_run",1,"gradle_build"),(b"webview_verify private-account-path\n","unavailable",20,"emulator_postboot")]:
            work=self.root/"work";work.mkdir()
            if raw is not None:(work/"postboot-status.txt").write_bytes(raw)
            (work/"webview.txt").write_text("PRIVATE_PROVIDER_DATA");(work/"log.txt").write_text("PRIVATE_ADB_LOGS")
            env=dict(os.environ,HERE=str(HERE),WORK=str(work),ADB="",EMU_PID="",PHASE=phase,STATUS="FAILED" if rc else "PASS",ACCEL="1",DISPLAY_PROFILE="verified",GRADLE_SUBSTAGE="complete",GRADLE_FAILURE="not_applicable",PASSED_JVM="117",PASSED_DOCX="0",PASSED_SAF="0",PASSED_INDEPENDENT="0",DOCX_COMMAND="not_run",DOCX_PARSER="not_run",SAF_COMMAND="not_run",SAF_PARSER="not_run",SUMMARY_PATH="")
            run=subprocess.run(["bash","-c","set -uo pipefail\nexec 3>&1\n"+fn+"trap finish EXIT\nexit "+str(rc)],env=env,capture_output=True,text=True)
            self.assertEqual(run.returncode,rc,run.stderr)
            self.assertIn("- Synthetic postboot: "+expected,run.stdout);self.assertIn(f"- Exit status: {rc}",run.stdout)
            if raw in (radio,radio_unknown):
                self.assertIn("mode=airplane_radio_isolated",run.stdout)
                self.assertIn("mobile_setting=setting_nonzero",run.stdout)
                self.assertIn("network=framework_empty",run.stdout)
                self.assertIn("legacy=initial_unknown_with_empty_precise_inventory" if raw==radio_unknown else "legacy=disconnected",run.stdout)
            if raw==offline:
                self.assertIn("Synthetic radio settings observation",run.stdout)
                self.assertIn("seen_failures=wifi_setting,mobile_setting,sim_topology",run.stdout)

            self.assertNotIn("PRIVATE_",run.stdout+run.stderr);self.assertNotIn("private-account-path",run.stdout+run.stderr);self.assertFalse(work.exists())
if __name__=="__main__":unittest.main()
