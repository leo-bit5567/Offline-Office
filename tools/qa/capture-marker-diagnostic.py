#!/usr/bin/env python3
"""Enum-only synthetic locator attempt diagnostics. Never affects the actual QA gate."""
import importlib.util,json,re,sys
from pathlib import Path

spec=importlib.util.spec_from_file_location("ax_capture",Path(__file__).with_name("capture-ax-diagnostic.py"))
ax=importlib.util.module_from_spec(spec);spec.loader.exec_module(ax)
runtime=ax.runtime
PHASES=("ORIGINAL","EDITED","REOPENED")
STAGES=("DOCUMENT_VISIBLE","EDIT_VISIBLE","REOPEN_VISIBLE")
AX=set("FOUND NO_ROOT WRONG_WINDOW NO_WEBVIEW MULTIPLE_WEBVIEWS NO_TEXT DUPLICATE_TEXT NO_CHARACTER_DATA INVALID_GEOMETRY PIXEL_NOT_CORROBORATED SCREENSHOT_UNAVAILABLE PROFILE_MISMATCH WINDOW_OCCLUDED AMBIGUOUS LIMIT TIMEOUT MODE_UNAVAILABLE RESTORE_FAILED STALE ERROR".split())
COLOR=set("NOT_CHECKED FOUND NO_WEBVIEW AMBIGUOUS_WEBVIEW WRONG_WINDOW WINDOW_OCCLUDED SCREENSHOT_UNAVAILABLE PROFILE_MISMATCH SHAPE_REJECTED NOT_EXPANDED REOPEN_MISMATCH STALE TIMEOUT MODE_UNAVAILABLE RESTORE_FAILED ERROR".split())
AX_PATH=set("NONE ALL_VISIBLE VIRTUAL_GEOMETRY VIRTUAL_VISIBILITY VIRTUAL_BOTH TARGET_OFFSCREEN TARGET_HIDDEN TARGET_GEOMETRY TARGET_SCROLL_CLIPPED MIXED".split())
AX_PIXELS=set("NOT_CHECKED CORROBORATED INVALID_RANGE OUTSIDE_SCREEN PIXEL_LIMIT LOW_RESOLUTION BLANK_OR_OCCLUDED NO_GLYPH_LIKE_INK ERROR".split())
COLOR_SHAPE=set("NOT_CHECKED FOUND NO_COLOR BAD_VIEWPORT PIXEL_LIMIT EDGE MULTIPLE_ROWS SHAPE NOT_EXPANDED REOPEN_MISMATCH STALE ERROR ORIGINAL_PROFILE".split())
COLOR_SCALE=set("NOT_CHECKED LOW MEDIUM HIGH".split())
COLOR_VIEWPORT=set("NOT_CHECKED SMALL MEDIUM LARGE".split())
REVEAL_TARGET=set("NOT_CHECKED NO_EXACT_LEAF MULTIPLE LEAF_HIDDEN LEAF_OFFSCREEN_ABSENT LEAF_OFFSCREEN_FALSE LEAF_OFFSCREEN_INVALID LEAF_OFFSCREEN_TRUE".split())
REVEAL=set("NOT_CHECKED TARGET_REFUSED NO_ACTION CHANGED WRONG_WINDOW PROFILE_MISMATCH WINDOW_OCCLUDED LIMIT TIMEOUT MODE_UNAVAILABLE RESTORE_FAILED ACTION_REFUSED REQUESTED ERROR".split())
KEYS=("phase","ax","color","ax_path","ax_pixels","color_shape","color_scale","color_viewport","reveal_target","reveal")
STATUS=ax.STATUS
LIMIT=16*1024
PREFIX=r"\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}\s+\d+\s+\d+\s+I\s+OfflineOfficeMarker:\s*"
WIRE=re.compile(PREFIX+r"QA_MARKER3 "+" ".join(key+r"=([A-Z_]+)" for key in KEYS)+r"\s*")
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
    return {"schema":3,"kind":"MARKER_DIAGNOSTIC_ONLY","allowed":allowed,"required":required,"status":status,"observations":rows or []}
