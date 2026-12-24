# Synthetic QA source only

The test harness source is retained for review, not automatic execution. No QA APK, historical signer identifier, or original artifact checksum is published.

The AndroidJUnitRunner source in standard-junit is a local synthetic UI harness. Its public identity check requires explicit expectedSha and expectedSignerSha arguments, both full 64-character lowercase hex, of a reviewed local candidate. It preserves exact byte and certificate match, but does not publish an earlier private identity. Build and run only after reviewed app inputs, local synthetic fixture and signer are ready. No local or remote device execution has been performed for this source snapshot. See docs/CI.md.
