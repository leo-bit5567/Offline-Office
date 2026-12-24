# Build-host input evidence (not execution or approval)

Official Android repository metadata and actual downloaded archives checked, including source.properties and top-level archive roots:
- cmdline tools 24.0: SHA1 004febf4fc1c08a429c3a8bb9811ce5b48c69652
- platform-tools stable 37.0.3: SHA1 e1579b288a7ae4e9bc28dedec6a154d78b3c04ed
- emulator 37.3.10: SHA1 5f7314368fc6c05c937f6991bb4106214dc389e7
- API35 Google APIs x86_64 image revision9: SHA1 0103e6dab21290c4b9d16550a3ce99476f884eef, AndroidVersion.ApiLevel=35, SystemImage.Abi=x86_64, revision9 and x86_64/ archive root
- SDK36 r2: prior official SHA1 2c1a80dd4d9f7d0e6dd336ec603d9b5c55a6f576; build tools 36.0.0 SHA1 b0b6376977657e8ad9b969bacf4093601da2c6fb; prior actual SHA256 bytes rechecked.
Official metadata: https://dl.google.com/android/repository/repository2-3.xml and https://dl.google.com/android/repository/sys-img/google_apis/sys-img2-3.xml. SHA256s in reviewed draft example. No Android execution, not a runner capability assertion.

Official Gradle SHA256: https://downloads.gradle.org/distributions/gradle-8.13-bin.zip.sha256
Official Node SHA256: https://nodejs.org/dist/v24.24.0/SHASUMS256.txt
Official Rust SHA256:
https://static.rust-lang.org/dist/rust-1.99.1-x86_64-unknown-linux-gnu.tar.xz.sha256
https://static.rust-lang.org/dist/rust-std-1.99.1-wasm32-unknown-unknown.tar.xz.sha256
Corretto exact prior upstream version and archive SHA256 matched. Wasm-bindgen/Binaryen earlier official release artifacts rechecked against pinned digests. Source proof checks full 195 Cargo archives via exact manifest. All 490 runtime output hashes matched prior staged source-derived candidate assets. The output files themselves are not in the draft; no APK or personal data.

Observed Maven cache inventory has 813 artifacts with SHA256, 394 components and no ambiguous duplicate artifact hash. The proposal converter is intentionally review-only; it does not assert upstream legitimacy or configuration lock closure. Actual dependency verification metadata and configuration lockfiles being separately produced from reviewed integrated build; replace only after explicit review.

11 Python wheel hashes derive from exact downloaded public PyPI wheels under Python 3.12 linux x86_64. Fresh offline pip install succeeded, all 21 regenerated fixture hashes match previous deterministic fixture manifest and independent structural test PASS. No wheel bytes included.

All source locks, approvals, and readiness flags still require actual maintainer review. No release license clearance asserted. No GitHub writes, workflow dispatch, APK upload or emulator run.

Local SDK package metadata: generated XML preserves exact official remote package path, type-details, revision, terms reference and text, display name, dependencies; transforms remotePackage to localPackage with obsolete=false and removes remote archive/channel fields. Official repository XML SHA256 2bc88b47f725b3c9085e88b7e7e43ec2a9164a51bbea40130d33f1b6bea4806e; Google APIs image metadata XML SHA256 0a8c889ac5c11150194bbed854357698b666b892c066b12363ef0411f01260f3. The common/01 local repository namespace is required by the actual command-line tool. These metadata files are public terms/registry text only; not license acceptance and not system image redistribution.

Actual local avdmanager creation using verified extracted archives and local metadata produced:
- abi.type=x86_64
- image.sysdir.1=system-images/android-35/google_apis/x86_64/
- target=android-35

No emulator start or actual Android test occurred. The runner asserts all three config lines before boot.

Provider license evidence: official Ubuntu24.04 runner image inventory lists installed SDK36 r2 and build-tools36.0.0; official image provisioning script installs SDK packages during provider image creation. It is reasonable to expect an existing license file, but the live runner has not been inspected. Google remote package metadata for the exact six SDK archives and separate NDK r27c all reference android-sdk-license. The raw XML-text SHA1 is efa68a6b3c661d18699d5c026771d5911cdc2f83; the official SDK canonical text hash is 24333f8a63b6825ea9c5514f83c2829b004d1fee (verified with the exact command-line tool archives). See docs/SDK-LICENSE-CANONICAL.md for the correction. It requires the already existing provider record and copies original bytes only. No acceptance flag, license marker synthesis, SDK Manager --licenses, automated acceptance, or claim of separate owner assent.

Final selected app graph gate: independently reviewed exact graph guard successful on actual ARM64 and x86_64 builds, 119 JVM tests and 0 lint errors; 22 named graphs, 595 node occurrences and 2875 edges. Tampered node, variant, unknown configuration, lenient and incorrect AAR checksum rejected. Runner native strict configuration locking and artifact verification passed. No native app lock due Kotlin metadata-only phantom edge. SHA256s of exact seven validated build source/guard/graph/metadata/runner lock files are included (GRADLE-GATE-SHA256SUMS); these are required in integrated checkout, not replaced by Maven proposal. Exact JVM identity manifest excludes only 2 actual-browser-fixture-dependent tests; public 117 test scope must pass exact result identities, with no skipped/failed/extra tests. The 119-test result was verified on separate private local build, not a result of this public workflow. Public 117 execution is pending.
