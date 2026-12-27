#!/usr/bin/env bash
# Pure host JVM policy/recovery tests; no Android runtime or final release verification.
# Dependency directory must contain reviewed, pinned Maven jars (see docs/FIXTURES.md).
set -euo pipefail
ROOT="$(cd "${1:-.}" && pwd)"
K="$(cd "${2:?pass directory of pinned Maven jars}" && pwd)"
J="${JAVA:-java}"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
S="$ROOT/app/src/main/java/org/example/officeshell"
T="$ROOT/app/src/test/java/org/example/officeshell"
CP="$K/kotlin-compiler-embeddable-2.2.21.jar:$K/kotlin-stdlib-2.2.21.jar:$K/kotlin-script-runtime-2.2.21.jar:$K/kotlin-reflect-2.0.21.jar:$K/kotlinx-coroutines-core-jvm-1.10.2.jar:$K/annotations-23.0.0.jar:$K/junit-4.13.2.jar:$K/hamcrest-core-1.3.jar"
"$J" -jar "$K/ecj-3.39.0.jar" -17 -proc:none -d "$OUT" "$S/EpubEditor.java" "$S/EpubPng.java"
"$J" -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$OUT:$K/kotlin-stdlib-2.2.21.jar:$K/junit-4.13.2.jar:$K/annotations-23.0.0.jar:$K/kotlinx-coroutines-core-jvm-1.10.2.jar" -d "$OUT"  "$S"/{Engine,OfficeKind,DocxPolicy,OdfPackagePolicy,DeckExportPolicy,DeckProductPolicy,NotesExportPolicy,OfficePreservationPolicy,EpubSession}.kt  "$S"/recovery/*.kt  "$T"/{DeckExportTest,DeckProductPolicyTest,NotesExportPolicyTest,OfficePreservationPolicyTest,OdfPackagePolicyTest,EpubSessionTest}.kt  "$T"/recovery/{V6RecoveryTest,OdfRecoveryTest,NativeRecoveryIndexTest}.kt
"$J" -cp "$OUT:$CP:$ROOT/app/src/test/resources" org.junit.runner.JUnitCore  org.example.officeshell.DeckExportTest org.example.officeshell.DeckProductPolicyTest org.example.officeshell.NotesExportPolicyTest  org.example.officeshell.OfficePreservationPolicyTest org.example.officeshell.OdfPackagePolicyTest  org.example.officeshell.EpubSessionTest org.example.officeshell.recovery.V6RecoveryTest  org.example.officeshell.recovery.OdfRecoveryTest org.example.officeshell.recovery.NativeRecoveryIndexTest
