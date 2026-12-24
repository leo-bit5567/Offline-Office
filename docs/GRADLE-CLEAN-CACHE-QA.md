# First-candidate clean Gradle verification repair — private QA only

Base `26b4fc63ff437307d31cf2f373233ea4bf984d6b`. The earlier manual workflow reported failure in aggregate `gradle_build`; raw runner logs are intentionally withheld, so its specific failure is not established by remote evidence. A separate local build from the exact published source, fresh user home and fresh Gradle cache reproduced concrete strict dependency-verification failures. Initial root `classpath` lacked three metadata checksums; after those exact additions a fresh app build got through classpath and failed at `:app:checkDebugAarMetadata` on a fourth missing BOM POM, while the named selected `debugRuntimeClasspath` graph was exact. These are missing **metadata** checksum entries, not changed dependencies or artifact contents. No dependency graph/version or binary checksum was changed. All existing 613 app checksums are retained; add exactly four to the app XML (617 total). No change to harness lock or verification XML, because the exact public sequence works unchanged once the app's dependency cache is populated.

Each addition matches the previous audited Maven resolved-artifact inventory exactly, a newly downloaded Gradle cache entry, an independent HTTPS download at the official Maven Central URL, and the published SHA1 sidecar. Separate independent confirmation included published additional checksums where present. The entries are:

| Exact metadata file | SHA256 |
|---|---|
| `com.google.guava:guava-parent:33.3.1-jre` POM | `55441db27e8869dfefe053059bdf478bdc7e95585642bf391f0023345fd56287` |
| `org.junit:junit-bom:5.10.2` module | `de23b114b3e4119a8fe6eb17bed5a3852816698bace67071579d6d927ebb080a` |
| `org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.8.0` POM | `1239e9dbe1397cd5971342956b2511bc3ace7b641842e4372a088dcfa8b9ad55` |
| `org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.7.3` POM | `4e5d1900e6379ef3f5970d04a8f30529adc82f859e8cc107c21ce8149ef666c4` |

## Final proof

The exact pinned official Corretto 17.0.21, Gradle 8.13, AGP 8.13.2, Kotlin 2.2.21, SDK platform 36.2 and build-tools 36.0.0 were used. All 490 staged web/DeckCraft/PDF source inputs (486 assets and 4 native libs across the two ABIs) independently matched the current prior source lock. These bytes were staged from previously verified first-candidate QA artifacts, not rebuilt upstream in this diagnostic, and no existing app executable code was reused. The 21 public synthetic fixture paths were generated from exact source twice and byte-identical; structural fixture verifier passed. The cloud environment required its managed HTTPS proxy and system trust store for local Java connectivity; TLS verification and strict artifact verification were retained. This transport setup is specific to the local environment, not a proposed GitHub runner change. No new terms/receipts, alternate repositories, generated dependency checksums or ignored artifacts.

After discovering and independently checking all four required metadata entries, the strict resumed-cache sequence passed; then a fully independent clean source tree, empty new user home and empty new Gradle cache passed the exact task sequence:

- `:app:testDebugUnitTest :app:assembleRelease`, x86_64 strict checksum verification and named graph enforcement, all 76 tasks executed, 8m50s.
- Public XML result parser: exactly 117/117 passed, zero failures/errors/skips; two browser-generated optional tests remain outside public scope.
- Standard JUnit runner `:app:assembleRelease` with unchanged strict dependency lock and verifier, shared newly populated Gradle cache as in the actual workflow, all 44 tasks executed, 2m19s.
- App unsigned x86_64: 21,913,949 bytes, SHA256 `adcdb28d01c7a2b390d8e6eabbb03d011cc2234f3949797298df8fead7cf6caa`, byte-identical to earlier first-candidate QA APK and independently rerun repaired APK. Exact asset/native gate passed. No INTERNET or ACCESS_NETWORK_STATE permission; signature-restricted app receiver permission only. Version 9, min31, target36.
- Harness unsigned: 3,906,802 bytes, SHA256 `72394a1a94d579bc09078cb53a989d1a29637f7f1aeea6d3ca9bed34ede422fe`, byte-identical across both repaired builds; instrumentation target is the exact app package. Embedded 37,205-byte synthetic DOCX SHA256 `8195369505cbb27cdfeaec4f09371bb4b8c37104db7f8c488040eba287bd60fb` exact. Both APKs passed 16 KiB zipalign verification.

No Android runtime execution, signing, dispatch, publication, release approval or redistribution clearance. This fixes a demonstrated clean build blocker, not proof of the specific earlier remote failure, and it does not claim end-user readiness. The public workflow still needs actual authorized execution through Android instrumentation.

## Bounded failure visibility

The proposed runner now reports only fixed Gradle stage/category labels, distinguishing disk floor, actual app Gradle command, XML test inventory verifier, harness Gradle command, and missing expected APK paths. A private command log is only used to classify fixed patterns; the original process exit status remains a failure. The generated public summary never includes raw Gradle log content, paths, artifact names or credentials. Eight synthetic classifier controls and a synthetic shell wrapper exit-code preservation test passed; actual first local transport and actual missing-metadata failures classify as `dependency_resolution` and `dependency_verification` respectively. No Gradle flags/dependency repositories changed. Existing exact reviewed lock is intentionally not included in this proposal; independently review and regenerate the exact source SHA lock before any dispatch.
