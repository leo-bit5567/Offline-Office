#!/usr/bin/env python3
"""Strict finite report for the private synthetic postboot helper status file."""
import hashlib,os,re,stat,sys
MAX_BYTES=512
STAGES={"readiness","unlock","wifi_disable","data_disable","offline_verify","airplane_enable","airplane_verify","webview_dump","webview_verify","complete"}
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
RADIO_PROBES={**PROBES,
 "airplane":COMMON|{"disabled","status_invalid"},
 "telephony":COMMON|{"dump_invalid","multi_modem","modem_unknown","radio_not_off","service_not_off","data_not_disconnected","precise_not_empty"},
 "network":COMMON|{"dump_invalid","default_present","agents_present"},
}
RADIO_FIELDS=tuple(RADIO_PROBES)+("legacy_state","precise_inventory","convergence","observation")
LEGACY={"not_checked","unknown","disconnected","connecting","connected","suspended","disconnecting","handover","unrecognized"}
PRECISE={"not_checked","empty","nonempty","missing","ambiguous","malformed"}
RADIO_DETAIL=re.compile(" "+" ".join(k+r"=([a-z_]+)" for k in RADIO_FIELDS))
RADIO_PROOF=" mode=airplane_radio_isolated mobile_setting=setting_nonzero topology=singleton_modem wifi=disabled_setting_zero airplane=enabled telephony=powered_off_disconnected legacy=disconnected precise_inventory=empty network=framework_empty convergence=two_reads"
RADIO_UNKNOWN_PROOF=" mode=airplane_radio_isolated mobile_setting=setting_nonzero topology=singleton_modem wifi=disabled_setting_zero airplane=enabled telephony=powered_off_empty_precise_inventory legacy=initial_unknown_with_empty_precise_inventory precise_inventory=empty network=framework_empty convergence=two_reads"
RADIO_ATTEMPT=" mode=airplane_attempt mobile_setting=setting_nonzero"
DETAIL=re.compile(" "+" ".join(k+r"=([a-z_,]+)" for k in FIELDS))
def parse_details(raw):
    if not isinstance(raw,bytes) or len(raw)>MAX_BYTES:raise ValueError()
    m=re.fullmatch(rb"([a-z_]+) ([A-Za-z_]+)([^\r\n]*)\n",raw)
    if not m:raise ValueError()
    stage,reason,suffix=(v.decode("ascii") for v in m.groups())
    if stage not in STAGES:raise ValueError()
    valid={"verified"} if stage=="complete" else GENERAL|(WEBVIEW if stage=="webview_verify" else set())
    if reason not in valid:raise ValueError()
    if not suffix:
        if stage in {"airplane_enable","airplane_verify"}:raise ValueError()
        return stage,reason,None
    if suffix in {RADIO_PROOF,RADIO_UNKNOWN_PROOF}:
        if stage not in {"complete","webview_dump","webview_verify"}:raise ValueError()
        return stage,reason,dict(item.split("=",1) for item in suffix.split())
    if suffix==RADIO_ATTEMPT:
        if stage not in {"airplane_enable","airplane_verify"} or (stage=="airplane_verify" and reason!="pending"):raise ValueError()
        return stage,reason,dict(item.split("=",1) for item in suffix.split())
    if stage=="airplane_verify":
        if reason=="pending":raise ValueError()
        match=RADIO_DETAIL.fullmatch(suffix)
        if not match:raise ValueError()
        d=dict(zip(RADIO_FIELDS,match.groups()))
        if any(d[k] not in choices for k,choices in RADIO_PROBES.items()):raise ValueError()
        legacy,precise,telephony=d["legacy_state"],d["precise_inventory"],d["telephony"]
        if legacy not in LEGACY or precise not in PRECISE:raise ValueError()
        if telephony=="verified":
            if legacy not in {"disconnected","unknown"} or precise!="empty":raise ValueError()
        elif telephony=="precise_not_empty":
            if legacy not in {"disconnected","unknown"} or precise not in {"nonempty","missing","ambiguous","malformed"}:raise ValueError()
        elif telephony=="data_not_disconnected":
            if legacy in {"not_checked","disconnected","unknown"} or precise=="not_checked":raise ValueError()
        elif legacy!="not_checked" or precise!="not_checked":raise ValueError()
        if d["observation"]=="identity_abort":
            if d["identity"]=="verified" or any(d[k]!="not_checked" for k in RADIO_PROBES if k!="identity") or reason!="verification_failed" or d["convergence"] not in {"none","one_read"}:raise ValueError()
        else:
            if d["identity"]!="verified" or any(d[k]=="not_checked" for k in RADIO_PROBES):raise ValueError()
            good=all(d[k]==("setting_nonzero" if k=="mobile_setting" else "verified") for k in RADIO_PROBES)
            if d["observation"]=="legacy_unstable":
                if not good or d["convergence"]!="one_read" or reason!="verification_failed":raise ValueError()
            elif good:raise ValueError()
            elif d["observation"]=="previous_failure":
                if d["convergence"]!="one_read" or reason!="verification_failed":raise ValueError()
            elif d["observation"]=="last_attempt":
                expected="timeout" if "timeout" in d.values() else "command_failed" if "command_failed" in d.values() else "verification_failed"
                if d["convergence"]!="none" or reason!=expected:raise ValueError()
            else:raise ValueError()
        return stage,reason,d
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

