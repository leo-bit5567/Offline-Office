#!/usr/bin/env python3
"""Reject shell exit-zero false positives; require exact AndroidJUnitRunner successful methods."""

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

import re,sys
from pathlib import Path
EXPECTED={
 "qa.officeshell.labqa.DocxSmokeTest":{
  "a_standardRunnerDiscoveryAndExactIdentity","b_exactGenericResolver","c_actualGrantedDocxVisibleEditSaveReopen"},
 "qa.officeshell.labqa.SafFaultTest":{
  "exactFixtureGrantNegativeThenPositive","grantedWriteRefusalDoesNotVerifyOrModifyOriginal",
  "readbackMismatchAndNondeletableOutputNeverVerify","revokedDestinationRefusedBeforeWrite",
  "sameStagedBytesRetryInNewGrantedOutput","originalAndFileUriRefusedBeforeAnyWrite"}
}
def verify(raw,count,klass):
    assert klass in EXPECTED and count==len(EXPECTED[klass])
    assert len(raw)<2*1024*1024
    assert not re.search(r"FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|Process crashed|shortMsg=",raw,re.I)
    assert re.search(r"(?m)^INSTRUMENTATION_CODE: -1\s*$",raw)
    assert re.search(r"(?m)^OK \("+str(count)+r" tests?\)\s*$",raw)
    current={};completed=[]
    for line in raw.splitlines():
        m=re.fullmatch(r"INSTRUMENTATION_STATUS: (class|test)=(.*)",line.strip())
        if m:current[m[1]]=m[2]
        m=re.fullmatch(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)",line.strip())
        if m:
            code=int(m[1]);assert code in (0,1,2),code
            if code==0:
                assert current.get("class")==klass and current.get("test") in EXPECTED[klass]
                completed.append(current["test"])
            current={}
    assert len(completed)==count and set(completed)==EXPECTED[klass]
if __name__=="__main__":
    try:verify(Path(sys.argv[1]).read_text(errors="strict"),int(sys.argv[2]),sys.argv[3])
    except Exception:sys.exit("Instrumentation result not fully verified")
