#!/usr/bin/env python3
"""Synthetic encoded oracle controls; deliberately not actual Android output."""
import importlib.util, pathlib, struct, zlib, tempfile, unittest
S=importlib.util.spec_from_file_location("gate",pathlib.Path(__file__).with_name("verify-notebook-geometry.py"));g=importlib.util.module_from_spec(S);S.loader.exec_module(g)
def enc(title,paths):
    def text(t):b=t.encode();return struct.pack(">i",len(b))+b
    b=struct.pack(">I",0x4f4e4231)+text(title)+struct.pack(">i",2)+text("")+struct.pack(">i",len(paths))
    for path in paths:
        b+=struct.pack(">ifi",-15129803,.006,len(path))
        for x,y in path:b+=struct.pack(">fff",x,y,.5)
    b+=text("")+struct.pack(">i",0)
    return b+struct.pack(">I",zlib.crc32(b))
A=[[(.3,.25),(.3,.75)],[(.7,.25),(.7,.75)],[(.15,.15),(.85,.15)],[(.7,.9),(1,.9)]]
class Test(unittest.TestCase):
    def verify(self,a,b,rot=False,ok=True):
        with tempfile.TemporaryDirectory() as d:
            p=pathlib.Path(d)/"before.onb";q=pathlib.Path(d)/"after.onb";p.write_bytes(a);q.write_bytes(b)
            if ok:g.pair(p,q,rot)
            else:
                with self.assertRaises((ValueError,UnicodeError,struct.error)):g.pair(p,q,rot)
    def test_correct_and_wrong_erase(self):
        old=enc("QA-geometry-synthetic",A);self.verify(old,enc("QA-geometry-synthetic",A[2:]))
        for s in (A,A[1:],A[2:][::-1],[A[2],[(.7,.9),(1,.92)]],[A[2],[(.7,.9),(.98,.9)]]):
            self.verify(old,enc("QA-geometry-synthetic",s),ok=False)
    def test_rotation_and_wrong_original(self):
        a=[[(.2,.4),(.78,.4)]];b=a+[[(.25,.6),(.75,.6)]]
        self.verify(enc("QA-rotate-synthetic",a),enc("QA-rotate-synthetic",b),True)
        self.verify(enc("QA-rotate-synthetic",a),enc("QA-rotate-synthetic",[[ (.22,.4),(.78,.4) ],b[1]]),True,False)
    def test_backtracking_and_rounding(self):
        for track in ([(.3,.25),(.3,.70),(.3,.45),(.3,.75)],[(.3,.25),(.3,.70),(.3,.695),(.3,.69),(.3,.685),(.3,.75)]):
            self.verify(enc("QA-geometry-synthetic",[track]+A[1:]),enc("QA-geometry-synthetic",A[2:]),ok=False)
        rounded=[(.3,.25),(.3,.70),(.3,.695),(.3,.75)]
        self.verify(enc("QA-geometry-synthetic",[rounded]+A[1:]),enc("QA-geometry-synthetic",A[2:]))
        clipped=[(.7,.9),(.95,.9),(.8,.9),(1,.9)]
        self.verify(enc("QA-geometry-synthetic",A[:3]+[clipped]),enc("QA-geometry-synthetic",[A[2],clipped]),ok=False)
    def test_crc_and_wrong_source(self):
        a=enc("QA-geometry-synthetic",A);b=enc("QA-geometry-synthetic",A[2:])
        self.verify(a,b[:-1]+bytes([b[-1]^1]),ok=False);self.verify(a,enc("QA-geometry-other",A[2:]),ok=False)
if __name__=="__main__":unittest.main()
