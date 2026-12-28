# Side-by-side complete-app acceptance identity

The full-app testing build uses the exact integrated product code of the
current ARM64 checkpoint. It is built with `-PofficeFullAppTest=true
-PofficeAbi=arm64-v8a` (do not combine with `officeOwnerBuild`). Its package
is `org.example.officeshell.office.fulltest`, app label is
`Offline Office (Full test)`, version 101 / 1.0.1-full-test, Android
12+ (API 31), ARM64. The existing owner and earlier QA package identities
are unchanged by default. This intentionally cannot update or overwrite
an owner installation or its app-private document/recovery storage.

Strict build: 272 JVM tests across 52 suites; packaged 609/609 staged
members and 631/631 stage inputs verified. The identity-changed unsigned
ARM64 APK differed from the exact owner-like ARM64 build **only** in
AndroidManifest.xml and resources.arsc; all DEX, assets and native payloads
were byte-identical. Signed private candidate verified v3 and 16 KiB ZIP
alignment; its 706 ZIP payload entries matched unsigned bytes. The signer
is a disposable test-only certificate, distinct from the original owner
certificate; no upgrade or future test-key continuity is promised.

This covers a complete integrated app candidate for acceptance testing,
not a released update or a claimed Android device pass. See the capability
and worker acceptance reviews for actual enabled actions, conservative
format limits and test evidence. Actual file intake, WebView interaction,
SAF/provider behavior, PDF viewing/editing, recovery and physical handwriting
tests remain to be completed on a suitable Android device. Final dependency
notice/redistribution review remains separate. Do not publish any APK or
key from this source-only checkpoint.
