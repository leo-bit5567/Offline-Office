#!/usr/bin/env python3
"""Native-lane-only, exact 120 public JVM test identities; integrated lane remains 117."""
import hashlib,json,sys,xml.etree.ElementTree as ET
from pathlib import Path

BASELINE_SHA256='1eb346ec0a785a2412b332e11a0c74c47da60da9d784a11cec17965096ebe2bb'
NATIVE_SHA256='08dbf895a173dabcfe8af678192f8048b5190c9fda2fdd450e5024a26cc4ec1c'
ADDITIONS={
    ('org.example.officeshell.recovery.NativeRecoveryIndexTest','invalidEpubPreflightCannotConsumeQuotaOrDiscardExistingRecovery'),
    ('org.example.officeshell.recovery.TabSessionManagerTest','startupWaitsForOwnerWithoutForcingDirtySessionOrLosingVerifiedBytes'),
    ('org.example.officeshell.recovery.TabSessionManagerTest','startupCancellationAndCorruptLayoutAreNotAnOwnershipBypass'),
}
def need(ok):
    if not ok:raise ValueError('Native JVM test gate failed')
def pinned_inventory(path,digest):
    need(path.is_file() and not path.is_symlink())
    raw=path.read_bytes();need(0<len(raw)<1024*1024 and hashlib.sha256(raw).hexdigest()==digest)
    def strict(pairs):
        out={}
        for k,v in pairs:need(k not in out);out[k]=v
        return out
    d=json.loads(raw,object_pairs_hook=strict);need(type(d) is dict and set(d)=={'expected','omitted_browser_fixture_tests'})
    def identities(rows):
        need(type(rows) is list and all(type(t) is list and len(t)==2 and all(type(s) is str and s for s in t) for t in rows))
        result={tuple(t) for t in rows};need(len(result)==len(rows));return result
    expected=identities(d['expected']);omitted=identities(d['omitted_browser_fixture_tests'])
    need(len(omitted)==2 and not expected&omitted);return expected,omitted

def inventory(baseline,native):
    old,old_omitted=pinned_inventory(baseline,BASELINE_SHA256)
    expected,omitted=pinned_inventory(native,NATIVE_SHA256)
    need(len(old)==117 and len(ADDITIONS)==3 and not old&ADDITIONS and not old_omitted&ADDITIONS)
    need(len(expected)==120 and expected==old|ADDITIONS and omitted==old_omitted)
    return expected

def verify(directory,baseline,native):
    expected=inventory(baseline,native);found=set()
    files=list(directory.glob('TEST-*.xml'));need(bool(files))
    for path in files:
        need(path.is_file() and not path.is_symlink())
        suite=ET.parse(path).getroot();cases=suite.findall('testcase')
        need(suite.tag=='testsuite' and int(suite.get('tests','-1'))==len(cases) and all(suite.get(k)=='0' for k in ('failures','errors','skipped')))
        for case in cases:
            identity=(case.get('classname'),case.get('name'))
            need(identity not in found and all(case.find(tag) is None for tag in ('failure','error','skipped')))
            found.add(identity)
    need(found==expected);return len(found)

if __name__=='__main__':
    try:
        need(__debug__ and len(sys.argv)==4)
        total=verify(Path(sys.argv[1]),Path(sys.argv[2]),Path(sys.argv[3]))
        print(f'Verified {total} native public JVM tests; 2 browser-fixture-dependent tests outside public CI scope')
    except (ValueError,TypeError,KeyError,OSError,ET.ParseError,IndexError):sys.exit('Native public JVM test gate failed')
