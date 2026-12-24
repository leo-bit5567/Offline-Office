#!/usr/bin/env python3
"""Host-only test of literal DeckCraft substage reporting; no actual workflow/build/device."""
from pathlib import Path
import tempfile,subprocess,re,unittest,os
ROOT=Path(__file__).resolve().parents[2]
shell=(ROOT/'tools/qa/run-public-qa.sh').read_text()
finish=re.search(r'^finish\(\)\{.*?^\}\n(?=trap finish EXIT)',shell,re.M|re.S).group(0)
helper=re.search(r'^deck_mark\(\) \{.*?^\}\n',shell,re.M|re.S).group(0)
class Tests(unittest.TestCase):
 def run_marker(self,data=None,symlink=False,phase='deckcraft_build'):
  with tempfile.TemporaryDirectory() as root:
   r=Path(root);w=r/'private';w.mkdir();marker=w/'stage'
   if symlink:
    outside=r/'external-marker';outside.write_bytes(data);marker.symlink_to(outside)
   elif data is not None:marker.write_bytes(data)
   env=dict(os.environ,WORK=str(w),OFFICE_DECK_QA_STAGE_FILE=str(marker),PHASE=phase,STATUS='FAILED',ADB='',EMU_PID='',SUMMARY_PATH='',PASSED_JVM='0',PASSED_DOCX='0',PASSED_SAF='0',PASSED_INDEPENDENT='0',ACCEL='0',DOCX_COMMAND='not_run',DOCX_PARSER='not_run',SAF_COMMAND='not_run',SAF_PARSER='not_run')
   p=subprocess.run(['bash','-c','set -euo pipefail\nexec 3>&1\n'+finish+'trap finish EXIT\nexit 101'],env=env,capture_output=True,text=True)
   self.assertEqual(p.returncode,101);self.assertEqual(p.stderr,'')
   self.assertNotIn(str(r),p.stdout);self.assertNotIn('PRIVATE_TOKEN_SENTINEL',p.stdout)
   self.assertIn('Exit status: 101',p.stdout);self.assertFalse(w.exists())
   return re.search(r'DeckCraft substage: ([a-z_]+)',p.stdout).group(1)
 def test_known(self):self.assertEqual(self.run_marker(b'cargo_fetch\n'),'cargo_fetch')
 def test_notice_prefetch(self):self.assertEqual(self.run_marker(b'notice_prefetch\n'),'notice_prefetch')
 def test_known_complete(self):self.assertEqual(self.run_marker(b'asset_lock_verify\n'),'asset_lock_verify')
 def test_unknown(self):self.assertEqual(self.run_marker(b'PRIVATE_TOKEN_SENTINEL\n'),'unavailable')
 def test_oversize(self):self.assertEqual(self.run_marker(b'PRIVATE_TOKEN_SENTINEL'*100),'unavailable')
 def test_multiline(self):self.assertEqual(self.run_marker(b'cargo_fetch\nPRIVATE_TOKEN_SENTINEL\n'),'unavailable')
 def test_symlink(self):self.assertEqual(self.run_marker(b'PRIVATE_TOKEN_SENTINEL',True),'unavailable')
 def test_missing(self):self.assertEqual(self.run_marker(),'unavailable')
 def test_other_phase(self):self.assertEqual(self.run_marker(b'cargo_build',phase='pdf_build'),'not_applicable')
 def test_helper(self):
  with tempfile.TemporaryDirectory() as root:
   f=Path(root)/'stage';f.touch()
   p=subprocess.run(['bash','-c','set -euo pipefail\n'+helper+'deck_mark cargo_tree'],env=dict(os.environ,OFFICE_DECK_QA_STAGE_FILE=str(f)),capture_output=True)
   self.assertEqual(p.returncode,0);self.assertEqual(f.read_bytes(),b'cargo_tree\n');self.assertEqual(p.stdout,b'')
   e=dict(os.environ);e.pop('OFFICE_DECK_QA_STAGE_FILE',None)
   self.assertEqual(subprocess.run(['bash','-c','set -euo pipefail\n'+helper+'deck_mark cargo_tree'],env=e,capture_output=True).returncode,0)
 def test_marker_inventory(self):
  markers=set()
  for p in (ROOT/'tools/qa/run-public-qa.sh',ROOT/'tools/qa/prepare-deckcraft.sh',ROOT/'tools/deckcraft/build-local-qa.sh'):
   markers.update(re.findall(r'^deck_mark ([a-z_]+)$',p.read_text(),re.M))
   self.assertEqual(subprocess.run(['bash','-n',str(p)],capture_output=True).returncode,0)
  allowed=set(re.search(r'^\s+(deck_space\|.*?\|complete)\)',shell,re.M).group(1).split('|'))
  self.assertEqual(markers,allowed)
if __name__=='__main__':unittest.main()
