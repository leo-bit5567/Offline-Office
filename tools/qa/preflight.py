#!/usr/bin/env python3
"""Fail-closed review and archive lock. Never fetches remote content."""
import argparse, hashlib, json, os, re, subprocess, sys
from pathlib import Path
from urllib.parse import urlparse

H=re.compile(r"^[0-9a-f]{64}$")
REQ={"source","qa_security_scope_reviewed","build_dependency_provenance","third_party_notices","synthetic_only","public_runner_and_no_uploads","integrated_a11y_and_saf","deckcraft_source_recipe"}
TOOLS={
 "jdk":("17.0.21.1.2",{"corretto.aws"}),
 "gradle":("8.13",{"downloads.gradle.org","services.gradle.org"}),
 "node":("24.24.0",{"nodejs.org"}),
 "rust":("1.99.1",{"static.rust-lang.org"}),
 "rust-wasm":("1.99.1",{"static.rust-lang.org"}),
 "wasm-bindgen":("0.2.129",{"github.com"}),
 "binaryen":("133.0",{"github.com"}),
 "cmdline":("24.0",{"dl.google.com"}),
 "platform":("36.2",{"dl.google.com"}),
 "buildtools":("36.0.0",{"dl.google.com"}),
 "platformtools":("37.0.3",{"dl.google.com"}),
 "emulator":("37.3.10",{"dl.google.com"}),
 "image":("35.9",{"dl.google.com"}),
}
# Only committed reviewed source files (other than the review lock itself) may be staged.
LOCK="tools/qa/review-lock.json"
REQUIRED_FILES=[
 "tools/web-assets/build.sh","tools/web-assets/candidate/build-candidate.sh","tools/web-assets/candidate/verify-candidate.py","tools/web-assets/candidate/ASSET-SHA256SUMS",
 "native/pdf/prepare-dependencies.sh","native/pdf/build-local-qa.sh","native/pdf/SHA256SUMS.deps",
 "tools/deckcraft/build-local-qa.sh","tools/web-assets/deck/pins/DeckCraft.Cargo.lock","tools/web-assets/deck/pins/runtime-dependency-manifest.json",
 "tools/generate_regression_fixtures.py","tools/verify_regression_fixtures.py",
 "tools/qa/fixture-wheel-lock.txt",
 "app/build.gradle.kts","gradle/verify-app-graphs.gradle","gradle/app-resolved-graphs.json","gradle/verification-metadata.xml",
 "qa/standard-junit/app/build.gradle.kts",
 "qa/standard-junit/gradle/verification-metadata.xml","qa/standard-junit/app/gradle.lockfile",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/DocxSmokeTest.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/SafFaultTest.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaTrace.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaLaunchProtocol.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaShellLaunch.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/LaunchReceipt.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/HarnessActivity.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/ControlProvider.java",
 "tools/qa/verify-instrumentation.py","tools/qa/run-public-qa.sh",
 "tools/qa/test-runner-checkpoints.py","tools/qa/test-runner-cleanup.py",
 "tools/qa/classify-gradle-failure.py","tools/qa/test-gradle-failure-classifier.py","tools/qa/observed/MAVEN-RESOLVED-ARTIFACT-SHA256.txt",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/AxVisibleText.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaAxProbe.java",
 "tools/qa/verify-ax-summary.py","tools/qa/capture-ax-diagnostic.py",
 "tools/qa/test-verify-ax-summary.py","tools/qa/test-ax-runner-capture.py",
 "tools/qa/capture-marker-diagnostic.py","tools/qa/test-marker-diagnostic.py",
 "tools/qa/qa-work-deadline.sh","tools/qa/qa-owned-timeout.py","tools/qa/test-qa-work-deadline.py","tools/qa/synthetic-avd-display.py","tools/qa/synthetic-avd-postboot.py","tools/qa/report-postboot-status.py","tools/qa/test-synthetic-avd-postboot.py","tools/qa/test-postboot-diagnostics.py","tools/qa/verify-webview.py","tools/qa/test-synthetic-avd-display.py",
 "tools/qa/allow-saf-after-docx.py","tools/qa/test-saf-continuation.py",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/SyntheticDocxStage.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaCharacterMarkerLocator.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaColorMarkerLocator.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaColorMarkerGeometry.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaExactMarkerGeometry.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaMarkerPixelEvidence.java",
 "tools/qa/QaColorMarkerGeometryTest.java","tools/qa/QaExactMarkerGeometryTest.java","tools/qa/QaMarkerPixelEvidenceTest.java",
 "tools/qa/QaExactSourceBytesTest.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaMarkerProfile.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaVirtualAncestorPolicy.java",
 "tools/qa/QaVirtualAncestorPolicyTest.java","tools/qa/QaTargetRevealPolicyTest.java","tools/qa/QaViewportEvidenceTest.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaViewportEvidence.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaDomFailureDiagnostic.java",
 "qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaTargetRevealPolicy.java",
 "tools/qa/verify-docx-export.py","tools/qa/test-intended-docx-paragraph.py","tools/qa/test-synthetic-docx-stage.py",
 "tools/qa/test-launch-protocol.py","tools/qa/LaunchProtocolHostTest.java",
 "app/src/main/java/org/example/officeshell/SafDocumentCopy.java",
 "app/src/main/java/org/example/officeshell/SafCopyGate.java",
 "tools/qa/observed/DECKCRAFT-ASSET-SHA256SUMS","tools/qa/observed/PDF-QA-SHA256SUMS"
]
REQUIRED_FILES += ["tools/qa/sdk-package-metadata/"+k+".xml" for k in ("cmdline","platform","buildtools","platformtools","emulator","image","ndk")] + ["tools/qa/check-provider-sdk-licenses.py"]
# Require resolver-cache verification and its existing target graph pin explicitly.
REQUIRED_FILES += ["tools/qa/prepare-deckcraft.sh","tools/qa/prefetch-deck-notices.py","tools/qa/test-deck-notice-prefetch.py","tools/qa/verify-cargo-cache.py","tools/qa/verify-deckcraft-resolver-cache.py","tools/qa/DECKCRAFT-RESOLUTION-ONLY-ARCHIVES.sha256","tools/deckcraft/RESTRICTED-TARGET-INVENTORY.txt","tools/deckcraft/patches/wasm-preview-no-av-decoders.patch"]
REQUIRED_FILES += ["tools/qa/observed/GRADLE-GATE-SHA256SUMS","tools/qa/observed/JVM-TEST-INVENTORY.json","tools/qa/public-jvm-fixture-scope.gradle","tools/qa/verify-jvm-results.py"]
GRADLE_GATE_PATHS={"app/build.gradle.kts","gradle/verify-app-graphs.gradle","gradle/app-resolved-graphs.json","gradle/verification-metadata.xml","qa/standard-junit/app/build.gradle.kts","qa/standard-junit/app/gradle.lockfile","qa/standard-junit/gradle/verification-metadata.xml"}
def need(ok):
    if not ok: raise ValueError("review lock or source gate failed")
