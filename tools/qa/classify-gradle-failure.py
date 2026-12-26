#!/usr/bin/env python3
"""Classify a private Gradle failure using only fixed, content-free labels."""
import hashlib,os,re,stat,sys,xml.etree.ElementTree as ET
from pathlib import Path

def classify(text):
    groups=(
        ('dependency_verification',('Dependency verification failed for configuration','Dependency verification failed','Unable to obtain dependency verification metadata')),
        ('graph_mismatch',('App graph differs from reviewed manifest','Unreviewed app resolution configuration','Unresolved dependency in','Strict dependency checksum and metadata verification is required')),
        ('sdk_configuration',('SDK location not found','Failed to find target with hash string','Failed to install the following Android SDK packages','licenses have not been accepted','Android SDK path not specified')),
        ('daemon_failure',('Gradle build daemon disappeared unexpectedly','Could not connect to the Gradle daemon','Java heap space','OutOfMemoryError')),
        ('dependency_resolution',('Could not resolve all artifacts','Could not resolve all files','Could not resolve plugin artifact','was not found in any of the following sources','Could not resolve all dependencies','PKIX path building failed')),
        ('task_failure',('Execution failed for task','There were failing tests','Compilation error. See log for more details')),
    )
    for label,phrases in groups:
        if any(phrase in text for phrase in phrases):return label
    return 'unknown'
# Exact source-reviewed public evidence, not values learned from a failed fetch.
# A future reviewed pin change must update this diagnostic inventory seal too.
ROOT=Path(__file__).resolve().parents[2]
SEALS={
 "gradle/verification-metadata.xml":"649d47b56e3f503d4bb971384bb01f3c1ccd889f6482ddea1691b3d1712a3414",
 "qa/standard-junit/gradle/verification-metadata.xml":"f56de77e34165334611ed9c181ca2cee1669e8faa32e75c2326708e32cd5a4b2",
 "tools/qa/observed/MAVEN-RESOLVED-ARTIFACT-SHA256.txt":"ce2979b91330176527f91fbeb667eae424d8ba48fff545bbcc0a75c9c3046558",
}
META={"app_gradle":"gradle/verification-metadata.xml","runner_gradle":"qa/standard-junit/gradle/verification-metadata.xml"}
OBS="tools/qa/observed/MAVEN-RESOLVED-ARTIFACT-SHA256.txt"
MAX_LOG=1024*1024
MAX_PIN=1024*1024
TOKEN=r"[A-Za-z0-9._+\-]{1,256}"
IDENTITY=re.compile(TOKEN)
GAV=rf"({TOKEN}):({TOKEN}):({TOKEN})"
FILE=rf"({TOKEN})"
HEADER=re.compile(r"Dependency verification failed for configuration '[^'\r\n]{1,256}':?")
VERBOSE=re.compile(rf"On artifact {FILE} \({GAV}\) in repository '([^'\r\n]{{1,256}})': (.+)")
COMPACT=re.compile(rf"One artifact failed verification: {FILE} \({GAV}\) from repository ([^\r\n]{{1,256}})")
MULTIPLE=re.compile(r"[0-9]{1,9} artifacts failed verification:?")
MISMATCH=re.compile(r"expected a 'sha256' checksum of '([a-fA-F0-9]{64})' but was '([a-fA-F0-9]{64})'")
KINDS={".pom":"metadata_pom",".module":"metadata_module",".jar":"binary_jar",".aar":"binary_aar",".klib":"binary_klib",".zip":"archive_zip"}
# Independently downloaded public alternate marker POM bytes. Diagnostic
# recognition only; these values are NEVER accepted verification pins.
ALTERNATE_MARKER_POMS={
    ("org.jetbrains.kotlin.android","org.jetbrains.kotlin.android.gradle.plugin","2.2.21","org.jetbrains.kotlin.android.gradle.plugin-2.2.21.pom"):
        "45c2d0d6f1f62b1f724900693d48a68f58be3d73602e29f9167489d2332a5fb6",
    ("org.jetbrains.kotlin.plugin.compose","org.jetbrains.kotlin.plugin.compose.gradle.plugin","2.2.21","org.jetbrains.kotlin.plugin.compose.gradle.plugin-2.2.21.pom"):
        "21b88463dbdb8ef26dbbbc57853fadad5d4f002269c30506493f7c9ab0573ac9",
}

