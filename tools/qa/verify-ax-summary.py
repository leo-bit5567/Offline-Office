#!/usr/bin/env python3
"""Optional diagnostic-only verifier. Never upgrades a failed JUnit gate."""
import json,re,sys
from pathlib import Path

PHASE={"INITIAL","REOPEN"}
MODE={"COMPRESSED","UNCOMPRESSED"}
SCAN={"COMPLETE","NO_ROOT","OTHER_WINDOW","NO_WEBVIEW","MULTIPLE_WEBVIEWS","LIMIT","TIMEOUT","ERROR","MODE_UNAVAILABLE","SKIPPED_AFTER_TIMEOUT","RESTORE_FAILED"}
MARKER={"VISIBLE_LEAF_TEXT","VISIBLE_SPLIT_TEXT","VISIBLE_AGGREGATE_TEXT","OFFSCREEN_TEXT","WRONG_PACKAGE_TEXT","DESCRIPTION_ONLY","OTHER_VISIBLE_TEXT","NONE"}
BUCKET={"ZERO","ONE","MANY"}
KEYS=("phase","mode","scan","web","nodes","visible_text","editable","descriptions","marker","leaf","aggregate","split","offscreen","desc_match","other_pkg")
MAX_BYTES=256*1024

def parse(raw):
    if len(raw.encode("utf-8"))>MAX_BYTES:raise ValueError("AX diagnostic exceeds limit")
    reports=[]
    for line in raw.splitlines():
        # Logcat threadtime decorations permitted; no content outside exact tag copied or interpreted.
        if "OfflineOfficeAX:" not in line:continue
        prefix,sep,body=line.partition("OfflineOfficeAX:")
        m=re.fullmatch(r"\s*QA_AX1 "+" ".join(k+r"=([A-Z_]+)" for k in KEYS)+r"\s*",body)
        if not m:raise ValueError("Unrecognized AX diagnostic")
        d=dict(zip(KEYS,m.groups()))
        if d["phase"] not in PHASE or d["mode"] not in MODE or d["scan"] not in SCAN or d["marker"] not in MARKER:
            raise ValueError("Unknown AX enum")
        if any(d[k] not in BUCKET for k in ("web","nodes","visible_text","editable","descriptions")):raise ValueError("Unknown AX bucket")
        flags=("leaf","aggregate","split","offscreen","desc_match","other_pkg")
        if any(d[k] not in {"YES","NO"} for k in flags):raise ValueError("Unknown AX flag")
        expected_marker=next((v for k,v in (("leaf","VISIBLE_LEAF_TEXT"),("split","VISIBLE_SPLIT_TEXT"),("aggregate","VISIBLE_AGGREGATE_TEXT"),("offscreen","OFFSCREEN_TEXT"),("other_pkg","WRONG_PACKAGE_TEXT"),("desc_match","DESCRIPTION_ONLY")) if d[k]=="YES"),"OTHER_VISIBLE_TEXT" if d["visible_text"]!="ZERO" else "NONE")
        if d["marker"]!=expected_marker:raise ValueError("Contradictory AX marker classification")
        reports.append(d)
    if not reports:return {"schema":1,"kind":"AX_DIAGNOSTIC_ONLY","status":"UNAVAILABLE","observations":[]}
    # At most one INITIAL fallback pair and at most one REOPEN failure pair.
    # INITIAL may be absent on ordinary AX success; REOPEN may be absent on
    # successful reopen. Never accept partial, reversed or duplicate pairs.
    phases=[]
    if len(reports) not in (2,4):raise ValueError("Incomplete AX diagnostic")
    for start in range(0,len(reports),2):
        a,b=reports[start:start+2]
        if a["phase"]!=b["phase"] or (a["mode"],b["mode"])!=("COMPRESSED","UNCOMPRESSED"):
            raise ValueError("Incomplete or contradictory AX diagnostic")
        phases.append(a["phase"])
        first,second=a["scan"],b["scan"]
        if first in {"SKIPPED_AFTER_TIMEOUT","RESTORE_FAILED"}:
            raise ValueError("Impossible first AX observation")
        if (second=="SKIPPED_AFTER_TIMEOUT" and first!="TIMEOUT") or (first=="TIMEOUT" and second not in {"SKIPPED_AFTER_TIMEOUT","RESTORE_FAILED"}):
            raise ValueError("Unexpected skipped AX observation")
    if phases not in (["INITIAL"],["REOPEN"],["INITIAL","REOPEN"]):
        raise ValueError("Invalid AX diagnostic phase sequence")
    return {"schema":1,"kind":"AX_DIAGNOSTIC_ONLY","status":"OBSERVED","observations":reports}

def main(argv):
    if len(argv)!=3:raise ValueError("Usage: verify-ax-summary.py private-log summary-json")
    p=Path(argv[1]);out=Path(argv[2])
    if p.is_symlink() or not p.is_file() or p.stat().st_size>MAX_BYTES:raise ValueError("Invalid AX diagnostic input")
    summary=parse(p.read_text(encoding="utf-8",errors="strict"))
    out.write_text(json.dumps(summary,separators=(",",":"))+"\n",encoding="utf-8")
    return 0
if __name__=="__main__":
    try:sys.exit(main(sys.argv))
    except Exception:sys.exit("AX diagnostic not verified")
