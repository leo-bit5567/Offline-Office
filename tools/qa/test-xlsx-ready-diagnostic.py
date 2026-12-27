#!/usr/bin/env python3
"""Host-only finite diagnostic protocol controls; no device/ADB access."""
import importlib.util,pathlib,re,unittest,copy
HERE=pathlib.Path(__file__).parent
sp=importlib.util.spec_from_file_location('m',HERE/'verify-instrumentation.py');m=importlib.util.module_from_spec(sp);sp.loader.exec_module(m)
K=m.XLSX;N=next(iter(m.SEQUENCES[K]));SEQ=m.SEQUENCES[K][N];KEY=m.XLSX_READY_KEY
W='MESSAGE_LABEL:TIMEOUT:ORIGINAL:ABSENT:READY:ABSENT:UNAVAILABLE:UNAVAILABLE:DISABLED'
def bundle(values,code):return ''.join(f'INSTRUMENTATION_STATUS: {k}={v}\n' for k,v in values.items())+f'INSTRUMENTATION_STATUS_CODE: {code}\n'
def trace(k,n,e,s,r='NONE',extra=None):
    v=dict(office_protocol='OFFICE_QA1',office_group=m.group(k),office_case=n,office_event=e,office_stage=s,office_reason=r)
    if extra is not None:v[KEY]=extra
    return bundle(v,2)
def failure(stage='XLSX_READY',extra=W,k=K,r='XLSX_EDITOR_NOT_READY'):
    n=next(iter(m.SEQUENCES[k]));seq=m.SEQUENCES[k][n];idx=seq.index(stage)
    return bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:idx+1])+trace(k,n,'FAIL',stage,r,extra)+bundle({'class':k,'test':n},-2)+'FAILURES!!!\nINSTRUMENTATION_CODE: -1\n'
def full(k):
    raw=''
    for n,seq in m.SEQUENCES[k].items():raw+=bundle({'class':k,'test':n},1)+trace(k,n,'BEGIN',seq[0])+''.join(trace(k,n,'STAGE',s) for s in seq[1:])+trace(k,n,'PASS',seq[-1])+bundle({'class':k,'test':n},0)
    return raw+f'OK ({len(m.SEQUENCES[k])} tests)\nINSTRUMENTATION_CODE: -1\n'
