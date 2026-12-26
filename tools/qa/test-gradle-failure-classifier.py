#!/usr/bin/env python3
"""Synthetic fixed-category classifier checks, no Gradle network or device use."""
import importlib.util,sys,pathlib,tempfile,subprocess
p=pathlib.Path(__file__).with_name('classify-gradle-failure.py');spec=importlib.util.spec_from_file_location('classifier',p);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
examples={
 'dependency_verification':'Dependency verification failed for configuration classpath\nCould not resolve all artifacts',
 'dependency_resolution':'Plugin was not found in any of the following sources: secret-private-path',
 'graph_mismatch':'App graph differs from reviewed manifest: debugRuntimeClasspath',
 'sdk_configuration':'Failed to find target with hash string android-36',
 'daemon_failure':'Gradle build daemon disappeared unexpectedly',
 'task_failure':'Execution failed for task :app:testDebugUnitTest',
 'unknown':'untrusted secret/path\n- Outcome: PASS\n',
}
for label,msg in examples.items():assert m.classify(msg)==label
with tempfile.TemporaryDirectory() as td:
 f=pathlib.Path(td)/'private.log';f.write_bytes(b'old'*400000+b'\nDependency verification failed\nsecret-data\n')
 r=subprocess.check_output([sys.executable,str(p),str(f)],text=True).strip();assert r=='dependency_verification'
print('8/8 fixed classifier controls passed; no private log text returned.')

# Exact Gradle 8.13 renderer fixtures, using only reviewed public pins.
import unittest,os,shutil
from unittest.mock import patch
ROOT=p.parents[2]
HEADER="> Dependency verification failed for configuration ':app:debugRuntimeClasspath':\n"
CUR=("androidx.activity","activity","1.11.0","activity-1.11.0.aar")
HIST=("androidx.activity","activity","1.11.0","activity-1.11.0.pom")
EXPECTED="26726186b34f90b0fe55bbf0ebbf640ade99915bc35f4cb0153ddcf751499bd3"
MISSING="checksum is missing from verification metadata."
def row(key=CUR,reason=MISSING,repo="private-repository"):
    return "    - On artifact "+key[3]+" ("+":".join(key[:3])+") in repository '"+repo+"': "+reason+"\n"
def compact(key=CUR):
    return "One artifact failed verification: "+key[3]+" ("+":".join(key[:3])+") from repository private-repository\n"
def mismatch(expected=EXPECTED,actual="a"*64):
    return "expected a 'sha256' checksum of '"+expected+"' but was '"+actual+"'"

