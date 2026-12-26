#!/usr/bin/env python3
"""Constrain native lane to exact Run17, reviewed QA overlay, six recovery and two synthetic-radio source/test changes."""
import hashlib,json,re,sys
from pathlib import Path
BASE='14f786aa7fa445c95ba63d945d87011e37f60717'
BASE_LOCK='c3811710f66e937b3e0c8829f304293f1fe7f64452dc7b07d9534fce0ec06169'
MANIFEST='tools/qa/native-lane-source-preimages.json'
H=re.compile('[0-9a-f]{64}')
# The baseline is the exact independently retrieved original Run17 lock.
# Canonical pins prevent coordinated mutation of manifest and new lock. The
# validator's own source hash is externally anchored by the full review lock.
BASELINE_COMPONENTS_SHA256='3a79c3c06fcfa5b89ef89f1845a0f9f81a67b6c212c9ae6797e6611fe6d384cb'
NATIVE_OVERLAY_SHA256='0e5161e4ebeefc61d9ab48de896370dd61a4afc20571acfd85e875af53ee20d7'
RECOVERY_DELTA={
    'app/src/main/java/org/example/officeshell/MainActivity.kt': {"before":'8073b91aa2c1f72544d32c6ee97ec1a18e18e8d11330716464b5b4ae0d1df25c',"after":'46c982a5066b108cb8febbdef651cc298423205dd01de58969b915ebf34466f9'},
    'app/src/main/java/org/example/officeshell/recovery/NativeRecoveryIndex.kt': {"before":'2ca8012a5f89401695f56cc3e9b17d59c64e951b3bb09fb434cfd7869631b74e',"after":'f4880d0930520dd3256e622e0be68dc485c95e1c69a959a303b9224e8093e61e'},
    'app/src/main/java/org/example/officeshell/recovery/TabSessionManager.kt': {"before":'8e5e7fe9de234a0fae265930994986a7b1aaf5c7932c8a14396d4c66fc49cc4c',"after":'ca265d968bc961925fccef27f8e9bf529e9ba195218f4453dfb14496c01b65be'},
    'app/src/main/java/org/example/officeshell/recovery/V6Recovery.kt': {"before":'37a25753350e6e48f7c85e1713cf774948eb6be1e635d12807902c02af798f75',"after":'fe9a083bb5fab75879063a848d10b3255786474634f74e7026b1cbf9dc8ebebb'},
    'app/src/test/java/org/example/officeshell/recovery/NativeRecoveryIndexTest.kt': {"before":'642d3ca4ef9a745f4a6eb20e2b576e75968ce5bc0cda377fb63f98cdb4647c66',"after":'c1054d85093a836577a3da3cc8838d681549cb1c00355fa456a399e06a4c5e55'},
    'app/src/test/java/org/example/officeshell/recovery/TabSessionManagerTest.kt': {"before":'5e79e78f34b778f3cfc516ef94ac70173929cd32435c9522c7e42300a084f1cc',"after":'160baf61dfe33e7a9d1e31d6078f9fc0d819aa73f4f616cbf1e748a4b1d772ac'},
 }
RADIO_DELTA={
    'tools/qa/synthetic-avd-postboot.py': {"before":'a6f55ea0857688b5a7f06174d458f5a77437302666c4a9e064920764dba0b349',"after":'1158b1df78be490e973491b127860e47c5a5973e61260dc9afc4c5a3c40f1b15'},
    'tools/qa/test-synthetic-avd-postboot.py': {"before":'d40b175088bb2c3f2c4d9d76aae48a030dafaf81f2c066e50f6d1d38ecb53760',"after":'5335a61278942eda77fe8d3fbbf80f3e97acb9ee128b47f5e82efee1dc25d721'},
 }
