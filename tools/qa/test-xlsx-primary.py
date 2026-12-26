#!/usr/bin/env python3
"""Standalone host controls; provide exact synthetic source and actual host output, never build a fake success."""
import importlib.util,io,os,pathlib,shutil,sys,tempfile,unittest,zipfile
from lxml import etree
HERE=pathlib.Path(__file__).parent
def module(name):
    p=HERE/f"{name}.py";s=importlib.util.spec_from_file_location(name,p);m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
m=module("verify-instrumentation");v=module("verify-xlsx-results");f=module("prepare-xlsx-fixture")
SOURCE=pathlib.Path(sys.argv.pop(1)).absolute();OUTPUT=pathlib.Path(sys.argv.pop(1)).absolute()
BEFORE=SOURCE.read_bytes();AFTER=OUTPUT.read_bytes()
def bundle(fields,code):return ''.join(f'INSTRUMENTATION_STATUS: {k}={val}\n' for k,val in fields.items())+f'INSTRUMENTATION_STATUS_CODE: {code}\n'
def trace(k,n,event,stage,reason='NONE'):return bundle(dict(office_protocol='OFFICE_QA1',office_group=m.group(k),office_case=n,office_event=event,office_stage=stage,office_reason=reason),2)
def full(k):
    raw=''
    for n,seq in m.SEQUENCES[k].items():
        raw+=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:])+trace(k,n,'PASS',seq[-1])+bundle({'class':k,'test':n},0)
    return raw+f'OK ({len(m.SEQUENCES[k])} tests)\nINSTRUMENTATION_CODE: -1\n'
def mutate(parts,member,change):
    data=dict(parts)
    if change is None:data.pop(member)
    else:data[member]=change(data[member]) if member in data else change(b'')
    sink=io.BytesIO()
    with zipfile.ZipFile(sink,'w',zipfile.ZIP_DEFLATED) as z:
        for n,b in data.items():z.writestr(n,b)
    return sink.getvalue()
def worksheet(blob,ref,tag,new):
    d=etree.fromstring(blob);c=v.cell(d,ref);v.child(c,tag).text=new;return etree.tostring(d)
