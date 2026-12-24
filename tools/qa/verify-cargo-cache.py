#!/usr/bin/env python3
"""Verify all conservative prior DeckCraft notice crate archive pins before offline build."""

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
import hashlib,json,sys
def verify(home,manifest):
    rows=json.loads(manifest.read_text())
    registry={r["name"]+"-"+r["version"]:r["archive_sha256"] for r in rows if r.get("archive_sha256")}
    assert len(registry)==195
    for name,digest in registry.items():
        matches=list((home/"registry/cache").glob("*/"+name+".crate"))
        assert len(matches)==1
        with matches[0].open("rb") as f:assert hashlib.file_digest(f,"sha256").hexdigest()==digest
if __name__=="__main__":
    try:verify(Path(sys.argv[1]),Path(sys.argv[2]))
    except Exception:sys.exit("Required pinned Cargo cache incomplete or mismatched; review and prepare before build")
