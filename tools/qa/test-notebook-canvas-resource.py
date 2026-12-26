#!/usr/bin/env python3
"""Synthetic parser/file/process negatives; optional exact SDK fixture controls."""
import hashlib
import importlib.util
from pathlib import Path
import os
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("gate", HERE / "verify-notebook-canvas-resource.py")
GATE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(GATE)
HEAD = b"Binary APK\nPackage name=org.example.officeshell.office.qa id=7f\n"
NORMAL = HEAD + (
    b"  type drawable id=02 entryCount=2\n"
    b"    resource 0x7f020000 drawable/office_ink\n"
    b"    resource 0x7f020001 drawable/$$vector__0\n"
    b"  type id id=03 entryCount=2\n"
    b"    resource 0x7f030000 id/notebook_ink_canvas\n"
    b"    resource 0x7f030001 id/other PUBLIC\n"
)
TARGET = b"    resource 0x7f030000 id/notebook_ink_canvas\n"
REAL_ARGS = None

def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()

class GateTest(unittest.TestCase):
    def test_normal_and_nonzero_entry_index(self):
        GATE.parse(NORMAL)
        GATE.parse(NORMAL.replace(b"7f030000", b"7f0300fe"))
        GATE.parse(NORMAL.replace(TARGET, TARGET.rstrip() + b" PUBLIC\n"))
        GATE.parse(NORMAL.replace(b"office_ink", b"0_resource_name_obfuscated").replace(b"$$vector__0", b"0_resource_name_obfuscated"))

    def test_parser_refuses(self):
        cases = {
            "empty": b"",
            "missing_target": NORMAL.replace(TARGET, b""),
            "missing_with_consistent_count": NORMAL.replace(TARGET, b"").replace(b"id=03 entryCount=2", b"id=03 entryCount=1"),
            "namespace": NORMAL.replace(b"officeshell.office.qa", b"officeshell"),
            "package_id": NORMAL.replace(b"id=7f", b"id=00"),
            "name_collapsed": NORMAL.replace(b"notebook_ink_canvas", b"0_resource_name_obfuscated"),
            "name_suffix": NORMAL.replace(b"notebook_ink_canvas", b"notebook_ink_canvas_extra"),
            "wrong_type": NORMAL.replace(b"type id id=03", b"type string id=03").replace(b" id/", b" string/"),
            "wrong_type_row": NORMAL.replace(b"id/notebook_ink_canvas", b"drawable/notebook_ink_canvas"),
            "zero_id": NORMAL.replace(b"7f030000", b"00000000"),
            "wrong_id_package": NORMAL.replace(b"7f030000", b"01030000"),
            "wrong_id_type": NORMAL.replace(b"7f030000", b"7f040000"),
            "zero_type": NORMAL.replace(b"type id id=03", b"type id id=00").replace(b"7f03", b"7f00"),
            "duplicate_entry_name": NORMAL.replace(b"id/other", b"id/notebook_ink_canvas"),
            "duplicate_numeric_id": NORMAL.replace(b"7f030001", b"7f030000"),
            "second_type_target": NORMAL.replace(b"drawable/office_ink", b"drawable/notebook_ink_canvas"),
            "extra_id_type": NORMAL + b"  type id id=04 entryCount=1\n    resource 0x7f040000 id/another\n",
            "extra_package": NORMAL + HEAD.split(b"\n",1)[1],
            "duplicate_type_name": NORMAL + b"  type drawable id=04 entryCount=1\n    resource 0x7f040000 drawable/another\n",
            "duplicate_type_id": NORMAL + b"  type color id=03 entryCount=1\n    resource 0x7f030002 color/another\n",
            "too_many_resources": NORMAL + b"    resource 0x7f030002 id/unexpected\n",
            "too_few_resources": NORMAL.replace(b"id=03 entryCount=2", b"id=03 entryCount=3"),
            "truncated": NORMAL[:-1],
            "malformed": NORMAL.replace(b"resource 0x", b"RESOURCE 0x"),
            "nonascii": NORMAL.replace(b"other", b"\xff"),
            "nul": NORMAL.replace(b"other", b"other\x00"),
            "unknown_flags": NORMAL.replace(TARGET, TARGET.rstrip()+b" STAGED\n"),
            "excess": NORMAL + b"x" * GATE.MAX_DUMP,
        }
        for name, data in cases.items():
            with self.subTest(name=name), self.assertRaises((ValueError, UnicodeError)):
                GATE.parse(data)

    def test_regular_sha_and_substitution(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            tool, apk = root / "tool", root / "app.apk"
            tool.write_bytes(b"tool")
            apk.write_bytes(b"apk")
            apk_sha = sha(apk)
            with patch.object(GATE, "AAPT2_SHA", sha(tool)), patch.object(GATE, "dump", return_value=NORMAL) as dump:
                GATE.verify(tool, apk, apk_sha)
                self.assertEqual(dump.call_count, 1)
                with self.assertRaises(ValueError):
                    GATE.verify(tool, apk, "0" * 64)
                self.assertEqual(dump.call_count, 1)
                with self.assertRaises(ValueError):
                    GATE.verify(tool, apk, "x" * 64)
            def replace(*_):
                new = root / "replacement"
                new.write_bytes(b"apk")  # identical digest, distinct inode
                new.replace(apk)
                return NORMAL
            with patch.object(GATE, "AAPT2_SHA", sha(tool)), patch.object(GATE, "dump", side_effect=replace), self.assertRaises(ValueError):
                GATE.verify(tool, apk, apk_sha)
            def edit(*_):
                apk.write_bytes(b"APK")
                return NORMAL
            with patch.object(GATE, "AAPT2_SHA", sha(tool)), patch.object(GATE, "dump", side_effect=edit), self.assertRaises(ValueError):
                GATE.verify(tool, apk, apk_sha)
            def tool_edit(*_):
                tool.write_bytes(b"changed-tool")
                return NORMAL
            with patch.object(GATE, "AAPT2_SHA", sha(tool)), patch.object(GATE, "dump", side_effect=tool_edit), self.assertRaises(ValueError):
                GATE.verify(tool, apk, sha(apk))

    def test_nonregular_and_bad_tool(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            tool, apk = root / "tool", root / "app.apk"
            tool.write_bytes(b"tool")
            apk.write_bytes(b"apk")
            link = root / "link"; link.symlink_to(apk)
            fifo = root / "fifo"; os.mkfifo(fifo)
            hard = root / "hard"; os.link(apk, hard)
            for path in (link, fifo, root, hard, apk, root/"missing"):
                with self.subTest(path=path.name), self.assertRaises((ValueError, OSError)):
                    GATE.open_regular(path, GATE.MAX_APK)
            hard.unlink()
            with patch.object(GATE, "dump") as dump, self.assertRaises(ValueError):
                GATE.verify(tool, apk, sha(apk))
            dump.assert_not_called()
            sub = root / "sub"; sub.mkdir()
            nested = sub/"nested"; nested.write_bytes(b"x")
            dirlink = root/"dirlink"; dirlink.symlink_to(sub, target_is_directory=True)
            with self.assertRaises(ValueError):
                GATE.open_regular(dirlink/"nested", 10)
            with self.assertRaises(ValueError):
                GATE.open_regular(apk, 1)

    def test_subprocess_refusal_and_output_cap(self):
        # Direct dump helper transport controls, not executable-identity bypasses
        # in verify(). Real verify() always requires the pinned SDK binary hash.
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            tool, apk = root / "tool", root / "app.apk"
            apk.write_bytes(b"x")
            cases = (
                ("nonzero", b"#!/bin/sh\nprintf 'private data' >&2\nexit 7\n", False),
                ("overflow", b"#!/bin/sh\nhead -c 1048576 /dev/zero\n", False),
                ("finite", b"#!/bin/sh\nprintf 'test'\n", True),
            )
            for name, data, ok in cases:
                with self.subTest(name=name):
                    tool.write_bytes(data); tool.chmod(0o700)
                    tfd = os.open(tool, os.O_RDONLY); afd = os.open(apk, os.O_RDONLY)
                    try:
                        with patch.object(GATE, "MAX_DUMP", 4096):
                            if ok:
                                self.assertEqual(GATE.dump(tfd, afd), b"test")
                            else:
                                with self.assertRaises(ValueError):
                                    GATE.dump(tfd, afd)
                    finally:
                        os.close(tfd); os.close(afd)

    def test_existing_owned_watchdog_bounds_blocked_dump(self):
        # The production helper is always called within existing qa_bounded.
        # Exercise that same watchdog on a blocked private transport, without
        # pretending a fake executable satisfies the exact SDK tool digest.
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            tool, apk = root / "tool", root / "app.apk"
            tool.write_bytes(b"#!/bin/sh\nexec sleep 60\n"); tool.chmod(0o700)
            apk.write_bytes(b"x")
            code = ("import os,runpy,sys;"
                    "g=runpy.run_path(sys.argv[1]);"
                    "t=os.open(sys.argv[2],os.O_RDONLY);"
                    "a=os.open(sys.argv[3],os.O_RDONLY);g['dump'](t,a)")
            result = subprocess.run([sys.executable, str(HERE / "qa-owned-timeout.py"),
                                     "1", "--", sys.executable, "-c", code,
                                     str(HERE / "verify-notebook-canvas-resource.py"), str(tool), str(apk)],
                                    capture_output=True, timeout=20)
            self.assertIn(result.returncode, (124, 137))
            self.assertEqual(result.stdout, b"")
            self.assertEqual(result.stderr, b"")

    @unittest.skipUnless("--real" in sys.argv, "optional pinned SDK resource-only fixture control")
    def test_actual_aapt2_fixtures(self):
        tool, normal, collapsed, wrong = map(Path, REAL_ARGS)
        self.assertEqual(sha(tool), GATE.AAPT2_SHA)
        for apk, valid in ((normal, True), (collapsed, False), (wrong, False)):
            with self.subTest(valid=valid, fixture=apk.name):
                result = subprocess.run([sys.executable, str(HERE / "verify-notebook-canvas-resource.py"),
                                         str(tool), str(apk), sha(apk)], capture_output=True, timeout=30)
                self.assertEqual(result.returncode, 0 if valid else 1)
                self.assertEqual(result.stdout, b"Notebook canvas resource preflight verified\n" if valid else b"")
                self.assertEqual(result.stderr, b"" if valid else b"Notebook canvas resource preflight refused\n")

if __name__ == "__main__":
    if "--real" in sys.argv:
        idx = sys.argv.index("--real")
        REAL_ARGS = sys.argv[idx+1:]
        if len(REAL_ARGS) != 4:
            sys.exit("Expected SDK aapt2 and three resource-only fixtures")
        del sys.argv[idx:]
    unittest.main()