def read_checked(relative):
    p=ROOT/relative
    if p.is_symlink() or not p.is_file():raise ValueError()
    with p.open("rb") as f:raw=f.read(MAX_PIN+1)
    if len(raw)>MAX_PIN or hashlib.sha256(raw).hexdigest()!=SEALS[relative]:raise ValueError()
    return raw

def inventory(stage):
    ns="{https://schema.gradle.org/dependency-verification}"
    raw=read_checked(META[stage])
    if b"<!DOCTYPE" in raw or b"<!ENTITY" in raw:raise ValueError()
    doc=ET.fromstring(raw);pins={}
    if doc.tag!=ns+"verification-metadata":raise ValueError()
    for c in doc.findall(ns+"components/"+ns+"component"):
        coord=tuple(c.get(k) for k in ("group","name","version"))
        for a in c.findall(ns+"artifact"):
            key=coord+(a.get("name"),)
            if any(not isinstance(v,str) or not IDENTITY.fullmatch(v) for v in key) or key in pins:raise ValueError()
            values=[h.get("value") for h in a.findall(ns+"sha256")]
            if len(values)!=1 or not re.fullmatch(r"[a-f0-9]{64}",values[0]):raise ValueError()
            pins[key]=("current_pin",values[0])
    if not pins:raise ValueError()
    historical={}
    for line in read_checked(OBS).decode("ascii").splitlines():
        # Exact reviewed file inventory contains SHA256, cache hash, and filename.
        m=re.fullmatch(rf"([a-f0-9]{{64}})  ({TOKEN})/({TOKEN})/({TOKEN})/[a-f0-9]{{38,40}}/({TOKEN})",line)
        if not m:raise ValueError()
        digest,*key=m.groups();key=tuple(key)
        if key in historical:raise ValueError()
        historical[key]=digest
        if key in pins and pins[key][1]!=digest:raise ValueError()
    if not historical:raise ValueError()
    for key,digest in historical.items():pins.setdefault(key,("historical_pin",digest))
    return pins

def detail(subtype,component="unavailable",kind="unavailable",pin="unavailable"):
    return {"subtype":subtype,"component":component,"kind":kind,"pin":pin}

def subtype(message):
    if message=="checksum is missing from verification metadata.":return "checksum_missing"
    m=MISMATCH.fullmatch(message)
    if m and m[1].lower()!=m[2].lower():return "checksum_mismatch"
    if message=="artifact file has been deleted from local cache so verification cannot be performed":return "artifact_deleted"
    return None