class Gate(unittest.TestCase):
    def test_actual_host_output(self):v.verify(BEFORE,AFTER)
    def test_fixture_prepare_exact(self):
        with tempfile.TemporaryDirectory() as t:
            dest=pathlib.Path(t)/'new';f.prepare(SOURCE,dest);self.assertEqual((dest/'complex.xlsx').read_bytes(),BEFORE)
            with self.assertRaises(ValueError):f.prepare(SOURCE,dest)
            wrong=pathlib.Path(t)/'wrong.xlsx';wrong.write_bytes(b'x')
            with self.assertRaises(ValueError):f.prepare(wrong,pathlib.Path(t)/'other')
            alias=pathlib.Path(t)/'alias.xlsx';alias.symlink_to(SOURCE)
            with self.assertRaises(ValueError):f.prepare(alias,pathlib.Path(t)/'link')
            copied=pathlib.Path(t)/'copied.xlsx';shutil.copyfile(SOURCE,copied)
            linked=pathlib.Path(t)/'linked.xlsx';os.link(copied,linked)
            with self.assertRaises(ValueError):f.prepare(copied,pathlib.Path(t)/'hardlink')
    def test_bad_original_or_unedited(self):
        for a,b in [(BEFORE,BEFORE),(b'wrong',AFTER),(AFTER,BEFORE)]:
            with self.assertRaises(Exception):v.verify(a,b)
    def test_package_variants(self):
        parts=v.parts(AFTER)
        changes=[
            ("missing chart", "xl/charts/chart1.xml",None),
            ("extra member","xl/unknown.xml",lambda _:b'x'),
            ("changed chart","xl/charts/chart1.xml",lambda b:b+b' '),
            ("changed second","xl/worksheets/sheet2.xml",lambda b:b.replace(b'Keep this worksheet',b'Changed worksheet')),
            ("changed defined name","xl/workbook.xml",lambda b:b.replace(b'BenchmarkRange',b'WrongName')),
            ("wrong quantity",v.SHEET,lambda b:worksheet(b,'B2','v','11')),
            ("wrong amount cache",v.SHEET,lambda b:worksheet(b,'D2','v','3')),
            ("wrong total cache",v.SHEET,lambda b:worksheet(b,'G1','v','630')),
            ("wrong formula",v.SHEET,lambda b:worksheet(b,'D21','f','B21+C21')),
            ("other cache",v.SHEET,lambda b:worksheet(b,'D21','v','61')),
            ("wrong Arabic",v.SHEET,lambda b:b.replace(v.NEW.encode(),b'Arabic changed')),
            ("wrong freeze",v.SHEET,lambda b:b.replace(b'topLeftCell="B2"',b'topLeftCell="C3"')),
            ("wrong filter",v.SHEET,lambda b:b.replace(b'A1:D21',b'A1:D20')),
            ("wrong validation",v.SHEET,lambda b:b.replace(b'H2:H8',b'H3:H8')),
            ("wrong CF",v.SHEET,lambda b:b.replace(b'D2:D21',b'D2:D20')),
            ("wrong unrelated cell",v.SHEET,lambda b:worksheet(b,'B3','v','99')),
            ("external XML",v.SHEET,lambda b:b'<!DOCTYPE x SYSTEM "file:///never">'+b),
        ]
        for label,member,change in changes:
            with self.subTest(label=label):
                out=mutate(parts,member,change);self.assertNotEqual(out,AFTER)
                with self.assertRaises(Exception):v.verify(BEFORE,out)
        sink=io.BytesIO()
        with zipfile.ZipFile(sink,'w') as z:
            for n,b in parts.items():z.writestr(n,b)
            z.writestr(v.SHEET,parts[v.SHEET])
        with self.assertRaises(Exception):v.verify(BEFORE,sink.getvalue())
    def test_missing_or_broken_central_directory(self):
        # Keep every local member complete, remove the entire central
        # directory; ZipInputStream alone accepted this ordinary truncation.
        with zipfile.ZipFile(io.BytesIO(AFTER)) as z:central=z.start_dir
        end=AFTER.rfind(b'PK\x05\x06')
        self.assertGreater(end,central);self.assertGreater(central,0)
        crc=bytearray(AFTER);crc[central+16]^=1
        member=bytearray(AFTER);member[central+46]^=1
        for name,broken in [
            ("local entries only",AFTER[:central]),("missing EOCD",AFTER[:end]),
            ("truncated central directory",AFTER[:central+12]+AFTER[end:]),
            ("central CRC mismatch",bytes(crc)),("central name mismatch",bytes(member)),
        ]:
            with self.subTest(name=name):
                with self.assertRaises(Exception):v.verify(BEFORE,broken)
    def test_parser_complete_and_required_stages(self):
        k=m.XLSX;n='actualXlsxNumericArabicRecalculateSaveCopyReopen';seq=m.SEQUENCES[k][n];raw=full(k)
        self.assertEqual(m.verify(raw,1,k)['passed'],1)
        for stage in seq[1:]:
            self.assertNotEqual(m.diagnose(raw.replace(trace(k,n,'STAGE',stage),'',1),1,k)['result'],'PASS')
        for first,second in zip(seq[1:-1],seq[2:]):
            a,b=trace(k,n,'STAGE',first),trace(k,n,'STAGE',second)
            self.assertNotEqual(m.diagnose(raw.replace(a+b,b+a,1),1,k)['result'],'PASS')
    def test_parser_finite_reason_stage_case_scopes(self):
        k=m.XLSX;n='actualXlsxNumericArabicRecalculateSaveCopyReopen';seq=m.SEQUENCES[k][n]
        for stage in seq:
            i=seq.index(stage);prefix=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',x) for x in seq[1:i+1])
            for reason,allowed in m.XLSX_REASON_STAGES.items():
                raw=prefix+trace(k,n,'FAIL',stage,reason)+bundle({'class':k,'test':n},-2);res=m.diagnose(raw,1,k)
                if stage in allowed:
                    self.assertEqual(res['cases'][n],{'state':'FAILED','stage':stage,'reason':reason});m.validate_summary(res,k)
                    partial=m.diagnose(raw.removesuffix(bundle({'class':k,'test':n},-2)),1,k);m.validate_summary(partial,k);self.assertNotEqual(partial['result'],'PASS')
                else:self.assertEqual(res['protocol'],'INVALID')
        for other in (m.DOCX,m.SAF,m.NOTEBOOK,m.FORMAT):
            case=next(iter(m.SEQUENCES[other]));stage=m.SEQUENCES[other][case][0]
            for reason in m.XLSX_REASON_STAGES:
                raw=bundle({'class':other,'test':case},1)+trace(other,case,'BEGIN',stage)+trace(other,case,'FAIL',stage,reason)+bundle({'class':other,'test':case},-2)
                self.assertEqual(m.diagnose(raw,len(m.SEQUENCES[other]),other)['protocol'],'INVALID')
        for reason in m.XLSX_REASON_STAGES:
            raw=full(k).replace(trace(k,n,'PASS','COMPLETE'),trace(k,n,'PASS','COMPLETE',reason),1)
            self.assertNotEqual(m.diagnose(raw,1,k)['result'],'PASS')
if __name__=='__main__':unittest.main()
