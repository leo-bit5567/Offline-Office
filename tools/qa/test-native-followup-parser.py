#!/usr/bin/env python3
import importlib.util,pathlib,unittest
p=pathlib.Path(__file__).with_name('verify-instrumentation.py');s=importlib.util.spec_from_file_location('verifier',p);m=importlib.util.module_from_spec(s);s.loader.exec_module(m)
def bundle(values,code):return ''.join(f'INSTRUMENTATION_STATUS: {k}={v}\n' for k,v in values.items())+f'INSTRUMENTATION_STATUS_CODE: {code}\n'
def trace(k,n,event,stage,reason='NONE'):return bundle(dict(office_protocol='OFFICE_QA1',office_group=m.group(k),office_case=n,office_event=event,office_stage=stage,office_reason=reason),2)
def full(k):
 raw=''
 for n,seq in m.SEQUENCES[k].items():
  raw+=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:])+trace(k,n,'PASS',seq[-1])+bundle({'class':k,'test':n},0)
 return raw+f'OK ({len(m.SEQUENCES[k])} tests)\nINSTRUMENTATION_CODE: -1\n'
class Gate(unittest.TestCase):
 def test_valid(self):
  for k in (m.NOTEBOOK,m.FORMAT):self.assertEqual(m.verify(full(k),len(m.SEQUENCES[k]),k)['passed'],len(m.SEQUENCES[k]))
 def reject(self,k,raw,rc=0):self.assertNotEqual(m.diagnose(raw,len(m.SEQUENCES[k]),k,rc=rc)['result'],'PASS')
 def test_missing_stages(self):
  for k in (m.NOTEBOOK,m.FORMAT):
   for n,seq in m.SEQUENCES[k].items():
    for stage in seq[1:]:self.reject(k,full(k).replace(trace(k,n,'STAGE',stage),'',1))
 def test_false_pass(self):
  for k in (m.NOTEBOOK,m.FORMAT):
   n=next(iter(m.SEQUENCES[k]));r=full(k);self.reject(k,r.replace(trace(k,n,'PASS','COMPLETE'),'',1));self.reject(k,r.replace('office_group='+m.group(k),'office_group=DOCX',1));self.reject(k,r.replace(n,'invented',1));self.reject(k,r,1);self.reject(k,f'OK ({len(m.SEQUENCES[k])} tests)\nINSTRUMENTATION_CODE: -1\n');self.reject(k,r+r)
 def test_no_readonly_substitute(self):
  k=m.FORMAT;n='actualSupportedPdfPreviewEditVerifySaveCopyReopen';r=full(k).replace(trace(k,n,'STAGE','FORMAT_NATIVE_VERIFY'),trace(k,n,'FAIL','FORMAT_NATIVE_VERIFY','CONTENT_REJECTED'),1);self.reject(k,r)
if __name__=='__main__':unittest.main()
