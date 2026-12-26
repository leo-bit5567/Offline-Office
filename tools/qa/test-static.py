#!/usr/bin/env python3
"""Synthetic static fail-closed tests. No real review lock or network/VM/account activity."""
import copy,hashlib,importlib.util,json,subprocess,tempfile,unittest
from pathlib import Path
import yaml
from preflight import validate_tools,verify_dir,load_review,TOOLS,REQ,REQUIRED_FILES,LOCK,GRADLE_GATE_PATHS

HERE=Path(__file__).parent
def module(name,file):
    spec=importlib.util.spec_from_file_location(name,HERE/file);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);return m
instr=module("instr","verify-instrumentation.py")
webview=module("wv","verify-webview.py")
provider=module("provider","check-provider-sdk-licenses.py")
installer=module("installer","install-tools.py")
jvm=module("jvm","verify-jvm-results.py")
apk=module("apk","verify-apk-assets.py")

def fake_tools():
    result={}
    for k,(v,hosts) in TOOLS.items():
        v=v or "1.2"
        host=sorted(hosts)[0]
        path=k+".zip"
        if k=="gradle":path="gradle-8.13-bin.zip"
        if k=="node":path="node-v24.24.0-linux-x64.tar.xz"
        if k=="rust":path="rust-"+v+"-x86_64-unknown-linux-gnu.tar.xz"
        if k=="rust-wasm":path="rust-std-"+v+"-wasm32-unknown-unknown.tar.xz"
        if k=="image":path="sys-img/image.zip"
        result[k]={"version":v,"url":"https://"+host+"/"+path,"sha256":"a"*64,"archive_root":k,"source_revision":"1"}
    result["wasm-bindgen"]["url"]="https://github.com/wasm-bindgen/wasm-bindgen/releases/download/0.2.129/wasm-bindgen-0.2.129-x86_64-unknown-linux-musl.tar.gz"
    result["wasm-bindgen"]["sha256"]="82d12bb940e2d4e72e0d5605387fc1b8ca179044e012b620f0ce4e7440e8320e"
    result["binaryen"]["url"]="https://github.com/WebAssembly/binaryen/releases/download/version_133/binaryen-version_133-x86_64-linux.tar.gz"
    result["binaryen"]["sha256"]="2dc9c7813f5375db93d96ead4b78222fcc3e2677bbb832297af4797782a37489"
    return result
