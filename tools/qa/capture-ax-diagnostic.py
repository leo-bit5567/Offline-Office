#!/usr/bin/env python3
"""Optional fallback/failure private capture; never returns pass evidence or raw output."""
import importlib.util,json,os,re,selectors,subprocess,sys,time
from pathlib import Path

def sibling(name):
    spec=importlib.util.spec_from_file_location(name,Path(__file__).with_name(name+".py"))
    mod=importlib.util.module_from_spec(spec);spec.loader.exec_module(mod);return mod
ax=sibling("verify-ax-summary")
runtime=sibling("verify-instrumentation")
CASE="c_actualGrantedDocxVisibleEditSaveReopen"
SCOPES={"NONE":set(),"INITIAL":{"INITIAL"},"INITIAL_OR_REOPEN":{"INITIAL","REOPEN"}}
STATUS={"NOT_APPLICABLE","UNAVAILABLE","MALFORMED","OVERFLOW","TIMEOUT","ADB_ERROR","OBSERVED"}
SUMMARY_LIMIT=8192
# Threadtime stdout from the exact selected tag, with only known buffer delimiters.
PREFIX=re.compile(r"\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}\s+\d+\s+\d+\s+I\s+OfflineOfficeAX:\s*")
def eligible_scope(path):
    try:
        s=runtime.summary_read(path,runtime.DOCX)
        c=s["cases"][CASE]
        # Never inspect AX logs on an unverified, incomplete or unrelated case.
        if s["protocol"] not in {"COMPLETE","VALID_PREFIX"} or c["state"] not in {"PASSED","FAILED"}:
            return "NONE"
        seq=runtime.SEQUENCES[runtime.DOCX][CASE]
        if c["stage"] not in seq or seq.index(c["stage"])<seq.index("DOCUMENT_VISIBLE"):
            return "NONE"
        if c["state"]=="FAILED" and c["stage"]=="REOPEN_VISIBLE" and c["reason"] in {"NODE_TIMEOUT","NODE_GEOMETRY"}:
            return "INITIAL_OR_REOPEN"
        return "INITIAL"
    except Exception:return "NONE"

def result(scope,status,obs=None):
    return {"schema":2,"kind":"AX_DIAGNOSTIC_ONLY","scope":scope,"status":status,"observations":obs or []}

def interpret(raw,scope):
    try:
        text=raw.decode("utf-8","strict")
        for line in text.splitlines():
            if line in {"--------- beginning of main","--------- beginning of system","--------- beginning of crash",""}:continue
            if not PREFIX.match(line):return result(scope,"MALFORMED")
        s=ax.parse(text)
        if s["status"]=="UNAVAILABLE":return result(scope,"UNAVAILABLE")
        if any(o["phase"] not in SCOPES[scope] for o in s["observations"]):return result(scope,"MALFORMED")
        return result(scope,"OBSERVED",s["observations"])
    except (UnicodeError,ValueError):return result(scope,"MALFORMED")

def read_tag(adb,tag,limit,seconds):
    # Both callers are fixed trusted tags. No shell, raw file, stderr or public output.
    if tag not in {"OfflineOfficeAX","OfflineOfficeMarker"}:raise ValueError()
    command=[adb,"-s","emulator-5554","logcat","-b","main","-d","-v","threadtime","-s",tag+":I","*:S"]
    p=None
    try:
        p=subprocess.Popen(command,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL)
        deadline=time.monotonic()+seconds
        data=bytearray()
        with selectors.DefaultSelector() as sel:
            sel.register(p.stdout,selectors.EVENT_READ)
            while True:
                left=deadline-time.monotonic()
                if left<=0 or not sel.select(left):return "TIMEOUT",None
                chunk=os.read(p.stdout.fileno(),min(4096,limit+1-len(data)))
                if not chunk:break
                data.extend(chunk)
                if len(data)>limit:return "OVERFLOW",None
        if p.wait(timeout=max(0.001,deadline-time.monotonic())):return "ADB_ERROR",None
        return "READ",bytes(data)
    except subprocess.TimeoutExpired:return "TIMEOUT",None
    except OSError:return "ADB_ERROR",None
    finally:
        if p:
            if p.poll() is None:p.kill()
            p.wait()
            p.stdout.close()

def collect(adb,scope,limit=ax.MAX_BYTES,seconds=15):
    status,raw=read_tag(adb,"OfflineOfficeAX",limit,seconds)
    return interpret(raw,scope) if status=="READ" else result(scope,status)

def validate(s):
    if not isinstance(s,dict) or set(s)!={"schema","kind","scope","status","observations"} or type(s["schema"]) is not int or s["schema"]!=2 or s["kind"]!="AX_DIAGNOSTIC_ONLY" or s["status"] not in STATUS or s["scope"] not in SCOPES:raise ValueError()
    if (s["scope"]=="NONE")!=(s["status"]=="NOT_APPLICABLE"):raise ValueError()
    if s["status"]=="OBSERVED":
        if type(s["observations"]) is not list or len(s["observations"]) not in (2,4):raise ValueError()
        # Reconstruct the exact wire form and require parser round-trip equality.
        raw=""
        for o in s["observations"]:
            if not isinstance(o,dict) or set(o)!=set(ax.KEYS) or any(type(v) is not str for v in o.values()):raise ValueError()
            raw+="OfflineOfficeAX: QA_AX1 "+" ".join(k+"="+o[k] for k in ax.KEYS)+"\n"
        if ax.parse(raw)["observations"]!=s["observations"] or any(o["phase"] not in SCOPES[s["scope"]] for o in s["observations"]):raise ValueError()
    elif s["observations"]!=[]:raise ValueError()
    return s

def report(s):
    s=validate(s)
    lines=[f"- DOCX AX (diagnostic only, not pixel or edit evidence): {s['scope']} / {s['status']}"]
    labels={"INITIAL":"INITIAL_DIAGNOSTIC","REOPEN":"REOPEN_FAILURE"}
    for o in s["observations"]:
        lines.append("- DOCX AX "+labels[o["phase"]]+" / "+" / ".join(o[k] for k in ax.KEYS[1:]))
    return "\n".join(lines)

def main(argv):
    if len(argv)==5 and argv[1]=="capture":
        scope=eligible_scope(argv[2])
        s=collect(argv[3],scope) if scope!="NONE" else result("NONE","NOT_APPLICABLE")
        Path(argv[4]).write_text(json.dumps(validate(s),separators=(",",":"))+"\n",encoding="utf-8")
    elif len(argv)==4 and argv[1]=="report":
        raw=runtime.read_bounded(argv[2],SUMMARY_LIMIT)
        if raw is None:raise ValueError()
        s=validate(json.loads(raw))
        if eligible_scope(argv[3])!=s["scope"]:raise ValueError()
        print(report(s))
    else:raise ValueError()
    return 0
if __name__=="__main__":
    try:sys.exit(main(sys.argv))
    except Exception:sys.exit("AX diagnostic unavailable")
