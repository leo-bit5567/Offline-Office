"""Ordinary host controls only; no simulated transcript is an Android result."""
import pathlib,tempfile,unittest,zipfile,io
from EpubImageAndroidGate import *

def standard(name,n,code):
    items={"class":CLASS,"current":str(n),"id":"AndroidJUnitRunner","numtests":"2","test":name,"stream":"" if code==1 else "."}
    chunks=[f"INSTRUMENTATION_STATUS: {k}={v}" for k,v in items.items()]
    if code==1 and n==1:chunks.append(CLASS+":")
    return "\n".join(chunks+[f"INSTRUMENTATION_STATUS_CODE: {code}"])
def sample_trace():
    blocks=[]
    for n,(name,stages) in enumerate(CASES.items(),1):
        blocks.append(standard(name,n,1))
        for event,stage in [("BEGIN","BEGIN")]+[("STAGE",s) for s in stages]+[("PASS","COMPLETE")]:
            blocks.append("\n".join(["INSTRUMENTATION_STATUS: epub_image_protocol=EPUB_IMAGE_QA1",f"INSTRUMENTATION_STATUS: epub_image_case={name}",f"INSTRUMENTATION_STATUS: epub_image_event={event}",f"INSTRUMENTATION_STATUS: epub_image_stage={stage}","INSTRUMENTATION_STATUS_CODE: 2"]))
        blocks.append(standard(name,n,0))
    return "\n".join(blocks)+"\nINSTRUMENTATION_RESULT: stream=\nTime: 12.34\n\nOK (2 tests)\n\nINSTRUMENTATION_CODE: -1\n"
class GateTest(unittest.TestCase):
    def test_exact_protocol_and_failures(self):
        s=sample_trace();parse_trace(s,0)
        for bad in [s.replace("epub_image_stage=APPLIED","epub_image_stage=REFUSED",1),s.replace("epub_image_event=PASS","epub_image_event=FAIL",1),s.replace("epub_image_protocol=EPUB_IMAGE_QA1","epub_image_protocol=OTHER",1),s.replace("INSTRUMENTATION_STATUS_CODE: 2","INSTRUMENTATION_STATUS_CODE: 0",1),s.replace("OK (2 tests)","OK (1 test)"),s.replace("INSTRUMENTATION_CODE: -1","INSTRUMENTATION_CODE: 0"),s.replace("epub_image_case=actualWrongDimensionsRefused","epub_image_case=actualPngReplaceSaveCopyReopen"),s.replace("epub_image_stage=ORIGINAL_PIXELS","epub_image_stage=ORIGINAL_VISIBLE",1),s.replace("epub_image_stage=REOPEN_PIXELS","epub_image_stage=REOPEN",1),s.replace("epub_image_stage=COMPLETE","epub_image_stage=EVIDENCE",1),s.replace("INSTRUMENTATION_STATUS_CODE: 0","INSTRUMENTATION_STATUS_CODE: -2",1),s.replace("INSTRUMENTATION_STATUS_CODE: 0","INSTRUMENTATION_STATUS_CODE: -3",1),s.replace("INSTRUMENTATION_STATUS_CODE: 0","INSTRUMENTATION_STATUS_CODE: -4",1),s.replace("class="+CLASS,"class=foreign.Class",1),s.replace("numtests=2","numtests=3",1),s.replace("current=2","current=1",1),s.replace("id=AndroidJUnitRunner","id=OtherRunner",1),s.replace("INSTRUMENTATION_RESULT: stream=","INSTRUMENTATION_RESULT: shortMsg=Process crashed\nINSTRUMENTATION_RESULT: stream=",1),s.replace("INSTRUMENTATION_RESULT: stream=",standard("actualWrongDimensionsRefused",2,0)+"\nINSTRUMENTATION_RESULT: stream=",1),s.replace("INSTRUMENTATION_RESULT: stream=",standard("actualWrongDimensionsRefused",2,-2)+"\nINSTRUMENTATION_RESULT: stream=",1),s.replace("INSTRUMENTATION_RESULT: stream=","INSTRUMENTATION_STATUS_CODE: 2\nINSTRUMENTATION_RESULT: stream=",1),s.replace("INSTRUMENTATION_RESULT: stream=","INSTRUMENTATION_RESULT: unexpected=x\nINSTRUMENTATION_RESULT: stream=",1),s.replace(standard("actualPngReplaceSaveCopyReopen",1,1)+"\n","",1),s.replace(standard("actualPngReplaceSaveCopyReopen",1,0)+"\n","",1)]:
            with self.assertRaises(AssertionError):parse_trace(bad,0)
        for rc in (1,2,124,-1,None,"0",False):
            with self.assertRaises(AssertionError):parse_trace(s,rc)
    def test_exact_package_and_negative(self):
        # Provide existing host-model output solely as a verifier control.
        fixture_dir=pathlib.Path(__import__('os').environ['EPUB_IMAGE_QA_FIXTURES']);model=pathlib.Path(__import__('os').environ['EPUB_IMAGE_QA_MODEL_OUTPUT']);verify_fixtures(fixture_dir)
        with tempfile.TemporaryDirectory() as td:
            out=pathlib.Path(td)/"epub-image-output.epub";b=model.read_bytes();out.write_bytes(b);verify_package(fixture_dir,out)
            with zipfile.ZipFile(io.BytesIO(b)) as z:
                entries=[(i,z.read(i)) for i in z.infolist()]
            for variant in ("unchanged","truncated","duplicate","changed-rtl","extra"):
                if variant=="unchanged":out.write_bytes((fixture_dir/"book.epub").read_bytes())
                elif variant=="truncated":out.write_bytes(b[:-22])
                else:
                    with zipfile.ZipFile(out,"w") as z:
                        for i,data in entries:z.writestr(i,data+b" " if variant=="changed-rtl" and i.filename=="OEBPS/one.xhtml" else data)
                        if variant=="duplicate":z.writestr(entries[0][0],entries[0][1])
                        if variant=="extra":z.writestr("extra.bin",b"x")
                with self.assertRaises((AssertionError,zipfile.BadZipFile)):verify_package(fixture_dir,out)
    def test_refusal_exact_original_copy_only(self):
        fixtures=pathlib.Path(__import__('os').environ['EPUB_IMAGE_QA_FIXTURES'])
        with tempfile.TemporaryDirectory() as td:
            output=pathlib.Path(td)/"epub-image-refusal-output.epub";original=(fixtures/"refusal-book.epub").read_bytes();output.write_bytes(original);verify_refusal(fixtures,output)
            for bad in [original[:-1],original+b"x",pathlib.Path(__import__('os').environ['EPUB_IMAGE_QA_MODEL_OUTPUT']).read_bytes()]:
                output.write_bytes(bad)
                with self.assertRaises(AssertionError):verify_refusal(fixtures,output)
if __name__=="__main__":unittest.main()
