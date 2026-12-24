#!/usr/bin/env python3
"""Compute content hashes for the reviewed candidate checkout, without changing approval.
Output is a new DRAFT outside the checkout; never commits or dispatches anything."""

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

import argparse,hashlib,json,subprocess
from pathlib import Path
def run(root,output):
    assert not output.exists() and not output.is_symlink()
    assert root not in output.resolve().parents
    assert not subprocess.check_output(["git","-C",str(root),"status","--porcelain","--untracked-files=all"]).strip()
    lock=json.loads((root/"tools/qa/review-lock.example.json").read_text())
    lock["ready"]=False
    lock["review"]={k:False for k in lock["review"]}
    files=subprocess.check_output(["git","-C",str(root),"ls-files","-z"]).split(b"\0")
    hashes={}
    for raw in files:
        if not raw:continue
        n=raw.decode("utf-8")
        if n=="tools/qa/review-lock.json":continue
        path=root/n
        assert path.is_file() and not path.is_symlink()
        with path.open("rb") as f:hashes[n]=hashlib.file_digest(f,"sha256").hexdigest()
    lock["source_sha256"]=hashes
    output.write_text(json.dumps(lock,ensure_ascii=False,indent=2,sort_keys=True)+"\n")
    print("Draft generated; all reviews and readiness remain false. Reviewer must affirm, commit, and dispatch exact final commit + independent lock SHA.")
if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("root",type=Path);p.add_argument("output",type=Path)
    a=p.parse_args();run(a.root.resolve(),a.output.resolve())
