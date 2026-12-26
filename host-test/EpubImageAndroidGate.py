#!/usr/bin/env python3
"""Standalone host verifier for separately reviewed Android EPUB image cohort; no device launcher."""
import contextlib,hashlib,io,pathlib,re,subprocess,sys,tempfile,zipfile
from PIL import Image
from EpubPngHostCheck import verify,png,IMG,SHA
PIN={"book.epub":SHA,"refusal-book.epub":SHA,"replacement.png":"74d686c04b75f2fd44c2ff3f29edc5dde69c81d7d35516d4e1d3f78db4ffaa96","wrong-dimensions.png":"2e9b06dc65a4dec84a3eb3124553ec93ca27c78221e64ab2177d0f1412cfcb20"}
CHECKER="33350c61038e71dfb3d45a76aed04bf5481e6d5500cb780f6e98db8bbd15a28c"
COMMON="IDENTITY LAUNCH_ORIGINAL ORIGINAL_VISIBLE ORIGINAL_PIXELS PICKER_ACTION PICKER_FOREGROUND PICKER_ROOT PICKER_INPUT PICKER_READ_GRANT".split()
CASES={"actualPngReplaceSaveCopyReopen":COMMON+"APPLIED EDITED_PIXELS SAVE_ACTION SAVE_PICKER SAVE_FILENAME SAVE_VERIFY OUTPUT_VERIFY REOPEN REOPEN_PIXELS SOURCE_UNCHANGED EVIDENCE COMPLETE".split(),"actualWrongDimensionsRefused":COMMON+"REFUSED UNCHANGED_PIXELS SAVE_ACTION SAVE_PICKER SAVE_FILENAME SAVE_VERIFY OUTPUT_VERIFY SOURCE_UNCHANGED EVIDENCE COMPLETE".split()}
KEYS={"epub_image_protocol","epub_image_case","epub_image_event","epub_image_stage"}
def digest(b):return hashlib.sha256(b).hexdigest()
def checked(p,name):
    assert p.is_file() and not p.is_symlink() and 0<p.stat().st_size<=4*1024*1024
    b=p.read_bytes();assert digest(b)==PIN[name];return b
def asymmetric_pixels():
    # Distinct noncentral edge bands plus irregular tile positions/colors.
    colors=((230,31,73),(17,169,220),(239,163,24),(116,35,216),(25,195,118),(215,85,185),(45,83,231),(179,201,27),(224,44,153),(20,154,88),(201,92,22),(64,188,225))
    xs=(0,35,123,231,328,461,570,689,756,800);ys=(0,31,94,180,253,352,443,480)
    out=bytearray()
    for y in range(480):
        row=next(i for i in range(len(ys)-1) if ys[i]<=y<ys[i+1])
        for x in range(800):
            col=next(i for i in range(len(xs)-1) if xs[i]<=x<xs[i+1])
            # Nonrepeating local spatial landmarks; no central symmetry.
            out.extend(colors[(5*col+7*row+3*row*col+row*row+col*col)%len(colors)])
    return bytes(out)
def fixture(source,out):
    original=checked(source,"book.epub");out.mkdir()
    generated={"book.epub":original,"refusal-book.epub":original,"replacement.png":png(800,480,asymmetric_pixels()),"wrong-dimensions.png":png(1,1,b"\xff\x00\x00")}
    for n,b in generated.items():
        assert digest(b)==PIN[n]
        with (out/n).open("xb") as f:f.write(b)
    verify_fixtures(out)
def verify_fixtures(root):
    assert root.is_dir() and not root.is_symlink() and {p.name for p in root.iterdir()}==set(PIN)
    for name,expected_size in [("replacement.png",(800,480)),("wrong-dimensions.png",(1,1))]:
        i=Image.open(io.BytesIO(checked(root/name,name)));i.load();assert i.mode=="RGB" and i.size==expected_size
    assert checked(root/"book.epub","book.epub")==checked(root/"refusal-book.epub","refusal-book.epub")
