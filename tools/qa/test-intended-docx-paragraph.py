#!/usr/bin/env python3
"""Private synthetic verifier regression, real generated edited and wrong-location outputs.
Usage: python tools/qa/test-intended-docx-paragraph.py ORIGINAL GOOD... --wrong WRONG
Requires JDK (javac/java) and ordinary reviewed fixture Python dependencies. No device, network or fixture output committed.
"""
import argparse,pathlib,subprocess,tempfile,sys,importlib.util,zipfile,shutil
parser=argparse.ArgumentParser();parser.add_argument('original',type=pathlib.Path);parser.add_argument('good',nargs='+',type=pathlib.Path);parser.add_argument('--wrong',required=True,type=pathlib.Path);a=parser.parse_args()
root=pathlib.Path(__file__).resolve().parents[2];spec=importlib.util.spec_from_file_location('verifier',root/'tools/qa/verify-docx-export.py');module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
with tempfile.TemporaryDirectory() as td:
    temp=pathlib.Path(td);runner=temp/'RunDocxIndependent.java';runner.write_text('''import java.nio.file.*;import qa.officeshell.labqa.DocxIndependent;
public class RunDocxIndependent { public static void main(String[] args)throws Exception { DocxIndependent.verify(Files.readAllBytes(Path.of(args[0])),Files.readAllBytes(Path.of(args[1])),"QAJUNITINSERT2026"); }}\n''')
    java=root/'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/DocxIndependent.java';compiler=['javac'] if shutil.which('javac') else ['java','-m','jdk.compiler/com.sun.tools.javac.Main'];subprocess.run(compiler+['--release','17','-d',str(temp),str(java),str(runner)],check=True)
    def run(f,valid):
        try:module.verify(a.original,f);py=True
        except AssertionError:py=False
        j=subprocess.run(['java','-cp',str(temp),'RunDocxIndependent',str(a.original),str(f)],capture_output=True);assert py==valid and (j.returncode==0)==valid,(f.name,py,j.returncode)
        print(('PASS positive' if valid else 'PASS negative rejection')+': '+f.name)
    for f in a.good:run(f,True)
    run(a.wrong,False)
    # Deterministic generated controls from a genuine good snapshot; not new editor exports.
    source=a.good[0];token=b'QAJUNITINSERT2026';heading=b'Fidelity fixture';target=b'EDIT-ME-001'
    cases=[
        ('middle-of-marker',lambda d:d.replace(token,b'',1).replace(target,b'EDIT-'+token+b'ME-001',1),True),
        ('duplicate-token',lambda d:d.replace(token,token+token,1),False),
        ('changed-heading',lambda d:d.replace(heading,b'Changed fixture',1),False),
        ('changed-marker-paragraph',lambda d:d.replace(b'replace this sentence',b'replace sentence',1),False),
    ]
    with zipfile.ZipFile(a.original) as orig:
        if b'D000A0' in orig.read('word/document.xml'):
            cases+= [('removed-color-key',lambda d:d.replace(b'D000A0',b'000000',1),False)]
    for name,rewrite,valid in cases:
        control=temp/(name+'.docx')
        with zipfile.ZipFile(source) as src,zipfile.ZipFile(control,'w') as dst:
            for i in src.infolist():
                b=src.read(i.filename)
                if i.filename=='word/document.xml':changed=rewrite(b);assert changed!=b;b=changed
                dst.writestr(i,b)
        run(control,valid)
    with zipfile.ZipFile(a.original) as orig:
        colored=b'D000A0' in orig.read('word/document.xml')
    if colored:
        from lxml import etree
        W='{http://schemas.openxmlformats.org/wordprocessingml/2006/main}'
        control=temp/'decoy-color-key.docx'
        with zipfile.ZipFile(source) as src,zipfile.ZipFile(control,'w') as dst:
            for i in src.infolist():
                b=src.read(i.filename)
                if i.filename=='word/document.xml':
                    doc=etree.fromstring(b);other=next(p for p in doc.iter(W+'p') if 'Fidelity fixture' in ''.join(t.text or '' for t in p.iter(W+'t')))
                    r=next(other.iter(W+'r'));props=r.find(W+'rPr')
                    if props is None:props=etree.Element(W+'rPr');r.insert(0,props)
                    c=props.find(W+'color')
                    if c is None:c=etree.SubElement(props,W+'color')
                    c.set(W+'val','D000A0');b=etree.tostring(doc,encoding='UTF-8',xml_declaration=True,standalone=True)
                dst.writestr(i,b)
        run(control,False)
    # Package-level false positives evaluated against a genuine correct edit.
    for variant in ('extra-part','missing-part','modified-part'):
        control=temp/(variant+'.docx')
        part='docProps/core.xml'
        with zipfile.ZipFile(source) as src,zipfile.ZipFile(control,'w') as dst:
            assert part in src.namelist()
            for i in src.infolist():
                b=src.read(i.filename)
                if i.filename==part:
                    if variant=='missing-part':continue
                    if variant=='modified-part':b+=b'\n'
                dst.writestr(i,b)
            if variant=='extra-part':dst.writestr('word/extra-synthetic.xml',b'<synthetic/>')
        run(control,False)
print('Both independent verifiers accept exact mid-paragraph insertion and reject wrong/duplicate edits, unrelated text, and unrelated package mutations.')
