#!/usr/bin/env python3
"""Pure host regression of test-only SAF staged insertion (not real editor exports)."""
from pathlib import Path
from zipfile import ZipFile
from lxml import etree
import argparse, copy, subprocess, tempfile, importlib.util
ap=argparse.ArgumentParser();ap.add_argument("original",type=Path);args=ap.parse_args()
root=Path(__file__).resolve().parents[2];pkg=root/"qa/standard-junit/app/src/main/java/qa/officeshell/labqa"
spec=importlib.util.spec_from_file_location("check",root/"tools/qa/verify-docx-export.py");check=importlib.util.module_from_spec(spec);spec.loader.exec_module(check)
W="{http://schemas.openxmlformats.org/wordprocessingml/2006/main}";marker="EDIT-ME-001";target=marker+": replace this sentence."
with tempfile.TemporaryDirectory() as t:
    temp=Path(t);runner=temp/"StageHost.java";runner.write_text('import java.nio.file.*;import qa.officeshell.labqa.SyntheticDocxStage; public class StageHost { public static void main(String[] args)throws Exception { Files.write(Path.of(args[1]),SyntheticDocxStage.create(Files.readAllBytes(Path.of(args[0])),"QAJUNITINSERT2026")); }}')
    subprocess.run(["javac","--release","17","-d",str(temp),str(pkg/"DocxIndependent.java"),str(pkg/"SyntheticDocxStage.java"),str(runner)],check=True)
    def run(original,expect):
        out=temp/(original.stem+"-stage.docx");p=subprocess.run(["java","-cp",str(temp),"StageHost",str(original),str(out)],capture_output=True)
        if (p.returncode==0)!=expect:raise AssertionError((original.name,p.returncode,p.stderr.decode(errors="replace")))
        if expect:check.verify(original,out)
        elif out.exists():raise AssertionError("Rejected stage unexpectedly wrote output")
        print("PASS",original.name)
    run(args.original,True)
    for variant,expect in [("split",True),("duplicate-marker",False),("marker-missing",False),("preexisting-token",False)]:
        dest=temp/(variant+".docx")
        with ZipFile(args.original) as a,ZipFile(dest,"w") as b:
            for info in a.infolist():
                raw=a.read(info.filename)
                if info.filename=="word/document.xml":
                    doc=etree.fromstring(raw);p=next(p for p in doc.iter(W+"p") if "".join(x.text or "" for x in p.iter(W+"t"))==target);r=next(p.iter(W+"r"));text=next(r.iter(W+"t"))
                    if variant=="split":
                        other=copy.deepcopy(r);text.text=target[:5];next(other.iter(W+"t")).text=target[5:];r.addnext(other)
                    elif variant=="duplicate-marker":p.addnext(copy.deepcopy(p))
                    elif variant=="marker-missing":text.text="Synthetic target missing"
                    else:text.text+= "QAJUNITINSERT2026"
                    raw=etree.tostring(doc,encoding="UTF-8",xml_declaration=True,standalone=True)
                b.writestr(info,raw)
        run(dest,expect)
print("Synthetic staged-copy gate: 5 expected outcomes, including split styled-run insertion.")
