#!/usr/bin/env python3
"""Host checker tests using the actual local prepared cache; never fetch or compile."""
import importlib.util,tempfile,unittest,sys
from pathlib import Path
from unittest.mock import patch
spec=importlib.util.spec_from_file_location('verifier',Path(__file__).with_name('verify-deckcraft-resolver-cache.py'))
v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)
ARGS=[Path(x) for x in sys.argv[1:8]]
del sys.argv[1:8]
class Tests(unittest.TestCase):
 def setUp(self):self.tmp=tempfile.TemporaryDirectory();self.root=Path(self.tmp.name)
 def tearDown(self):self.tmp.cleanup()
 def mutation(self,i,contents):
  a=ARGS.copy();a[i]=self.root/('mutated-'+str(i));a[i].write_text(contents);return a
 def test_actual(self):
  archive,extra,normal=v.verify(*ARGS);self.assertGreaterEqual(archive,38);self.assertEqual((extra,normal),(38,236))
 def test_archive_sha_changed(self):
  text=ARGS[2].read_text();a=self.mutation(2,'0'*64+text[64:])
  with self.assertRaises(ValueError):v.verify(*a)
 def test_archive_missing(self):
  orig=Path.glob
  def missing(p,pattern):return (x for x in orig(p,pattern) if x.name!='aligned-0.4.3.crate')
  with patch.object(Path,'glob',missing):
   with self.assertRaises(ValueError):v.verify(*ARGS)
 def test_active_resolver_archive(self):
  a=self.mutation(3,ARGS[3].read_text()+'aligned v0.4.3|MIT|\n')
  with self.assertRaises(ValueError):v.verify(*a)
 def test_changed_normal_graph(self):
  a=self.mutation(4,ARGS[4].read_text()+'unknown v1.0.0|MIT|\n')
  with self.assertRaises(ValueError):v.verify(*a)
 def test_corrupt_cached_archive(self):
  orig=Path.glob;f=self.root/'aligned-0.4.3.crate';f.write_bytes(b'wrong')
  def corrupt(p,pattern):return (f if x.name==f.name else x for x in orig(p,pattern))
  with patch.object(Path,'glob',corrupt):
   with self.assertRaises(ValueError):v.verify(*ARGS)
if __name__=='__main__':unittest.main()
