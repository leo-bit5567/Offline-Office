#!/usr/bin/env python3
"""Download reviewed official build-host archives, hash before extraction; no runtime network."""
import hashlib,json,os,shutil,subprocess,sys,tarfile,zipfile
import xml.etree.ElementTree as ET
from pathlib import Path
from preflight import validate_tools, need, sha
def run(args):subprocess.run(args,check=True)
def extract(archive,dest):
    dest.mkdir()
    if zipfile.is_zipfile(archive):
        with zipfile.ZipFile(archive) as z:
            seen=set()
            for item in z.infolist():
                n=item.filename.rstrip("/")
                need(n and not n.startswith("/") and "\\" not in n and ".." not in n.split("/") and n not in seen)
                seen.add(n)
                # Official SDK archives may contain normal executable files, but no symlink extraction.
                need((item.external_attr>>16)&0o170000 != 0o120000)
            z.extractall(dest)
            for item in z.infolist():
                path=dest/item.filename
                if path.is_file():path.chmod(0o755 if (item.external_attr>>16)&0o111 else 0o644)
    else:
        with tarfile.open(archive) as t:t.extractall(dest,filter="data")
def property_file(p):
    return dict(line.split("=",1) for line in p.read_text().splitlines() if "=" in line and not line.startswith("#"))
SDK_PACKAGES={"cmdline":"cmdline-tools;24.0","platform":"platforms;android-36","buildtools":"build-tools;36.0.0","platformtools":"platform-tools","emulator":"emulator","image":"system-images;android-35;google_apis;x86_64"}
def register_sdk_package(k, dest, revision):
    # Local SDK registry derived from exact official archive metadata, not license acceptance.
    meta=Path(__file__).parent/"sdk-package-metadata"/(k+".xml")
    data=meta.read_bytes()
    need(b"<!DOCTYPE" not in data and b"<!ENTITY" not in data)
    root=ET.fromstring(data)
    local=root.findall("localPackage")
    need(len(local)==1 and local[0].get("path")==SDK_PACKAGES[k])
    rev=local[0].find("revision")
    def normalized(parts):
        nums=[int(p) for p in parts]
        while len(nums)>1 and nums[-1]==0:nums.pop()
        return nums
    need(normalized([rev.findtext(n,"0") for n in ("major","minor","micro")])==normalized(revision.split(".")))
    terms=local[0].find("uses-license").get("ref")
    need(len([n for n in root.findall("license") if n.get("id")==terms])==1)
    target=dest/"package.xml"
    need(not target.exists())
    target.write_bytes(data)
PHASES={"web":("node",),"deck":("rust","rust-wasm","wasm-bindgen","binaryen"),
        "android_build":("jdk","gradle","cmdline","platform","buildtools","platformtools"),
        "emulator":("emulator","image")}
def install(lock,work,phase):
    validate_tools(lock); entries=lock["tools"]
    work.mkdir(parents=True,exist_ok=True)
    sdk=work/"sdk";sdk.mkdir(exist_ok=True)
    need(phase in PHASES)
    targets={"jdk":work/"jdk","gradle":work/"gradle","node":work/"node","rust":work/"rust-src","rust-wasm":work/"wasm-src","wasm-bindgen":work/"wasm-bindgen","binaryen":work/"binaryen",
       "cmdline":sdk/"cmdline-tools"/"24.0","platform":sdk/"platforms"/"android-36","buildtools":sdk/"build-tools"/"36.0.0",
       "platformtools":sdk/"platform-tools","emulator":sdk/"emulator","image":sdk/"system-images"/"android-35"/"google_apis"/"x86_64"}
    for k in PHASES[phase]:
        item=entries[k]
        dest=targets[k];dest.parent.mkdir(parents=True,exist_ok=True)
        need(not dest.exists())
        need(shutil.disk_usage(work).free >= 1024**3)
        archive=work/(k+".archive"); unpack=work/(k+".unpack")
        run(["curl","--fail","--silent","--show-error","--location","--proto","=https","--proto-redir","=https","--max-time","900","--output",str(archive),item["url"]])
        need(sha(archive)==item["sha256"]);extract(archive,unpack)
        root=unpack/item["archive_root"]
        need(root.is_dir() and len(list(unpack.iterdir()))==1)
        root.rename(dest);unpack.rmdir();archive.unlink()
        if k in {"cmdline","platform","buildtools","platformtools","emulator","image"}:
            prop=property_file(dest/"source.properties")
            need(prop.get("Pkg.Revision","").strip()==item["source_revision"])
            if k=="platform":need(prop.get("AndroidVersion.ApiLevel")=="36")
            if k=="image":need(prop.get("AndroidVersion.ApiLevel")=="35" and prop.get("SystemImage.Abi")=="x86_64")
            register_sdk_package(k,dest,item["source_revision"])
    rust=work/"rust"
    if phase=="deck":
        for src in (work/"rust-src",work/"wasm-src"):
            run(["sh",str(src/"install.sh"),"--prefix="+str(rust),"--disable-ldconfig"])
            shutil.rmtree(src)
        need((rust/"lib/rustlib/wasm32-unknown-unknown/lib").is_dir())
    def version(cmd,needle):
        text=subprocess.check_output(cmd,stderr=subprocess.STDOUT,text=True);need(needle in text)
    if phase=="android_build":
        version([str(work/"jdk/bin/java"),"-version"],"17.0.21")
        env=dict(os.environ);env["JAVA_HOME"]=str(work/"jdk")
        need("Gradle 8.13" in subprocess.check_output([str(work/"gradle/bin/gradle"),"--version"],env=env,text=True))
    if phase=="web":
        version([str(work/"node/bin/node"),"--version"],"v24.24.0")
        env=dict(os.environ);env["PATH"]=str(work/"node/bin")+":"+env.get("PATH","")
        need(subprocess.check_output([str(work/"node/bin/npm"),"--version"],env=env,text=True).strip()=="11.21.3")
    if phase=="deck":
        version([str(rust/"bin/rustc"),"--version"],"rustc "+entries["rust"]["version"])
        version([str(work/"wasm-bindgen/wasm-bindgen"),"--version"],"wasm-bindgen 0.2.129")
        version([str(work/"binaryen/bin/wasm-opt"),"--version"],"version 133")
if __name__=="__main__":
    try:install(json.loads(Path(sys.argv[1]).read_text()),Path(sys.argv[2]).resolve(),sys.argv[3])
    except Exception:sys.exit("QA tool installation failed closed")
