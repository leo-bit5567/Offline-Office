#!/usr/bin/env python3
"""Check exact public JVM test inventory, no false green if a class/test was skipped."""
import hashlib,json,sys,xml.etree.ElementTree as ET
from pathlib import Path

def verify(directory,inventory):
    # The exact 125 reviewed names match the native lane's independently
    # approved recovery and ordinary EPUB save deltas; neither count alone nor a substituted name is evidence.
    if not inventory.is_file() or inventory.is_symlink():raise ValueError("wrong reviewed inventory")
    raw=inventory.read_bytes()
    if hashlib.sha256(raw).hexdigest()!="942e8dbf64d913aeacaa86937110821b386374c3e93b4405ffb85ae3cf6293a9":raise ValueError("wrong reviewed inventory")
    d=json.loads(raw)
    expected={tuple(t) for t in d["expected"]}
    omitted={tuple(t) for t in d["omitted_browser_fixture_tests"]}
    if len(d["expected"])!=125 or len(expected)!=125 or len(d["omitted_browser_fixture_tests"])!=2 or len(omitted)!=2 or expected & omitted:raise ValueError("wrong reviewed inventory")
    found=set()
    files=list(directory.glob("TEST-*.xml"))
    if not files:raise ValueError("no test evidence")
    for p in files:
        r=ET.parse(p).getroot()
        cases=r.findall("testcase")
        if r.tag!="testsuite" or int(r.get("tests","-1"))!=len(cases) or any(r.get(k)!="0" for k in ("failures","errors","skipped")):raise ValueError("failed or skipped tests")
        for t in cases:
            identity=(t.get("classname"),t.get("name"))
            if identity in found or any(t.find(tag) is not None for tag in ("failure","error","skipped")):raise ValueError("invalid test result")
            found.add(identity)
    if found!=expected:raise ValueError("test inventory mismatch")
    return len(found)
if __name__=="__main__":
    try:print(f"Verified {verify(Path(sys.argv[1]),Path(sys.argv[2]))} public JVM tests; 2 browser-fixture-dependent tests outside public CI scope")
    except (ValueError,TypeError,KeyError,OSError,ET.ParseError,IndexError):sys.exit("Public JVM test gate failed")