def validate(s):
    if not isinstance(s,dict) or set(s)!={"schema","kind","allowed","required","status","observations"} or type(s["schema"]) is not int or s["schema"]!=3 or s["kind"]!="MARKER_DIAGNOSTIC_ONLY":raise ValueError()
    a,r=s["allowed"],s["required"]
    if type(a) is not int or type(r) is not int or not 0<=r<=a<=3 or a-r>1 or s["status"] not in STATUS or (a==0)!=(s["status"]=="NOT_APPLICABLE"):raise ValueError()
    rows=s["observations"]
    if not isinstance(rows,list):raise ValueError()
    if s["status"]!="OBSERVED":
        if rows:raise ValueError()
        return s
    if not 1<=len(rows)<=6:raise ValueError()
    order=[]
    for index,row in enumerate(rows):
        if not isinstance(row,dict) or set(row)!=set(KEYS) or any(type(v) is not str for v in row.values()):raise ValueError()
        if row["phase"] not in PHASES[:a] or row["ax"] not in AX or row["color"] not in COLOR or row["ax_path"] not in AX_PATH or row["ax_pixels"] not in AX_PIXELS or row["color_shape"] not in COLOR_SHAPE or row["color_scale"] not in COLOR_SCALE or row["color_viewport"] not in COLOR_VIEWPORT:raise ValueError()
        if row["color"]=="NOT_CHECKED" and any(row[k]!="NOT_CHECKED" for k in ("color_shape","color_scale","color_viewport")):raise ValueError()
        if row["reveal_target"] not in REVEAL_TARGET or row["reveal"] not in REVEAL:raise ValueError()
        if row["reveal"]=="NOT_CHECKED":
            if row["reveal_target"]!="NOT_CHECKED":raise ValueError()
        else:
            # At most the first ORIGINAL offscreen rejection can navigate. No
            # other stage, color hit, or arbitrary path authorizes a request.
            if index!=0 or row["phase"]!="ORIGINAL" or row["ax"]!="NO_TEXT" or row["ax_path"]!="TARGET_OFFSCREEN" or row["color"]!="NOT_CHECKED" or row["ax_pixels"]!="NOT_CHECKED":raise ValueError()
            if row["reveal"] in {"REQUESTED","ACTION_REFUSED","NO_ACTION"} and row["reveal_target"]!="LEAF_OFFSCREEN_TRUE":raise ValueError()
        order.append(row["phase"])
    if any(order.count(p)>2 for p in PHASES):raise ValueError()
    # Navigation is never pass evidence. Any subsequent ORIGINAL observation
    # must be a fresh strict AX+pixel result to have proceeded beyond that stage.
    reveal=rows[0]["reveal"]
    if reveal not in {"NOT_CHECKED","REQUESTED"}:
        if len(rows)!=1 or r!=0:raise ValueError()
    if reveal=="REQUESTED":
        if len(rows)==1:
            if r>=1:raise ValueError()
        else:
            fresh=rows[1]
            if fresh["phase"]!="ORIGINAL":raise ValueError()
            exact=fresh["ax"]=="FOUND" and fresh["ax_pixels"]=="CORROBORATED"
            if not exact and (fresh["color"]!="NOT_CHECKED" or fresh["ax"]=="FOUND" or r>=1 or len(rows)>2):raise ValueError()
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
            rows.append(dict(zip(KEYS,m.groups())))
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
        lines.append("- DOCX marker attempt: "+row["phase"]+" / AX "+row["ax"]+" / color "+row["color"]+" / AX path "+row["ax_path"]+" / AX pixels "+row["ax_pixels"]+" / color shape "+row["color_shape"]+" / color scale "+row["color_scale"]+" / color viewport "+row["color_viewport"]+" / reveal target "+row["reveal_target"]+" / reveal request "+row["reveal"])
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
