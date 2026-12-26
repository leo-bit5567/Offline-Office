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
 def test_export_substeps_and_stale_fail_closed(self):
  k=m.NOTEBOOK
  for n,seq in m.SEQUENCES[k].items():
   substeps=[(i,x) for i,x in enumerate(seq) if x.startswith('NB_EXPORT_') and x!='NB_EXPORT_COPY']
   self.assertEqual(len(substeps),20 if 'Imported' in n else 10)
   for i,stage in substeps:
    # Each exact trace prefix + typed stale failure is a real failed test,
    # never pass or a malformed partial count, including the second copy.
    raw=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:i+1])+trace(k,n,'FAIL',stage,'UI_NODE_STALE')+bundle({'class':k,'test':n},-2)
    result=m.diagnose(raw,len(m.SEQUENCES[k]),k)
    self.assertEqual(result['result'],'TEST_FAILURE');self.assertEqual(result['passed'],0)
    self.assertEqual(result['cases'][n],{'state':'FAILED','stage':stage,'reason':'UI_NODE_STALE'})
    prefix=raw.removesuffix(bundle({'class':k,'test':n},-2))
    partial=m.diagnose(prefix,len(m.SEQUENCES[k]),k)
    self.assertEqual(partial['protocol'],'VALID_PREFIX');self.assertNotEqual(partial['result'],'PASS')
    self.assertEqual(partial['cases'][n]['reason'],'UI_NODE_STALE');m.validate_summary(partial,k)
    # Omitting this exact required occurrence, even when the same
    # substep occurred before the copy, must prevent a false PASS.
    bad=seq[:i]+seq[i+1:];other=''.join(trace(k,n,'STAGE',v) for v in bad[1:])
    good=''.join(trace(k,n,'STAGE',v) for v in seq[1:])
    self.reject(k,full(k).replace(good,other,1))
 def test_typed_stale_is_not_a_docx_or_saf_reason(self):
  for k in (m.DOCX,m.SAF):
   n=next(iter(m.SEQUENCES[k]));seq=m.SEQUENCES[k][n]
   raw=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+trace(k,n,'FAIL',seq[0],'UI_NODE_STALE')+bundle({'class':k,'test':n},-2)
   self.assertEqual(m.diagnose(raw,len(m.SEQUENCES[k]),k)['protocol'],'INVALID')
 def test_epub_substeps_and_stale_fail_closed(self):
  k=m.FORMAT
  cases=['actualEpub3RtlReadEditSaveCopyReopen','actualEpub2AndDrmRefused']
  for n in cases:
   seq=m.SEQUENCES[k][n];steps=[(i,x) for i,x in enumerate(seq) if x.startswith('EPUB_')]
   self.assertEqual(len(steps),25 if n==cases[0] else 5)
   for i,stage in steps:
    raw=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:i+1])+trace(k,n,'FAIL',stage,'UI_NODE_STALE')+bundle({'class':k,'test':n},-2)
    result=m.diagnose(raw,len(m.SEQUENCES[k]),k)
    self.assertEqual(result['result'],'TEST_FAILURE');self.assertEqual(result['passed'],0)
    self.assertEqual(result['cases'][n],{'state':'FAILED','stage':stage,'reason':'UI_NODE_STALE'})
    partial=m.diagnose(raw.removesuffix(bundle({'class':k,'test':n},-2)),len(m.SEQUENCES[k]),k)
    self.assertEqual(partial['protocol'],'VALID_PREFIX');self.assertNotEqual(partial['result'],'PASS')
    self.assertEqual(partial['cases'][n]['reason'],'UI_NODE_STALE');m.validate_summary(partial,k)
    self.reject(k,full(k).replace(trace(k,n,'STAGE',stage),'',1))
 def test_epub_field_diagnostics_failure_only(self):
  k=m.FORMAT;n='actualEpub3RtlReadEditSaveCopyReopen';seq=m.SEQUENCES[k][n]
  for stage in m.EPUB_FIELD_STAGES:
   i=seq.index(stage);prefix=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:i+1])
   for reason in m.EPUB_FIELD_REASONS:
    raw=prefix+trace(k,n,'FAIL',stage,reason)+bundle({'class':k,'test':n},-2)
    result=m.diagnose(raw,len(m.SEQUENCES[k]),k)
    self.assertEqual(result['cases'][n],{'state':'FAILED','stage':stage,'reason':reason});m.validate_summary(result,k)
    partial=m.diagnose(raw.removesuffix(bundle({'class':k,'test':n},-2)),len(m.SEQUENCES[k]),k);m.validate_summary(partial,k)
    self.reject(k,full(k).replace(trace(k,n,'PASS','COMPLETE'),trace(k,n,'PASS','COMPLETE',reason),1))
    invalid=prefix+trace(k,n,'FAIL','FORMAT_EDIT',reason)+bundle({'class':k,'test':n},-2)
    self.assertEqual(m.diagnose(invalid,len(m.SEQUENCES[k]),k)['protocol'],'INVALID')
  for wrong in (m.FORMAT,m.NOTEBOOK,m.DOCX,m.SAF):
   case=next(iter(m.SEQUENCES[wrong]));stage=m.SEQUENCES[wrong][case][0]
   for reason in m.EPUB_FIELD_REASONS:
    raw=bundle({'class':wrong,'test':case},1)+trace(wrong,case,'BEGIN',stage)+trace(wrong,case,'FAIL',stage,reason)+bundle({'class':wrong,'test':case},-2)
    self.assertEqual(m.diagnose(raw,len(m.SEQUENCES[wrong]),wrong)['protocol'],'INVALID')
 def test_epub_refusal_diagnostics_exact_scope(self):
  k=m.FORMAT;n='actualEpub2AndDrmRefused';seq=m.SEQUENCES[k][n]
  for stage in m.EPUB_REFUSAL_STAGES:
   i=seq.index(stage);prefix=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:i+1])
   for reason in m.EPUB_REFUSAL_REASONS:
    raw=prefix+trace(k,n,'FAIL',stage,reason)+bundle({'class':k,'test':n},-2)
    result=m.diagnose(raw,len(m.SEQUENCES[k]),k)
    self.assertEqual(result['cases'][n],{'state':'FAILED','stage':stage,'reason':reason});m.validate_summary(result,k)
    partial=m.diagnose(raw.removesuffix(bundle({'class':k,'test':n},-2)),len(m.SEQUENCES[k]),k);m.validate_summary(partial,k)
    self.reject(k,full(k).replace(trace(k,n,'PASS','COMPLETE'),trace(k,n,'PASS','COMPLETE',reason),1))
  for k in (m.FORMAT,m.NOTEBOOK,m.DOCX,m.SAF):
   n=next(iter(m.SEQUENCES[k]));seq=m.SEQUENCES[k][n]
   raw=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+trace(k,n,'FAIL',seq[0],next(iter(m.EPUB_REFUSAL_REASONS)))+bundle({'class':k,'test':n},-2)
   self.assertEqual(m.diagnose(raw,len(m.SEQUENCES[k]),k)['protocol'],'INVALID')
 def test_epub_recovery_exact_subtypes_failure_only(self):
  k=m.FORMAT;n='actualEpub2AndDrmRefused';seq=m.SEQUENCES[k][n]
  recovery={'EPUB_REFUSAL_RECOVERY_'+suffix for suffix in ('TAB_PENDING','TAB_CHECKPOINT','TABS_UNAVAILABLE','TAB_LIMIT','SESSION_LIMIT','INDEX_IN_USE','SESSION_OPEN')}
  self.assertTrue(recovery<=m.EPUB_REFUSAL_REASONS)
  for stage in m.EPUB_REFUSAL_STAGES:
   i=seq.index(stage);prefix=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:i+1])
   for reason in recovery:
    result=m.diagnose(prefix+trace(k,n,'FAIL',stage,reason)+bundle({'class':k,'test':n},-2),len(m.SEQUENCES[k]),k)
    self.assertEqual(result['cases'][n],{'state':'FAILED','stage':stage,'reason':reason});self.assertEqual(result['passed'],0)
    self.reject(k,full(k).replace(trace(k,n,'PASS','COMPLETE'),trace(k,n,'PASS','COMPLETE',reason),1))
  for wrong in (m.FORMAT,m.NOTEBOOK,m.DOCX,m.SAF):
   for case,steps in m.SEQUENCES[wrong].items():
    if case==n:continue
    stage=steps[0]
    for reason in recovery:
     raw=bundle({'class':wrong,'test':case},1)+trace(wrong,case,'BEGIN',stage)+trace(wrong,case,'FAIL',stage,reason)+bundle({'class':wrong,'test':case},-2)
     self.assertEqual(m.diagnose(raw,len(m.SEQUENCES[wrong]),wrong)['protocol'],'INVALID')
 def test_no_readonly_substitute(self):
  k=m.FORMAT;n='actualSupportedPdfPreviewEditVerifySaveCopyReopen';r=full(k).replace(trace(k,n,'STAGE','FORMAT_NATIVE_VERIFY'),trace(k,n,'FAIL','FORMAT_NATIVE_VERIFY','CONTENT_REJECTED'),1);self.reject(k,r)
 def test_pdf_reopen_and_rotated_substeps_are_mandatory(self):
  k=m.FORMAT
  for n in ('actualSupportedPdfPreviewEditVerifySaveCopyReopen','actualUnsupportedRotatedPdfReadOnlyPreview'):
   seq=m.SEQUENCES[k][n];stages=[x for x in seq if x.startswith(('PDF_REOPEN_','PDF_ROTATED_'))]
   self.assertEqual(len(stages),9 if 'SupportedPdf' in n else 2)
   for stage in stages:
    i=seq.index(stage)
    raw=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:i+1])+trace(k,n,'FAIL',stage,'ASSERTION_REJECTED')+bundle({'class':k,'test':n},-2)
    result=m.diagnose(raw,len(m.SEQUENCES[k]),k)
    self.assertEqual(result['result'],'TEST_FAILURE');self.assertEqual(result['passed'],0)
    self.assertEqual(result['cases'][n],{'state':'FAILED','stage':stage,'reason':'ASSERTION_REJECTED'})
    self.reject(k,full(k).replace(trace(k,n,'STAGE',stage),'',1))
   first,second=stages[:2];raw=full(k)
   left=trace(k,n,'STAGE',first);right=trace(k,n,'STAGE',second)
   self.reject(k,raw.replace(left+right,right+left,1))
 def test_notebook_picker_finite_reasons_are_scoped_failure_only(self):
  k=m.NOTEBOOK;n='actualImportedEditableCopyKeepsOriginalAndExportsNew';seq=m.SEQUENCES[k][n]
  for stage in m.NB_PICKER_STAGES:
   i=seq.index(stage)
   prefix=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:i+1])
   for reason in m.NB_PICKER_REASONS:
    raw=prefix+trace(k,n,'FAIL',stage,reason)+bundle({'class':k,'test':n},-2)
    result=m.diagnose(raw,len(m.SEQUENCES[k]),k)
    self.assertEqual(result['cases'][n],{'state':'FAILED','stage':stage,'reason':reason});self.assertNotEqual(result['result'],'PASS')
    partial=m.diagnose(raw.removesuffix(bundle({'class':k,'test':n},-2)),len(m.SEQUENCES[k]),k)
    m.validate_summary(partial,k);self.assertEqual(partial['cases'][n]['reason'],reason)
    wrong=raw.replace(trace(k,n,'FAIL',stage,reason),trace(k,n,'FAIL',seq[i-1],reason),1)
    self.assertEqual(m.diagnose(wrong,len(m.SEQUENCES[k]),k)['protocol'],'INVALID')
    other=m.FORMAT;nn=next(iter(m.SEQUENCES[other]));ss=m.SEQUENCES[other][nn]
    wrong=bundle({'class':other,'test':nn},1)+trace(other,nn,'BEGIN',ss[0])+trace(other,nn,'FAIL',ss[0],reason)+bundle({'class':other,'test':nn},-2)
    self.assertEqual(m.diagnose(wrong,len(m.SEQUENCES[other]),other)['protocol'],'INVALID')
  bad=raw.replace(reason,'NB_PICKER_UNKNOWN');self.assertEqual(m.diagnose(bad,len(m.SEQUENCES[k]),k)['protocol'],'INVALID')

 def test_notebook_home_finite_reasons_are_failure_only(self):
  k=m.NOTEBOOK;n=next(iter(m.SEQUENCES[k]));seq=m.SEQUENCES[k][n];i=seq.index('NATIVE_HOME')
  for reason in m.NB_HOME_REASONS:
   raw=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:i+1])+trace(k,n,'FAIL','NATIVE_HOME',reason)+bundle({'class':k,'test':n},-2)
   result=m.diagnose(raw,len(m.SEQUENCES[k]),k)
   self.assertEqual(result['cases'][n],{'state':'FAILED','stage':'NATIVE_HOME','reason':reason});self.assertNotEqual(result['result'],'PASS')
   partial=m.diagnose(raw.removesuffix(bundle({'class':k,'test':n},-2)),len(m.SEQUENCES[k]),k)
   m.validate_summary(partial,k);self.assertEqual(partial['cases'][n]['reason'],reason)
   # Same finite reason in a different stage or group cannot pass/parse.
   wrong=raw.replace(trace(k,n,'FAIL','NATIVE_HOME',reason),trace(k,n,'FAIL',seq[i-1],reason),1)
   self.assertEqual(m.diagnose(wrong,len(m.SEQUENCES[k]),k)['protocol'],'INVALID')
   other=m.FORMAT;nn=next(iter(m.SEQUENCES[other]));ss=m.SEQUENCES[other][nn]
   wrong=bundle({'class':other,'test':nn},1)+trace(other,nn,'BEGIN',ss[0])+trace(other,nn,'FAIL',ss[0],reason)+bundle({'class':other,'test':nn},-2)
   self.assertEqual(m.diagnose(wrong,len(m.SEQUENCES[other]),other)['protocol'],'INVALID')
  # Unknown string never escapes parser, even in the right stage.
  bad=raw.replace(reason,'NB_HOME_UNKNOWN')
  self.assertEqual(m.diagnose(bad,len(m.SEQUENCES[k]),k)['protocol'],'INVALID')

 def test_epub_apply_save_substeps_and_finite_reasons(self):
  k=m.FORMAT;n='actualEpub3RtlReadEditSaveCopyReopen';seq=m.SEQUENCES[k][n]
  self.assertEqual(len(m.EPUB_SAVE_STAGES),10)
  allowed=dict(m.EPUB_SAVE_REASON_STAGES);allowed.update({r:{"EPUB_EDIT_APPLY"} for r in m.EPUB_APPLY_REASONS});allowed.update({r:{"EPUB_REOPEN_VISIBLE"} for r in m.EPUB_REOPEN_REASONS})
  for stage in m.EPUB_SAVE_STAGES|{"EPUB_EDIT_APPLY","EPUB_EDIT_VERIFIED","EPUB_REOPEN_VISIBLE"}:
   self.reject(k,full(k).replace(trace(k,n,'STAGE',stage),'',1))
   i=seq.index(stage);prefix=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',x) for x in seq[1:i+1])
   for reason,stages in allowed.items():
    raw=prefix+trace(k,n,'FAIL',stage,reason)+bundle({'class':k,'test':n},-2)
    result=m.diagnose(raw,len(m.SEQUENCES[k]),k)
    if stage in stages:
     self.assertEqual(result['cases'][n],{'state':'FAILED','stage':stage,'reason':reason});self.assertNotEqual(result['result'],'PASS')
     partial=m.diagnose(raw.removesuffix(bundle({'class':k,'test':n},-2)),len(m.SEQUENCES[k]),k);m.validate_summary(partial,k)
    else:self.assertEqual(result['protocol'],'INVALID')
  for wrong,nm in ((m.FORMAT,'actualSupportedPdfPreviewEditVerifySaveCopyReopen'),(m.FORMAT,'actualEpub2AndDrmRefused'),(m.NOTEBOOK,next(iter(m.SEQUENCES[m.NOTEBOOK]))),(m.DOCX,next(iter(m.SEQUENCES[m.DOCX]))),(m.SAF,next(iter(m.SEQUENCES[m.SAF])))):
   stage=m.SEQUENCES[wrong][nm][0]
   for reason in allowed:
    raw=bundle({'class':wrong,'test':nm},1)+trace(wrong,nm,'BEGIN',stage)+trace(wrong,nm,'FAIL',stage,reason)+bundle({'class':wrong,'test':nm},-2)
    self.assertEqual(m.diagnose(raw,len(m.SEQUENCES[wrong]),wrong)['protocol'],'INVALID')
 def test_pdf_save_substeps_and_finite_reasons(self):
  k=m.FORMAT;n='actualSupportedPdfPreviewEditVerifySaveCopyReopen';seq=m.SEQUENCES[k][n]
  self.assertEqual(len(m.PDF_SAVE_STAGES),10)
  for stage in m.PDF_SAVE_STAGES:
   self.reject(k,full(k).replace(trace(k,n,'STAGE',stage),'',1))
   i=seq.index(stage);prefix=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',x) for x in seq[1:i+1])
   for reason,allowed in m.PDF_SAVE_REASON_STAGES.items():
    raw=prefix+trace(k,n,'FAIL',stage,reason)+bundle({'class':k,'test':n},-2)
    result=m.diagnose(raw,len(m.SEQUENCES[k]),k)
    if stage in allowed:
     self.assertEqual(result['cases'][n],{'state':'FAILED','stage':stage,'reason':reason});self.assertNotEqual(result['result'],'PASS')
     partial=m.diagnose(raw.removesuffix(bundle({'class':k,'test':n},-2)),len(m.SEQUENCES[k]),k);m.validate_summary(partial,k)
     self.assertEqual(partial['cases'][n]['reason'],reason)
    else:self.assertEqual(result['protocol'],'INVALID')
  # A PDF-only code cannot be accepted at the EPUB generic save stage.
  other='actualEpub3RtlReadEditSaveCopyReopen';ss=m.SEQUENCES[k][other];i=ss.index('FORMAT_SAVE')
  prefix=bundle({'class':k,'test':other},1)+trace(k,other,'BEGIN',ss[0])+''.join(trace(k,other,'STAGE',x) for x in ss[1:i+1])
  for reason in m.PDF_SAVE_REASON_STAGES:
   raw=prefix+trace(k,other,'FAIL','FORMAT_SAVE',reason)+bundle({'class':k,'test':other},-2)
   self.assertEqual(m.diagnose(raw,len(m.SEQUENCES[k]),k)['protocol'],'INVALID')

 def test_pdf_edit_and_native_substeps_required(self):
  k=m.FORMAT;n='actualSupportedPdfPreviewEditVerifySaveCopyReopen';seq=m.SEQUENCES[k][n]
  stages=[x for x in seq if x.startswith(('PDF_EDIT_','PDF_NATIVE_VERIFY_'))]
  self.assertEqual(len(stages),10)
  for stage in stages:
   i=seq.index(stage);raw=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:i+1])+trace(k,n,'FAIL',stage,'UI_NODE_STALE')+bundle({'class':k,'test':n},-2)
   result=m.diagnose(raw,len(m.SEQUENCES[k]),k)
   self.assertEqual(result['result'],'TEST_FAILURE');self.assertEqual(result['passed'],0)
   self.assertEqual(result['cases'][n],{'state':'FAILED','stage':stage,'reason':'UI_NODE_STALE'})
   self.reject(k,full(k).replace(trace(k,n,'STAGE',stage),'',1))
  left=trace(k,n,'STAGE',stages[0]);right=trace(k,n,'STAGE',stages[1])
  self.reject(k,full(k).replace(left+right,right+left,1))
if __name__=='__main__':unittest.main()
