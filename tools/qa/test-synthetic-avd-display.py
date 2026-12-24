#!/usr/bin/env python3
"""Host-only config and mocked adb read verification, no emulator/start/settings write."""
import importlib.util,os,subprocess,tempfile,unittest
from pathlib import Path
from unittest.mock import patch
HERE=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('display',HERE/'synthetic-avd-display.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
BASE=b'# unrelated settings\r\nabi.type=x86_64\r\nimage.sysdir.1=system-images/android-35/google_apis/x86_64/\r\ntarget=android-35\r\nhw.lcd.width=320\r\nhw.lcd.height=640\r\nhw.lcd.density=160\r\ncustom.property=preserve this\r\n'
class Tests(unittest.TestCase):
 def setUp(self):
  self.t=tempfile.TemporaryDirectory();self.addCleanup(self.t.cleanup);r=Path(self.t.name)
  self.avd=r/'avd';self.config=self.avd/(m.NAME+'.avd')/'config.ini';self.config.parent.mkdir(parents=True);self.config.write_bytes(BASE)
  self.sdk=r/'sdk';self.adb=self.sdk/'platform-tools'/'adb';self.adb.parent.mkdir(parents=True);self.adb.write_bytes(b'host mock placeholder');self.adb.chmod(0o700)
  self.e=patch.dict(os.environ,{'ANDROID_AVD_HOME':str(self.avd),'ANDROID_HOME':str(self.sdk)});self.e.start();self.addCleanup(self.e.stop)
 def mock(self,responses):
  calls=[]
  def query(adb,*args):
   self.assertEqual(adb,self.adb);calls.append(args);return responses[args]
  return query,calls
 def expected(self):return {('emu','avd','name'):[m.NAME,'OK'],('shell','wm','size'):[f'Physical size: {m.WIDTH}x{m.HEIGHT}'],('shell','wm','density'):[f'Physical density: {m.DENSITY}']}
 def test_exact_profile_and_preserve_unrelated(self):
  m.prepare(self.config);m.check_config(self.config);b=self.config.read_bytes()
  for line in BASE.splitlines(keepends=True):
   if not line.startswith(b'hw.lcd.'):self.assertIn(line,b)
  self.assertEqual(b.count(b'hw.lcd.width='),1);self.assertEqual(m.WIDTH*160/m.DENSITY,359.6190476190476)
 def test_exact_success_and_only_read_commands(self):
  m.prepare(self.config);q,calls=self.mock(self.expected());m.verify(self.config,self.adb,q)
  self.assertEqual(calls,list(self.expected()))
 def test_physical_size_density_and_override_disallowed(self):
  m.prepare(self.config)
  for key,answer in [(('shell','wm','size'),['Physical size: 320x640',f'Override size: {m.WIDTH}x{m.HEIGHT}']), (('shell','wm','size'),[f'Physical size: {m.HEIGHT}x{m.WIDTH}']),(('shell','wm','density'),['Physical density: 160',f'Override density: {m.DENSITY}']), (('shell','wm','density'),[f'Physical density: {m.DENSITY}',f'Override density: {m.DENSITY}']), (('shell','wm','density'),[f'Physical density: {m.DENSITY}','UNEXPECTED'])]:
   e=self.expected();e[key]=answer;q,_=self.mock(e)
   with self.subTest(answer=answer),self.assertRaises(ValueError):m.verify(self.config,self.adb,q)
 def test_wrong_console_name_refuses_before_wm_queries(self):
  m.prepare(self.config);e=self.expected();e[('emu','avd','name')]=['other-device','OK'];q,c=self.mock(e)
  with self.assertRaises(ValueError):m.verify(self.config,self.adb,q)
  self.assertEqual(c,[('emu','avd','name')])
 def test_unprepared_corrupt_duplicate_identity_no_write(self):
  with self.assertRaises(ValueError):m.check_config(self.config)
  for bad in (BASE+b'hw.lcd.width=945\n',BASE.replace(b'target=android-35',b'target=android-34'),BASE+b'malformed\n',BASE+b'\x00'):
   self.config.write_bytes(bad)
   with self.assertRaises(ValueError):m.prepare(self.config)
   self.assertEqual(self.config.read_bytes(),bad)
 def test_stale_config_after_prepare_refused_before_device(self):
  m.prepare(self.config);self.config.write_bytes(self.config.read_bytes().replace(b'hw.lcd.density=420',b'hw.lcd.density=160'));q,c=self.mock(self.expected())
  with self.assertRaises(ValueError):m.verify(self.config,self.adb,q)
  self.assertEqual(c,[])
 def test_wrong_path_symlink_and_hardlink_refused(self):
  other=self.config.with_name('other.ini');other.write_bytes(BASE)
  with self.assertRaises(ValueError):m.prepare(other)
  self.config.unlink();self.config.symlink_to(other)
  with self.assertRaises(ValueError):m.prepare(self.config)
  self.config.unlink();os.link(other,self.config)
  with self.assertRaises(ValueError):m.prepare(self.config)
  self.assertEqual(other.read_bytes(),BASE)
 def test_wrong_adb_path_or_symlink_refused(self):
  m.prepare(self.config);q,c=self.mock(self.expected())
  with self.assertRaises(ValueError):m.verify(self.config,self.config,q)
  self.adb.unlink();self.adb.symlink_to(self.config)
  with self.assertRaises(ValueError):m.verify(self.config,self.adb,q)
  self.assertEqual(c,[])
 def test_query_exact_fixed_serial_timeout_and_output(self):
  response=subprocess.CompletedProcess([],0,b'Physical density: 420\r\n',b'')
  with patch.object(m.subprocess,'run',return_value=response) as run:
   self.assertEqual(m.adb_query(self.adb,'shell','wm','density'),['Physical density: 420']);run.assert_called_once_with([str(self.adb),'-s','emulator-5554','shell','wm','density'],stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=10,check=True)
  for stdout,stderr in ((b'a'*1025,b''),(b'',b'error'),(b'\xff',b'')):
   with patch.object(m.subprocess,'run',return_value=subprocess.CompletedProcess([],0,stdout,stderr)),self.assertRaises(ValueError):m.adb_query(self.adb,'shell','wm','density')
  with patch.object(m.subprocess,'run',side_effect=subprocess.TimeoutExpired([],10)),self.assertRaises(subprocess.TimeoutExpired):m.adb_query(self.adb,'shell','wm','density')
 def test_runner_gate_and_fixed_summary(self):
  s=(HERE/'run-public-qa.sh').read_text();p='synthetic-avd-display.py prepare';v='synthetic-avd-display.py verify'
  self.assertLess(s.index(p),s.index('"$EMULATOR" -avd office-synthetic'));self.assertLess(s.index(v),s.index('"$ADB" -s emulator-5554 install "$APP"'));self.assertIn('PHASE=emulator_display_profile',s);self.assertIn('DISPLAY_PROFILE=verified',s)
  self.assertIn('not_run|prepare_failed|prepared|verify_failed|verified)',s);self.assertNotIn('shell wm size ',s);self.assertNotIn('shell wm density ',s)
if __name__=='__main__':unittest.main()