FIXED_LANE_ADDITIONS={
    '.github/workflows/native-synthetic-qa.yml': 'cb5f576fd7e44a7b1897a17f65fd35c2d146fbf9a6570a48bd3f9f961e2def75',
    'tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json': '08dbf895a173dabcfe8af678192f8048b5190c9fda2fdd450e5024a26cc4ec1c',
    'tools/qa/run-native-public-qa.sh': '9a011e255b112c6e8bfe004a3f98578290885de99e12ab5bf196b9b08535689e',
    'tools/qa/test-native-lane.py': '363bf597f27997bde1bfcaa73d4a016710ed7f0f9116e0d6c2193f731b210838',
    'tools/qa/verify-native-jvm-results.py': '6847f7036312554c3e329c9417adf4d53b38ac5ff5090b015c3d173b8d72634e',
    'tools/qa/verify-native-runner-assets.py': 'bd3d69143ecffd241278b41d18c3a171c854e90b1d5c435eb452799c141e5f59',
 }
VALIDATOR='tools/qa/verify-native-lane-source.py'
def canonical_hash(value):
    return hashlib.sha256(json.dumps(value,sort_keys=True,separators=(',',':')).encode()).hexdigest()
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
    need(type(m) is dict and set(m)=={'base','base_lock_sha256','baseline_source_sha256','baseline_tools','baseline_outputs','native_overlay','reviewed_recovery_delta','reviewed_radio_delta','lane_additions','self_path'})
    need(m['base']==BASE and m['base_lock_sha256']==BASE_LOCK and m['self_path']==MANIFEST)
    need(canonical_hash({k:m[k] for k in ('baseline_source_sha256','baseline_tools','baseline_outputs')})==BASELINE_COMPONENTS_SHA256)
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
    need(canonical_hash(overlay)==NATIVE_OVERLAY_SHA256)
    for path,entry in overlay.items():
        need(path_ok(path) and type(entry) is dict and set(entry)=={'before','after'} and entry['before']==old.get(path) and isinstance(entry['after'],str) and H.fullmatch(entry['after']))
        need(path.startswith(('qa/standard-junit/','tools/qa/','host-test/')) and path!='tools/qa/run-public-qa.sh')
        expected[path]=entry['after']
    # These exact six independently reviewed source/test files are the only
    # authorized production-tree exception. Their preimages are Run17, not
    # a mutable prior manifest. No new app path or arbitrary digest accepted.
    recovery=m['reviewed_recovery_delta'];need(type(recovery) is dict and recovery==RECOVERY_DELTA)
    for path,entry in recovery.items():
        need(path in old and path not in overlay and entry['before']==old[path] and H.fullmatch(entry['after']))
        expected[path]=entry['after']
    # The exact two source/test pairs are an isolated synthetic-emulator
    # startup correction. Run17 remains unchanged in the baseline map, and
    # no unrelated tool, app, integrated runner or workflow can use this delta.
    radio=m['reviewed_radio_delta'];need(type(radio) is dict and radio==RADIO_DELTA)
    for path,entry in radio.items():
        need(path in old and path not in overlay and path not in recovery and entry['before']==old[path] and H.fullmatch(entry['after']))
        expected[path]=entry['after']
    delta=m['lane_additions'];digestmap(delta);need(not set(delta)&set(expected) and MANIFEST not in expected and MANIFEST not in delta)
    need(set(delta)==set(FIXED_LANE_ADDITIONS)|{VALIDATOR})
    need(all(delta[k]==v for k,v in FIXED_LANE_ADDITIONS.items()))
    expected.update(delta)
    actual=lock['source_sha256'];digestmap(actual)
    # Manifest hash itself is anchored by the independently supplied full review-lock digest (preflight).
    # A tracked self-reference would be impossible; all other source paths must match exactly.
    need(set(actual)==set(expected)|{MANIFEST} and all(actual[k]==v for k,v in expected.items()))
    need(actual['tools/qa/run-public-qa.sh']==old['tools/qa/run-public-qa.sh'])
    need(all(actual[k]==(RECOVERY_DELTA[k]['after'] if k in RECOVERY_DELTA else v) for k,v in old.items() if k.startswith(('app/','gradle/','native/','.github/workflows/')) or k in ('build.gradle.kts','settings.gradle.kts','gradle.properties')))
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
