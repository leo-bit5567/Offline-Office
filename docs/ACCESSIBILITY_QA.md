# Native UI accessibility improvement
Independently authored changes against the integrated v9 Android source; four Kotlin source/test files change.

- Headings for screen, section, workspace, format capabilities and document title; the active tab exposes selected state.
- Named recent/recovery/tab actions replace only shorthand child text semantics. Material button parent retains click, role and enabled state, rather than clearing the entire clickable button. Search Clear has a single spoken label. Close glyph is replaced in semantics by the filename-specific close action.
- The production layout policy stacks at width <340 dp, or font scale >=1.30 and width <900 dp. The editor's stacked branch is now an actual vertical column of full-width 48dp-minimum Open, Save Copy and optional Undo controls (previously a single row despite the policy). The existing logical start/end padding/alignment and auto-mirrored back vector are retained; manifest already supports RTL.
- Production Kotlin policy and added JUnit boundary, invalid-input and Arabic filename tests: **7 tests passed** via Kotlin 2.2.21 compiler, Java 21 targeting JVM 17 and JUnit 4.13.2.
- Full Gradle Android assembly **not run**: original v9 assets and source were restored locally, but the prior Android SDK/Gradle distribution and dependency caches are absent after environment replacement; no Android runtime or accessibility-tree result claimed.

## Device verification required
On a dedicated Android API31+ QA device, record actual width, scale, OS, locale and TalkBack version. Verify 320/340dp normal type; 720/899/900dp at 1.3x and 2x; portrait/landscape/tablet. Verify visible editor remains reachable with large type, logical RTL navigation and mirrored back arrow, no text overlap, at least 48dp controls. Inspect merged accessibility tree for actual selected tab, heading navigation and a single filename-specific spoken label per clickable control; verify disabled buttons do not activate and real click actions remain intact. Test clear search and ensure change announcements are polite. These runtime checks are pending, not represented by the host JUnit result.

No vendor assets, binaries, signers, account details, fixture content, private paths or external publication in this delivery.
