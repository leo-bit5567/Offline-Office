#!/usr/bin/env python3
"""Verify packaged runtime assets against reviewed immutable build output hashes."""
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")
from pathlib import Path
from zipfile import ZipFile
import hashlib,json,sys
# Separate reviewed Gradle dependency input, not a member of the 504 staged asset/native paths.
# androidx.graphics:graphics-path:1.0.1 AAR SHA256:
# 8ca4032b6d79b351f0b59ad4b580eddbb9423e1652f7c958830687f1eee2ec03
# Its jni/x86_64 member matches the exact previous graph-guarded APK byte-for-byte.
GRADLE_NATIVE={"lib/x86_64/libandroidx.graphics.path.so":
               "4e56c996f13670e70082658de7880c4020eabf4f25e43387f88ed78a713fc9f0"}
def need(ok):
    if not ok: raise ValueError("APK asset verification failed")
def verify(lock,apk):
    expected={}
    def add(n,h):
        need(n not in expected)
        expected[n]=h
    for f,h in lock["outputs"]["web"].items():add("assets/"+f,h)
    for f,h in lock["outputs"]["deck"].items():add("assets/"+f,h)
    for f,h in lock["outputs"]["android_notices"].items():add("assets/"+f,h)
    for f,h in lock["outputs"]["pdf"].items():
        if f.startswith("assets/"):add(f,h)
        elif f.startswith("jniLibs/x86_64/"):add(f.replace("jniLibs/","lib/",1),h)
    need(not(set(expected)&set(GRADLE_NATIVE)))
    expected.update(GRADLE_NATIVE)
    need({"lib/x86_64/libofflinepdf.so","lib/x86_64/libpdfium.so"}<=set(expected))
    with ZipFile(apk) as z:
        need(len(z.namelist())==len(set(z.namelist())) and z.testzip() is None)
        allow={"assets/dexopt/baseline.prof","assets/dexopt/baseline.profm"}
        real={n for n in z.namelist() if n.startswith(("assets/","lib/")) and not n.endswith("/")}-allow
        need(real==set(expected))
        for n,h in expected.items():need(hashlib.sha256(z.read(n)).hexdigest()==h)
if __name__=="__main__":
    try:verify(json.loads(Path(sys.argv[1]).read_text()),Path(sys.argv[2]))
    except Exception:sys.exit("APK embedded assets or ABI do not match review")