def read_status(path, bind=False):
    fd=None
    try:
        fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK)
        s=os.fstat(fd)
        if not stat.S_ISREG(s.st_mode) or s.st_nlink!=1 or s.st_size>MAX_BYTES:raise ValueError()
        with os.fdopen(fd,"rb") as f:
            fd=None
            raw=f.read(MAX_BYTES+1)
            details=parse_details(raw)
            binding=None
            # Default legacy read uses the existing parser unchanged. Native
            # optional provenance can only bind to this same FD and exact bytes.
            if bind and details[1]!="pending":
                try:
                    after=os.fstat(f.fileno())
                    def identity(st):
                        return (st.st_dev,st.st_ino,st.st_size,st.st_mtime_ns,st.st_ctime_ns)
                    if identity(s)==identity(after) and len(raw)==s.st_size and after.st_nlink==1:
                        binding=hashlib.sha256(repr(identity(s)).encode('ascii')+b'\0'+raw).hexdigest()
                except OSError:
                    pass
            return details,binding
    finally:
        if fd is not None:os.close(fd)

def read_details(path):
    return read_status(path)[0]

def read(path):
    return read_details(path)[:2]

# Separate optional native provenance. Never substitutes for the status gate.
PROVENANCE_MAX=768
PROVENANCE_VALUES={
    'precheck':{'not_checked','budget_skipped','identity_unverified','unavailable','observed'},
    'current_user':{'unknown','zero','other'},
    'user_zero':{'unknown','not_started','booting','running_locked','running_unlocking','running_unlocked','stopping','shutdown'},
    'provisioned':{'invalid','zero','one','null'},
    'recorded_initial_pair':{'not_attempted','attempt_started','shell_pair_completed','attempt_failed'},
    'recorded_replay':{'not_eligible','attempt_started','shell_pair_completed','attempt_failed'},
    'first_recorded_initial_observation':{'not_checked','both_off','both_on','mixed','unknown','identity_abort'},
    'last_recorded_initial_observation':{'not_checked','both_off','both_on','mixed','unknown','identity_abort'},
    'recorded_convergence':{'not_checked','none','one_read','two_reads'},
}
PROVENANCE_PATTERN=re.compile(r"record=terminal binding=([a-f0-9]{64}) "+" ".join(k+r"=([a-z_]+)" for k in PROVENANCE_VALUES)+r"\n")
def parse_provenance(raw, expected_binding):
    if not isinstance(raw,bytes) or len(raw)>PROVENANCE_MAX:raise ValueError()
    match=PROVENANCE_PATTERN.fullmatch(raw.decode('ascii'))
    if not match:raise ValueError()
    if expected_binding is None or match.group(1)!=expected_binding:raise ValueError()
    d=dict(zip(PROVENANCE_VALUES,match.groups()[1:]))
    if any(d[k] not in v for k,v in PROVENANCE_VALUES.items()):raise ValueError()
    if d['recorded_initial_pair']=='attempt_started' or d['recorded_replay']=='attempt_started':raise ValueError()
    if d['precheck']!='observed' and (d['current_user'],d['user_zero'],d['provisioned'])!=('unknown','unknown','invalid'):raise ValueError()
    f,l,c=d['first_recorded_initial_observation'],d['last_recorded_initial_observation'],d['recorded_convergence']
    if (f=='not_checked')!=(l=='not_checked') or (l=='not_checked')!=(c=='not_checked'):raise ValueError()
    if l!='not_checked' and d['recorded_initial_pair']!='shell_pair_completed':raise ValueError()
    if l=='both_off' and c not in ('one_read','two_reads'):raise ValueError()
    if l=='identity_abort' and c not in ('none','one_read'):raise ValueError()
    if l in ('both_on','mixed','unknown') and c!='none':raise ValueError()
    if f=='identity_abort' and (l,c)!=('identity_abort','none'):raise ValueError()
    if d['recorded_replay']!='not_eligible' and (d['recorded_initial_pair']!='shell_pair_completed' or f in ('not_checked','both_off','unknown','identity_abort')):raise ValueError()
    if d['recorded_replay'] in ('attempt_started','attempt_failed') and l!='both_on':raise ValueError()
    return d