def diagnose(text,stage,truncated=False):
    # A truncated tail cannot establish that an earlier conflicting artifact did
    # not exist. Keep the existing broad classification separately; never name a
    # component from only part of the command output.
    if truncated:return detail("tail_only")
    if classify(text)!="dependency_verification":return detail("not_applicable")
    records=set();active=False;headers=0;sections_with_rows=0;section_has_row=False
    unknown=False;ambiguous=False;metadata_unavailable=False;other_verification=False
    for original in text.splitlines():
        line=original.strip()
        header=line[2:] if line.startswith("> ") else line
        if "Unable to obtain dependency verification metadata" in line:
            metadata_unavailable=True
        if "Dependency verification failed" in line:
            other_verification=True
            if HEADER.fullmatch(header):
                if section_has_row:sections_with_rows+=1
                headers+=1;section_has_row=False;active=True
                continue
            # Any unrecognized failure header, including different nesting,
            # before OR after a recognized section invalidates single identity.
            unknown=True;active=False
        row=line[2:] if line.startswith("- ") else line
        artifact_marker=re.search(r"On artifact\b|One artifact failed verification\b|[0-9]+ artifacts failed verification\b",line)
        if artifact_marker:
            other_verification=True
        if not active:
            if artifact_marker:unknown=True
            continue
        if MULTIPLE.fullmatch(row):
            ambiguous=True
        elif row.startswith("On artifact "):
            if row.endswith("multiple problems reported:"):
                ambiguous=True
                continue
            m=VERBOSE.fullmatch(row)
            if not m:
                unknown=True
                continue
            file,group,name,version,repository,message=m.groups()
            reason=subtype(message)
            if reason is None:
                unknown=True
                continue
            expected=MISMATCH.fullmatch(message)
            records.add(((group,name,version,file),reason,expected[1].lower() if expected else None,expected[2].lower() if expected else None,repository))
            section_has_row=True
        elif row.startswith("One artifact failed verification:"):
            m=COMPACT.fullmatch(row)
            if not m:
                unknown=True
                continue
            file,group,name,version,repository=m.groups()
            records.add(((group,name,version,file),"summary_only",None,None,repository));section_has_row=True
        else:
            if artifact_marker:unknown=True
            active=False
        if len(records)>1:ambiguous=True
    if section_has_row:sections_with_rows+=1
    if metadata_unavailable:
        return detail("ambiguous" if other_verification else "metadata_unavailable")
    if ambiguous or (records and (unknown or sections_with_rows!=headers)):
        return detail("ambiguous")
    if unknown:return detail("unrecognized_detail")
    if len(records)!=1:return detail("detail_unavailable")
    key,reason,expected,actual,_repository=next(iter(records))
    try:pins=inventory(stage)
    except (OSError,ValueError,TypeError,KeyError,ET.ParseError,UnicodeError):return detail(reason,pin="inventory_unavailable")
    # Return only values from exact reviewed inventory; no unrecognized GAV/file/repository.
    canonical=next((k for k in pins if k==key),None)
    if canonical is None:return detail(reason,pin="unrecognized")
    if expected is not None and (pins[canonical][0]!="current_pin" or expected!=pins[canonical][1]):
        return detail(reason,pin="inventory_conflict")
    result=detail(reason,":".join(canonical[:3]),KINDS.get(Path(canonical[3]).suffix,"other"),pins[canonical][0])
    # Exact current reviewed artifact + matching expected pin + independently
    # known alternate bytes only. A repository label is not provenance proof.
    if (stage=="app_gradle" and reason=="checksum_mismatch" and expected is not None and
        canonical in ALTERNATE_MARKER_POMS and actual==ALTERNATE_MARKER_POMS[canonical]):
        result["marker_variant"]="known_alternate_marker_bytes"
    return result

def read_tail(path):
    fd=None
    try:
        fd=os.open(path,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK)
        s=os.fstat(fd)
        if not stat.S_ISREG(s.st_mode) or s.st_nlink!=1:raise ValueError()
        with os.fdopen(fd,"rb") as f:
            fd=None
            offset=max(0,s.st_size-MAX_LOG)
            f.seek(offset);data=f.read(MAX_LOG+1)
        truncated=bool(offset or len(data)>MAX_LOG)
        data=data[:MAX_LOG]
        if offset:
            # Drop partial leading line for the existing broad classifier only.
            data=data.partition(b"\n")[2]
        return data.decode("utf-8","replace"),truncated
    finally:
        if fd is not None:os.close(fd)

def render(d):
    # diagnose() only creates fixed categories or exact reviewed public component IDs.
    return ("- Gradle verification detail: "+d["subtype"]+" / component "+d["component"]+
             " / "+d["kind"]+" / "+d["pin"]+
            (" / known_alternate_marker_bytes" if d.get("marker_variant")=="known_alternate_marker_bytes" else ""))

def main(argv):
    if len(argv)==2:
        try:print(classify(read_tail(argv[1])[0]))
        except (OSError,ValueError):print("unknown")
        return 0
    if len(argv)==4 and argv[1]=="detail" and argv[3] in META:
        try:
            text,truncated=read_tail(argv[2]);print(render(diagnose(text,argv[3],truncated)))
        except (OSError,ValueError):print(render(detail("detail_unavailable")))
        return 0
    return 1
if __name__=="__main__":sys.exit(main(sys.argv))
