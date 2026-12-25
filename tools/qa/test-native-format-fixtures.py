#!/usr/bin/env python3
import importlib.util,pathlib,shutil,tempfile,unittest,sys
from pathlib import Path
HERE=Path(__file__).parent
s=importlib.util.spec_from_file_location('fixturegate',HERE/'verify-native-format-fixtures.py');m=importlib.util.module_from_spec(s);s.loader.exec_module(m)
s=importlib.util.spec_from_file_location('generator',HERE/'generate-epub-pdf-fixtures.py');g=importlib.util.module_from_spec(s);s.loader.exec_module(g)
ROOT=Path(sys.argv.pop(1)).absolute()
class Gate(unittest.TestCase):
 def setUp(self):self.tmp=tempfile.TemporaryDirectory();self.addCleanup(self.tmp.cleanup);self.p=Path(self.tmp.name)/'fixtures';shutil.copytree(ROOT,self.p)
 def reject(self):
  with self.assertRaises((ValueError,OSError)):m.verify(self.p)
 def test_valid(self):m.verify(self.p)
 def test_changed(self):(self.p/'fake.pdf').write_bytes(b'changed');self.reject()
 def test_missing(self):(self.p/'book.epub').unlink();self.reject()
 def test_extra(self):(self.p/'extra').write_bytes(b'x');self.reject()
 def test_symlink(self):(self.p/'fake.pdf').unlink();(self.p/'fake.pdf').symlink_to(ROOT/'fake.pdf');self.reject()
 def test_hardlink(self):
  import os
  backup=self.p.parent/'copied-fake.pdf';shutil.copyfile(ROOT/'fake.pdf',backup);(self.p/'fake.pdf').unlink();os.link(backup,self.p/'fake.pdf');self.reject()
 def test_wrong_book(self):
  wrong=Path(self.tmp.name)/'bad.epub';wrong.write_bytes(b'bad')
  with self.assertRaises(ValueError):g.generate(wrong,self.p/'new')
 def test_no_overwrite(self):
  with self.assertRaises(ValueError):g.generate(self.p/'book.epub',self.p)
if __name__=='__main__':unittest.main()