class Gate(unittest.TestCase):
    def test_old_summaries_unchanged_and_failed_is_not_pass(self):
        for k in m.SEQUENCES:
            s=m.verify(full(k),len(m.SEQUENCES[k]),k);self.assertNotIn(KEY,s);m.validate_summary(s,k)
        old=m.diagnose(failure(extra=None),1,K);new=m.diagnose(failure(),1,K);rest=dict(new);rest.pop(KEY);self.assertEqual(rest,old)
        self.assertEqual(new['passed'],0);self.assertEqual(new['result'],'TEST_FAILURE');self.assertEqual(new['cases'][N]['reason'],'XLSX_EDITOR_NOT_READY');self.assertEqual(new[KEY],W);self.assertIn('message=TIMEOUT',m.public_report(new,K))
        partial=m.diagnose(failure().split('INSTRUMENTATION_STATUS_CODE: -2')[0],1,K);m.validate_summary(partial,K);self.assertNotEqual(partial['result'],'PASS')
        for value in ('GATE_NOW_MATCHES:READY:ORIGINAL:ABSENT:READY:PRESENT:PRESENT:PRESENT:PRESENT','ROOT_ABSENT:HOME_OPEN_ERROR:UNAVAILABLE:UNAVAILABLE:UNAVAILABLE:UNAVAILABLE:UNAVAILABLE:UNAVAILABLE:UNAVAILABLE'):
            report=m.diagnose(failure(extra=value),1,K);m.validate_summary(report,K);self.assertEqual(report['result'],'TEST_FAILURE');self.assertEqual(report['passed'],0)
    def test_exact_phase_timeout_values_failure_only_and_source_mapping(self):
        messages={
            "TIMEOUT_LOADING_MODULE":"The XLSX editor did not finish starting. Retry or open another file. Your original is unchanged.",
            "TIMEOUT_OPENING_DOCUMENT":"The XLSX workbook did not finish opening. Retry or open another file. Your original is unchanged.",
            "TIMEOUT_WAITING_FOR_SURFACE":"The XLSX grid did not become ready in time. Retry or open another file. Your original is unchanged.",
        }
        product=(HERE.parents[1]/'app/src/main/java/org/example/officeshell/WebEditorProtocol.kt').read_text()
        ui=(HERE.parents[1]/'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java').read_text()
        for enum,label in messages.items():
            self.assertIn(('XlsxSurfaceObservation.UNAVAILABLE' if enum=='TIMEOUT_WAITING_FOR_SURFACE' else 'WebEditorPhase.'+enum.removeprefix('TIMEOUT_'))+'->"'+label+'"',product)
            self.assertIn('Map.entry("'+label+'",ReadyMessage.'+enum+')',ui)
            wire=W.replace('TIMEOUT',enum);report=m.diagnose(failure(extra=wire),1,K);m.validate_summary(report,K)
            self.assertEqual(report['passed'],0);self.assertEqual(report['result'],'TEST_FAILURE');self.assertIn('message='+enum,m.public_report(report,K))
            self.assertEqual(m.diagnose(failure('XLSX_REOPEN_READY',extra=wire),1,K)['protocol'],'INVALID')
            raw=full(K).replace(trace(K,N,'PASS','COMPLETE'),trace(K,N,'PASS','COMPLETE',extra=wire),1)
            self.assertEqual(m.diagnose(raw,1,K)['protocol'],'INVALID')
        for forged in ('TIMEOUT_READY','TIMEOUT_FAILED','TIMEOUT_CLOSED','TIMEOUT_LOADING_MODULE extra'):
            self.assertEqual(m.diagnose(failure(extra=W.replace('TIMEOUT',forged)),1,K)['protocol'],'INVALID')
    def test_surface_timeout_values_are_failure_only_and_exact_source_mapped(self):
        messages={
            "TIMEOUT_SURFACE_NO_REPLY":"The XLSX editor did not return a display check in time. Retry or open another file. Your original is unchanged.",
            "TIMEOUT_SURFACE_MISSING_PRIMARY":"The XLSX grid was not found during the last display check. Retry or open another file. Your original is unchanged.",
            "TIMEOUT_SURFACE_ZERO_WIDTH":"The XLSX grid had no width during the last display check. Retry or open another file. Your original is unchanged.",
            "TIMEOUT_SURFACE_ZERO_HEIGHT":"The XLSX grid had no height during the last display check. Retry or open another file. Your original is unchanged.",
            "TIMEOUT_SURFACE_ZERO_BOTH":"The XLSX grid had no display size during the last display check. Retry or open another file. Your original is unchanged.",
            "TIMEOUT_SURFACE_INVALID_REPLY":"The XLSX editor returned an unrecognized display check. Retry or open another file. Your original is unchanged.",
        }
        product=(HERE.parents[1]/'app/src/main/java/org/example/officeshell/WebEditorProtocol.kt').read_text()
        ui=(HERE.parents[1]/'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java').read_text()
        for enum,label in messages.items():
            self.assertIn('XlsxSurfaceObservation.'+enum.removeprefix('TIMEOUT_SURFACE_')+'->'+('xlsxZeroHeightMessage(lastZeroHeightLayout) ?: ' if enum=='TIMEOUT_SURFACE_ZERO_HEIGHT' else '')+'"'+label+'"',product)
            self.assertIn('Map.entry("'+label+'",ReadyMessage.'+enum+')',ui)
            wire=W.replace('TIMEOUT',enum);report=m.diagnose(failure(extra=wire),1,K);m.validate_summary(report,K)
            self.assertEqual(report['passed'],0);self.assertEqual(report['result'],'TEST_FAILURE')
            self.assertIn('message='+enum,m.public_report(report,K))
            self.assertEqual(m.diagnose(failure('XLSX_REOPEN_READY',extra=wire),1,K)['protocol'],'INVALID')
            raw=full(K).replace(trace(K,N,'PASS','COMPLETE'),trace(K,N,'PASS','COMPLETE',extra=wire),1)
            self.assertEqual(m.diagnose(raw,1,K)['protocol'],'INVALID')
        for forged in ('TIMEOUT_SURFACE_READY','TIMEOUT_SURFACE_ZERO_WIDTH extra','TIMEOUT_SURFACE_MISSING_SECONDARY'):
            self.assertEqual(m.diagnose(failure(extra=W.replace('TIMEOUT',forged)),1,K)['protocol'],'INVALID')
    def test_surface_probe_single_schedule_and_original_true_predicate(self):
        root=HERE.parents[1]/'app/src/main/java/org/example/officeshell'
        source=(root/'DocxEditor.kt').read_text();pure=(root/'WebEditorProtocol.kt').read_text()
        body=source.split('private fun probeSurface(){',1)[1].split('fun startDeadline()',1)[0]
        self.assertEqual(body.count('view.evaluateJavascript('),1)
        self.assertEqual(body.count('view.postDelayed({probeSurface()},250)'),1)
        self.assertIn('if(result=="true"&&protocol.surfaceVisible())update(',body)
        self.assertIn('if(!live()||phase!=WebEditorPhase.WAITING_FOR_SURFACE)return@evaluateJavascript',body)
        self.assertIn("""if(kind==OfficeKind.XLSX)XLSX_SURFACE_PROBE else "(function(){const e=document.querySelector('$selector');if(!e)return false;const r=e.getBoundingClientRect();return r.width>0&&r.height>0;})()" """.strip(),body)
        def check_deadlines(text):
            # The original deadline body remains exact for non-XLSX paths.
            deadline=text.split('fun startDeadline()',1)[1].split('fun startXlsxDeadline(',1)[0]
            self.assertEqual(deadline.count('view.postDelayed('),1);self.assertIn('},30_000)}',deadline)
            self.assertEqual(deadline.count('fail("TIMEOUT",protocol.startupTimeoutMessage(kind.label))'),1)
            self.assertIn('if(kind==OfficeKind.XLSX)protocol.xlsxZeroHeightLayout()?.let',deadline)
            self.assertEqual(deadline.count('Log.i('),1);self.assertNotIn('postAtTime(',deadline)
            self.assertIn('if(live()&&!ready&&phase!=WebEditorPhase.FAILED){',deadline)
            # XLSX alone owns one absolute main-looper deadline before either pre-draw.
            xlsx=text.split('fun startXlsxDeadline(',1)[1].split('fun startDocxDeadline(',1)[0]
            self.assertIn('check(kind==OfficeKind.XLSX&&xlsxDeadline==null)',xlsx)
            self.assertIn('val task=Runnable{if(live()&&!ready&&phase!=WebEditorPhase.FAILED){',xlsx)
            self.assertEqual(xlsx.count('onTimeout()'),1)
            self.assertEqual(xlsx.count('protocol.xlsxZeroHeightLayout()?.let'),1)
            self.assertEqual(xlsx.count('Log.i('),1)
            self.assertEqual(xlsx.count('fail("TIMEOUT",protocol.startupTimeoutMessage(kind.label))'),1)
            self.assertEqual(xlsx.count('postAtTime('),1);self.assertEqual(text.count('postAtTime('),2)
            self.assertIn('private val xlsxHandler=if(kind==OfficeKind.XLSX)Handler(Looper.getMainLooper()) else null',text)
            self.assertIn('xlsxDeadline=task;checkNotNull(xlsxHandler).postAtTime(task,startedAt+30_000L)',xlsx)
            self.assertNotIn('postDelayed(',xlsx);self.assertNotIn('evaluateJavascript(',xlsx)
            self.assertEqual(text.count('controller.startDeadline('),1)
            self.assertIn('if(measuredHost==null){controller.startDeadline();web.post{if(controller.live())web.loadUrl(session.kind.indexUrl)}}',text)
            self.assertEqual(text.count('controller.startXlsxDeadline('),1)
            self.assertIn('if(xlsxHost!=null){\n                val startedAt=SystemClock.uptimeMillis()\n                controller.startXlsxDeadline(startedAt){xlsxHost.cancelPendingStart()}\n                xlsxHost.arm(startedAt,',text)
            docx=text.split('fun startDocxDeadline(',1)[1].split('fun requestSave()',1)[0]
            self.assertIn('check(kind==OfficeKind.DOCX&&docxDeadline==null)',docx)
            self.assertEqual(docx.count('postAtTime('),1)
            self.assertIn('checkNotNull(docxHandler).postAtTime(task,startedAt+30_000L)',docx)
            self.assertEqual(docx.count('onTimeout()'),1)
            self.assertEqual(docx.count('fail("TIMEOUT",protocol.startupTimeoutMessage(kind.label))'),1)
            self.assertNotIn('postDelayed(',docx);self.assertNotIn('evaluateJavascript(',docx)
            self.assertEqual(text.count('controller.startDocxDeadline('),1)
            self.assertIn('controller.startDocxDeadline(startedAt){docxHost.cancelPendingStart()}',text)
            self.assertIn('docxHost.arm(startedAt,',text)
            self.assertIn('val measuredHost=xlsxHost?:docxHost',text)
            self.assertIn('factory={measuredHost}',text)
            self.assertIn('docxDeadline?.let{docxHandler?.removeCallbacks(it)};docxDeadline=null;',text)
            self.assertEqual(text.count('xlsxDeadline=task'),1)
            self.assertEqual(text.count('xlsxDeadline=null'),1)
            close=text.split('fun close(){',1)[1].split('fun live()',1)[0]
            self.assertIn('xlsxDeadline?.let{xlsxHandler?.removeCallbacks(it)};xlsxDeadline=null;',close)
        check_deadlines(source)
        for original,replacement in (
            ('},30_000)}','},30_001)}'),
            ('postAtTime(task,startedAt+30_000L)','postAtTime(task,startedAt+30_001L)'),
            ('xlsxDeadline=task;','xlsxDeadline=null;xlsxDeadline=task;'),
            ('controller.startXlsxDeadline(startedAt){xlsxHost.cancelPendingStart()}','controller.startXlsxDeadline(startedAt){xlsxHost.cancelPendingStart()}\n                controller.startXlsxDeadline(startedAt){}'),
            ('if(measuredHost==null){controller.startDeadline();','if(measuredHost!=null){controller.startDeadline();'),
            ('onTimeout()\n            protocol.xlsxZeroHeightLayout()', 'onTimeout()\n            onTimeout()\n            protocol.xlsxZeroHeightLayout()'),
            ('onTimeout()\n            protocol.xlsxZeroHeightLayout()', 'onTimeout()\n            Log.i(TAG,"duplicate")\n            protocol.xlsxZeroHeightLayout()'),
            ('postAtTime(task,startedAt+30_000L)', 'postAtTime(task,startedAt+30_000L);xlsxHandler.postAtTime(task,startedAt+30_000L)'),
        ):
            self.assertIn(original,source)
            with self.subTest(mutation=original),self.assertRaises(AssertionError):
                check_deadlines(source.replace(original,replacement,1))
        js=pure.split('internal const val XLSX_SURFACE_PROBE = "',1)[1].split('"',1)[0]
        self.assertEqual(js.count("document.querySelector('.sheetedit-grid')"),1)
        self.assertEqual(js.count('e.getBoundingClientRect()'),1)
        self.assertEqual(js.count('n.getBoundingClientRect()'),1)
        self.assertIn("if(r.height===0){try{const band=e.parentElement",js)
        self.assertIn('if(r.width>0&&r.height>0)return true;',js)
        for forbidden in ('querySelectorAll','setTimeout','requestAnimationFrame','scroll','innerText','textContent'):
            self.assertNotIn(forbidden,js)
    def test_zero_height_layout_visible_classes_failure_only(self):
        product=(HERE.parents[1]/'app/src/main/java/org/example/officeshell/WebEditorProtocol.kt').read_text()
        ui=(HERE.parents[1]/'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java').read_text()
        labels={
            'NATIVE':'Android editor reported a zero height',
            'VIEWPORT':'editor viewport had no height',
            'SHORT':'editor had a very short display and no grid height',
            'DOCUMENT':'document display had no height',
            'MOUNT':'editor workspace had no height',
            'WRAPPER':'spreadsheet container had no height',
            'AREA':'grid area had no height',
            'COLUMN':'spreadsheet column area had no height'}
        for suffix,label in labels.items():
            enum='TIMEOUT_SURFACE_ZERO_HEIGHT_'+suffix
            message='The XLSX '+label+' during the last display check. Retry or open another file. Your original is unchanged.'
            self.assertIn('"'+message+'"',product);self.assertIn('Map.entry("'+message+'",ReadyMessage.'+enum+')',ui)
            wire=W.replace('TIMEOUT',enum);report=m.diagnose(failure(extra=wire),1,K);m.validate_summary(report,K)
            self.assertEqual(report['passed'],0);self.assertEqual(report['result'],'TEST_FAILURE')
            self.assertIn('message='+enum,m.public_report(report,K))
            self.assertEqual(m.diagnose(failure('XLSX_REOPEN_READY',extra=wire),1,K)['protocol'],'INVALID')
            raw=full(K).replace(trace(K,N,'PASS','COMPLETE'),trace(K,N,'PASS','COMPLETE',extra=wire),1)
            self.assertEqual(m.diagnose(raw,1,K)['protocol'],'INVALID')
        for forged in ('TIMEOUT_SURFACE_ZERO_HEIGHT_RAW','TIMEOUT_SURFACE_ZERO_HEIGHT_AREA extra','TIMEOUT_SURFACE_ZERO_HEIGHT_PASS'):
            self.assertEqual(m.diagnose(failure(extra=W.replace('TIMEOUT',forged)),1,K)['protocol'],'INVALID')
    def test_invalid_payloads_and_wrong_stages(self):
        for payload in ('',W+':EXTRA',W.replace('TIMEOUT','private message'),W.replace('MESSAGE_LABEL','ROOT_ABSENT'),W.replace('ABSENT:UNAVAILABLE:UNAVAILABLE','ABSENT:PRESENT:PRESENT'),W.replace('TIMEOUT','abc 123'),W.replace('ORIGINAL:ABSENT','ORIGINAL:PRESENT'),W.replace('ABSENT:UNAVAILABLE:UNAVAILABLE','DISABLED:UNAVAILABLE:UNAVAILABLE'),W.removesuffix('DISABLED')+'NOT_SELECTED',W+'\nINSTRUMENTATION_STATUS: office_xlsx_ready_witness='+W):
            report=m.diagnose(failure(extra=payload),1,K);self.assertEqual(report['protocol'],'INVALID');self.assertNotIn(KEY,report)
        for stage,reason in (('XLSX_REOPEN_READY','XLSX_EDITOR_NOT_READY'),('XLSX_ORIGINAL_TOTAL','XLSX_EDITOR_NOT_READY'),('XLSX_READY','UNEXPECTED_FAILURE')):
            report=m.diagnose(failure(stage,extra=W,r=reason),1,K);self.assertEqual(report['protocol'],'INVALID')
        for k in (m.DOCX,m.SAF,m.NOTEBOOK,m.FORMAT):
            n=next(iter(m.SEQUENCES[k]));stage=m.SEQUENCES[k][n][0];report=m.diagnose(failure(stage,extra=W,k=k,r='UNEXPECTED_FAILURE'),len(m.SEQUENCES[k]),k);self.assertEqual(report['protocol'],'INVALID')
        for event,stage in (('STAGE','XLSX_READY'),('PASS','COMPLETE')):
            raw=full(K).replace(trace(K,N,event,stage),trace(K,N,event,stage,extra=W),1);s=m.diagnose(raw,1,K);self.assertEqual(s['protocol'],'INVALID');self.assertNotIn(KEY,s)
    def test_summary_mutation_does_not_expand_scope(self):
        old=m.diagnose(failure(),1,K)
        for key,value in (('result','PASS'),('protocol','INVALID'),(KEY,'arbitrary raw string')):
            bad=dict(old);bad[key]=value
            with self.assertRaises(AssertionError):m.validate_summary(bad,K)
        for k in (m.DOCX,m.SAF,m.NOTEBOOK,m.FORMAT):
            bad=m.verify(full(k),len(m.SEQUENCES[k]),k);bad[KEY]=W
            with self.assertRaises(AssertionError):m.validate_summary(bad,k)
    def test_exact_java_enum_and_optional_scope(self):
        path=HERE.parents[1]/'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java';text=path.read_text()
        for name,domain in [('ReadyBlocker',m.XLSX_READY_BLOCKERS),('ReadyMessage',m.XLSX_READY_MESSAGES),('ReadySaveState',m.XLSX_READY_STATES),('ReadyProgress',m.XLSX_READY_PROGRESS),('ReadyRecovery',m.XLSX_READY_RECOVERY),('ReadyProjection',m.XLSX_READY_PROJECTIONS)]:
            self.assertEqual(set(re.findall(r'\b[A-Z][A-Z_]+\b',text.split('enum '+name+' {',1)[1].split('}',1)[0])),domain)
        self.assertEqual(text.count('captureTerminalReadyFailure()'),2);self.assertIn('trace.xlsxReadyWitness(captureTerminalReadyFailure());',text);self.assertIn('throw refusal;',text)
        self.assertIn('call.get(5,TimeUnit.SECONDS)',text)
        diagnostic=text.split('// Terminal, diagnostic-only observation.',1)[1].split('private long recoveryBaseline(',1)[0]
        for token in ('performAction(','.click(','.setText(','pressKeyCode(','executeShellCommand(','nativeAwait(','nativeAction(','axAcquire(','scroll('):self.assertNotIn(token,diagnostic)
if __name__=='__main__':unittest.main()
