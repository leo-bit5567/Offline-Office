#!/usr/bin/env python3
"""Strict finite report for the private synthetic postboot helper status file."""
import os,re,stat,sys
MAX_BYTES=512
STAGES={"readiness","unlock","wifi_disable","data_disable","offline_verify","webview_dump","webview_verify","complete"}
GENERAL={"pending","command_failed","timeout","verification_failed"}
WEBVIEW={"ACTIVE_MISSING","ACTIVE_MALFORMED","ACTIVE_AMBIGUOUS","VERSION_BELOW_MINIMUM","OUTPUT_LIMIT","DECODE_FAILED","INPUT_REFUSED"}
COMMON={"verified","not_checked","timeout","command_failed"}
IDENTITY={"verified"}|{probe+"_"+reason for probe in ("avd_name","device_state","boot_state","abi","sdk","display_size","display_density") for reason in ("timeout","command_failed","mismatch")}
PROBES={
 "identity":IDENTITY,
 "wifi_status":COMMON|{"status_missing","status_ambiguous","enabled","connected"},
 "wifi_setting":COMMON|{"setting_missing","setting_nonzero","setting_malformed"},
 "mobile_setting":COMMON|{"setting_missing","setting_nonzero","setting_malformed"},
 "sim_topology":COMMON|{"multi_sim","topology_unrecognized"},
}
FIELDS=tuple(PROBES)+("convergence","observation","seen_failures")
DETAIL=re.compile(" "+" ".join(k+r"=([a-z_,]+)" for k in FIELDS))
def parse_details(raw):
    if not isinstance(raw,bytes) or len(raw)>MAX_BYTES:raise ValueError()
    m=re.fullmatch(rb"([a-z_]+) ([A-Za-z_]+)([^\r\n]*)\n",raw)
    if not m:raise ValueError()
    stage,reason,suffix=(v.decode("ascii") for v in m.groups())
    if stage not in STAGES:raise ValueError()
    valid={"verified"} if stage=="complete" else GENERAL|(WEBVIEW if stage=="webview_verify" else set())
    if reason not in valid:raise ValueError()
    if not suffix:return stage,reason,None
    if stage!="offline_verify" or reason=="pending":raise ValueError()
    match=DETAIL.fullmatch(suffix)
    if not match:raise ValueError()
    d=dict(zip(FIELDS,match.groups()))
    if any(d[k] not in choices for k,choices in PROBES.items()):raise ValueError()
    if d["convergence"] not in {"none","one_read"} or d["observation"] not in {"last_attempt","previous_failure","identity_abort"}:raise ValueError()
    seen=d["seen_failures"].split(",")
    if not seen or seen!=[k for k in PROBES if k in seen]:raise ValueError()
    failed={k for k in PROBES if d[k] not in {"verified","not_checked"}}
    if not failed or not failed<=set(seen):raise ValueError()
    if d["observation"]=="identity_abort":
        if d["identity"]=="verified" or any(d[k]!="not_checked" for k in PROBES if k!="identity") or reason!="verification_failed":raise ValueError()
    else:
        if d["identity"]!="verified" or "identity" in seen or any(d[k]=="not_checked" for k in PROBES):raise ValueError()
        if d["observation"]=="previous_failure":
            if d["convergence"]!="one_read" or reason!="verification_failed":raise ValueError()
        else:
            required="timeout" if any(d[k]=="timeout" for k in PROBES) else "command_failed" if any(d[k]=="command_failed" for k in PROBES) else "verification_failed"
            if d["convergence"]!="none" or reason!=required:raise ValueError()
    return stage,reason,d

def parse(raw):
    # Existing stage/reason API remains available, but still validates details.
    return parse_details(raw)[:2]

def read_details(path):
    fd=None
    try:
        fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK)
        s=os.fstat(fd)
        if not stat.S_ISREG(s.st_mode) or s.st_nlink!=1 or s.st_size>MAX_BYTES:raise ValueError()
        with os.fdopen(fd,"rb") as f:
            fd=None
            return parse_details(f.read(MAX_BYTES+1))
    finally:
        if fd is not None:os.close(fd)

def read(path):
    return read_details(path)[:2]

def main(argv):
    if len(argv)!=2:return 1
    try:
        stage,reason,d=read_details(argv[1]);print("- Synthetic postboot: "+stage+" / "+reason)
        if d is not None:
            print("- Synthetic radio settings observation: "+" / ".join(k+"="+d[k] for k in FIELDS))
        return 0
    except (OSError,ValueError,UnicodeError):return 1
if __name__=="__main__":sys.exit(main(sys.argv))
