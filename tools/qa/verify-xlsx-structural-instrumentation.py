#!/usr/bin/env python3
"""Strict ordered two-case AndroidJUnitRunner structural XLSX protocol."""
import importlib.util,json,re,sys
from pathlib import Path
spec=importlib.util.spec_from_file_location("legacy_xlsx",Path(__file__).with_name("verify-instrumentation.py"))
old=importlib.util.module_from_spec(spec);spec.loader.exec_module(old)
CLASS="qa.officeshell.labqa.XlsxStructuralSuite"
CONTROL="qa.officeshell.labqa.XlsxHostControlTest"
WORKBOOK_CASE="actualXlsxNumericArabicRecalculateSaveCopyReopen"
CONTROL_CASE="actualSameProviderNativeZeroPositiveControl"
STAGES="BEGIN TARGET_PROVIDER CONTROL_LAUNCH ZERO_SLOT EXPAND CONTROL_READY VISIBLE_TEXT INPUT_ACTION INPUT_VERIFIED COMPLETE".split()
KEYS={"xlsx_host_protocol","xlsx_host_case","xlsx_host_event","xlsx_host_stage"}
STD={"id","numtests","current","class","test","stream"}
MAX=512*1024
def need(ok):
    if not ok:raise ValueError("XLSX structural diagnostic refused")
def blank(rc):
    return {"schema":1,"group":"XLSX_STRUCTURAL","command":"OK" if rc==0 else "TIMEOUT" if rc==124 else "ADB_COMMAND_EXIT","result":"REFUSED","passed":0,"workbook":None,"control":{"state":"UNVERIFIED","stage":"NOT_STARTED"}}
def parse(raw,s):
    need(raw is not None and len(raw.encode("utf8"))<=MAX and not re.search(r"INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|Process crashed|shortMsg=|Fatal exception",raw,re.I))
    ordinal=0;active=False;block={};body={};key=None;prefix=[];index=-1;control_end=None;failures=[];result=False;end=False;summary=[];wb=None
    for line in raw.splitlines():
        need(not line.lstrip().startswith("INSTRUMENTATION_") or line.startswith("INSTRUMENTATION_"))
        if end:need(not line.strip());continue
        if not result and ordinal==0:prefix.append(line)
        if line.startswith("INSTRUMENTATION_STATUS: "):
            need(not result)
            k,sep,v=line[24:].partition("=")
            need(sep and k in STD|old.TRACE_KEYS|{old.XLSX_READY_KEY}|KEYS|{"stack"} and k not in block);block[k]=v;key=k;continue
        if line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            need(not result and ordinal<2 and block)
            code=line[29:]
            if code=="2":
                need(active and not body)
                if ordinal==0:
                    need(set(block) in (old.TRACE_KEYS,old.TRACE_KEYS|{old.XLSX_READY_KEY}))
                else:
                    need(set(block)==KEYS and control_end is None and block["xlsx_host_protocol"]=="XLSX_HOST_QA1" and block["xlsx_host_case"]==CONTROL_CASE)
                    event,stage=block["xlsx_host_event"],block["xlsx_host_stage"]
                    if event=="BEGIN":need(index==-1 and stage=="BEGIN");index=0
                    elif event=="STAGE":need(0<=index<len(STAGES)-1 and stage==STAGES[index+1]);index+=1
                    elif event=="PASS":need(index==len(STAGES)-1 and stage=="COMPLETE");control_end="PASS"
                    elif event=="FAIL":need(index>=0 and stage==STAGES[index]);control_end="FAIL"
                    else:need(False)
            else:
                need(code in {"1","0","-2"} and set(block)==(STD|{"stack"} if code=="-2" else STD))
                klass,name=(old.XLSX,WORKBOOK_CASE) if ordinal==0 else (CONTROL,CONTROL_CASE)
                need(block["class"]==klass and block["test"]==name and block["id"]=="AndroidJUnitRunner" and block["numtests"]=="2" and block["current"]==str(ordinal+1))
                if code=="1":
                    need(not active and block["stream"]=="" and body=={"stream":[klass+":"]});active=True
                else:
                    need(active)
                    if code=="0":need(block["stream"]=="." and not body)
                    else:
                        # Pinned AndroidX 1.6.2 InstrumentationResultPrinter.reportFailure:
                        # same trimmed stack in stack and stream, exact description.
                        ident=f"{name}({klass})"
                        stack=[block["stack"].strip()]+body.get("stack",[])
                        need(block["stream"]=="" and bool(stack[0]) and set(body)<={"stack","stream"})
                        need(body.get("stream")==[f"Error in {ident}:"]+stack)
                        failures.append((ident,stack[0]))
                    if ordinal==0:
                        # Exact original prefix, no synthetic terminal, modified counts or
                        # fabricated OK. Legacy validator retains all original stage/reason rules.
                        wb=old.diagnose("\n".join(prefix)+"\n",1,old.XLSX,0)
                        need(wb["protocol"]=="VALID_PREFIX" and wb["command"]=="OK")
                        case=wb["cases"][WORKBOOK_CASE]
                        need((code=="0" and wb["passed"]==1 and case=={"state":"PASSED","stage":"COMPLETE","reason":"NONE"}) or (code!="0" and wb["passed"]==0 and case["state"]=="FAILED"))
                    else:
                        need((code=="0" and control_end=="PASS") or (code!="0" and control_end=="FAIL"))
                        s["control"]={"state":"PASSED" if code=="0" else "FAILED","stage":STAGES[index]}
                    ordinal+=1;active=False
            block={};body={};key=None;continue
        if line.startswith("INSTRUMENTATION_RESULT: "):
            need(not result and ordinal==2 and not active and not block and not body and line=="INSTRUMENTATION_RESULT: stream=");result=True;continue
        if line.startswith("INSTRUMENTATION_CODE: "):
            need(result and line=="INSTRUMENTATION_CODE: -1")
            need(summary and re.fullmatch(r"Time: [0-9]+(?:\.[0-9]+)?",summary[0]))
            if not failures:need(summary[1:]==["OK (2 tests)"])
            else:
                # JUnit TextListener reports the actual ordered failing identities.
                need(len(summary)>=5 and summary[1]==("There was 1 failure:" if len(failures)==1 else "There were 2 failures:"))
                need(summary[-2]=="FAILURES!!!" and re.fullmatch(r"Tests run: 2,\s+Failures: "+str(len(failures)),summary[-1]))
                rest=summary[2:-2]
                headers=[(i,x) for i,x in enumerate(rest) if re.match(r"\d+\) ",x)]
                need([x for _,x in headers]==[f"{i}) {name}" for i,(name,_) in enumerate(failures,1)] and headers[0][0]==0)
                need(all((headers[i+1][0] if i+1<len(headers) else len(rest))>pos+1 for i,(pos,_) in enumerate(headers)))
                # AndroidX stack and JUnit aggregate share the same Throwable
                # header; their trimmed frames need not match. Keep it private.
                need(all(rest[pos+1]==failures[i][1] for i,(pos,_) in enumerate(headers)))
                need(not any(re.match(r"OK \(|Tests run:|Time:|There (?:was|were) |FAILURES!!!",x) for x in rest))
            end=True;continue
        need(not line.startswith("INSTRUMENTATION_"))
        if result:
            if line.strip():summary.append(line.strip())
        elif block:
            if line.strip():need(key in {"stream","stack"});body.setdefault(key,[]).append(line.strip())
        else:need(not line.strip())
    need(end and result and ordinal==2 and wb is not None)
    s["workbook"]=wb
    s["passed"]=wb["passed"]+int(s["control"]["state"]=="PASSED")
    s["result"]="PASS" if s["passed"]==2 else "TEST_FAILURE"
