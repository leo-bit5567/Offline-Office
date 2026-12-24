#!/usr/bin/env python3
"""Enum-only synthetic locator attempt diagnostics. Never affects the actual QA gate."""
import importlib.util,json,re,sys
from pathlib import Path

spec=importlib.util.spec_from_file_location("ax_capture",Path(__file__).with_name("capture-ax-diagnostic.py"))
ax=importlib.util.module_from_spec(spec);spec.loader.exec_module(ax)
runtime=ax.runtime
PHASES=("ORIGINAL","EDITED","REOPENED")
STAGES=("DOCUMENT_VISIBLE","EDIT_VISIBLE","REOPEN_VISIBLE")
AX=set("FOUND NO_ROOT WRONG_WINDOW NO_WEBVIEW MULTIPLE_WEBVIEWS NO_TEXT DUPLICATE_TEXT NO_CHARACTER_DATA INVALID_GEOMETRY PIXEL_NOT_CORROBORATED SCREENSHOT_UNAVAILABLE WINDOW_OCCLUDED AMBIGUOUS LIMIT TIMEOUT MODE_UNAVAILABLE RESTORE_FAILED STALE ERROR".split())
COLOR=set("NOT_CHECKED FOUND NO_WEBVIEW AMBIGUOUS_WEBVIEW WRONG_WINDOW WINDOW_OCCLUDED SCREENSHOT_UNAVAILABLE SHAPE_REJECTED NOT_EXPANDED REOPEN_MISMATCH STALE TIMEOUT MODE_UNAVAILABLE RESTORE_FAILED ERROR".split())
STATUS=ax.STATUS
LIMIT=16*1024
PREFIX=r"\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}\s+\d+\s+\d+\s+I\s+OfflineOfficeMarker:\s*"
WIRE=re.compile(PREFIX+r"QA_MARKER1 phase=([A-Z_]+) ax=([A-Z_]+) color=([A-Z_]+)\s*")
def scope(path):
    try:
        s=runtime.summary_read(path,runtime.DOCX)
        c=s["cases"][ax.CASE]
        if s["protocol"] not in {"COMPLETE","VALID_PREFIX"} or c["state"] not in {"PASSED","FAILED"}:return 0,0
        seq=runtime.SEQUENCES[runtime.DOCX][ax.CASE]
        pos=seq.index(c["stage"])
        # A failed current marker stage may have thrown before the first log.
        # All earlier marker stages were completed, so they require an observation.
        allowed=sum(pos>=seq.index(stage) for stage in STAGES)
        required=sum(pos>seq.index(stage) for stage in STAGES)
        return allowed,required
    except Exception:return 0,0

def result(allowed,required,status,rows=None):
    return {"schema":1,"kind":"MARKER_DIAGNOSTIC_ONLY","allowed":allowed,"required":required,"status":status,"observations":rows or []}
def validate(s):
    if not isinstance(s,dict) or set(s)!={"schema","kind","allowed","required","status","observations"} or type(s["schema"]) is not int or s["schema"]!=1 or s["kind"]!="MARKER_DIAGNOSTIC_ONLY":raise ValueError()
    a,r=s["allowed"],s["required"]
    if type(a) is not int or type(r) is not int or not 0<=r<=a<=3 or a-r>1 or s["status"] not in STATUS or (a==0)!=(s["status"]=="NOT_APPLICABLE"):raise ValueError()
    rows=s["observations"]
    if not isinstance(rows,list):raise ValueError()
    if s["status"]!="OBSERVED":
        if rows:raise ValueError()
        return s
    if not 1<=len(rows)<=6:raise ValueError()
    order=[]
    for row in rows:
        if not isinstance(row,dict) or set(row)!={"phase","ax","color"} or any(type(v) is not str for v in row.values()):raise ValueError()
        if row["phase"] not in PHASES[:a] or row["ax"] not in AX or row["color"] not in COLOR:raise ValueError()
        order.append(row["phase"])
    if any(order.count(p)>2 for p in PHASES):raise ValueError()
    # Contiguous stage prefix beginning with ORIGINAL; one or two observations per phase.
    phases=list(dict.fromkeys(order))
    if phases!=list(PHASES[:len(phases)]) or order!=[p for p in phases for _ in range(order.count(p))] or len(phases)<r:raise ValueError()
    return s

def interpret(raw,allowed,required):
    if len(raw)>LIMIT:return result(allowed,required,"OVERFLOW")
    try:
        rows=[]
        for line in raw.decode("utf-8","strict").splitlines():
            if line in {"--------- beginning of main","--------- beginning of system","--------- beginning of crash",""}:continue
            m=WIRE.fullmatch(line)
            if not m:raise ValueError()
            rows.append(dict(zip(("phase","ax","color"),m.groups())))
            if len(rows)>6:raise ValueError()
        return validate(result(allowed,required,"OBSERVED" if rows else "UNAVAILABLE",rows))
    except (UnicodeError,ValueError):return result(allowed,required,"MALFORMED")
def collect(adb,allowed,required,limit=LIMIT,seconds=15):
    status,raw=ax.read_tag(adb,"OfflineOfficeMarker",limit,seconds)
    return interpret(raw,allowed,required) if status=="READ" else result(allowed,required,status)
def report(s):
    s=validate(s)
    lines=["- DOCX marker locator attempts (diagnostic only): "+s["status"]]
    for row in s["observations"]:
        lines.append("- DOCX marker attempt: "+row["phase"]+" / AX "+row["ax"]+" / color "+row["color"])
    return "\n".join(lines)
def main(argv):
    if len(argv)==5 and argv[1]=="capture":
        a,r=scope(argv[2]);s=collect(argv[3],a,r) if a else result(0,0,"NOT_APPLICABLE")
        Path(argv[4]).write_text(json.dumps(validate(s),separators=(",",":"))+"\n",encoding="utf-8")
    elif len(argv)==4 and argv[1]=="report":
        raw=runtime.read_bounded(argv[2],8192)
        if raw is None:raise ValueError()
        s=validate(json.loads(raw))
        if scope(argv[3])!=(s["allowed"],s["required"]):raise ValueError()
        print(report(s))
    else:raise ValueError()
    return 0
if __name__=="__main__":
    try:sys.exit(main(sys.argv))
    except Exception:sys.exit("Marker diagnostic unavailable")
