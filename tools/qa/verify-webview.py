#!/usr/bin/env python3
"""Verify one current WebView provider, not an advertised package list.
Only finite reasons may escape the private output boundary."""
import os,re,stat,sys
from pathlib import Path

MAX_BYTES=256*1024
REASONS={"VERIFIED","ACTIVE_MISSING","ACTIVE_MALFORMED","ACTIVE_AMBIGUOUS","VERSION_BELOW_MINIMUM","OUTPUT_LIMIT","DECODE_FAILED","INPUT_REFUSED"}
ACTIVE=re.compile(r"^\s*Current WebView package \(name, version\):",re.I)
NULL_LINE=re.compile(r"\s*Current WebView package is null\s*",re.I)
LINE=re.compile(r"\s*Current WebView package \(name, version\):\s*\(([a-zA-Z0-9._]+),\s*([0-9]+(?:\.[0-9]+)*)\)\s*",re.I)

def classify(raw):
    if not isinstance(raw,str):return "DECODE_FAILED"
    try:
        if len(raw.encode("utf-8","strict"))>MAX_BYTES:return "OUTPUT_LIMIT"
    except UnicodeError:return "DECODE_FAILED"
    lines=raw.splitlines();candidates=[line for line in lines if ACTIVE.match(line)]
    nulls=[line for line in lines if NULL_LINE.fullmatch(line)]
    if len(candidates)>1 or len(nulls)>1 or (candidates and nulls):return "ACTIVE_AMBIGUOUS"
    if not candidates:return "ACTIVE_MISSING"
    m=LINE.fullmatch(candidates[0])
    if not m:return "ACTIVE_MALFORMED"
    major=m.group(2).split(".")[0]
    # Bound integer parsing before checking the reviewed minimum.
    if len(major)>9:return "ACTIVE_MALFORMED"
    return "VERIFIED" if int(major)>=97 else "VERSION_BELOW_MINIMUM"

def enabled_version(raw):
    if classify(raw)!="VERIFIED":raise AssertionError("Active WebView missing or incompatible")
    return True

def read_classification(path):
    fd=None
    try:
        # Nonblocking open prevents a special file from stalling the diagnostic.
        fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK)
        s=os.fstat(fd)
        if not stat.S_ISREG(s.st_mode) or s.st_nlink!=1:return "INPUT_REFUSED"
        if s.st_size>MAX_BYTES:return "OUTPUT_LIMIT"
        with os.fdopen(fd,"rb") as f:
            fd=None
            data=f.read(MAX_BYTES+1)
        if len(data)>MAX_BYTES:return "OUTPUT_LIMIT"
        try:return classify(data.decode("utf-8","strict"))
        except UnicodeError:return "DECODE_FAILED"
    except OSError:return "INPUT_REFUSED"
    finally:
        if fd is not None:os.close(fd)

def main(argv):
    diagnose=len(argv)==3 and argv[1]=="diagnose"
    if len(argv)!=2 and not diagnose:return 1
    result=read_classification(Path(argv[2] if diagnose else argv[1]))
    if diagnose:print(result)
    elif result!="VERIFIED":print("Active WebView missing or incompatible",file=sys.stderr)
    return 0 if result=="VERIFIED" else 1

if __name__=="__main__":sys.exit(main(sys.argv))
