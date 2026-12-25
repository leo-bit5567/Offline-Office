#!/usr/bin/env python3
"""Strict finite report for the private synthetic postboot helper status file."""
import os,re,stat,sys
MAX_BYTES=128
STAGES={"readiness","unlock","wifi_disable","data_disable","offline_verify","webview_dump","webview_verify","complete"}
GENERAL={"pending","command_failed","timeout","verification_failed"}
WEBVIEW={"ACTIVE_MISSING","ACTIVE_MALFORMED","ACTIVE_AMBIGUOUS","VERSION_BELOW_MINIMUM","OUTPUT_LIMIT","DECODE_FAILED","INPUT_REFUSED"}
def parse(raw):
    if not isinstance(raw,bytes) or len(raw)>MAX_BYTES:raise ValueError()
    m=re.fullmatch(rb"([a-z_]+) ([A-Za-z_]+)\n",raw)
    if not m:raise ValueError()
    stage,reason=(v.decode("ascii") for v in m.groups())
    if stage not in STAGES:raise ValueError()
    valid={"verified"} if stage=="complete" else GENERAL|(WEBVIEW if stage=="webview_verify" else set())
    if reason not in valid:raise ValueError()
    return stage,reason

def read(path):
    fd=None
    try:
        fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK)
        s=os.fstat(fd)
        if not stat.S_ISREG(s.st_mode) or s.st_nlink!=1 or s.st_size>MAX_BYTES:raise ValueError()
        with os.fdopen(fd,"rb") as f:
            fd=None
            return parse(f.read(MAX_BYTES+1))
    finally:
        if fd is not None:os.close(fd)

def main(argv):
    if len(argv)!=2:return 1
    try:
        stage,reason=read(argv[1]);print("- Synthetic postboot: "+stage+" / "+reason)
        return 0
    except (OSError,ValueError):return 1
if __name__=="__main__":sys.exit(main(sys.argv))