class Static(unittest.TestCase):
    def test_workflow_gates(self):
        w=yaml.load((HERE.parent.parent/".github/workflows/public-android-qa.yml").read_text(),Loader=yaml.BaseLoader)
        self.assertEqual(list(w["on"]),["workflow_dispatch"])
        self.assertEqual(w["permissions"],{"contents":"read"})
        self.assertEqual(w["on"]["workflow_dispatch"]["inputs"]["acknowledgment"]["default"],"NO")
        cohort=w["on"]["workflow_dispatch"]["inputs"]["cohort"]
        self.assertEqual((cohort["type"],cohort["required"],cohort["default"],cohort["options"]),("choice","true","FULL",["FULL","DOCX_SEMANTIC"]))
        self.assertEqual(w["jobs"]["qa"]["runs-on"],"ubuntu-24.04")
        self.assertEqual(w["concurrency"]["cancel-in-progress"],"false")
        self.assertIn("repository.private == false",w["jobs"]["qa"]["if"])
        uses=[s for s in w["jobs"]["qa"]["steps"] if "uses" in s]
        self.assertEqual(len(uses),1)
        self.assertEqual(uses[0]["uses"],"actions/checkout@34e114876b0b11c390a56381ad16ebd13914f8d5")
        self.assertEqual(uses[0]["with"]["persist-credentials"],"false")
    def test_provider_existing_license_only(self):
        # Synthetic test receipt is temporary; the workflow can only read the official provider SDK path.
        with tempfile.TemporaryDirectory() as td:
            root=Path(td);d=root/"licenses";d.mkdir();receipt=d/"android-sdk-license"
            with self.assertRaises(ValueError):provider.accepted(root)
            receipt.write_text("0"*40+"\n")
            with self.assertRaises(ValueError):provider.accepted(root)
            import xml.etree.ElementTree as ET
            node=ET.parse(HERE/"sdk-package-metadata/cmdline.xml").getroot().find("license")
            digest=hashlib.sha1(provider.canonical_terms(node.text).encode("utf-8")).hexdigest()
            receipt.write_text(digest+"\n");before=receipt.read_bytes()
            self.assertEqual(provider.accepted(root),{"android-sdk-license":before})
            self.assertEqual(receipt.read_bytes(),before)
            receipt.unlink();receipt.symlink_to(d/"absent")
            with self.assertRaises(ValueError):provider.accepted(root)
    def test_install_phases_are_disjoint_complete(self):
        keys=[key for phase in installer.PHASES.values() for key in phase]
        self.assertEqual(len(keys),len(set(keys)))
        self.assertEqual(set(keys),set(TOOLS))
        self.assertEqual(installer.PHASES["emulator"],("emulator","image"))
    def test_tools_reject_bad_hash_and_url(self):
        tools=fake_tools();validate_tools({"tools":tools})
        for key,value in [("sha256","bad"),("url","https://example.invalid/a.zip"),("archive_root","../outside")]:
            altered=copy.deepcopy(tools);altered["node"][key]=value
            with self.assertRaises(ValueError):validate_tools({"tools":altered})
    def test_review_gate(self):
        # Temporary local test repository only, never real approval.
        with tempfile.TemporaryDirectory() as td:
            r=Path(td)
            def git(*args):return subprocess.check_output(["git","-C",td,*args],stderr=subprocess.DEVNULL).decode().strip()
            git("init");git("config","user.email","synthetic@example.invalid");git("config","user.name","Synthetic")
            for n in REQUIRED_FILES:
                p=r/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_text("synthetic\n")
            h=hashlib.sha256(b"synthetic\n").hexdigest()
            reviewed_example=json.loads((HERE/"review-lock.example.json").read_text())
            web=reviewed_example["outputs"]["web"]
            manifest=r/"tools/web-assets/candidate/ASSET-SHA256SUMS"
            manifest.write_text("".join(f"{h}  {n}\n" for n,h in web.items()))
            for kind,name in (("deck","DECKCRAFT-ASSET-SHA256SUMS"),("pdf","PDF-QA-SHA256SUMS")):
                (r/"tools/qa/observed"/name).write_text("".join(f"{h}  {n}\n" for n,h in reviewed_example["outputs"][kind].items()))
            (r/"tools/qa/observed/GRADLE-GATE-SHA256SUMS").write_text("".join(f"{h}  {n}\n" for n in sorted(GRADLE_GATE_PATHS)))
            git("add",".");git("commit","-m","synthetic")
            first=git("rev-parse","HEAD")
            with self.assertRaises(ValueError):load_review(r,first,"NO","a"*64)
            with self.assertRaises(ValueError):load_review(r,first,"SYNTHETIC-QA-ONLY-FREE-RUNNER","a"*64)
            h=hashlib.sha256(b"synthetic\n").hexdigest()
            lock={"schema":1,"ready":True,"acknowledgment":"SYNTHETIC-QA-ONLY-FREE-RUNNER",
                  "review":{k:True for k in REQ},"source_sha256":{n:hashlib.sha256((r/n).read_bytes()).hexdigest() for n in REQUIRED_FILES},
                  "tools":fake_tools(),"outputs":reviewed_example["outputs"]}
            p=r/LOCK;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(json.dumps(lock))
            git("add",".");git("commit","-m","fake lock")
            commit=git("rev-parse","HEAD")
            # Passing this static synthetic gate never runs installer or emulator.
            lock_sha=hashlib.sha256(p.read_bytes()).hexdigest()
            load_review(r,commit,"SYNTHETIC-QA-ONLY-FREE-RUNNER",lock_sha)
            with self.assertRaises(ValueError):load_review(r,commit,"SYNTHETIC-QA-ONLY-FREE-RUNNER","0"*64)
            with self.assertRaises(ValueError):load_review(r,first,"SYNTHETIC-QA-ONLY-FREE-RUNNER","a"*64)
            (r/REQUIRED_FILES[0]).write_text("changed")
            with self.assertRaises(ValueError):load_review(r,commit,"SYNTHETIC-QA-ONLY-FREE-RUNNER",lock_sha)
    def test_output_hash_and_extra_rejection(self):
        with tempfile.TemporaryDirectory() as td:
            r=Path(td);(r/"sample").write_bytes(b"synthetic")
            expected={"sample":hashlib.sha256(b"synthetic").hexdigest()}
            verify_dir(r,expected)
            (r/"extra").write_bytes(b"unreviewed")
            with self.assertRaises(ValueError):verify_dir(r,expected)
    def test_apk_exact_transitive_native_inventory(self):
        # Synthetic substitute only for the test library payload: production constant remains exact.
        import zipfile
        from unittest.mock import patch
        d=b"synthetic";h=hashlib.sha256(d).hexdigest()
        gradle_name="lib/x86_64/libandroidx.graphics.path.so"
        lock={"outputs":{"web":{"docx/index.html":h},"deck":{"deck/index.html":h},"pdf":{
             "jniLibs/x86_64/libofflinepdf.so":h,"jniLibs/x86_64/libpdfium.so":h}}}
        names=["assets/docx/index.html","assets/deck/index.html","lib/x86_64/libofflinepdf.so",
               "lib/x86_64/libpdfium.so",gradle_name]
        with tempfile.TemporaryDirectory() as td, patch.object(apk,"GRADLE_NATIVE",{gradle_name:h}):
            f=Path(td)/"test.apk"
            def create(entries):
                with zipfile.ZipFile(f,"w") as z:
                    for n,v in entries:z.writestr(n,v)
            create([(n,d) for n in names]);apk.verify(lock,f)
            for changed in (
                [(n,d) for n in names]+[("lib/x86_64/unknown.so",d)],
                [(n,b"changed" if n==gradle_name else d) for n in names],
                [(n,d) for n in names if n!=gradle_name]):
                create(changed)
                with self.assertRaises(AssertionError):apk.verify(lock,f)
    def test_jvm_exact_inventory(self):
        import xml.etree.ElementTree as ET
        with tempfile.TemporaryDirectory() as td:
            r=Path(td);inventory=HERE/"observed/JVM-TEST-INVENTORY.json"
            ids=json.loads(inventory.read_text())["expected"]
            suite=ET.Element("testsuite",tests="125",errors="0",failures="0",skipped="0")
            for c,n in ids:ET.SubElement(suite,"testcase",classname=c,name=n)
            report=r/"TEST-synthetic.xml";ET.ElementTree(suite).write(report)
            self.assertEqual(jvm.verify(r,inventory),125)
            suite.set("skipped","1");ET.ElementTree(suite).write(report)
            with self.assertRaises(ValueError):jvm.verify(r,inventory)
            suite.set("skipped","0");suite[0].set("name","unknown");ET.ElementTree(suite).write(report)
            with self.assertRaises(ValueError):jvm.verify(r,inventory)
            # Exact review pin rejects a substituted same-count inventory even
            # if the corresponding fabricated XML repeats the substituted ID.
            altered=json.loads(inventory.read_bytes());altered["expected"][0][1]="unknown"
            forged=r/"forged-inventory.json";forged.write_text(json.dumps(altered))
            with self.assertRaises(ValueError):jvm.verify(r,forged)
            # Old 117/120-result counts and missing reviewed names are not accepted.
            suite[0].set("name",ids[0][1]);suite.set("tests","120")
            for case in list(suite)[-5:]:suite.remove(case)
            ET.ElementTree(suite).write(report)
            with self.assertRaises(ValueError):jvm.verify(r,inventory)
            suite.set("tests","117")
            for case in list(suite)[-3:]:suite.remove(case)
            ET.ElementTree(suite).write(report)
            with self.assertRaises(ValueError):jvm.verify(r,inventory)
    def test_instrumentation_false_green(self):
        for klass in sorted(instr.EXPECTED):
            count=len(instr.EXPECTED[klass])
            def status(name,code):return f"INSTRUMENTATION_STATUS: class={klass}\nINSTRUMENTATION_STATUS: test={name}\nINSTRUMENTATION_STATUS_CODE: {code}\n"
            def trace(name,event,stage,reason="NONE"):
                rows={"office_protocol":"OFFICE_QA1","office_group":instr.group(klass),"office_case":name,"office_event":event,"office_stage":stage,"office_reason":reason}
                return "".join(f"INSTRUMENTATION_STATUS: {k}={v}\n" for k,v in rows.items())+"INSTRUMENTATION_STATUS_CODE: 2\n"
            def case(name):
                seq=instr.SEQUENCES[klass][name]
                return status(name,1)+trace(name,"BEGIN",seq[0])+"".join(trace(name,"STAGE",x) for x in seq[1:])+trace(name,"PASS",seq[-1])+status(name,0)
            names=list(reversed(sorted(instr.EXPECTED[klass]))) # Actual execution order is unrestricted.
            trailer=f"OK ({count} tests)\nINSTRUMENTATION_CODE: -1\n"
            text="".join(case(n) for n in names)+trailer
            instr.verify(text,count,klass)
            bad=["INSTRUMENTATION_CODE: -1",text.replace("STATUS_CODE: 0","STATUS_CODE: -2",1),text.replace(names[0],"unknown",1),text+"\nFAILURES!!!", "".join(status(n,0) for n in names)+trailer,
                 text+trailer,text.replace(status(names[0],1),"",1),text.replace(trace(names[0],"BEGIN","CASE_START"),"",1),text.replace("office_stage=SETUP_CONTEXT","office_stage=IDENTITY_APK",1),trailer+text.removesuffix(trailer)]
            for i,raw in enumerate(bad):
                with self.subTest(klass=klass,case=i),self.assertRaises(AssertionError):instr.verify(raw,count,klass)
    def test_webview_active_version(self):
        self.assertTrue(webview.enabled_version("Current WebView package (name, version): (com.android.webview, 133.0.1)"))
        with self.assertRaises(AssertionError):webview.enabled_version("Current WebView package (name, version): (com.android.webview, 91.0.1)")
        with self.assertRaises(AssertionError):webview.enabled_version("Installed package: webview 133")
if __name__=="__main__":unittest.main()
