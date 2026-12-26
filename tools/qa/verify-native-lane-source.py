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
XLSX_QA_DELTA={
    'qa/standard-junit/app/src/main/AndroidManifest.xml': {"before":'ead07b92aa6948d4203d4e864800df5bcf2e82437216be7f019a4e4f03044e2a',"after":'07cb29e507e0d4176fedd1af6613018e2a6a7409caafd5256920e43727084eb0'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/ControlProvider.java': {"before":'246050ae5bbfb2475ec06452f20dd1c3f9bf841c35f768657dfbc9ebaba32fa7',"after":'82ff6d0878cdb8962da11ecf3b8897e5e46346a5de01ad62f91934bf345db9e7'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/HarnessActivity.java': {"before":'faeeea4779b6c0056b9a953c881a6b44e90c770bcdc207d48d79ffdb2ca69b55',"after":'ef9611db6457f210d6ea49d597216477b0b9f2870a8fe9a1003651ad776c6ade'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaLaunchProtocol.java': {"before":'d76d268363dde007eed0a854bbb5c01bada287d25406c2fe482e5fc5efd0e5ac',"after":'91bc117c001e1c726c2df9cc9b21dce5512da514ccd1ab7d90f00c3a251518ea'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaNativeLaunch.java': {"before":'1ed0310285ea4d131f3a77ab1c88f98212101547d6d8cc444dbfef7b679094e7',"after":'9fba27486c882630fc7fb4c7047cd905557e909de1a63875dc69eb4abe05e5db'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaShellLaunch.java': {"before":'9a24eeb49145e595bcac1e889cae7990f9f4a2b9145b15f614e3a1238fd649cd',"after":'235cee4324eacf9c7c6fe050973b04cf5ba8001faf51db7c3c0472a4b3660fa6'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaTrace.java': {"before":'3e7ff4de8a25200c7910da64388c8b98045750698825090110ac9b8ec46e53d1',"after":'203ca9f0f9156a21e1c243de81bc4a8be5d559697e84aa6542a724732647803f'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxIndependent.java': {"before":None,"after":'fdf2da7b09d583f025076ba12291eb7cc2648107e16e5f3be2865324d6cbc1d3'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxQaProvider.java': {"before":None,"after":'81a0410f4cff6b1b06c5fad2bb7fce18545ff872ec4d3a2e9f77d301e145b361'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java': {"before":None,"after":'38cb561b7041c14a2513de77c7ab4ca983f37f307a912f4aa7360cdcf399145b'},
    'tools/qa/prepare-xlsx-fixture.py': {"before":None,"after":'1ee44b06f622bfb2e91e34d6987ecca1ccff6819b2747ada8186d56d8cf9bdfc'},
    'tools/qa/test-xlsx-primary.py': {"before":None,"after":'69cd1a86f029fba2a166b2b58bd80124cbb14cabc0f1e63dad89441f27a9b4d5'},
    'tools/qa/verify-instrumentation.py': {"before":'6c6f99d63db87c82f90d51a66a4b92e1fad5e1695589e0861b203f1a05d2cf6b',"after":'49c3da381db7a72e30540263750d15bb9b3aa41a44224217cb00f2dec59f673c'},
    'tools/qa/verify-xlsx-results.py': {"before":None,"after":'d301cf5e646bbdd0d04c02f5af411701129ee608723ab94b921a5d92acf5cd56'},
 }
XLSX_READY_DIAGNOSTIC_DELTA={
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaTrace.java': {"before":'203ca9f0f9156a21e1c243de81bc4a8be5d559697e84aa6542a724732647803f',"after":'87117fdcd134d07ca75b53725ed7e79f999962f296a35c1a2e8b4c05bf1294cf'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java': {"before":'38cb561b7041c14a2513de77c7ab4ca983f37f307a912f4aa7360cdcf399145b',"after":'d33169f042a0804244f2185da8ed02dcc73726f6a9ab95df253ab8ea87dfe279'},
    'tools/qa/test-xlsx-ready-diagnostic.py': {"before":None,"after":'2c8c7a35cc39f7a0c2477a69799067b724299d3fb87962fed23b1ac6e63beb59'},
    'tools/qa/verify-instrumentation.py': {"before":'49c3da381db7a72e30540263750d15bb9b3aa41a44224217cb00f2dec59f673c',"after":'5e461bebdff25f3305fbee750c05e58fc5841ef2a156f1e8cb0d1437bf38d153'},
 }
XLSX_READY_BREADCRUMB_DELTA={
    'tools/qa/capture-xlsx-ready-breadcrumb.py': {"before":None,"after":'93c48d4aa94ce737c7d2cf145322a06a6108689c38d5c405f3696f3066db99c0'},
    'tools/qa/run-native-public-qa.sh': {"before":'b99e47379752d3f7d78ba5c2eca3f5ad5ea7ff78e3f1ec16b6e507b6369c2404',"after":'d0fadc32e5f518f177915d7c281f8cfaf817e05053d5d9ef05e53b15fd1fe486'},
    'tools/qa/test-xlsx-ready-breadcrumb.py': {"before":None,"after":'a5f8e807ad87271f9b0cb7761a4d4a423b80303c9c726d5776e0dbadf3ab57d5'},
 }
XLSX_PHASE_TIMEOUT_DELTA={
    'app/src/main/java/org/example/officeshell/DocxEditor.kt': {"before": "0a8d2418808ef60292fb2ce928be1b9fab7062372ce5b4a36bca07f96e4d8117", "after": "65b63fedec5eff06dc54b3547da40cea957acb2ef369fabc9fc8c3abe20d11e5"},
    'app/src/main/java/org/example/officeshell/WebEditorProtocol.kt': {"before": "8cfa3821f8ee390dc4819f3751d466c48e005cea18009542a93bb284949a649f", "after": "c221212f3645113e19b29a50b20ddb49fd97bc8b3fcc738a1cec1779f0af7008"},
    'app/src/test/java/org/example/officeshell/WebEditorProtocolTest.kt': {"before": "891e6090a846d33379928325ba5e6652eab9cfa6b24e18fad92568c98a77b7d4", "after": "e34c60a63cee5a8a0d57cb960c8ea15bed369f1c88055287c9b9b2d91f520f9f"},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java': {"before": "d33169f042a0804244f2185da8ed02dcc73726f6a9ab95df253ab8ea87dfe279", "after": "7e2b5b868fc9c0e3f4a3cab2a115ae03200ed01af4ac3d5803ba8c49d943e561"},
    'tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json': {"before": "942e8dbf64d913aeacaa86937110821b386374c3e93b4405ffb85ae3cf6293a9", "after": "d5329d61e15ae5bfb87444faaccec76fd8266e350cf8385bd13b6941e322867f"},
    'tools/qa/run-native-public-qa.sh': {"before": "d0fadc32e5f518f177915d7c281f8cfaf817e05053d5d9ef05e53b15fd1fe486", "after": "81110c7c565e2f61b403a9a0fdc0e8edba1a58a4b1f7b6daf58c295dec26d11a"},
    'tools/qa/test-native-lane.py': {"before": "aca4c4a9701526684a50a09d89d78eb2dc771d634fb935b997df8d976384c491", "after": "df6089c1ad27f14b523008542b8272f5810a60b02f895b86ffd6815cef19f637"},
    'tools/qa/test-xlsx-lane.py': {"before": "213e6b50bc3577eed5affd4682175788bbeeb511c4be11abb7440bce615f3d53", "after": "980cc39b2a24b6ed312f6b522c21a5c7c89ffa4ecf97021d8443bc2e3ff8be06"},
    'tools/qa/test-xlsx-ready-diagnostic.py': {"before": "2c8c7a35cc39f7a0c2477a69799067b724299d3fb87962fed23b1ac6e63beb59", "after": "c585f69a365713c69deacfd649e225be262ece5c82fd7ef92b212882a379946f"},
    'tools/qa/verify-instrumentation.py': {"before": "5e461bebdff25f3305fbee750c05e58fc5841ef2a156f1e8cb0d1437bf38d153", "after": "90ce0fe1e0c571cf7abceff4a2aec1246d323b5380e13c263a1af301d1bff656"},
    'tools/qa/verify-native-jvm-results.py': {"before": "f2d5274ca25ae651defa98ea4321f6c66be5cb09640a8d304aad2978321d9e95", "after": "57f2aa1911f17c3b1b37f410d1fafe3b914fa68c084acb71f26cf5b21161a174"},
 }
XLSX_SURFACE_OBSERVATION_DELTA={
    'app/src/main/java/org/example/officeshell/DocxEditor.kt': {'before': '65b63fedec5eff06dc54b3547da40cea957acb2ef369fabc9fc8c3abe20d11e5', 'after': '0f57337a8f6893c4285072bee749bcea92c3b6f3d80d8b44dd28c242c542754e'},
    'app/src/main/java/org/example/officeshell/WebEditorProtocol.kt': {'before': 'c221212f3645113e19b29a50b20ddb49fd97bc8b3fcc738a1cec1779f0af7008', 'after': 'b418e2aa59b9625082d0eff64567d1844e01dc423c2f9d64da86e24ba5d08195'},
    'app/src/test/java/org/example/officeshell/WebEditorProtocolTest.kt': {'before': 'e34c60a63cee5a8a0d57cb960c8ea15bed369f1c88055287c9b9b2d91f520f9f', 'after': '8752b3abf2e7a9d8904f89665eeacc9310ef0d49bf03c527c5b90d988726e85b'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java': {'before': '7e2b5b868fc9c0e3f4a3cab2a115ae03200ed01af4ac3d5803ba8c49d943e561', 'after': '35715da75f4ee7207a1b7ec9d86517c57c430c2385f883f0f58eb3237fa3360e'},
    'tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json': {'before': 'd5329d61e15ae5bfb87444faaccec76fd8266e350cf8385bd13b6941e322867f', 'after': '376bb146a0bc0fbadecec9e86415927d3aba221de079b7628da707a662b229fc'},
    'tools/qa/run-native-public-qa.sh': {'before': '81110c7c565e2f61b403a9a0fdc0e8edba1a58a4b1f7b6daf58c295dec26d11a', 'after': 'fe463521cd7777d22a48070b5190418d064867a3b60250fdfe3dab913e2463d1'},
    'tools/qa/test-native-lane.py': {'before': 'df6089c1ad27f14b523008542b8272f5810a60b02f895b86ffd6815cef19f637', 'after': '76a98a4924bd04a1885f8532b30f6667fe7226edf050d4b74d9644d08be61f02'},
    'tools/qa/test-xlsx-lane.py': {'before': '980cc39b2a24b6ed312f6b522c21a5c7c89ffa4ecf97021d8443bc2e3ff8be06', 'after': 'bb49cfad541e67ad717eca9d7b398192643889367742cd71e5cd0ab880f794d6'},
    'tools/qa/test-xlsx-ready-diagnostic.py': {'before': 'c585f69a365713c69deacfd649e225be262ece5c82fd7ef92b212882a379946f', 'after': 'c53241a6e0a9da7243828ead9d08e5477732468cc0d45a3d5cd598e1421128c1'},
    'tools/qa/verify-instrumentation.py': {'before': '90ce0fe1e0c571cf7abceff4a2aec1246d323b5380e13c263a1af301d1bff656', 'after': '19aa610326587bca18838fd70806bc08435df1cc3cab695b38f0104a9e4e9680'},
    'tools/qa/verify-native-jvm-results.py': {'before': '57f2aa1911f17c3b1b37f410d1fafe3b914fa68c084acb71f26cf5b21161a174', 'after': 'aa16c9c30b25b9654860f9eeeec5a0d98227de7bd81f4fd5de3f70693cd5e933'},
 }
XLSX_SHORT_HEIGHT_DELTA={
    'tools/web-assets/candidate/ASSET-SHA256SUMS': {'after': 'c29835551951644cff77d71ac47ebe4d2d2b4112ef1491b3b1babebac67eea29', 'before': '0b0f40975ae1dad4b9d1dda7e0f2e10391ae07a3860d3dacd2c710691e7615f0'},
    'tools/web-assets/candidate/README.md': {'after': 'cd0bf383a284e085306a3d20303afba42e4bf570b935d295ae0bee2ccf6efea3', 'before': 'b0a5c65875099f9c184823b739ebb2b78fb225a2ba6d1d05388a51dc50958a39'},
    'tools/web-assets/candidate/SOURCE-MANIFEST.json': {'after': '91c274609a97ae891300958fd931d796f274a5e788f1c6c6fbde818c788f423c', 'before': '7bbc161c3ed3f86578f35a5dd287b6d6654ce6bac89ce046c48d59802e9649ad'},
    'tools/web-assets/candidate/build-candidate.sh': {'after': '5baa3a3dfe6f21e5e294fd3631ff10a000d80bbf4f3c0c8df8704b900028dff1', 'before': '6fd773a96046ac2ea121de8c73b4a88933be7a99d80699ac6e5cefe68cd48325'},
    'tools/web-assets/candidate/sheet-short-height.css': {'after': '1a7ba4a26a84a4f30517d5615e47669d94303e9bea6fd817918df3ae3e77f879', 'before': None},
 }
XLSX_ZERO_HEIGHT_LAYOUT_DELTA={
    'app/src/main/java/org/example/officeshell/DocxEditor.kt': {'before': '0f57337a8f6893c4285072bee749bcea92c3b6f3d80d8b44dd28c242c542754e', 'after': '07559155a5ae36b4e95c22c72b4f1416646a95a968ad2834933a29ba734475c4'},
    'app/src/main/java/org/example/officeshell/WebEditorProtocol.kt': {'before': 'b418e2aa59b9625082d0eff64567d1844e01dc423c2f9d64da86e24ba5d08195', 'after': '050b7221a178e42eec4d57d998d874d28bc4d7588015664f92d4054bc9e19dff'},
    'app/src/test/java/org/example/officeshell/WebEditorProtocolTest.kt': {'before': '8752b3abf2e7a9d8904f89665eeacc9310ef0d49bf03c527c5b90d988726e85b', 'after': '19eea70e3c02e5cb9bde7d6fa2c96b8d10185c90cbd986e3e76e4a3185307b78'},
    'host-test/XlsxZeroHeightLayoutProbeTest.js': {'before': None, 'after': 'b16cf27a6d3114f7ebf6b174f01e100dc18635a582f3faf6c37fc2dd341c02d4'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxUiTest.java': {'before': '35715da75f4ee7207a1b7ec9d86517c57c430c2385f883f0f58eb3237fa3360e', 'after': '1d6fca13eda899d72b353fd387ef4c673f1d4db7bdd0d7ceef783ba7c0f28845'},
    'tools/qa/capture-xlsx-ready-breadcrumb.py': {'before': '93c48d4aa94ce737c7d2cf145322a06a6108689c38d5c405f3696f3066db99c0', 'after': 'f072c1cfce77bc95783fb369c04fdba7b8daa3842b3036e524ce7e714d6186a4'},
    'tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json': {'before': '376bb146a0bc0fbadecec9e86415927d3aba221de079b7628da707a662b229fc', 'after': 'c89566a45d2d53ba5409b43c09ddd092e4a9e09c7efad1ee66281e1b8f35bf5c'},
    'tools/qa/run-native-public-qa.sh': {'before': 'fe463521cd7777d22a48070b5190418d064867a3b60250fdfe3dab913e2463d1', 'after': '28bb3b1045068c91ebe61d6fe889585dab11de4d0786a1ab32c405cb7e30708e'},
    'tools/qa/test-native-lane.py': {'before': '76a98a4924bd04a1885f8532b30f6667fe7226edf050d4b74d9644d08be61f02', 'after': '00c164b7af84d7e8cb41493b8c0beecf79ad13dd2dc21797dad6dc7edf7377a5'},
    'tools/qa/test-xlsx-lane.py': {'before': 'bb49cfad541e67ad717eca9d7b398192643889367742cd71e5cd0ab880f794d6', 'after': 'db176842a061021f2430010f70e9c9f63f0867e458fac36b30f432971eaa7280'},
    'tools/qa/test-xlsx-ready-breadcrumb.py': {'before': 'a5f8e807ad87271f9b0cb7761a4d4a423b80303c9c726d5776e0dbadf3ab57d5', 'after': '9459443a31af4ce563fac3dc9baec260ab675ab8dcd5885dfba42e482baf3737'},
    'tools/qa/test-xlsx-ready-diagnostic.py': {'before': 'c53241a6e0a9da7243828ead9d08e5477732468cc0d45a3d5cd598e1421128c1', 'after': '01bfe5c9ba63d7df169b1086bd3332abb1a97cf18740d5ced039726857333ac5'},
    'tools/qa/verify-instrumentation.py': {'before': '19aa610326587bca18838fd70806bc08435df1cc3cab695b38f0104a9e4e9680', 'after': '14b9da7164ce3a281e224960ef8cd3ff537f35c4197f0de0f5e4dba17556c3d2'},
    'tools/qa/verify-native-jvm-results.py': {'before': 'aa16c9c30b25b9654860f9eeeec5a0d98227de7bd81f4fd5de3f70693cd5e933', 'after': '80000f89de6c1447c6077111d1a18bc1fb300fa8a2db58370509a982814c4ef9'},
}
XLSX_DOCUMENT_ROOT_DELTA={
    'tools/qa/test-native-lane.py': {'before': '00c164b7af84d7e8cb41493b8c0beecf79ad13dd2dc21797dad6dc7edf7377a5', 'after': 'bbe5d4991804e2bd40908eda83306568809df96c68458ece2244ce971619e298'},
    'tools/web-assets/candidate/ASSET-SHA256SUMS': {'after': '9372ed52a57a09c29a93da2eb2fe9ae4497b835c0f8b06a6a18ebbf63ce26630', 'before': 'c29835551951644cff77d71ac47ebe4d2d2b4112ef1491b3b1babebac67eea29'},
    'tools/web-assets/candidate/README.md': {'after': '5fa75736ba07cfd9f09e6231cd6ddff5cc69b0a78be6fdb08cc4648f71c67948', 'before': 'cd0bf383a284e085306a3d20303afba42e4bf570b935d295ae0bee2ccf6efea3'},
    'tools/web-assets/candidate/SOURCE-MANIFEST.json': {'after': '0fa687444cf11d0dd1c2cb94599ff41de83599110d929b390a63b45ca96161e9', 'before': '91c274609a97ae891300958fd931d796f274a5e788f1c6c6fbde818c788f423c'},
    'tools/web-assets/candidate/build-candidate.sh': {'after': '4166b18c43b3e89f5e9ba96a4b374f67c3562b68103d96d738bee1e188f3bef8', 'before': '5baa3a3dfe6f21e5e294fd3631ff10a000d80bbf4f3c0c8df8704b900028dff1'},
    'tools/web-assets/candidate/sheet-short-height.css': {'after': '594869883801740fb9c145b59791506ed8801b3c079159817c7b86140abb4589', 'before': '1a7ba4a26a84a4f30517d5615e47669d94303e9bea6fd817918df3ae3e77f879'},
}
XLSX_DOCUMENT_ROOT_OUTPUT_DELTA={
    'sheet/assets/index-BtshtH98.css': {'after': 'd3a1e7beb3da09a62fe211159a328264eecc5fbfd16f07374d9edcb470d3d67c', 'before': '325e55e62e4560e79563b1fd9947bc6341f9565f5c9e51cb3371f87c8efdca89'},
}
XLSX_SHORT_HEIGHT_OUTPUT_DELTA={
    'sheet/assets/index-BtshtH98.css': {'after': '325e55e62e4560e79563b1fd9947bc6341f9565f5c9e51cb3371f87c8efdca89', 'before': '73549232f665e8652417442bac4b544489ea4d73614b075a57bd0a14009b8c56'},
 }
SUPPLEMENTAL_PRODUCT_DELTA={
    'app/src/main/java/org/example/officeshell/EpubEditor.java': {'before': 'a994912f2fc5f7a70b02ed39c673b0d0917c116929858e82384424c1f299e069', 'after': 'b6f1ea31e72e72920af3203d53578f58bb9a5a3f1903d85c1f4203f8654a78dd'},
    'app/src/main/java/org/example/officeshell/EpubImageAndroid.kt': {'before': None, 'after': '2daca216a254c1941b9febf19d4209d812d8e4e35a15adae572e266b85e82d09'},
    'app/src/main/java/org/example/officeshell/EpubImagePolicy.kt': {'before': None, 'after': '2320ea6e308629878c8fd8c1c7ccc6363987917e743ae46e396bdeeddddb9727'},
    'app/src/main/java/org/example/officeshell/EpubPanel.kt': {'before': '360131a0299d2619ffa94d956d96ea5bd4218b778c06b14456b92b57b2f3ee0b', 'after': '1f1692fb72d05704e49f4857770e54b9371d843e0d431659d3c19cb4780b106a'},
    'app/src/main/java/org/example/officeshell/EpubPng.java': {'before': None, 'after': '4b39207ad08f3184f62b8f3dcf63ad3977e19527b08b2d0a8161cb6348a04689'},
    'app/src/main/java/org/example/officeshell/EpubSession.kt': {'before': 'cf260a76d1bd57859be61ee79609031a024b52be2db9f472ef6a1fd05fa1d105', 'after': 'c5127cb55a2efded9d154f283b9aba22255a0cdc20c485ef5ef591e618c2fdb1'},
    'app/src/main/java/org/example/officeshell/MainActivity.kt': {'before': '46c982a5066b108cb8febbdef651cc298423205dd01de58969b915ebf34466f9', 'after': 'b2ad252b22a45eb4f3789030bdaefbdd553a71db5b9fe8971d9f8741b649b58a'},
    'app/src/main/java/org/example/officeshell/notebook/Notebook.kt': {'before': '6232b92289876a31d820042d24b583f8266a2d34e21a7108c2616d4c0982f340', 'after': '33acc28003250573aed8cf30674892637b59f2efbcc156138eac6005baf48654'},
    'app/src/main/java/org/example/officeshell/notebook/NotebookGeometry.kt': {'before': None, 'after': '529b2292b49b14f3eb9c0ac9029ae84cf130239ddd3c3ab0ce26c90819908857'},
    'app/src/main/java/org/example/officeshell/notebook/NotebookInkView.kt': {'before': None, 'after': '1b08c6c4dfa8c1b4af19c100be7c731e583b884626db64850dd4de547ac03e66'},
    'app/src/main/java/org/example/officeshell/notebook/NotebookLibraryPanel.kt': {'before': '708d2e6f3937b30958ec04f9a726842d6c126ba7dd388cb1a080a8c467fa0a4f', 'after': '793cc79b21d44d74fbca674e7cf6a3eb89f26148a70de96d9c3ef91eec8c7a27'},
    'app/src/main/java/org/example/officeshell/notebook/NotebookPanel.kt': {'before': '43bab95f0218a011c26a1120b8e5d1d4a7b2e804e7eb0968024e61d5081f16f6', 'after': '26bc0bd6eca94c2f123924e872fbc2756ed7d530df4a991727202c8cffd26dcb'},
    'app/src/test/java/org/example/officeshell/EpubImageUiModelTest.kt': {'before': None, 'after': 'b39ea8171f77f4053adbf9de2a2b3a4fa221ea70a252e445e1d9713619f2dac9'},
    'app/src/test/java/org/example/officeshell/EpubImageUiPolicyTest.kt': {'before': None, 'after': '23b652e8a8ad29f73d438301d131dd3d6b4a66fa45cdf388c1d95826ec78a736'},
    'app/src/test/java/org/example/officeshell/notebook/NotebookGeometryTest.kt': {'before': None, 'after': 'c9581fb8f557100949e05506be0021c3ce90f6eec43086e002ab41f915940c29'},
    'host-test/EPUB-PNG-HOST.md': {'before': None, 'after': '023ba76c3777292861ef0d1b10e482efff3c9ca3254493eb4325b13006d577ad'},
    'host-test/EPUB-PNG-UI-HOST.md': {'before': None, 'after': 'b71fddd0e301ca8a7f2a6bf9253eb8c0a3c84b34e493970f8ca5cc1fe3baf7ea'},
    'host-test/EpubImageUiActualHost.kt': {'before': None, 'after': 'b7301ab48b1a8c3ecccac4693dc2aedfe777c7c453ab86e0d1eb89ce0d6de4d3'},
    'host-test/EpubPngHostCheck.kt': {'before': None, 'after': '8a1ed45a2ffabb8adf87bcfd9e3522494fb3b478e8c8d08f3d376d331e21d932'},
    'host-test/EpubPngHostCheck.py': {'before': None, 'after': '463ae1b9c066b91d6dd2f6ca578f48feda9412acbfc77b6f832bf981c9d79d9c'},
}
SUPPLEMENTAL_QA_DELTA={
    'docs/QA-NOTEBOOK-GEOMETRY-ANDROID.md': {'before': None, 'after': 'e0928d0a47deb384c5cf57d49989590beba2f5c9117b408b12c620daa950afbd'},
    'host-test/EPUB-IMAGE-ANDROID-QA.md': {'before': None, 'after': '2406a07ce8fab676a5b058a36078279384322f67108214cd68aba5b02e1ac222'},
    'host-test/EpubImageAndroidGate.py': {'before': None, 'after': 'b01a37efa3c1a278ce739ef51a5c33e86c610be4c26fd392f9b9abcd6cb04672'},
    'host-test/EpubImageAndroidGateTest.py': {'before': None, 'after': 'c57f0f2602a035a2cd214fd1f179e6c4a19e6542a24d782feb76d847c5322e0d'},
    'host-test/EpubImageAndroidRefusalHost.kt': {'before': None, 'after': '63ab17a55bc651c7061eec3141c8200173094d582cb0c832ca821416d8f23e92'},
    'host-test/EpubImageQaPolicyTest.java': {'before': None, 'after': 'b50157d98cbaebd7440488b9c97285e45cf42a822b0f17cf5800941ed7bea00f'},
    'qa/standard-junit/app/src/main/AndroidManifest.xml': {'before': '07cb29e507e0d4176fedd1af6613018e2a6a7409caafd5256920e43727084eb0', 'after': 'd9385ce2f146527c454e50a5d16b5d6247f95cc16ae938fd1dc1e809c44d7cc6'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageDelivery.java': {'before': None, 'after': 'c5f6df1db810aab7978137a5ec6a4c794528afb2e58dc5f022435c5f84c4aae8'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImagePixelPolicy.java': {'before': None, 'after': 'cb0be82d8be96ad19bd4bd89b2bc999916a2f73a2ef92ddaf0e955408c2885f6'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageQaActivity.java': {'before': None, 'after': '541e8725faae853dc7e5d5151d441a0c978943d66ed12850fbb7520f11b3b91b'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageQaControl.java': {'before': None, 'after': 'b37d35e426e54c3dc8893e00347b9ea65008f99e74a35b93ecd5e86a6e40683c'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageQaLaunch.java': {'before': None, 'after': 'a0c701d0b17369e11b7fe9cba67c9173d9522f44c8b77be505f8244b4ea849df'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageQaPixels.java': {'before': None, 'after': 'de20ae444fcc156e2ba916ef63102e14d9108c8d2413410a579bce7013163d1b'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageQaProvider.java': {'before': None, 'after': 'e0d0a5c787f7b042adbc82b216dffcd563a8b789d0ad41164cd330a88df44bea'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageQaTrace.java': {'before': None, 'after': 'ca13ece7e0494d465a331b070c67aeef6c923bb9630312524bee8948ebb7fadd'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageRootPolicy.java': {'before': None, 'after': 'dad0bdfe480e042c77e339733824c31def8a5ce7aef5caa23aaf6e034232854a'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java': {'before': None, 'after': '77963453f896aea5d6fb1b60f5a1b12e232fedbc22aad6927ab582a350e01816'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/NotebookGeometryIndependent.java': {'before': None, 'after': '14f81613fd22e3dd0f7caaaa5fc01bf6d562b8aeecd46968ed8c948c27e560e0'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/NotebookGeometryUiTest.java': {'before': None, 'after': 'd063c4cf7cc8cc931801a83cdfd07fec6c5a3c3a843530a31f66e8a7c5c2e0e5'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/NotebookUiTest.java': {'before': '68a53e105e49df72d555493a12e317d31eb742ce5a24011eedf2a35aa2651926', 'after': '2f6101926a5c51a95e61e950071ef9c8e5aac60dbc3ec0b2192d12a72876f549'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/QaTrace.java': {'before': '87117fdcd134d07ca75b53725ed7e79f999962f296a35c1a2e8b4c05bf1294cf', 'after': '52a429817c8c034b467e6d8b6dab78cba109e9d9aa1b1c01911e043b620ccfff'},
    'tools/qa/NotebookGeometryIndependentTest.java': {'before': None, 'after': '2eb0495f571fd255daa4d965b84eb8dab41726b43b9c6be4b7ead3d6b304cff5'},
    'tools/qa/test-verify-notebook-geometry.py': {'before': None, 'after': '40dcf7f63846335825bfd05d20b12c34720fe7bc0ab8b49f661aa47fabda072f'},
    'tools/qa/verify-notebook-geometry.py': {'before': None, 'after': '915c865c38587d2be512c938bde8e3d8a9898d56867003294006f7b65c1e3730'},
}
SUPPLEMENTAL_RUNNER_DELTA={
    'tools/qa/fetch-epubcheck-qa.py': {'before': None, 'after': '0dfb9e39632ccb656842c17819c5d27ffc39c99970b4ad845986037a8f37f2fa'},
    'tools/qa/observed/EPUBCHECK-QA-RECEIPT.json': {'before': None, 'after': '3a247b0819f4183b5d0b9cb29077ef4833649ad3c75738268d812e83fb36572f'},
    'tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json': {'before': 'c89566a45d2d53ba5409b43c09ddd092e4a9e09c7efad1ee66281e1b8f35bf5c', 'after': '3ee648b1eac8084f3d3c4e4e2ad05283898139822a6f2a715d6855dd1ce64b96'},
    'tools/qa/run-native-public-qa.sh': {'before': '28bb3b1045068c91ebe61d6fe889585dab11de4d0786a1ab32c405cb7e30708e', 'after': '1e44f617504a2309aa4a9dfab7ee171ff3782cdb565b6520b17349e8c5b83ba7'},
    'tools/qa/test-native-lane.py': {'before': 'bbe5d4991804e2bd40908eda83306568809df96c68458ece2244ce971619e298', 'after': 'e80f7c9e22c0f9eeda4a45def2076c6b4397562b7fcbef0c4569f7d7f88f455a'},
    'tools/qa/test-native-supplemental.py': {'before': None, 'after': 'b49f871ed0bd52276834c53478609db510e3168a9967b89393c3e03e23518649'},
    'tools/qa/test-xlsx-lane.py': {'before': 'db176842a061021f2430010f70e9c9f63f0867e458fac36b30f432971eaa7280', 'after': '951607b81ecb72009895667bdb1127b097b13b3d57b35538a82989461afeca93'},
    'tools/qa/verify-epub-image-instrumentation.py': {'before': None, 'after': 'cb4bd3dbd937c4195ef93be937f3322b63a571da4fcc6ede80a508112dce0b52'},
    'tools/qa/verify-instrumentation.py': {'before': '14b9da7164ce3a281e224960ef8cd3ff537f35c4197f0de0f5e4dba17556c3d2', 'after': '7f1ea70a00c50e8304e0e63a365d4bfbae99fef2e79fcc9d6dfe4079b2bae3b5'},
    'tools/qa/verify-native-jvm-results.py': {'before': '80000f89de6c1447c6077111d1a18bc1fb300fa8a2db58370509a982814c4ef9', 'after': 'b51c22ea426fbda17f9853c73b0be8870efe86e1840aa1f59a007b776a369c37'},
    'tools/qa/verify-native-runner-assets.py': {'before': '05b3b6ad1510b8b78b720b279bfe8a7e3bc01eda321958df5da1e8e44938d972', 'after': 'f4ede52a045b8b61990a51f8d8ecb546470674a6bc87b8c3c54edce21473e748'},
}
SUPPLEMENTAL_WORKFLOW_DELTA={
    '.github/workflows/native-synthetic-qa.yml': {'before': 'a6632c4dc1bc16857c3c2d77d8b7210d44bb5aab52788a6a99cb5f558f3c7ec4', 'after': '4cf2ea47a3578965b8c9238c41cd74afa79cdac4df66ae1f90f7941582c12763'},
}
SUPPLEMENTAL_SEAL_CONTROL_DELTA={
    'tools/qa/test-native-lane.py': {'before': 'e80f7c9e22c0f9eeda4a45def2076c6b4397562b7fcbef0c4569f7d7f88f455a', 'after': '5c3325bc6d94a101fdb4b51c318b8ebbee83e0538eea3c48f6796a2698adec97'},
}
XLSX_STRUCTURAL_PRODUCT_DELTA={
    'app/src/main/java/org/example/officeshell/DocxEditor.kt': {'before': '07559155a5ae36b4e95c22c72b4f1416646a95a968ad2834933a29ba734475c4', 'after': 'e2e246abdcc25ac73be28829664b24b94113f4b7cd9b892e32bd0ff884337abe'},
    'app/src/main/java/org/example/officeshell/XlsxHostStartup.kt': {'before': None, 'after': 'a8d762ed07acb5deb868ea9a2205393871442911756195b14389dbaf5425cf25'},
    'app/src/main/java/org/example/officeshell/XlsxNativeWebHost.kt': {'before': None, 'after': '8ebb18a4f0fac55fa2673679d745a59d781519ae4208c15830e29e77b960b9e7'},
    'app/src/test/java/org/example/officeshell/XlsxHostStartupTest.kt': {'before': None, 'after': '54c235c09f288009e727f45d2078cbdd19c4b96b6b0e06ce4b00e64fd088c974'},
    'tools/qa/test-xlsx-ready-diagnostic.py': {'before': '01bfe5c9ba63d7df169b1086bd3332abb1a97cf18740d5ced039726857333ac5', 'after': '8a761c8262567eb4e887f94392e6336ac1cb4e51ae13f3f66c88c303c580c49d'},
}
XLSX_STRUCTURAL_QA_DELTA={
    'qa/standard-junit/app/src/main/AndroidManifest.xml': {'before': 'd9385ce2f146527c454e50a5d16b5d6247f95cc16ae938fd1dc1e809c44d7cc6', 'after': '5b3c47dab74b88ef0d18a0065a1f84086d5784b6f04b35ca13f0b4c1498bcc41'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxHostControlActivity.java': {'before': None, 'after': 'b139d29e2dcf9c9a05636299416294db375f7d015fea0b2c87239c2a1c07539b'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxHostControlIdentity.java': {'before': None, 'after': 'dcc1c85cd0096d0ddec55c6265d2677baae6b1e38ac5855363d0a918a0cdce51'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxHostControlLaunch.java': {'before': None, 'after': 'e892f3bb83833b698ccc1a14271099ef127e697a955e2bfe4eda0dff9d9ccc06'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxHostControlTest.java': {'before': None, 'after': 'bf346e34e0ce7637b8e6ccd41ce620265a07da699486fdaa60b96be96830994e'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxHostControlTrace.java': {'before': None, 'after': '175e46825555f45429444c049c915a8bcb42cb56059f061884ca21bc342214fe'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/XlsxStructuralSuite.java': {'before': None, 'after': 'caa3296861d24a2f3ab7079e857c5c3c02d6a17935ec9f0b81dbd218f4cf8279'},
    'tools/qa/XlsxHostControlPolicyTest.java': {'before': None, 'after': 'd063c816805548ef475aacc09e0290a78e46a214c92ed9de6762e7c7c3aaa733'},
}
XLSX_STRUCTURAL_RUNNER_DELTA={
    'tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json': {'before': '3ee648b1eac8084f3d3c4e4e2ad05283898139822a6f2a715d6855dd1ce64b96', 'after': '557117602af8d9a39b610c5f0868036828432a126b1b73f2ea4f9168adfecdb9'},
    'tools/qa/run-native-public-qa.sh': {'before': '1e44f617504a2309aa4a9dfab7ee171ff3782cdb565b6520b17349e8c5b83ba7', 'after': 'bee905a695b912cea5c8ae145bafe83b1a52a9d3dd60c5fc3987d9d4af3e194f'},
    'tools/qa/test-native-lane.py': {'before': '5c3325bc6d94a101fdb4b51c318b8ebbee83e0538eea3c48f6796a2698adec97', 'after': '1c072dbc4a4085c150fcd29299d80f9728f007119033ac121a22a3c25b31a63d'},
    'tools/qa/test-native-supplemental.py': {'before': 'b49f871ed0bd52276834c53478609db510e3168a9967b89393c3e03e23518649', 'after': '9c7a7c83afc1dd1ec35fa45dc6486b1414cbd8464dd83f3572860b25e05d03e8'},
    'tools/qa/test-xlsx-lane.py': {'before': '951607b81ecb72009895667bdb1127b097b13b3d57b35538a82989461afeca93', 'after': 'c26d4e668b2e69e8dedf54bc17a30b89da657a8861a952676e6c829505a74d1e'},
    'tools/qa/test-xlsx-structural.py': {'before': None, 'after': '1c5a0d3ee8cea931cf55e484196c7199b3ab07a5755c6fad182759e5b569215f'},
    'tools/qa/verify-native-jvm-results.py': {'before': 'b51c22ea426fbda17f9853c73b0be8870efe86e1840aa1f59a007b776a369c37', 'after': '84e2023801b0a8fa0b6d3d0243c5d461da1530606c8a7f00ac52124086f97951'},
    'tools/qa/verify-xlsx-structural-instrumentation.py': {'before': None, 'after': '6cf9a165723ea3cdb0a146e77ab25bdc5e686060db9e666fc97db6d4ed29f9a6'},
}
XLSX_STRUCTURAL_WORKFLOW_DELTA={
    '.github/workflows/native-synthetic-qa.yml': {'before': '4cf2ea47a3578965b8c9238c41cd74afa79cdac4df66ae1f90f7941582c12763', 'after': 'a69b2d6fa19fcfa978a92ad69ad20f75027145e42517e2fbf018a541c20a5876'},
}
XLSX_STRUCTURAL_SEAL_CONTROL_DELTA={
    'tools/qa/test-native-lane.py': {'before': '1c072dbc4a4085c150fcd29299d80f9728f007119033ac121a22a3c25b31a63d', 'after': 'adc02d562559bb27728f64ca72661445183b1bf06f369ad00219c4bd88fc6fbe'},
}
NATIVE_REGRESSION_PRODUCT_DELTA={
    'app/src/main/java/org/example/officeshell/EpubImageFitPolicy.kt': {'before': None, 'after': 'ddd517ad3e542de8ad840161f8d15822e0aff87ca4c194b5ea7134d5894f40cc'},
    'app/src/main/java/org/example/officeshell/EpubPanel.kt': {'before': '1f1692fb72d05704e49f4857770e54b9371d843e0d431659d3c19cb4780b106a', 'after': '4fa75832adee411124924b8c7b0d75a4f271703dfd10d2c53201770d702df648'},
    'app/src/main/java/org/example/officeshell/EpubTextToolbarPolicy.kt': {'before': None, 'after': 'a0e682f2eff9c0318ee01b6576c111d15df509a93110c4b71c60d3a5257f1686'},
    'app/src/main/java/org/example/officeshell/notebook/NotebookInkView.kt': {'before': '1b08c6c4dfa8c1b4af19c100be7c731e583b884626db64850dd4de547ac03e66', 'after': 'fcdaad66ee93918838babb467dc004739ca9739ce9ca41dc33930550b55443a2'},
    'app/src/main/res/values/notebook_view_ids.xml': {'before': None, 'after': 'b4301f454c52f87dbb389731edebf671258e2afc7a48f93e25d0c4ac36077917'},
    'app/src/test/java/org/example/officeshell/EpubImageFitPolicyTest.kt': {'before': None, 'after': 'ce06e951833e5f64720921895213f4ef52406ab18acb3be42c41dc9f3380df1d'},
    'app/src/test/java/org/example/officeshell/EpubTextToolbarPolicyTest.kt': {'before': None, 'after': 'c61ffe0d7c7672ef0e6ffea1bb41e45846d143419a78c5b3ea4216b5b244aace'},
}
NATIVE_REGRESSION_QA_DELTA={
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/NotebookGeometryTargetPolicy.java': {'before': None, 'after': 'dcae86a092b8c69ec801603a945e3fe4e883d27e50899909b45ae9650ee96841'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/NotebookGeometryUiTest.java': {'before': 'd063c4cf7cc8cc931801a83cdfd07fec6c5a3c3a843530a31f66e8a7c5c2e0e5', 'after': '224fbcebc784769a37db677940108ff49caa11c88b1f984daa5017566182443c'},
    'tools/qa/NotebookGeometryTargetPolicyTest.java': {'before': None, 'after': 'c31bc764949fe56574f879298910bdbc29daa6e80f2d1d680998aa9d72f8efd8'},
}
NOTEBOOK_CANVAS_RESOURCE_DELTA={
    'tools/qa/test-notebook-canvas-resource.py': {'before': None, 'after': '1c1ecb7c2c0615852bdc2a8e31b743efeb110501963ec09680c57959a6b08240'},
    'tools/qa/verify-notebook-canvas-resource.py': {'before': None, 'after': 'cdb1acfce2b72721ea724a2db6dd70752435fa50204d21804f0e4cd9bbde6dc9'},
}
NATIVE166_RUNNER_DELTA={
    'tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json': {'before': '557117602af8d9a39b610c5f0868036828432a126b1b73f2ea4f9168adfecdb9', 'after': 'd779ac03e47978adf453a2731914e660c12ef3159db539ceb293e3597fecc185'},
    'tools/qa/run-native-public-qa.sh': {'before': 'bee905a695b912cea5c8ae145bafe83b1a52a9d3dd60c5fc3987d9d4af3e194f', 'after': 'e49cd92b05a091b9987a5b41d010bfc1837d5783d6befbedec9fbe6b7502eaaf'},
    'tools/qa/test-native-lane.py': {'before': 'adc02d562559bb27728f64ca72661445183b1bf06f369ad00219c4bd88fc6fbe', 'after': 'c798099477eaa35e1abbe318bf86592363fed7bdd0bc1610fa2997393649a2fb'},
    'tools/qa/test-native-supplemental.py': {'before': '9c7a7c83afc1dd1ec35fa45dc6486b1414cbd8464dd83f3572860b25e05d03e8', 'after': '4a4c85fffd6a3f0697f04dae91c81aa83441aa8ee1eb49ccb41becb9f3eb0fd0'},
    'tools/qa/test-notebook-canvas-runner.py': {'before': None, 'after': '8238b7089625d9a3aa8a0b27f1ec4790a62b80cfc3fb38874e76478f1de2bef5'},
    'tools/qa/test-xlsx-lane.py': {'before': 'c26d4e668b2e69e8dedf54bc17a30b89da657a8861a952676e6c829505a74d1e', 'after': '6e8b5dd2c19a8d9dcbbd1481da2a7ab88c426d5c9b982068dd9e0a682772c59f'},
    'tools/qa/test-xlsx-structural.py': {'before': '1c5a0d3ee8cea931cf55e484196c7199b3ab07a5755c6fad182759e5b569215f', 'after': '6ec678e8766cc05d2755a33ad54c462df6deb8cf2e6f4580eebfb14e967d58c2'},
    'tools/qa/verify-native-jvm-results.py': {'before': '84e2023801b0a8fa0b6d3d0243c5d461da1530606c8a7f00ac52124086f97951', 'after': '67c69896dbea2c243a617d84f9e8bfd5b885194af954358730aeef74c063ca56'},
}
NATIVE166_SEAL_CONTROL_DELTA={
    'tools/qa/test-native-lane.py': {'before': 'c798099477eaa35e1abbe318bf86592363fed7bdd0bc1610fa2997393649a2fb', 'after': 'f8fc1db6b2c389324583fc7198ccb81231b40b7655733fcbda2682516152e9c2'},
}
NOTEBOOK_ADAPTIVE_PRODUCT_DELTA={
    'app/src/main/java/org/example/officeshell/notebook/NotebookAdaptiveLayout.kt': {'before': None, 'after': '5e958c80d887438a9b2801f0fdd18fc18c499f9ee2e795fe9c8145e10be7c172'},
    'app/src/main/java/org/example/officeshell/notebook/NotebookPanel.kt': {'before': '26bc0bd6eca94c2f123924e872fbc2756ed7d530df4a991727202c8cffd26dcb', 'after': '9ccba032a67e06300a7ab0e85fa339c0fe4c96fed9bb85888ea749452d0ab2d1'},
    'app/src/test/java/org/example/officeshell/notebook/NotebookAdaptiveLayoutTest.kt': {'before': None, 'after': '314e9d95216b509eac923e6a096d5d6a72a5ed4411068dc0aebcc1f432a4b441'},
}
EPUB_IMAGE_REVEAL_QA_DELTA={
    'host-test/EpubImageRevealPolicyTest.java': {'before': None, 'after': '3893ba79283ad1faf3a447b0c5726f4433f8ee1293b0411ee0581c7fc745103b'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageRevealPolicy.java': {'before': None, 'after': '7f3886ff5c1fbdb6cce746149d401a5e17965fa71b8555345f8c998d5cf49e73'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java': {'before': '77963453f896aea5d6fb1b60f5a1b12e232fedbc22aad6927ab582a350e01816', 'after': 'e0b85bec80a042eed382a597027297af39cd06c16388b3855e9a76cfccdc266f'},
}
NATIVE172_RUNNER_DELTA={
    'tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json': {'before': 'd779ac03e47978adf453a2731914e660c12ef3159db539ceb293e3597fecc185', 'after': '11f9c9d709cd039f0fd25e41552d69ae692368430655f9f6cce57eab8c50e8f0'},
    'tools/qa/run-native-public-qa.sh': {'before': 'e49cd92b05a091b9987a5b41d010bfc1837d5783d6befbedec9fbe6b7502eaaf', 'after': '263b9e3499083954e1a98fbd2451e69023d709fe2810d89d4be59a646ce461ad'},
    'tools/qa/test-native-lane.py': {'before': 'f8fc1db6b2c389324583fc7198ccb81231b40b7655733fcbda2682516152e9c2', 'after': '5fba6c62820435e5a655e713f051579b13a037283922b733017fe5db3d852add'},
    'tools/qa/test-native-supplemental.py': {'before': '4a4c85fffd6a3f0697f04dae91c81aa83441aa8ee1eb49ccb41becb9f3eb0fd0', 'after': 'a424b451796e2cc1a3a7349f4347996afcda55aad1c0a9381931a7fe74c25f84'},
    'tools/qa/test-xlsx-lane.py': {'before': '6e8b5dd2c19a8d9dcbbd1481da2a7ab88c426d5c9b982068dd9e0a682772c59f', 'after': '1a45414ec56c93e2d4eca2fd688eb54a9ca9c850320097dec005d277727c9162'},
    'tools/qa/test-xlsx-structural.py': {'before': '6ec678e8766cc05d2755a33ad54c462df6deb8cf2e6f4580eebfb14e967d58c2', 'after': '5b12138205837531a2edd401de905380f4b930f0ff9f1839c70c0dfd43257643'},
    'tools/qa/verify-native-jvm-results.py': {'before': '67c69896dbea2c243a617d84f9e8bfd5b885194af954358730aeef74c063ca56', 'after': '0a7250bd8c635698e77df9f2f6146c0641027dbca70502355243c367d58f25b6'},
}
NATIVE172_SEAL_CONTROL_DELTA={
    'tools/qa/test-native-lane.py': {'before': '5fba6c62820435e5a655e713f051579b13a037283922b733017fe5db3d852add', 'after': 'b5bc93d612f2f5f6110e32bf30d3ffde7cf05b155e5cd049319cfa35af80d2e3'},
}
EPUB_IMAGE_ACTION_QA_DELTA={
    'host-test/EpubImageActionPolicyTest.java': {'before': None, 'after': '8f9157152b7931b27b66ad37c19e13e2e7808d7de693a650ad63f23f9d3efad4'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageActionPolicy.java': {'before': None, 'after': '9bfd230e05288615f08c424d7e8763c57ebf33543a4cd01074a1d9c2a398b02a'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java': {'before': 'e0b85bec80a042eed382a597027297af39cd06c16388b3855e9a76cfccdc266f', 'after': 'd27daa976215b3381c843b762df84944792e151a5a10916237fa790caef57eb8'},
}
RADIO_PROVENANCE_DELTA={
    'tools/qa/report-postboot-status.py': {'before': 'dae1b7a69eddadf87bddf2f7f6b4790e19a57b3f8e9a6fb925fb9be3b3938c6b', 'after': '6febebd6ba8f47705d74194609cf07ee41803fb1931fe68eb2012271596af011'},
    'tools/qa/run-native-public-qa.sh': {'before': '263b9e3499083954e1a98fbd2451e69023d709fe2810d89d4be59a646ce461ad', 'after': 'cffb358e0b250aa13b38d6523f642beea829c72b22ca9004de77a93a81403499'},
    'tools/qa/synthetic-avd-postboot.py': {'before': '1158b1df78be490e973491b127860e47c5a5973e61260dc9afc4c5a3c40f1b15', 'after': 'cf5990155ce65e4c083fba4efc85d00d274b86e6f6c36107142a9c9c31f3942f'},
    'tools/qa/test-synthetic-avd-postboot.py': {'before': '5335a61278942eda77fe8d3fbbf80f3e97acb9ee128b47f5e82efee1dc25d721', 'after': '28a1677d27788aaa4c3f9172d17e3e42832afad389d29405ebe773752f305626'},
}
NATIVE172_ACTION_PROVENANCE_SEAL_CONTROL_DELTA={
    'tools/qa/test-native-lane.py': {'before': 'b5bc93d612f2f5f6110e32bf30d3ffde7cf05b155e5cd049319cfa35af80d2e3', 'after': 'cf82e327f006f637c448209ae1ad326db8dbc9e7a275811339fdab183f5d2296'},
}
EPUB_REPLACE_LABEL_PRODUCT_DELTA={
    'app/src/main/java/org/example/officeshell/EpubPanel.kt': {'before': '4fa75832adee411124924b8c7b0d75a4f271703dfd10d2c53201770d702df648', 'after': '3cd0bc4767cc2c24f1e905266dadb6ccadc10d84f4186c5268b111a6e223faac'},
}
EPUB_REPLACE_FIELD_QA_DELTA={
    'host-test/EpubReplaceFieldPolicyTest.java': {'before': None, 'after': 'e0f8c25739029f8a93f06531df168b4cf7919b537a2dc3d06c03423fe88cac10'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubPdfUiTest.java': {'before': '6d2185535cfbc5e7890c0f618c1964a7c296a9c65a6421045df9195e8cd9e651', 'after': '909eed71eed75d46fd8ca51a9421344f3dcf1ea3e272e74644f126b39f5997fc'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubReplaceFieldPolicy.java': {'before': None, 'after': '955e547c234151ffa5b603fd290fc0cff4fa9443048f8afbf56caca677de2f56'},
}
NATIVE172_FORMAT_FIELD_SEAL_CONTROL_DELTA={
    'tools/qa/test-native-lane.py': {'before': 'cf82e327f006f637c448209ae1ad326db8dbc9e7a275811339fdab183f5d2296', 'after': '18e2935c859aa9474fa7b73851dd452826fb4430c5a41fd97e508999bb440add'},
}
EPUB_IMAGE_PICKER_INPUT_QA_DELTA={
    'host-test/EpubImagePickerPolicyTest.java': {'before': None, 'after': '4b0c4a93f4ff8cf02f5ff7d90d0c7798d67e977f1f3ff2854e5978548e7edf8d'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImagePickerPolicy.java': {'before': None, 'after': 'bef74b9b727faf219e0028326b40617cf63bbac8fc37bbb8c5a7ca7e32c2e371'},
    'qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java': {'before': 'd27daa976215b3381c843b762df84944792e151a5a10916237fa790caef57eb8', 'after': '569abbd3f70ee8fa523e01c976e608fbbe2d96baa8f8c3582ff27e6e11bbc2b2'},
}
NATIVE172_FORMAT_PICKER_SEAL_CONTROL_DELTA={
    'tools/qa/test-native-lane.py': {'before': '18e2935c859aa9474fa7b73851dd452826fb4430c5a41fd97e508999bb440add', 'after': 'dcbb093a295132c0384a39ae3999e8fb3871f9402209f10ba19f1c2c70788f86'},
}
FIXED_LANE_ADDITIONS={
    'tools/qa/test-xlsx-lane.py': '213e6b50bc3577eed5affd4682175788bbeeb511c4be11abb7440bce615f3d53',
    '.github/workflows/native-synthetic-qa.yml': 'a6632c4dc1bc16857c3c2d77d8b7210d44bb5aab52788a6a99cb5f558f3c7ec4',
    'tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json': '942e8dbf64d913aeacaa86937110821b386374c3e93b4405ffb85ae3cf6293a9',
    'tools/qa/run-native-public-qa.sh': 'b99e47379752d3f7d78ba5c2eca3f5ad5ea7ff78e3f1ec16b6e507b6369c2404',
    'tools/qa/test-native-lane.py': 'aca4c4a9701526684a50a09d89d78eb2dc771d634fb935b997df8d976384c491',
    'tools/qa/verify-native-jvm-results.py': 'f2d5274ca25ae651defa98ea4321f6c66be5cb09640a8d304aad2978321d9e95',
    'tools/qa/verify-native-runner-assets.py': '05b3b6ad1510b8b78b720b279bfe8a7e3bc01eda321958df5da1e8e44938d972',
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
    need(type(m) is dict and set(m)=={'base','base_lock_sha256','baseline_source_sha256','baseline_tools','baseline_outputs','native_overlay','reviewed_recovery_delta','reviewed_epub_save_delta','reviewed_radio_delta','reviewed_xlsx_delta','reviewed_xlsx_ready_diagnostic_delta','reviewed_xlsx_ready_breadcrumb_delta','reviewed_xlsx_phase_timeout_delta','reviewed_xlsx_surface_observation_delta','reviewed_xlsx_short_height_delta','reviewed_xlsx_short_height_output_delta','reviewed_xlsx_zero_height_layout_delta','reviewed_xlsx_document_root_delta','reviewed_xlsx_document_root_output_delta','reviewed_supplemental_product_delta','reviewed_supplemental_qa_delta','reviewed_supplemental_runner_delta','reviewed_supplemental_workflow_delta','reviewed_supplemental_seal_control_delta','reviewed_xlsx_structural_product_delta','reviewed_xlsx_structural_qa_delta','reviewed_xlsx_structural_runner_delta','reviewed_xlsx_structural_workflow_delta','reviewed_xlsx_structural_seal_control_delta','reviewed_native_regression_product_delta','reviewed_native_regression_qa_delta','reviewed_notebook_canvas_resource_delta','reviewed_native166_runner_delta','reviewed_native166_seal_control_delta','reviewed_notebook_adaptive_product_delta','reviewed_epub_image_reveal_qa_delta','reviewed_native172_runner_delta','reviewed_native172_seal_control_delta','reviewed_epub_image_action_qa_delta','reviewed_radio_provenance_delta','reviewed_native172_action_provenance_seal_control_delta','reviewed_epub_replace_label_product_delta','reviewed_epub_replace_field_qa_delta','reviewed_native172_format_field_seal_control_delta','reviewed_epub_image_picker_input_qa_delta','reviewed_native172_format_picker_seal_control_delta','lane_additions','self_path'})
    need(m['base']==BASE and m['base_lock_sha256']==BASE_LOCK and m['self_path']==MANIFEST)
    need(canonical_hash({k:m[k] for k in ('baseline_source_sha256','baseline_tools','baseline_outputs')})==BASELINE_COMPONENTS_SHA256)
    need(lock['tools']==m['baseline_tools'])
    # The historical baseline and other 67 web output pins remain immutable.
    output_delta=m['reviewed_xlsx_short_height_output_delta'];need(type(output_delta) is dict and output_delta==XLSX_SHORT_HEIGHT_OUTPUT_DELTA)
    outputs={kind:dict(pins) for kind,pins in m['baseline_outputs'].items()}
    for name,entry in output_delta.items():
        need(name in outputs['web'] and outputs['web'][name]==entry['before'])
        outputs['web'][name]=entry['after']
    # Same single sheet CSS output only, anchored to the preceding reviewed responsive candidate.
    root_output=m['reviewed_xlsx_document_root_output_delta'];need(type(root_output) is dict and root_output==XLSX_DOCUMENT_ROOT_OUTPUT_DELTA)
    need(set(root_output)==set(output_delta))
    for name,entry in root_output.items():
        need(outputs['web'][name]==entry['before'] and entry['before']==output_delta[name]['after'])
        outputs['web'][name]=entry['after']
    need(lock['outputs']==outputs)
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
    # Exact independently reviewed XLSX QA layer, over the immutable v6 native overlay.
    # Only eight known existing QA postimages and six new QA paths are accepted.
    xlsx=m['reviewed_xlsx_delta'];need(type(xlsx) is dict and xlsx==XLSX_QA_DELTA)
    for path,entry in xlsx.items():
        need(path.startswith(('qa/standard-junit/','tools/qa/')) and path not in delta and path not in recovery and path not in save and path not in radio and entry['before']==expected.get(path))
        expected[path]=entry['after']
    # Only the four approved initial READY failure-observation files, applied
    # over the exact prior XLSX v1 after-images. All prior layers remain pinned.
    ready=m['reviewed_xlsx_ready_diagnostic_delta'];need(type(ready) is dict and ready==XLSX_READY_DIAGNOSTIC_DELTA)
    for path,entry in ready.items():
        need(path not in delta and path not in recovery and path not in save and path not in radio and entry['before']==expected.get(path))
        need((path in xlsx and entry['before']==xlsx[path]['after']) or (path not in expected and entry['before'] is None))
        expected[path]=entry['after']
    # Only the independently approved XLSX terminal breadcrumb helper,
    # its controls, and exact additive runner delta over the pinned v1 runner.
    breadcrumb=m['reviewed_xlsx_ready_breadcrumb_delta'];need(type(breadcrumb) is dict and breadcrumb==XLSX_READY_BREADCRUMB_DELTA)
    for path,entry in breadcrumb.items():
        need(path not in xlsx and path not in ready and path not in recovery and path not in save and path not in radio and entry['before']==expected.get(path))
        need((path=='tools/qa/run-native-public-qa.sh' and entry['before']==delta[path]) or (path not in expected and entry['before'] is None))
        expected[path]=entry['after']
    # Exact six approved startup-message-only source/QA changes and five
    # count/inventory/host-gate updates over the immediately prior lane.
    phase=m['reviewed_xlsx_phase_timeout_delta'];need(type(phase) is dict and phase==XLSX_PHASE_TIMEOUT_DELTA)
    for path,entry in phase.items():
        need(path in expected and entry['before']==expected[path] and path not in recovery and path not in save and path not in radio)
        expected[path]=entry['after']
    # Exact separately reviewed surface failure-only observation and 131
    # inventory/count controls; old phase timeout and all prior layers pinned.
    observation=m['reviewed_xlsx_surface_observation_delta'];need(type(observation) is dict and observation==XLSX_SURFACE_OBSERVATION_DELTA)
    for path,entry in observation.items():
        need(path in phase and entry['before']==expected[path] and entry['before']==phase[path]['after'])
        expected[path]=entry['after']
    # Candidate-only short-height stylesheet, build receipt and source/pin
    # documentation; exactly one new CSS source, no historical asset changes.
    short=m['reviewed_xlsx_short_height_delta'];need(type(short) is dict and short==XLSX_SHORT_HEIGHT_DELTA and not set(short)&set(observation))
    for path,entry in short.items():
        need(path.startswith('tools/web-assets/candidate/') and entry['before']==expected.get(path))
        need((path in old and entry['before']==old[path]) or (path not in expected and entry['before'] is None))
        expected[path]=entry['after']
    # Exact nine approved failed-layout observations and five native 134 count/host gates.
    # This layer cannot change any baseline, asset, tool, workflow or unrelated path.
    chain=m['reviewed_xlsx_zero_height_layout_delta'];need(type(chain) is dict and chain==XLSX_ZERO_HEIGHT_LAYOUT_DELTA)
    for path,entry in chain.items():
        need(path not in recovery and path not in save and path not in radio and path not in short and entry['before']==expected.get(path))
        need((path in expected and entry['before'] is not None) or (path=='host-test/XlsxZeroHeightLayoutProbeTest.js' and path not in expected and entry['before'] is None))
        expected[path]=entry['after']
    # Five exact root CSS/receipt postimages over the existing responsive layer,
    # plus one necessary host-only source-gate test. No new paths or app edits.
    root=m['reviewed_xlsx_document_root_delta'];need(type(root) is dict and root==XLSX_DOCUMENT_ROOT_DELTA)
    need(set(root)==set(short)|{'tools/qa/test-native-lane.py'})
    for path,entry in root.items():
        need(path in expected and entry['before']==expected[path])
        need((path in short and entry['before']==short[path]['after']) or (path=='tools/qa/test-native-lane.py' and entry['before']==chain[path]['after']))
        expected[path]=entry['after']
    # Exact milestone product/QA, rebased runner, one independently approved
    # workflow registration and a separate host-only test fixture amendment.
    # Prior chain and every tool/output receipt remain immutable.
    supplemental_product=m['reviewed_supplemental_product_delta'];need(type(supplemental_product) is dict and supplemental_product==SUPPLEMENTAL_PRODUCT_DELTA)
    supplemental_qa=m['reviewed_supplemental_qa_delta'];need(type(supplemental_qa) is dict and supplemental_qa==SUPPLEMENTAL_QA_DELTA)
    supplemental_runner=m['reviewed_supplemental_runner_delta'];need(type(supplemental_runner) is dict and supplemental_runner==SUPPLEMENTAL_RUNNER_DELTA)
    supplemental_workflow=m['reviewed_supplemental_workflow_delta'];need(type(supplemental_workflow) is dict and supplemental_workflow==SUPPLEMENTAL_WORKFLOW_DELTA)
    supplemental_seal_control=m['reviewed_supplemental_seal_control_delta'];need(type(supplemental_seal_control) is dict and supplemental_seal_control==SUPPLEMENTAL_SEAL_CONTROL_DELTA)
    need(not set(supplemental_product)&set(supplemental_qa))
    need(not set(supplemental_product|supplemental_qa)&set(supplemental_runner))
    need(set(supplemental_workflow)=={'.github/workflows/native-synthetic-qa.yml'})
    need(set(supplemental_seal_control)=={'tools/qa/test-native-lane.py'})
    need(supplemental_seal_control['tools/qa/test-native-lane.py']['before']==supplemental_runner['tools/qa/test-native-lane.py']['after'])
    for layer in (supplemental_product,supplemental_qa,supplemental_runner,supplemental_workflow,supplemental_seal_control):
        for path,entry in layer.items():
            need(path not in (MANIFEST,VALIDATOR,'tools/qa/run-public-qa.sh','tools/qa/preflight.py','tools/qa/observed/JVM-TEST-INVENTORY.json') and entry['before']==expected.get(path))
            need((path in expected and entry['before'] is not None) or (path not in expected and entry['before'] is None))
            expected[path]=entry['after']
    # Structural XLSX fixed independent cohort: exact reviewed app/test, QA,
    # runner and registration layers, then one host-only fixture/gate control.
    # This neither rewrites historical pins nor authorizes arbitrary updates.
    structural_product=m['reviewed_xlsx_structural_product_delta'];need(type(structural_product) is dict and structural_product==XLSX_STRUCTURAL_PRODUCT_DELTA)
    structural_qa=m['reviewed_xlsx_structural_qa_delta'];need(type(structural_qa) is dict and structural_qa==XLSX_STRUCTURAL_QA_DELTA)
    structural_runner=m['reviewed_xlsx_structural_runner_delta'];need(type(structural_runner) is dict and structural_runner==XLSX_STRUCTURAL_RUNNER_DELTA)
    structural_workflow=m['reviewed_xlsx_structural_workflow_delta'];need(type(structural_workflow) is dict and structural_workflow==XLSX_STRUCTURAL_WORKFLOW_DELTA)
    structural_seal_control=m['reviewed_xlsx_structural_seal_control_delta'];need(type(structural_seal_control) is dict and structural_seal_control==XLSX_STRUCTURAL_SEAL_CONTROL_DELTA)
    need(not set(structural_product)&set(structural_qa))
    need(not set(structural_product|structural_qa)&set(structural_runner))
    need(set(structural_workflow)=={'.github/workflows/native-synthetic-qa.yml'})
    need(structural_workflow['.github/workflows/native-synthetic-qa.yml']['before']==supplemental_workflow['.github/workflows/native-synthetic-qa.yml']['after'])
    need(set(structural_seal_control)=={'tools/qa/test-native-lane.py'})
    need(structural_seal_control['tools/qa/test-native-lane.py']['before']==structural_runner['tools/qa/test-native-lane.py']['after'])
    for layer in (structural_product,structural_qa,structural_runner,structural_workflow,structural_seal_control):
        for path,entry in layer.items():
            need(path not in (MANIFEST,VALIDATOR,'tools/qa/run-public-qa.sh','tools/qa/preflight.py','tools/qa/observed/JVM-TEST-INVENTORY.json','tools/qa/observed/EPUBCHECK-QA-RECEIPT.json') and entry['before']==expected.get(path))
            need((path in expected and entry['before'] is not None) or (path not in expected and entry['before'] is None))
            expected[path]=entry['after']
    # Exact regression correction and notebook-only post-sign gate layers.
    regression_product=m['reviewed_native_regression_product_delta'];need(type(regression_product) is dict and regression_product==NATIVE_REGRESSION_PRODUCT_DELTA)
    regression_qa=m['reviewed_native_regression_qa_delta'];need(type(regression_qa) is dict and regression_qa==NATIVE_REGRESSION_QA_DELTA)
    canvas_resource=m['reviewed_notebook_canvas_resource_delta'];need(type(canvas_resource) is dict and canvas_resource==NOTEBOOK_CANVAS_RESOURCE_DELTA)
    native166_runner=m['reviewed_native166_runner_delta'];need(type(native166_runner) is dict and native166_runner==NATIVE166_RUNNER_DELTA)
    native166_control=m['reviewed_native166_seal_control_delta'];need(type(native166_control) is dict and native166_control==NATIVE166_SEAL_CONTROL_DELTA)
    need(not set(regression_product)&set(regression_qa))
    need(not set(regression_product|regression_qa)&set(canvas_resource|native166_runner))
    need(not set(canvas_resource)&set(native166_runner))
    need(set(native166_control)=={'tools/qa/test-native-lane.py'})
    need(native166_runner['tools/qa/test-native-lane.py']['before']==structural_seal_control['tools/qa/test-native-lane.py']['after'])
    need(native166_control['tools/qa/test-native-lane.py']['before']==native166_runner['tools/qa/test-native-lane.py']['after'])
    for layer in (regression_product,regression_qa,canvas_resource,native166_runner,native166_control):
        for path,entry in layer.items():
            need(path not in (MANIFEST,VALIDATOR,'tools/qa/run-public-qa.sh','tools/qa/preflight.py','tools/qa/observed/JVM-TEST-INVENTORY.json','tools/qa/observed/EPUBCHECK-QA-RECEIPT.json','.github/workflows/native-synthetic-qa.yml') and entry['before']==expected.get(path))
            need((path in expected and entry['before'] is not None) or (path not in expected and entry['before'] is None))
            expected[path]=entry['after']
    # Native-only exact adaptive notebook product and owned EPUB image
    # reveal QA, followed by the exact native172 inventory/runner controls.
    # No XLSX navigation/provider source, asset, workflow, or offline gate
    # change; original mandatory native acceptance remains pinned.
    adaptive=m['reviewed_notebook_adaptive_product_delta'];need(type(adaptive) is dict and adaptive==NOTEBOOK_ADAPTIVE_PRODUCT_DELTA)
    reveal=m['reviewed_epub_image_reveal_qa_delta'];need(type(reveal) is dict and reveal==EPUB_IMAGE_REVEAL_QA_DELTA)
    native172_runner=m['reviewed_native172_runner_delta'];need(type(native172_runner) is dict and native172_runner==NATIVE172_RUNNER_DELTA)
    native172_control=m['reviewed_native172_seal_control_delta'];need(type(native172_control) is dict and native172_control==NATIVE172_SEAL_CONTROL_DELTA)
    need(not set(adaptive)&set(reveal) and not set(adaptive|reveal)&set(native172_runner|native172_control))
    need(set(native172_control)=={'tools/qa/test-native-lane.py'})
    need(native172_runner['tools/qa/test-native-lane.py']['before']==native166_control['tools/qa/test-native-lane.py']['after'])
    need(native172_control['tools/qa/test-native-lane.py']['before']==native172_runner['tools/qa/test-native-lane.py']['after'])
    for layer in (adaptive,reveal,native172_runner,native172_control):
        for path,entry in layer.items():
            need(path not in (MANIFEST,VALIDATOR,'tools/qa/run-public-qa.sh','tools/qa/preflight.py','tools/qa/observed/JVM-TEST-INVENTORY.json','tools/qa/observed/EPUBCHECK-QA-RECEIPT.json','.github/workflows/native-synthetic-qa.yml','tools/qa/verify-notebook-canvas-resource.py','tools/qa/synthetic-avd-postboot.py') and entry['before']==expected.get(path))
            need((path in expected and entry['before'] is not None) or (path not in expected and entry['before'] is None))
            expected[path]=entry['after']
    # Exact independently reviewed EPUB action projection and optional
    # radio provenance over native172. The old radio write/replay/convergence
    # gate and mandatory Android acceptance are retained by exact postimages.
    image_action=m['reviewed_epub_image_action_qa_delta'];need(type(image_action) is dict and image_action==EPUB_IMAGE_ACTION_QA_DELTA)
    provenance=m['reviewed_radio_provenance_delta'];need(type(provenance) is dict and provenance==RADIO_PROVENANCE_DELTA)
    action_provenance_control=m['reviewed_native172_action_provenance_seal_control_delta'];need(type(action_provenance_control) is dict and action_provenance_control==NATIVE172_ACTION_PROVENANCE_SEAL_CONTROL_DELTA)
    need(not set(image_action)&set(provenance) and not set(image_action|provenance)&set(action_provenance_control))
    need(set(action_provenance_control)=={'tools/qa/test-native-lane.py'})
    need(set(provenance)=={'tools/qa/report-postboot-status.py','tools/qa/run-native-public-qa.sh','tools/qa/synthetic-avd-postboot.py','tools/qa/test-synthetic-avd-postboot.py'})
    need(image_action['qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java']['before']==reveal['qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java']['after'])
    need(provenance['tools/qa/run-native-public-qa.sh']['before']==native172_runner['tools/qa/run-native-public-qa.sh']['after'])
    need(action_provenance_control['tools/qa/test-native-lane.py']['before']==native172_control['tools/qa/test-native-lane.py']['after'])
    for layer in (image_action,provenance,action_provenance_control):
        for path,entry in layer.items():
            need(path not in (MANIFEST,VALIDATOR,'tools/qa/run-public-qa.sh','tools/qa/preflight.py','tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json','tools/qa/observed/JVM-TEST-INVENTORY.json','tools/qa/observed/EPUBCHECK-QA-RECEIPT.json','.github/workflows/native-synthetic-qa.yml','tools/qa/verify-notebook-canvas-resource.py','tools/web-assets/candidate/README.md') and entry['before']==expected.get(path))
            need((path in expected and entry['before'] is not None) or (path not in expected and entry['before'] is None))
            expected[path]=entry['after']
    # Exact independently reviewed permanent Replace-text field captions and
    # their mandatory scoped tagged FORMAT QA. No image-action, radio, XLSX,
    # inventory, workflow, provider, resource, or acceptance changes here.
    field_product=m['reviewed_epub_replace_label_product_delta'];need(type(field_product) is dict and field_product==EPUB_REPLACE_LABEL_PRODUCT_DELTA)
    field_qa=m['reviewed_epub_replace_field_qa_delta'];need(type(field_qa) is dict and field_qa==EPUB_REPLACE_FIELD_QA_DELTA)
    field_control=m['reviewed_native172_format_field_seal_control_delta'];need(type(field_control) is dict and field_control==NATIVE172_FORMAT_FIELD_SEAL_CONTROL_DELTA)
    need(not set(field_product)&set(field_qa) and not set(field_product|field_qa)&set(field_control))
    need(set(field_product)=={'app/src/main/java/org/example/officeshell/EpubPanel.kt'})
    need(set(field_control)=={'tools/qa/test-native-lane.py'})
    need(field_control['tools/qa/test-native-lane.py']['before']==action_provenance_control['tools/qa/test-native-lane.py']['after'])
    for layer in (field_product,field_qa,field_control):
        for path,entry in layer.items():
            need(path not in (MANIFEST,VALIDATOR,'tools/qa/run-public-qa.sh','tools/qa/run-native-public-qa.sh','tools/qa/synthetic-avd-postboot.py','tools/qa/preflight.py','tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json','tools/qa/observed/JVM-TEST-INVENTORY.json','tools/qa/observed/EPUBCHECK-QA-RECEIPT.json','.github/workflows/native-synthetic-qa.yml','tools/qa/verify-notebook-canvas-resource.py','tools/web-assets/candidate/README.md') and entry['before']==expected.get(path))
            need((path in expected and entry['before'] is not None) or (path not in expected and entry['before'] is None))
            expected[path]=entry['after']
    # Exact independently reviewed PNG photo-grid to List-view picker
    # QA proof, layered over the previously reviewed image action. No
    # change to product, FORMAT fields, radio, XLSX, any workflow or gates.
    picker_input=m['reviewed_epub_image_picker_input_qa_delta'];need(type(picker_input) is dict and picker_input==EPUB_IMAGE_PICKER_INPUT_QA_DELTA)
    picker_control=m['reviewed_native172_format_picker_seal_control_delta'];need(type(picker_control) is dict and picker_control==NATIVE172_FORMAT_PICKER_SEAL_CONTROL_DELTA)
    need(not set(picker_input)&set(picker_control) and not set(picker_input)&set(field_product|field_qa|field_control|provenance))
    need(set(picker_control)=={'tools/qa/test-native-lane.py'})
    need(picker_input['qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java']['before']==image_action['qa/standard-junit/app/src/main/java/qa/officeshell/labqa/EpubImageUiTest.java']['after'])
    need(picker_control['tools/qa/test-native-lane.py']['before']==field_control['tools/qa/test-native-lane.py']['after'])
    for layer in (picker_input,picker_control):
        for path,entry in layer.items():
            need(path not in (MANIFEST,VALIDATOR,'tools/qa/run-public-qa.sh','tools/qa/run-native-public-qa.sh','tools/qa/synthetic-avd-postboot.py','tools/qa/preflight.py','tools/qa/observed/NATIVE-JVM-TEST-INVENTORY.json','tools/qa/observed/JVM-TEST-INVENTORY.json','tools/qa/observed/EPUBCHECK-QA-RECEIPT.json','.github/workflows/native-synthetic-qa.yml','tools/qa/verify-notebook-canvas-resource.py','tools/web-assets/candidate/README.md') and entry['before']==expected.get(path))
            need((path in expected and entry['before'] is not None) or (path not in expected and entry['before'] is None))
            expected[path]=entry['after']
    actual=lock['source_sha256'];digestmap(actual)
    # Manifest hash itself is anchored by the independently supplied full review-lock digest (preflight).
    # A tracked self-reference would be impossible; all other source paths must match exactly.
    need(set(actual)==set(expected)|{MANIFEST} and all(actual[k]==v for k,v in expected.items()))
    need(actual['tools/qa/run-public-qa.sh']==old['tools/qa/run-public-qa.sh'])
    phase_product={k:phase[k] for k in ['app/src/main/java/org/example/officeshell/DocxEditor.kt', 'app/src/main/java/org/example/officeshell/WebEditorProtocol.kt', 'app/src/test/java/org/example/officeshell/WebEditorProtocolTest.kt']}
    need(not set(phase_product)&(set(RECOVERY_DELTA)|set(EPUB_SAVE_DELTA)))
    observation_product={k:observation[k] for k in ['app/src/main/java/org/example/officeshell/DocxEditor.kt', 'app/src/main/java/org/example/officeshell/WebEditorProtocol.kt', 'app/src/test/java/org/example/officeshell/WebEditorProtocolTest.kt']}
    need(set(observation_product)==set(phase_product))
    chain_product={k:chain[k] for k in phase_product};need(set(chain_product)==set(phase_product))
    product=RECOVERY_DELTA|EPUB_SAVE_DELTA|phase_product|observation_product|chain_product|supplemental_product|supplemental_workflow|structural_product|structural_workflow|regression_product|adaptive|field_product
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
