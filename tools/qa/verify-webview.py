#!/usr/bin/env python3
"""Confirm the actual installed active WebView version, not an advertised package list."""

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

import re,sys
from pathlib import Path
def enabled_version(raw):
    m=re.search(r"(?mi)^\s*Current WebView package \(name, version\):\s*\(([a-zA-Z0-9._]+),\s*([0-9.]+)\)\s*$",raw)
    assert m and int(m[2].split(".")[0])>=97
    return True
if __name__=="__main__":
    try:enabled_version(Path(sys.argv[1]).read_text())
    except Exception:sys.exit("Active WebView missing or incompatible")
