#!/usr/bin/env python3
"""Constrain native lane to Run17, exact QA overlay, six recovery, four EPUB save and two radio source/test changes."""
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
NATIVE_OVERLAY_SHA256='fc35eaf9b543b3e18fbad76aa191520eab4d100ccbd034ddaa1cbfa8d5c201a3'
RECOVERY_DELTA={
    'app/src/main/java/org/example/officeshell/MainActivity.kt': {"before":'8073b91aa2c1f72544d32c6ee97ec1a18e18e8d11330716464b5b4ae0d1df25c',"after":'46c982a5066b108cb8febbdef651cc298423205dd01de58969b915ebf34466f9'},
    'app/src/main/java/org/example/officeshell/recovery/NativeRecoveryIndex.kt': {"before":'2ca8012a5f89401695f56cc3e9b17d59c64e951b3bb09fb434cfd7869631b74e',"after":'f4880d0930520dd3256e622e0be68dc485c95e1c69a959a303b9224e8093e61e'},
    'app/src/main/java/org/example/officeshell/recovery/TabSessionManager.kt': {"before":'8e5e7fe9de234a0fae265930994986a7b1aaf5c7932c8a14396d4c66fc49cc4c',"after":'ca265d968bc961925fccef27f8e9bf529e9ba195218f4453dfb14496c01b65be'},
    'app/src/main/java/org/example/officeshell/recovery/V6Recovery.kt': {"before":'37a25753350e6e48f7c85e1713cf774948eb6be1e635d12807902c02af798f75',"after":'fe9a083bb5fab75879063a848d10b3255786474634f74e7026b1cbf9dc8ebebb'},
    'app/src/test/java/org/example/officeshell/recovery/NativeRecoveryIndexTest.kt': {"before":'642d3ca4ef9a745f4a6eb20e2b576e75968ce5bc0cda377fb63f98cdb4647c66',"after":'c1054d85093a836577a3da3cc8838d681549cb1c00355fa456a399e06a4c5e55'},
    'app/src/test/java/org/example/officeshell/recovery/TabSessionManagerTest.kt': {"before":'5e79e78f34b778f3cfc516ef94ac70173929cd32435c9522c7e42300a084f1cc',"after":'160baf61dfe33e7a9d1e31d6078f9fc0d819aa73f4f616cbf1e748a4b1d772ac'},
 }
EPUB_SAVE_DELTA={
    'app/src/main/java/org/example/officeshell/EpubEditor.java': {"before":'004badfab25420b033b990a475f0e0e40bf732d3b2499b9e880f30933ccb454b',"after":'a994912f2fc5f7a70b02ed39c673b0d0917c116929858e82384424c1f299e069'},
    'app/src/main/java/org/example/officeshell/EpubSession.kt': {"before":'4a3d4da54fc12a6b35d99e53664a18b826341cfe0996b7c42a7fd351bed76238',"after":'cf260a76d1bd57859be61ee79609031a024b52be2db9f472ef6a1fd05fa1d105'},
    'app/src/test/java/org/example/officeshell/EpubSessionTest.kt': {"before":'ce259738a7ca60b7e62c5f3353544ff17f7d7d8228e356416e2d03b8062b0fc2',"after":'e7b6af432edb9b0b78461d1293b3ac628697569ff4e258aa3afcb5f01a757e81'},
    'app/src/test/java/org/example/officeshell/recovery/V6RecoveryTest.kt': {"before":'e6757cf8087a36ac662e7dd753175bbd3b89edff06292d8854f1194350848b25',"after":'e8c94d61aadfba80b6deb027f68b2e651d7ea44666466cdb0188c48113695f84'},
 }
RADIO_DELTA={
    'tools/qa/synthetic-avd-postboot.py': {"before":'a6f55ea0857688b5a7f06174d458f5a77437302666c4a9e064920764dba0b349',"after":'1158b1df78be490e973491b127860e47c5a5973e61260dc9afc4c5a3c40f1b15'},
    'tools/qa/test-synthetic-avd-postboot.py': {"before":'d40b175088bb2c3f2c4d9d76aae48a030dafaf81f2c066e50f6d1d38ecb53760',"after":'5335a61278942eda77fe8d3fbbf80f3e97acb9ee128b47f5e82efee1dc25d721'},
 }
FIXED_LANE_ADDITIONS={
    '.github/workflows/native-synthetic-qa.yml': 'cb5f576fd7e44a7b1897a17f65fd35c2d146fbf9a6570a48bd3f9f961e2def75',
    'tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json': '942e8dbf64d913aeacaa86937110821b386374c3e93b4405ffb85ae3cf6293a9',
    'tools/qa/run-native-public-qa.sh': 'b56f2128137b4851434aaf5c06de35c2266810928c9a0cd31ccc2157d485d6fd',
    'tools/qa/test-native-lane.py': '7d49d6614de1c42c68cadd8a49bf83afee691b2639b95ddb6ad42f9f4c6135cd',
    'tools/qa/verify-native-jvm-results.py': 'f2d5274ca25ae651defa98ea4321f6c66be5cb09640a8d304aad2978321d9e95',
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
    need(type(m) is dict and set(m)=={'base','base_lock_sha256','baseline_source_sha256','baseline_tools','baseline_outputs','native_overlay','reviewed_recovery_delta','reviewed_epub_save_delta','reviewed_radio_delta','lane_additions','self_path'})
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
    # The exact six independently reviewed recovery source/test files retain
    # their original Run17 preimages. The separate EPUB save delta below
    # is disjoint, and neither permits a new path or arbitrary digest.
    recovery=m['reviewed_recovery_delta'];need(type(recovery) is dict and recovery==RECOVERY_DELTA)
    for path,entry in recovery.items():
        need(path in old and path not in overlay and entry['before']==old[path] and H.fullmatch(entry['after']))
        expected[path]=entry['after']
    # Exactly four ordinary private EPUB save implementation/test paths;
    # immutable Run17 before/after pins; no OS hooks or unrelated production change.
    save=m['reviewed_epub_save_delta'];need(type(save) is dict and save==EPUB_SAVE_DELTA)
    for path,entry in save.items():
        need(path in old and path not in overlay and path not in recovery and entry['before']==old[path] and H.fullmatch(entry['after']))
        expected[path]=entry['after']
    # The exact two source/test pairs are an isolated synthetic-emulator
    # startup correction. Run17 remains unchanged in the baseline map, and
    # no unrelated tool, app, integrated runner or workflow can use this delta.
    radio=m['reviewed_radio_delta'];need(type(radio) is dict and radio==RADIO_DELTA)
    for path,entry in radio.items():
        need(path in old and path not in overlay and path not in recovery and path not in save and entry['before']==old[path] and H.fullmatch(entry['after']))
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
    product=RECOVERY_DELTA|EPUB_SAVE_DELTA
    need(not set(RECOVERY_DELTA)&set(EPUB_SAVE_DELTA))
    need(all(actual[k]==(product[k]['after'] if k in product else v) for k,v in old.items() if k.startswith(('app/','gradle/','native/','.github/workflows/')) or k in ('build.gradle.kts','settings.gradle.kts','gradle.properties')))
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
