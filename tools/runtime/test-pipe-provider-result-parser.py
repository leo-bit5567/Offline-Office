import runpy
from pathlib import Path
m=runpy.run_path(str(Path(__file__).with_name('pipe-provider-device-acceptance.py')))
f=m['passed'];cls=m['TEST_CLASS'];method=m['METHODS'][0]
complete=f'''INSTRUMENTATION_STATUS: class={cls}
INSTRUMENTATION_STATUS: test={method}
INSTRUMENTATION_STATUS_CODE: 1
INSTRUMENTATION_STATUS: class={cls}
INSTRUMENTATION_STATUS: test={method}
INSTRUMENTATION_STATUS_CODE: 0
INSTRUMENTATION_RESULT: stream=
OK (1 test)
INSTRUMENTATION_CODE: -1
'''
assert f(complete,method,0)
for text,code in [(complete,1),(complete.replace('CODE: 0','CODE: -2'),0),(complete.replace('OK (1 test)','OK (2 tests)'),0),(complete.replace(method,'wrongMethod'),0),(complete+'\nFAILURES!!!',0),(complete.replace('INSTRUMENTATION_CODE: -1',''),0),(complete.replace('INSTRUMENTATION_STATUS_CODE: 1',''),0),(complete+'\nINSTRUMENTATION_CODE: -1',0),(complete+'\nshortMsg=crash',0),('OK (1 test)\nINSTRUMENTATION_CODE: -1',0)]:
 assert not f(text,method,code)
print('11/11 host instrumentation-result parser controls passed (not device execution)')