def sha(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def git(root,*args):
    return subprocess.check_output(["git","-C",str(root),*args],stderr=subprocess.DEVNULL)
def relpath(s):
    p=Path(s);return isinstance(s,str) and not p.is_absolute() and "\\" not in s and all(q not in ("",".","..") for q in s.split("/")) and not any(ord(c)<32 for c in s)
def digestmap(d):
    need(isinstance(d,dict) and d and all(relpath(p) and isinstance(v,str) and H.fullmatch(v) for p,v in d.items()))
def validate_tools(lock):
    entries=lock["tools"];need(set(entries)==set(TOOLS))
    for k,(version,hosts) in TOOLS.items():
        v=entries[k];need(set(v)=={"version","url","sha256","archive_root","source_revision"})
        need(isinstance(v["version"],str) and re.fullmatch(r"[0-9]+(?:\.[0-9]+){1,4}",v["version"]))
        if version:need(v["version"]==version)
        need(isinstance(v["sha256"],str) and H.fullmatch(v["sha256"]))
        u=urlparse(v["url"]);need(u.scheme=="https" and u.hostname in hosts and not u.username and not u.password and not u.query and not u.fragment and u.port in (None,443))
        need(u.path.endswith((".zip",".tar.gz",".tar.xz",".tgz")) and ".." not in u.path)
        need(relpath(v["archive_root"]) and len(Path(v["archive_root"]).parts)==1)
        need(isinstance(v["source_revision"],str) and re.fullmatch(r"[0-9]+(?:\.[0-9]+){0,4}",v["source_revision"]))
    need(entries["rust"]["version"]==entries["rust-wasm"]["version"])
    need("/rust-"+entries["rust"]["version"]+"-x86_64-unknown-linux-gnu.tar.xz" in entries["rust"]["url"])
    need("/rust-std-"+entries["rust-wasm"]["version"]+"-wasm32-unknown-unknown.tar.xz" in entries["rust-wasm"]["url"])
    need("/gradle-8.13-bin.zip" in entries["gradle"]["url"])
    need("/node-v24.24.0-linux-x64.tar.xz" in entries["node"]["url"])
    need("system-images" in entries["image"]["url"] or "sys-img" in entries["image"]["url"])
    need(entries["wasm-bindgen"]["url"]=="https://github.com/wasm-bindgen/wasm-bindgen/releases/download/0.2.129/wasm-bindgen-0.2.129-x86_64-unknown-linux-musl.tar.gz")
    need(entries["binaryen"]["url"]=="https://github.com/WebAssembly/binaryen/releases/download/version_133/binaryen-version_133-x86_64-linux.tar.gz")
    need(entries["wasm-bindgen"]["sha256"]=="82d12bb940e2d4e72e0d5605387fc1b8ca179044e012b620f0ce4e7440e8320e")
    need(entries["binaryen"]["sha256"]=="2dc9c7813f5375db93d96ead4b78222fcc3e2677bbb832297af4797782a37489")
def load_review(root,commit,ack,lock_sha):
    need(ack=="SYNTHETIC-QA-ONLY-FREE-RUNNER" and re.fullmatch("[0-9a-f]{40}",commit))
    need(git(root,"rev-parse","HEAD").decode().strip()==commit)
    need(not git(root,"status","--porcelain","--untracked-files=all").strip())
    need((root/LOCK).is_file() and not (root/LOCK).is_symlink())
    need(H.fullmatch(lock_sha) and sha(root/LOCK)==lock_sha)
    lock=json.loads((root/LOCK).read_text(encoding="utf-8"))
    need(set(lock)=={"schema","ready","acknowledgment","review","source_sha256","tools","outputs"})
    need(lock["schema"]==1 and lock["ready"] is True and lock["acknowledgment"]==ack)
    need(set(lock["review"])==REQ and all(x is True for x in lock["review"].values()))
    files={x.decode() for x in git(root,"ls-files","-z").split(b"\0") if x}
    need(set(REQUIRED_FILES)<=files and "app/gradle.lockfile" not in files)
    gate={}
    for line in (root/"tools/qa/observed/GRADLE-GATE-SHA256SUMS").read_text().splitlines():
        h,n=line.split(None,1);need(n not in gate);gate[n]=h
    digestmap(gate);need(set(gate)==GRADLE_GATE_PATHS and all(sha(root/n)==h for n,h in gate.items()))
    digestmap(lock["source_sha256"]);need(set(lock["source_sha256"])==files-{LOCK})
    for n,h in lock["source_sha256"].items():
        p=root/n;need(p.is_file() and not p.is_symlink() and sha(p)==h)
        # no checked-in compiled app binaries, binary docs, credentials or signing data
        need(p.suffix.lower() not in {".apk",".aab",".jks",".keystore",".key",".pem",".p12",".pfx",".idsig",".so",".wasm",".br",".docx",".xlsx",".pptx",".epub",".odt",".ods",".pdf",".zip",".tgz",".xz",".gz",".png",".jpg",".jpeg",".ttf",".woff",".woff2"})
        if p.name in ("google-services.json","local.properties",".env"):need(False)
    validate_tools(lock)
    need(set(lock["outputs"])=={"web","deck","pdf"})
    for d in lock["outputs"].values():digestmap(d)
    manifest={}
    for line in (root/"tools/web-assets/candidate/ASSET-SHA256SUMS").read_text().splitlines():
        h,n=line.split(None,1);need(n not in manifest);manifest[n]=h
    digestmap(manifest)
    need(len(manifest)==68 and lock["outputs"]["web"]==manifest)
    need(all(n.split("/")[0] in {"docx","sheet","odt","ods"} for n in lock["outputs"]["web"]))
    need({n.split("/")[0] for n in lock["outputs"]["web"]}=={"docx","sheet","odt","ods"})
    for kind,file,count in (("deck","DECKCRAFT-ASSET-SHA256SUMS",387),("pdf","PDF-QA-SHA256SUMS",35)):
        observed={}
        for line in (root/"tools/qa/observed"/file).read_text().splitlines():
            h,n=line.split(None,1);need(n not in observed);observed[n]=h
        digestmap(observed);need(len(observed)==count and lock["outputs"][kind]==observed)
    need(all(n.startswith("deck/") for n in lock["outputs"]["deck"]))
    need({"deck/assets/deckcraft_wasm_bg.wasm","deck/assets/worker.js","deck/index.html","deck/app.js"}<=set(lock["outputs"]["deck"]))
    need(all(n.startswith("assets/pdf/") or n.startswith("jniLibs/") for n in lock["outputs"]["pdf"]))
    need({"jniLibs/"+a+"/"+b for a in ("arm64-v8a","x86_64") for b in ("libofflinepdf.so","libpdfium.so")}<=set(lock["outputs"]["pdf"]))
    return lock
def verify_dir(root,expected,ignore=()):
    need(root.is_dir() and not root.is_symlink())
    digestmap(expected)
    actual={}
    for p in root.rglob("*"):
        need(not p.is_symlink())
        if p.is_file():
            n=p.relative_to(root).as_posix()
            if n not in ignore:
                need(p.stat().st_nlink==1);actual[n]=sha(p)
        elif not p.is_dir():need(False)
    need(actual==expected)

def main():
    p=argparse.ArgumentParser();sub=p.add_subparsers(dest="cmd",required=True)
    r=sub.add_parser("review");r.add_argument("root",type=Path);r.add_argument("commit");r.add_argument("ack");r.add_argument("lock_sha")
    c=sub.add_parser("copy");c.add_argument("directory",type=Path)
    v=sub.add_parser("outputs");v.add_argument("lock",type=Path);v.add_argument("kind",choices=["web","deck","pdf"]);v.add_argument("directory",type=Path)
    a=p.parse_args()
    try:
        if a.cmd=="review":load_review(a.root.resolve(),a.commit,a.ack,a.lock_sha)
        elif a.cmd=="copy":
            lock=json.loads((a.directory/LOCK).read_text())
            verify_dir(a.directory,lock["source_sha256"],(LOCK,))
        else:
            lock=json.loads(a.lock.read_text())
            verify_dir(a.directory,lock["outputs"][a.kind],("QA-SHA256SUMS",) if a.kind=="pdf" else ())
    except (ValueError,TypeError,KeyError,OSError,subprocess.CalledProcessError):sys.exit("QA gate BLOCKED: missing, invalid, or mismatched reviewed input")
if __name__=="__main__":main()