def read_provenance(path, expected_binding):
    if expected_binding is None:raise ValueError()
    fd=None
    try:
        fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK)
        s=os.fstat(fd)
        if not stat.S_ISREG(s.st_mode) or s.st_nlink!=1 or s.st_size>PROVENANCE_MAX:raise ValueError()
        with os.fdopen(fd,"rb") as f:
            fd=None
            raw=f.read(PROVENANCE_MAX+1)
            after=os.fstat(f.fileno())
            if (len(raw)!=s.st_size or after.st_nlink!=1 or
                    (s.st_dev,s.st_ino,s.st_size,s.st_mtime_ns,s.st_ctime_ns)!=
                    (after.st_dev,after.st_ino,after.st_size,after.st_mtime_ns,after.st_ctime_ns)):raise ValueError()
            return parse_provenance(raw,expected_binding)
    finally:
        if fd is not None:os.close(fd)

def main(argv):
    if len(argv) not in (2,3):return 1
    try:
        (stage,reason,d),binding=read_status(argv[1],bind=len(argv)==3);print("- Synthetic postboot: "+stage+" / "+reason)
        if d is not None:
            if "mode" in d:
                print("- Synthetic airplane/radio isolation: "+" / ".join(k+"="+v for k,v in d.items()))
            elif stage=="airplane_verify":
                print("- Synthetic airplane/radio observation: "+" / ".join(k+"="+d[k] for k in RADIO_FIELDS))
            else:
                print("- Synthetic radio settings observation: "+" / ".join(k+"="+d[k] for k in FIELDS))
        if len(argv)==3:
            # A missing or malformed optional sidecar never changes the original report.
            try:
                from pathlib import Path
                p=Path(argv[2])
                if p!=Path(argv[1]).with_name('postboot-provenance.txt'):raise ValueError()
                provenance=read_provenance(p,binding)
                print("- Synthetic initial radio terminal provenance: "+" / ".join(k+"="+v for k,v in provenance.items()))
            except (OSError,ValueError,UnicodeError):
                print("- Synthetic initial radio terminal provenance: unavailable")
        return 0
    except (OSError,ValueError,UnicodeError):return 1
if __name__=="__main__":sys.exit(main(sys.argv))