def diagnose(raw,rc):
    need(type(rc) is int and 0<=rc<=255)
    s=blank(rc)
    if rc==0:
        try:parse(raw,s)
        except (ValueError,AssertionError,KeyError,IndexError,TypeError):s=blank(rc)
    return validate(s)
def validate(s):
    need(type(s) is dict and set(s)=={"schema","group","command","result","passed","workbook","control"} and type(s["schema"]) is int and s["schema"]==1 and s["group"]=="XLSX_STRUCTURAL")
    need(s["command"] in {"OK","TIMEOUT","ADB_COMMAND_EXIT"} and s["result"] in {"PASS","TEST_FAILURE","REFUSED"} and type(s["passed"]) is int)
    c=s["control"];need(type(c) is dict and set(c)=={"state","stage"})
    if s["result"]=="REFUSED":
        need(s["passed"]==0 and s["workbook"] is None and c=={"state":"UNVERIFIED","stage":"NOT_STARTED"})
    else:
        need(s["command"]=="OK" and c["state"] in {"PASSED","FAILED"} and c["stage"] in STAGES and (c["state"]!="PASSED" or c["stage"]=="COMPLETE"))
        w=s["workbook"];old.validate_summary(w,old.XLSX)
        need(w["native_state"]==w["native_failure"]=="NOT_APPLICABLE")
        need(w["command"]=="OK" and w["protocol"]=="VALID_PREFIX" and w["result"] in {"PARSER_REFUSAL","TEST_FAILURE"})
        case=w["cases"][WORKBOOK_CASE]
        need((w["passed"]==1 and case=={"state":"PASSED","stage":"COMPLETE","reason":"NONE"} and w["result"]=="PARSER_REFUSAL") or (w["passed"]==0 and case["state"]=="FAILED" and w["result"]=="TEST_FAILURE"))
        need(s["passed"]==w["passed"]+int(c["state"]=="PASSED") and (s["result"]=="PASS")== (s["passed"]==2))
    return s
def read(path,cap):
    p=Path(path);need(p.is_file() and not p.is_symlink() and not any(x.is_symlink() for x in p.parents) and p.stat().st_nlink==1 and p.stat().st_size<=cap)
    b=p.read_bytes();need(len(b)<=cap);return b.decode("utf8","strict")
def strict(pairs):
    out={}
    for k,v in pairs:need(k not in out);out[k]=v
    return out
def main(args):
    need(__debug__)
    if len(args)==7 and args[1]=="diagnose":
        need(args[3]=="2" and args[4]==CLASS)
        try:raw=read(args[2],MAX)
        except (OSError,ValueError):raw=None
        s=diagnose(raw,int(args[5]))
        with Path(args[6]).open("x",encoding="utf8") as f:json.dump(s,f)
        return int(s["result"]!="PASS")
    need(len(args)==4 and args[1] in {"count","report","workbook"} and args[3]==CLASS)
    s=validate(json.loads(read(args[2],8192),object_pairs_hook=strict))
    if args[1]=="count":print(s["passed"])
    elif args[1]=="workbook":return int(s["workbook"] is None or s["workbook"]["passed"]!=1)
    else:
        print(f"- XLSX_STRUCTURAL runner: {s['command']}; result {s['result']}")
        if s["workbook"] is not None:print("\n".join(old.public_report(s["workbook"],old.XLSX).splitlines()[1:]))
        else:print("- XLSX workbook: UNVERIFIED")
        print(f"- XLSX same-provider control: {s['control']['state']} / {s['control']['stage']}")
    return 0
if __name__=="__main__":
    try:sys.exit(main(sys.argv))
    except Exception:sys.exit("XLSX structural diagnostic refused")
