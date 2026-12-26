#!/usr/bin/env python3
"""Finite separate EPUB image diagnostics. Only the reviewed gate can approve."""
import json,re,sys
from pathlib import Path
CLASS="qa.officeshell.labqa.EpubImageUiTest"
COMMON="IDENTITY LAUNCH_ORIGINAL ORIGINAL_VISIBLE ORIGINAL_PIXELS PICKER_ACTION PICKER_FOREGROUND PICKER_ROOT PICKER_INPUT PICKER_READ_GRANT".split()
CASES={"actualPngReplaceSaveCopyReopen":COMMON+"APPLIED EDITED_PIXELS SAVE_ACTION SAVE_PICKER SAVE_FILENAME SAVE_VERIFY OUTPUT_VERIFY REOPEN REOPEN_PIXELS SOURCE_UNCHANGED EVIDENCE COMPLETE".split(),"actualWrongDimensionsRefused":COMMON+"REFUSED UNCHANGED_PIXELS SAVE_ACTION SAVE_PICKER SAVE_FILENAME SAVE_VERIFY OUTPUT_VERIFY SOURCE_UNCHANGED EVIDENCE COMPLETE".split()}
KEYS={"epub_image_protocol","epub_image_case","epub_image_event","epub_image_stage"}
STD={"id","numtests","current","class","test","stream"}
STATES={"NOT_STARTED","INCOMPLETE","FAILED","TRACE_COMPLETE_UNVERIFIED","UNVERIFIED","PASSED"}
def need(ok):
    if not ok:raise ValueError("EPUB image diagnostic refused")
def read(path,cap):
    p=Path(path);need(p.is_file() and not p.is_symlink() and not any(x.is_symlink() for x in p.parents) and p.stat().st_nlink==1 and p.stat().st_size<=cap)
    b=p.read_bytes();need(len(b)<=cap);return b.decode("utf-8","strict")
def blank(command):
    return {"schema":1,"group":"EPUB_IMAGE","command":command,"result":"REFUSED","passed":0,"cases":{k:{"state":"NOT_STARTED","stage":"NOT_STARTED"} for k in CASES}}
def observe(raw,s):
    active=None;seen=set();index=-1;terminal=None;block={};lines=[]
    for line in raw.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            k,sep,v=line[24:].partition("=")
            need(sep and k in STD|KEYS|{"stack"} and k not in block);block[k]=v
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            code=line[29:];need(code in {"0","1","2","-1","-2","-3","-4"} and block)
            if code=="2":
                need(set(block)==KEYS and not lines and active is not None and terminal is None and block["epub_image_protocol"]=="EPUB_IMAGE_QA1" and block["epub_image_case"]==active)
                event,stage=block["epub_image_event"],block["epub_image_stage"]
                if event=="BEGIN":need(index==-1 and stage=="BEGIN");index=0
                elif event=="STAGE":need(0<=index<len(CASES[active]) and stage==CASES[active][index]);index+=1
                elif event=="PASS":need(index==len(CASES[active]) and stage=="COMPLETE");terminal="PASS"
                elif event=="FAIL":need(stage==s["cases"][active]["stage"]);terminal="FAIL";s["cases"][active]["state"]="FAILED"
                else:need(False)
                s["cases"][active]["stage"]=stage
            else:
                need((set(block)==STD or code in {"-1","-2","-3","-4"} and set(block)==STD|{"stack"}) and block["class"]==CLASS and block["id"]=="AndroidJUnitRunner" and block["numtests"]=="2" and block["current"]==str(len(seen)+1) and block["test"] in CASES)
                name=block["test"]
                if code=="1":
                    need(active is None and name not in seen and block["stream"]=="" and lines==([CLASS+":"] if not seen else []))
                    active=name;index=-1;terminal=None;s["cases"][name]={"state":"INCOMPLETE","stage":"BEGIN"}
                else:
                    need(active==name and ((code=="0" and terminal=="PASS" and block["stream"]=="." and not lines) or (code!="0" and terminal!="PASS")))
                    s["cases"][name]["state"]="TRACE_COMPLETE_UNVERIFIED" if code=="0" else "FAILED"
                    seen.add(name);active=None
            block={};lines=[]
        elif line.startswith("INSTRUMENTATION_RESULT: "):
            need(line=="INSTRUMENTATION_RESULT: stream=" and not block and not lines and active is None);break
        elif line.startswith("INSTRUMENTATION_"):need(False)
        elif line.strip():
            need("stream" in block or "stack" in block);lines.append(line.strip())
def diagnose(raw,rc):
    need(type(rc) is int and 0<=rc<=255)
    s=blank("OK" if rc==0 else "TIMEOUT" if rc==124 else "ADB_COMMAND_EXIT")
    if raw is None:return s
    try:
        sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"host-test"))
        import EpubImageAndroidGate as gate
        need(gate.CASES==CASES and gate.CLASS==CLASS)
        gate.parse_trace(raw,rc)
        s["result"]="PASS";s["passed"]=2
        for k in CASES:s["cases"][k]={"state":"PASSED","stage":"COMPLETE"}
    except Exception:
        try:observe(raw,s)
        except Exception:
            for k in CASES:s["cases"][k]={"state":"UNVERIFIED","stage":"NOT_STARTED"}
    return s
def validate(s):
    need(type(s) is dict and set(s)=={"schema","group","command","result","passed","cases"} and type(s["schema"]) is int and s["schema"]==1 and s["group"]=="EPUB_IMAGE")
    need(s["command"] in {"OK","TIMEOUT","ADB_COMMAND_EXIT"} and s["result"] in {"PASS","REFUSED"} and type(s["cases"]) is dict and set(s["cases"])==set(CASES))
    need(type(s["passed"]) is int and s["passed"]==(2 if s["result"]=="PASS" else 0))
    for name,d in s["cases"].items():
        need(type(d) is dict and set(d)=={"state","stage"} and d["state"] in STATES and d["stage"] in {"NOT_STARTED","BEGIN",*CASES[name]})
        if s["result"]=="PASS":need(s["command"]=="OK" and d=={"state":"PASSED","stage":"COMPLETE"})
        else:
            need(d["state"]!="PASSED")
            if d["state"] in {"NOT_STARTED","UNVERIFIED"}:need(d["stage"]=="NOT_STARTED")
            else:need(d["stage"]!="NOT_STARTED")
            if d["state"]=="TRACE_COMPLETE_UNVERIFIED":need(d["stage"]=="COMPLETE")
    return s
def main(args):
    need(__debug__)
    if len(args)==7 and args[1]=="diagnose":
        need(args[3]=="2" and args[4]==CLASS)
        try:raw=read(args[2],512*1024)
        except (OSError,ValueError):raw=None
        s=validate(diagnose(raw,int(args[5])))
        with Path(args[6]).open("x",encoding="utf8") as f:json.dump(s,f)
        return int(s["result"]!="PASS")
    need(len(args)==4 and args[1] in {"count","report"} and args[3]==CLASS)
    s=validate(json.loads(read(args[2],8192)))
    if args[1]=="count":print(s["passed"])
    else:
        print(f"- EPUB_IMAGE runner: {s['command']}; result {s['result']}")
        for name,d in s["cases"].items():print(f"- EPUB_IMAGE {name}: {d['state']} / {d['stage']}")
    return 0
if __name__=="__main__":
    try:sys.exit(main(sys.argv))
    except Exception:sys.exit("EPUB image diagnostic refused")
