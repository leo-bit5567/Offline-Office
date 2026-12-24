#!/usr/bin/env python3
"""Verify packaged runtime assets against reviewed immutable build output hashes."""
from pathlib import Path
from zipfile import ZipFile
import hashlib,json,sys
# Separate reviewed Gradle dependency input, not a member of the 490 staged asset paths.
# androidx.graphics:graphics-path:1.0.1 AAR SHA256:
# 8ca4032b6d79b351f0b59ad4b580eddbb9423e1652f7c958830687f1eee2ec03
# Its jni/x86_64 member matches the exact previous graph-guarded APK byte-for-byte.
GRADLE_NATIVE={"lib/x86_64/libandroidx.graphics.path.so":
               "4e56c996f13670e70082658de7880c4020eabf4f25e43387f88ed78a713fc9f0"}
def verify(lock,apk):
    expected={}
    for f,h in lock["outputs"]["web"].items():expected["assets/"+f]=h
    for f,h in lock["outputs"]["deck"].items():expected["assets/"+f]=h
    for f,h in lock["outputs"]["pdf"].items():
        if f.startswith("assets/"):expected[f]=h
        elif f.startswith("jniLibs/x86_64/"):expected[f.replace("jniLibs/","lib/",1)]=h
    assert not (set(expected)&set(GRADLE_NATIVE))
    expected.update(GRADLE_NATIVE)
    assert {"lib/x86_64/libofflinepdf.so","lib/x86_64/libpdfium.so"}<=set(expected)
    with ZipFile(apk) as z:
        assert len(z.namelist())==len(set(z.namelist())) and z.testzip() is None
        allow={"assets/dexopt/baseline.prof","assets/dexopt/baseline.profm"}
        real={n for n in z.namelist() if n.startswith(("assets/","lib/")) and not n.endswith("/")}-allow
        assert real==set(expected)
        for n,h in expected.items():assert hashlib.sha256(z.read(n)).hexdigest()==h,n
if __name__=="__main__":
    try:verify(json.loads(Path(sys.argv[1]).read_text()),Path(sys.argv[2]))
    except Exception:sys.exit("APK embedded assets or ABI do not match review")
