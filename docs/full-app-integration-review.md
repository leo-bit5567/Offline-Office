# Full-app integration source checkpoint (December 28)

The earlier diagnostics review was integrated into the complete private staged
source and built using the pinned Android/Gradle/Java toolchain. The exact
unsigned x86_64 validation build passed 252 JVM tests in 49 suites, verified
631 staged inputs and 609 packaged staged entries. It is neither a released
APK nor an Android runtime pass.

This follow-up adds bounded native PDF detail rendering at settled zoom. The
existing fit bitmap remains visible. A worker renders at most one visible-region
raster at a time (1536px per side and 1,572,864 pixels; 6 MiB ARGB per tile).
The tile is accepted only for the current reader/page/image/placement generation.
Superseded unpublished images are recycled; published graphics references are
released to GC, so this is a per-allocation limit, not a process RSS guarantee.
Failures retain the fit preview and enter the existing privacy-filtered diagnostic
log. PDFCraft editing, original protection, and edit eligibility are unchanged.

Seven focused geometry tests passed, and the changed production Kotlin was
compiled against the pinned Android API and dependencies with temporary
resource/diagnostics signature stubs before the final diagnostic logging addition.
The full strict pinned Android integration build subsequently compiled and
assembled successfully: 259/259 JVM tests across 50 suites, all 631 staged
inputs and 609 packaged staged entries independently verified, no network
permissions, x86_64 unsigned validation build. Actual Android native zoom-detail,
pan/jump, and memory acceptance remain required. The same exact source also
assembled an unsigned ARM64 validation APK successfully; 609/609 stage entries
were independently rehashed, no network permission, and all non-native ZIP
payloads matched x86 byte for byte. Neither APK is a user release or device pass.
No APK or owner data is part of this checkpoint.
