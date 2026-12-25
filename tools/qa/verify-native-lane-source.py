#!/usr/bin/env python3
"""Constrain new reviewed native lane to exact Run17 plus independently reviewed N/F overlay and this lane delta."""
import hashlib,json,re,sys
from pathlib import Path
BASE='14f786aa7fa445c95ba63d945d87011e37f60717'
BASE_LOCK='c3811710f66e937b3e0c8829f304293f1fe7f64452dc7b07d9534fce0ec06169'
MANIFEST='tools/qa/native-lane-source-preimages.json'
H=re.compile('[0-9a-f]{64}')
def need(ok):
    if not ok:raise ValueError('Native source-only lane gate refused')
def read_json(p,maxsize):
    need(p.is_file() and not p.is_symlink() and 0<p.stat().st_size<=maxsize)
    def strict(pairs):
        out={}
        for k,v in pairs:need(k not in out);out[k]=v
        return out
    return json.loads(p.read_bytes(),object_pairs_hook=strict)
def path_ok(s):return isinstance(s,str) and bool(s) and not s.startswith('/') and '\\' not in s and all(q not in ('','.','..') for q in s.split('/'))
def digestmap(x):need(type(x) is dict and x and all(path_ok(k) and isinstance(v,str) and H.fullmatch(v) for k,v in x.items()))
def validate(lock,m):
    need(type(m) is dict and set(m)=={'base','base_lock_sha256','baseline_source_sha256','baseline_tools','baseline_outputs','native_overlay','lane_additions','self_path'})
    need(m['base']==BASE and m['base_lock_sha256']==BASE_LOCK and m['self_path']==MANIFEST)
    need(lock['tools']==m['baseline_tools'] and lock['outputs']==m['baseline_outputs'])
    old=m['baseline_source_sha256'];digestmap(old);expected=dict(old)
    overlay=m['native_overlay'];need(type(overlay) is dict and set(overlay)=={
        'host-test/FormatIndependentEpubCheck.java',
        'host-test/NativeLaunchProtocolHostTest.java',
        'host-test/NotebookHomePolicyHostTest.java',
        'host-test/NotebookIndependentCheck.java',
        'qa/standard-junit/app/src/main/AndroidManifest.xml',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/ControlProvider.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/DocxSmokeTest.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubPdfUiTest.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/FormatIndependent.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/FormatQaProvider.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/HarnessActivity.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/NotebookIndependent.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/NotebookOutputProvider.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/NotebookUiTest.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaLaunchProtocol.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaNativeLaunch.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaNotebookHomePolicy.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaShellLaunch.java',
        'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaTrace.java',
        'tools/qa/NATIVE-FORMAT-FIXTURE-SHA256.json',
        'tools/qa/generate-epub-pdf-fixtures.py',
        'tools/qa/test-native-followup-parser.py',
        'tools/qa/test-native-format-fixtures.py',
        'tools/qa/verify-epub-pdf-results.py',
        'tools/qa/verify-instrumentation.py',
        'tools/qa/verify-native-format-fixtures.py',
    })
    for path,entry in overlay.items():
        need(path_ok(path) and type(entry) is dict and set(entry)=={'before','after'} and entry['before']==old.get(path) and isinstance(entry['after'],str) and H.fullmatch(entry['after']))
        need(path.startswith(('qa/standard-junit/','tools/qa/','host-test/')) and path!='tools/qa/run-public-qa.sh')
        expected[path]=entry['after']
    delta=m['lane_additions'];digestmap(delta);need(not set(delta)&set(expected) and MANIFEST not in expected and MANIFEST not in delta)
    need(set(delta)=={'.github/workflows/native-synthetic-qa.yml','tools/qa/run-native-public-qa.sh','tools/qa/verify-native-runner-assets.py','tools/qa/verify-native-lane-source.py','tools/qa/test-native-lane.py'})
    expected.update(delta)
    actual=lock['source_sha256'];digestmap(actual)
    # Manifest hash itself is anchored by the independently supplied full review-lock digest (preflight).
    # A tracked self-reference would be impossible; all other source paths must match exactly.
    need(set(actual)==set(expected)|{MANIFEST} and all(actual[k]==v for k,v in expected.items()))
    need(actual['tools/qa/run-public-qa.sh']==old['tools/qa/run-public-qa.sh'])
    need(all(actual[k]==v for k,v in old.items() if k.startswith(('app/','gradle/','native/','.github/workflows/')) or k in ('build.gradle.kts','settings.gradle.kts','gradle.properties')))
    return True
def verify(root):
    m=read_json(root/MANIFEST,2*1024*1024);lock=read_json(root/'tools/qa/review-lock.json',2*1024*1024);validate(lock,m)
    need(hashlib.sha256((root/MANIFEST).read_bytes()).hexdigest()==lock['source_sha256'][MANIFEST])
    # The existing preflight separately checks every actual tracked byte, lock SHA and source commit.
if __name__=='__main__':
    try:
        need(__debug__ and len(sys.argv)==2);verify(Path(sys.argv[1]))
    except (OSError,ValueError,TypeError,KeyError):sys.exit('Native source-only lane gate refused')
    print('Native source-only lane identity verified')