CLASS="qa.officeshell.labqa.EpubImageUiTest"
STD={"id","numtests","current","class","test","stream"}
def parse_trace(raw,transport_rc):
    """Exact interleaved standard and custom results; no unknown status/result is ignored."""
    assert type(transport_rc) is int and transport_rc==0 and len(raw)<=512*1024
    assert not re.search(r"INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|Process crashed|shortMsg=|FAILURES!!!|Fatal exception",raw,re.I)
    active=None;seen=set();index=-1;terminal=False;block={};stream_lines=[];result=False;end=False;summary=[];time=[]
    for line in raw.splitlines():
        if end:assert not line.strip();continue
        if line.startswith("INSTRUMENTATION_STATUS: "):
            assert not result
            k,sep,v=line[len("INSTRUMENTATION_STATUS: "):].partition("=");assert sep and k in STD|KEYS and k not in block
            block[k]=v;continue
        if line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            assert not result and block;code=line[len("INSTRUMENTATION_STATUS_CODE: "):];assert code in ("0","1","2")
            if code=="2":
                assert set(block)==KEYS and not stream_lines and active is not None and not terminal and block["epub_image_protocol"]=="EPUB_IMAGE_QA1" and block["epub_image_case"]==active
                event,stage=block["epub_image_event"],block["epub_image_stage"]
                if event=="BEGIN":assert index==-1 and stage=="BEGIN";index=0
                elif event=="STAGE":assert 0<=index<len(CASES[active]) and stage==CASES[active][index];index+=1
                elif event=="PASS":assert index==len(CASES[active]) and stage=="COMPLETE";terminal=True
                else:raise AssertionError("TRACE_FAILURE")
            else:
                assert set(block)==STD and block["class"]==CLASS and block["id"]=="AndroidJUnitRunner" and block["numtests"]=="2" and block["test"] in CASES
                name=block["test"];assert block["current"]==str(len(seen)+1)
                if code=="1":
                    assert active is None and name not in seen and block["stream"]=="" and stream_lines==([CLASS+":"] if not seen else [])
                    active=name;index=-1;terminal=False
                else:
                    assert active==name and terminal and index==len(CASES[name]) and block["stream"]=="." and not stream_lines
                    seen.add(name);active=None;terminal=False;index=-1
            block={};stream_lines=[];continue
        if line.startswith("INSTRUMENTATION_RESULT: "):
            assert not result and not block and not stream_lines and active is None and seen==set(CASES) and line=="INSTRUMENTATION_RESULT: stream="
            result=True;continue
        if line.startswith("INSTRUMENTATION_CODE: "):
            assert result and line=="INSTRUMENTATION_CODE: -1" and summary==["OK (2 tests)"] and len(time)==1
            end=True;continue
        assert not line.startswith("INSTRUMENTATION_")
        if result:
            if line.strip()=="OK (2 tests)":assert len(time)==1;summary.append(line.strip())
            elif re.fullmatch(r"Time: [0-9]+(?:\.[0-9]+)?",line.strip()):assert not summary;time.append(line.strip())
            else:assert not line.strip()
        elif block:
            if line.strip():assert "stream" in block;stream_lines.append(line.strip())
        else:assert not line.strip()
    assert end and result and active is None and not block and seen==set(CASES)
def verify_package(fixtures,output):
    verify_fixtures(fixtures)
    assert output.name=="epub-image-output.epub" and output.is_file() and not output.is_symlink() and 0<output.stat().st_size<=4*1024*1024
    with zipfile.ZipFile(output) as z:
        assert len(z.infolist())==8 and len(set(z.namelist()))==8 and sum(i.file_size for i in z.infolist())<=4*1024*1024 and z.testzip() is None
    with contextlib.redirect_stdout(io.StringIO()):verify(fixtures/"book.epub",output,fixtures/"replacement.png")
def verify_refusal(fixtures,output):
    verify_fixtures(fixtures)
    assert output.name=="epub-image-refusal-output.epub" and output.is_file() and not output.is_symlink() and 0<output.stat().st_size<=4*1024*1024
    assert output.read_bytes()==checked(fixtures/"refusal-book.epub","refusal-book.epub")
def check_epub(archive,*books):
    assert archive.is_file() and not archive.is_symlink() and archive.stat().st_size<64*1024*1024 and digest(archive.read_bytes())==CHECKER
    with tempfile.TemporaryDirectory(prefix="epub-image-checker-") as t,zipfile.ZipFile(archive) as z:
        root=pathlib.Path(t)
        for i in z.infolist():
            p=root/i.filename;assert p.resolve().is_relative_to(root.resolve())
        z.extractall(root)
        jar=root/"epubcheck-5.4.0"/"epubcheck.jar";assert jar.is_file()
        for p in books:
            r=subprocess.run(["java","-jar",str(jar),str(p)],capture_output=True,timeout=90,text=True);assert r.returncode==0 and "Messages: 0 fatals / 0 errors / 0 warnings / 0 infos" in r.stdout+r.stderr

def main():
    if not __debug__:raise SystemExit("EPUB_IMAGE_HOST_GATE_REFUSED")
    try:
        mode,*args=sys.argv[1:]
        if mode=="prepare" and len(args)==2:fixture(*map(pathlib.Path,args));print("EPUB_IMAGE_FIXTURES_OK")
        elif mode=="verify" and len(args)==6:
            fixtures,output,refusal,trace,archive=map(pathlib.Path,args[:5]);assert args[5]=="0" and trace.is_file() and not trace.is_symlink() and trace.stat().st_size<=512*1024
            parse_trace(trace.read_text(),int(args[5]));verify_package(fixtures,output);verify_refusal(fixtures,refusal);check_epub(archive,fixtures/"book.epub",output,refusal);print("EPUB_IMAGE_HOST_GATE_OK")
        else:raise AssertionError("ARGUMENTS")
    except Exception:print("EPUB_IMAGE_HOST_GATE_REFUSED",file=sys.stderr);raise SystemExit(1)
if __name__=="__main__":main()