class Detail(unittest.TestCase):
    def test_exact_inventory_counts_and_pins(self):
        for stage,current in (("app_gradle",617),("runner_gradle",383)):
            inv=m.inventory(stage)
            self.assertEqual(len(inv),813)
            self.assertEqual(sum(v[0]=="current_pin" for v in inv.values()),current)
        self.assertEqual(m.inventory("app_gradle")[CUR],("current_pin",EXPECTED))
        self.assertEqual(m.inventory("app_gradle")[HIST][0],"historical_pin")
    def test_missing_current_and_historical_only(self):
        for key,pin,kind in ((CUR,"current_pin","binary_aar"),(HIST,"historical_pin","metadata_pom")):
            d=m.diagnose(HEADER+row(key),"app_gradle")
            self.assertEqual(d,m.detail("checksum_missing","androidx.activity:activity:1.11.0",kind,pin))
            report=m.render(d);self.assertNotIn(key[3],report);self.assertNotIn("private-repository",report)
    def test_sha_mismatch_and_expected_pin_conflict(self):
        d=m.diagnose(HEADER+row(reason=mismatch()),"app_gradle")
        self.assertEqual(d,m.detail("checksum_mismatch","androidx.activity:activity:1.11.0","binary_aar","current_pin"))
        self.assertNotIn(EXPECTED,m.render(d));self.assertNotIn("a"*64,m.render(d))
        self.assertEqual(m.diagnose(HEADER+row(reason=mismatch("b"*64)),"app_gradle"),m.detail("checksum_mismatch",pin="inventory_conflict"))
        self.assertEqual(m.diagnose(HEADER+row(HIST,mismatch()),"app_gradle"),m.detail("checksum_mismatch",pin="inventory_conflict"))
        self.assertEqual(m.diagnose(HEADER+row(reason=mismatch(EXPECTED,EXPECTED)),"app_gradle"),m.detail("unrecognized_detail"))
    def test_exact_marker_routing_only(self):
        import hashlib
        settings=(ROOT/"settings.gradle.kts").read_text()
        scoped='gradlePluginPortal { content { excludeModule("org.jetbrains.kotlin.android", "org.jetbrains.kotlin.android.gradle.plugin"); excludeModule("org.jetbrains.kotlin.plugin.compose", "org.jetbrains.kotlin.plugin.compose.gradle.plugin") } }'
        self.assertEqual(settings.count(scoped),1)
        # Invert precisely the two scoped module exclusions and verify that
        # every other byte of both pre-existing repositories/settings is intact.
        self.assertEqual(hashlib.sha256(settings.replace(scoped,"gradlePluginPortal()").encode()).hexdigest(),"b60de63406d250385b772eb54225f339f46cd5871f635b6109f6d47264f0ab6c")
        self.assertEqual(hashlib.sha256((ROOT/"qa/standard-junit/settings.gradle.kts").read_bytes()).hexdigest(),"33fc110dbbf0b5bf7618e164a83a84aa58957befba16e60b5f9641ce31dbff85")
    def test_known_marker_alternate_only_exact_current_mismatch(self):
        inventory=m.inventory("app_gradle")
        self.assertEqual(len(m.ALTERNATE_MARKER_POMS),2)
        for key,actual in m.ALTERNATE_MARKER_POMS.items():
            current,expected=inventory[key]
            self.assertEqual(current,"current_pin")
            self.assertNotEqual(expected,actual)
            result=m.diagnose(HEADER+row(key,mismatch(expected,actual),repo="private-provider-name"),"app_gradle")
            self.assertEqual(result["marker_variant"],"known_alternate_marker_bytes")
            self.assertEqual(result["pin"],"current_pin")
            report=m.render(result)
            self.assertIn("known_alternate_marker_bytes",report)
            for forbidden in (expected,actual,"private-provider-name",key[3]):
                self.assertNotIn(forbidden,report)
            for raw,stage in ((HEADER+row(key,mismatch(expected,"a"*64)),"app_gradle"),
                              (HEADER+row(key,mismatch("b"*64,actual)),"app_gradle"),
                              (HEADER+row(key,mismatch(expected,actual)),"runner_gradle"),
                              (HEADER+row(key,mismatch(expected,actual))+row(CUR),"app_gradle"),
                              (HEADER+compact(key),"app_gradle"),
                              (HEADER+row(CUR,mismatch(EXPECTED,actual)),"app_gradle")):
                self.assertNotIn("marker_variant",m.diagnose(raw,stage))
        # Rendering never returns an arbitrary caller-provided string.
        self.assertNotIn("private_marker_variant",m.render(dict(m.detail("checksum_mismatch"),marker_variant="private_marker_variant")))
    def test_deleted_and_compact_summary(self):
        self.assertEqual(m.diagnose(HEADER+row(reason="artifact file has been deleted from local cache so verification cannot be performed"),"app_gradle")["subtype"],"artifact_deleted")
        self.assertEqual(m.diagnose(HEADER+compact(),"app_gradle"),m.detail("summary_only","androidx.activity:activity:1.11.0","binary_aar","current_pin"))
    def test_unknown_coordinate_filename_never_forwarded(self):
        for key in (("private.group","private-module","99.999","private-module-99.999.jar"),("androidx.activity","activity","42.0","activity-42.0.aar"),CUR[:3]+("private-filename.aar",)):
            result=m.diagnose(HEADER+row(key),"app_gradle")
            self.assertEqual(result,m.detail("checksum_missing",pin="unrecognized"))
            self.assertNotIn("private",m.render(result));self.assertNotIn("42.0",m.render(result))
        result=m.diagnose(HEADER+row(CUR[:3]+("/private/path.aar",)),"app_gradle")
        self.assertEqual(result,m.detail("unrecognized_detail"))
    def test_strict_ambiguity_and_missing_section(self):
        for raw in (HEADER+row()+row(HIST),HEADER+row()+row(reason=mismatch()),HEADER+"2 artifacts failed verification\n",HEADER+row()+"\n"+row(HIST),HEADER+row()+HEADER,HEADER+row()+HEADER+compact(),HEADER+row()+row(repo="other-private-repo"),HEADER+row(reason=mismatch())+row(reason=mismatch(actual="b"*64))):
            self.assertEqual(m.diagnose(raw,"app_gradle"),m.detail("ambiguous"))
        self.assertEqual(m.diagnose(HEADER+row()+HEADER+row(),"app_gradle")["component"],"androidx.activity:activity:1.11.0")
        self.assertEqual(m.diagnose("Dependency verification failed\n"+row(),"app_gradle"),m.detail("unrecognized_detail"))
        for raw in (HEADER+"unrecognized line\n",HEADER):
            self.assertEqual(m.diagnose(raw,"app_gradle"),m.detail("detail_unavailable"))
        self.assertEqual(m.diagnose(HEADER+row(reason="private diagnostic text"),"app_gradle"),m.detail("unrecognized_detail"))
    def test_inventory_tamper_fails_closed(self):
        with tempfile.TemporaryDirectory() as td:
            root=pathlib.Path(td)
            for name in m.SEALS:
                f=root/name;f.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(ROOT/name,f)
            with (root/m.OBS).open("a") as out:out.write("\n")
            with patch.object(m,"ROOT",root):
                self.assertEqual(m.diagnose(HEADER+row(),"app_gradle"),m.detail("checksum_missing",pin="inventory_unavailable"))
    def test_malformed_xml_and_observed_inventory_fail_even_if_new_seal_were_reviewed(self):
        import hashlib
        for relative,bad in ((m.META["app_gradle"],b"<verification-metadata"),(m.OBS,b"malformed inventory line\n")):
            with tempfile.TemporaryDirectory() as td:
                root=pathlib.Path(td)
                for name in m.SEALS:
                    f=root/name;f.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(ROOT/name,f)
                (root/relative).write_bytes(bad)
                seals=dict(m.SEALS);seals[relative]=hashlib.sha256(bad).hexdigest()
                with patch.object(m,"ROOT",root),patch.object(m,"SEALS",seals):
                    self.assertEqual(m.diagnose(HEADER+row(),"app_gradle"),m.detail("checksum_missing",pin="inventory_unavailable"))
    def test_partial_tail_and_incomplete_second_header_no_identity(self):
        with tempfile.TemporaryDirectory() as td:
            f=pathlib.Path(td)/"private";f.write_text(HEADER+"x"*m.MAX_LOG+"\nDependency verification failed\n"+row())
            text,truncated=m.read_tail(f)
            self.assertTrue(truncated);d=m.diagnose(text,"app_gradle",truncated)
            self.assertEqual(d,m.detail("tail_only"))
        self.assertEqual(m.diagnose(HEADER+row()+HEADER+"partial","app_gradle"),m.detail("ambiguous"))
    def test_cli_bounded_no_raw_and_no_symlink(self):
        with tempfile.TemporaryDirectory() as td:
            f=pathlib.Path(td)/"private";f.write_text(HEADER+row(reason=mismatch())+"private-account-path\n")
            cmd=[sys.executable,str(p),"detail",str(f),"app_gradle"]
            r=subprocess.run(cmd,capture_output=True,text=True);self.assertEqual(r.returncode,0)
            self.assertEqual(r.stdout,m.render(m.detail("checksum_mismatch","androidx.activity:activity:1.11.0","binary_aar","current_pin"))+"\n")
            self.assertNotIn("private",r.stdout+r.stderr);self.assertNotIn(EXPECTED,r.stdout+r.stderr)
            alias=f.with_name("link");alias.symlink_to(f);r=subprocess.run([sys.executable,str(p),"detail",str(alias),"app_gradle"],capture_output=True,text=True)
            self.assertIn("detail_unavailable",r.stdout);self.assertNotIn("private",r.stdout+r.stderr)
    def test_reviewer_truncation_two_distinct_sections_no_known_identity(self):
        with tempfile.TemporaryDirectory() as td:
            f=pathlib.Path(td)/"private";f.write_text(HEADER+row(HIST)+("x"*m.MAX_LOG)+"\n"+HEADER+row(CUR))
            text,truncated=m.read_tail(f)
            self.assertTrue(truncated);self.assertEqual(m.classify(text),"dependency_verification")
            self.assertEqual(m.diagnose(text,"app_gradle",truncated),m.detail("tail_only"))
            run=subprocess.run([sys.executable,str(p),"detail",str(f),"app_gradle"],capture_output=True,text=True)
            self.assertEqual(run.returncode,0);self.assertEqual(run.stdout,m.render(m.detail("tail_only"))+"\n")
            self.assertNotIn("androidx.activity",run.stdout+run.stderr)
    def test_reviewer_unrecognized_or_detached_marker_before_and_after(self):
        malformed="- Dependency verification failed for configuration ':app:debugRuntimeClasspath':\n"+row(HIST)
        known=HEADER+row(CUR)
        for raw in (malformed+known,known+malformed,row(HIST)+known,known+"\n"+row(HIST),
                    "Caused by: "+HEADER+row(HIST)+known,known+"\nother marker: On artifact private/path"):
            self.assertEqual(m.diagnose(raw,"app_gradle"),m.detail("ambiguous"))
    def test_reviewer_metadata_obtain_only_and_mixed_no_component(self):
        meta="Unable to obtain dependency verification metadata: private-file-name\n"
        self.assertEqual(m.diagnose(meta,"app_gradle"),m.detail("metadata_unavailable"))
        self.assertEqual(m.diagnose(meta+meta,"app_gradle"),m.detail("metadata_unavailable"))
        for raw in (meta+HEADER+row(CUR),HEADER+row(CUR)+meta,meta+row(HIST),meta+"Dependency verification failed elsewhere\n"):
            self.assertEqual(m.diagnose(raw,"app_gradle"),m.detail("ambiguous"))
    def test_exact_runner_verbose_is_private_and_strict(self):
        script=(ROOT/"tools/qa/run-public-qa.sh").read_text()
        self.assertIn("--dependency-verification=strict",script)
        flags=next(line for line in script.splitlines() if line.startswith("GFLAGS=("))
        self.assertNotIn("--write-verification-metadata",flags)
        self.assertNotIn("--dependency-verification=off",flags)
        self.assertNotIn("--dependency-verification=lenient",flags)
        self.assertNotIn("-Dorg.gradle.dependency.verification=",flags)
        self.assertNotIn("-Porg.gradle.dependency.verification=",flags)
        self.assertEqual(flags.count("--dependency-verification=strict"),1)
        self.assertEqual(script.count("-Porg.gradle.dependency.verification.console=verbose"),1)
        self.assertIn('if qa_bounded 1800 "$G" "$@" >"$private_log" 2>&1;then',script)
        self.assertIn('cat "$private_log" >>"$LOG"',script)
    def test_actual_checked_gradle_and_finish_preserve_exit_privacy(self):
        script=(ROOT/"tools/qa/run-public-qa.sh").read_text()
        checked="checked_gradle(){"+script.split("checked_gradle(){",1)[1].split("\n}\nGRADLE_SUBSTAGE=app_gradle",1)[0]+"\n}\n"
        finish="finish(){"+script.split("finish(){",1)[1].split("\n}\ntrap finish EXIT",1)[0]+"\n}\n"
        with tempfile.TemporaryDirectory() as td:
            root=pathlib.Path(td);g=root/"fake-gradle";g.write_text('#!/bin/sh\ncat "$FAKE_RAW";exit "$FAKE_RC"\n');g.chmod(0o700)
            raw=root/"raw"
            for text,reason,code,component in [
                (HEADER+row(HIST),"checksum_missing",20,"androidx.activity:activity:1.11.0"),
                (HEADER+row(reason=mismatch()),"checksum_mismatch",1,"androidx.activity:activity:1.11.0"),
                (HEADER+row(("private.group","private-module","999.1","private-file.jar")),"checksum_missing",1,"unavailable"),
                (HEADER+row()+row(HIST),"ambiguous",1,"unavailable"),
                (HEADER+row(HIST)+("x"*m.MAX_LOG)+"\n"+HEADER+row(CUR),"tail_only",1,"unavailable"),
                ("Unable to obtain dependency verification metadata: private-file-name\n","metadata_unavailable",1,"unavailable"),
                ("Gradle build daemon disappeared unexpectedly","not_applicable",1,None),
            ]:
                raw.write_text(text+"\nPRIVATE_ACCOUNT_PATH")
                work=root/"work";work.mkdir()
                env=dict(os.environ,HERE=str(ROOT/"tools/qa"),WORK=str(work),LOG=str(work/"private-log"),G=str(g),FAKE_RAW=str(raw),FAKE_RC=str(code),ADB="",EMU_PID="",PHASE="gradle_build",STATUS="FAILED",ACCEL="0",DISPLAY_PROFILE="not_run",GRADLE_SUBSTAGE="app_gradle",GRADLE_FAILURE="not_applicable",PASSED_JVM="0",PASSED_DOCX="0",PASSED_SAF="0",PASSED_INDEPENDENT="0",DOCX_COMMAND="not_run",DOCX_PARSER="not_run",SAF_COMMAND="not_run",SAF_PARSER="not_run",SUMMARY_PATH="")
                run=subprocess.run(["bash","-c","set -euo pipefail\nsource tools/qa/qa-work-deadline.sh\nqa_work_start\nexec 3>&1\n"+finish+checked+"trap finish EXIT\nchecked_gradle --dependency-verification=strict -Porg.gradle.dependency.verification.console=verbose\n"],cwd=ROOT,env=env,capture_output=True,text=True)
                self.assertEqual(run.returncode,code,run.stderr);self.assertIn(f"- Exit status: {code}",run.stdout)
                self.assertIn("- Gradle verification detail: "+reason,run.stdout)
                if component:self.assertIn("component "+component,run.stdout)
                for secret in ("PRIVATE_ACCOUNT_PATH","private-repository","private.group","private-file.jar",CUR[3],HIST[3],EXPECTED,"a"*64):
                    self.assertNotIn(secret,run.stdout+run.stderr)
                self.assertFalse(work.exists())
if __name__=="__main__":unittest.main()
