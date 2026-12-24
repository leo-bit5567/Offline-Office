# Separate DOCX sanitizer candidate — not default or release

Do not change the exact v9 build or its manifest. This optional QA source candidate upgrades only DOMPurify from 3.3.3 to 3.5.2 in the npm runtime package version graph, and reconstructs the existing recovery/dirty/save request-ID bridge in readable `src.js` instead of minified recovery overlay. Other direct/dependency versions unchanged, pinned lock included. Never pass this new candidate through the historical staging verifier or claim that a changed checksum is historical identity. This candidate has **not** passed native hardware, broad adversarial security or release license gates.

After reviewing the candidate and upstream advisories, first run the historical clean source build separately (parent README), then in a different isolated QA directory copy its `docx` source project including patched upstream vendor trees, not the historical `assets/docx` output. Replace only this isolated project's `src.js`, `package.json`, `package-lock.json` with the three candidate files, run `npm ci --ignore-scripts --no-audit --no-fund && npm run build`, and verify generated notices. Candidate `dist` is a new web module and must not overwrite v9. In a separate temporary test root combine the new `dist` as `docx` and the other three exact historical module directories as `sheet`, `odt`, `ods`; run the parent `test-host.py` with explicit generated synthetic fixtures. For hostile DOCX checks separately:

```sh
python tools/web-assets/upgrade-review/test-guardrails.py /path/to/candidate/dist /path/to/reviewed/chromium /path/to/generated/office-rich.docx
```

This test only uses the synthetic document, generates a synthetic hostile relationship variant in memory, blocks external requests and checks inactivity, malformed/oversize input refusal, browser-download fallback and disabled localStorage. It is not complete malicious-file auditing. Before release, complete the full gate in SECURITY-REVIEW.md and re-verify protected complex document structures, actual device runtime and full product dependencies. Do not distribute any APK until that separate approval.
