#!/usr/bin/env python3
"""Allow independent SAF only after an exact terminal, narrowly UI-only DOCX failure."""
import importlib.util,re,sys
from pathlib import Path
HERE=Path(__file__).parent
SPEC=importlib.util.spec_from_file_location("runtime",HERE/"verify-instrumentation.py")
v=importlib.util.module_from_spec(SPEC);SPEC.loader.exec_module(v)
A="a_standardRunnerDiscoveryAndExactIdentity"
B="b_exactGenericResolver"
C="c_actualGrantedDocxVisibleEditSaveReopen"
# Deliberately omit launch, identity, transport, setup, source and all integrity/IO failures.
# Only known visual/control failures before confirmation, or visual reopen after verified output.
SAFE={
 "DOCUMENT_VISIBLE":{"NODE_TIMEOUT","NODE_GEOMETRY","WEB_SURFACE_MISSING"},
 "EDIT_VISIBLE":{"NODE_TIMEOUT","NODE_GEOMETRY"},
 "SAVE_ENABLED":{"CONTROL_MISSING","CONTROL_DISABLED","CONTROL_LABEL","NODE_GEOMETRY"},
 "PICKER_ROOT":{"PICKER_ROOT_MISSING","NODE_GEOMETRY"},
 "PICKER_SAVE":{"NODE_TIMEOUT","NODE_GEOMETRY"},
 "REOPEN_READY":{"DOCUMENT_NAME_MISSING","EDITOR_READY_TIMEOUT","CONTROL_MISSING","CONTROL_DISABLED","CONTROL_LABEL","NODE_GEOMETRY"},
 "REOPEN_VISIBLE":{"NODE_TIMEOUT","NODE_GEOMETRY","WEB_SURFACE_MISSING"},
}

def need(ok):
    if not ok:raise ValueError("DOCX continuation not authorized by exact terminal evidence")

def eligible(raw,summary):
    need(isinstance(raw,str) and len(raw)<=v.MAX_RAW)
    checked=v.validate_summary(summary,v.DOCX)
    need(checked["command"]=="OK" and checked["result"]=="TEST_FAILURE" and checked["protocol"]=="COMPLETE" and checked["passed"]==2)
    # Independently re-parse raw; the summary alone is not continuation authority.
    parsed=v.diagnose(raw,3,v.DOCX,0)
    for key in ("schema","group","command","result","protocol","passed","cases"):
        need(parsed[key]==checked[key])
    for method in (A,B):need(checked["cases"][method]=={"state":"PASSED","stage":"COMPLETE","reason":"NONE"})
    failed=checked["cases"][C]
    need(failed["state"]=="FAILED" and failed["stage"] in SAFE and failed["reason"] in SAFE[failed["stage"]])
    need(not re.search(r"INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|Process crashed|shortMsg=",raw,re.I))
    # COMPLETE in the legacy parser means exactly one terminal, not necessarily a
    # successful instrumentation terminal. Require exact raw failing JUnit envelope.
    lines=raw.splitlines();statuses={A:[],B:[],C:[]};bundle={};last_completion=-1;failures=[];trailer=[];terminal=[]
    for i,line in enumerate(lines):
        line=line.strip()
        if line=="FAILURES!!!":failures.append(i)
        if re.fullmatch(r"Tests run: 3,\s+Failures: 1",line):trailer.append(i)
        if re.fullmatch(r"Tests run:.*",line):need(re.fullmatch(r"Tests run: 3,\s+Failures: 1",line) is not None)
        if re.fullmatch(r"OK \(.*\)",line):need(False)
        m=re.fullmatch(r"INSTRUMENTATION_CODE: (-?\d+)",line)
        if m:terminal.append((i,int(m[1])));continue
        m=re.fullmatch(r"INSTRUMENTATION_STATUS: (class|test)=(.*)",line)
        if m:need(m[1] not in bundle);bundle[m[1]]=m[2];continue
        m=re.fullmatch(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)",line)
        if not m:continue
        code=int(m[1]);need(code in (1,0,2,-2))
        if code!=2:
            name=bundle.get("test");need(bundle.get("class")==v.DOCX and name in statuses)
            statuses[name].append(code)
            if code!=1:last_completion=i
        bundle={}
    need(not bundle and statuses=={A:[1,0],B:[1,0],C:[1,-2]})
    need(len(failures)==1 and len(trailer)==1 and len(terminal)==1 and terminal[0][1]==-1)
    need(last_completion<failures[0]<trailer[0]<terminal[0][0])
    need(not any(line.strip() for line in lines[terminal[0][0]+1:]))
    return True

def main(argv):
    need(len(argv)==3);raw=v.read_bounded(argv[1],v.MAX_RAW);need(raw is not None)
    summary=v.summary_read(argv[2],v.DOCX);need(eligible(raw,summary));return 0
if __name__=="__main__":
    try:sys.exit(main(sys.argv))
    except Exception:sys.exit("DOCX continuation gate refused")
