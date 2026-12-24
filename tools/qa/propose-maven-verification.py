#!/usr/bin/env python3
"""Convert an observed normalized Maven-cache inventory to a review-only XML proposal.
This is NOT configuration locking or independently verified upstream provenance.
Never writes or updates a live Gradle verification file.
"""

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
import collections,re,sys,xml.etree.ElementTree as ET
def convert(src,dest):
    assert not dest.exists() and dest.name.endswith(".proposal.xml")
    values=collections.defaultdict(dict)
    for line in src.read_text().splitlines():
        h,path=line.split(None,1)
        assert re.fullmatch("[0-9a-f]{64}",h)
        group,name,version,cache_hash,artifact=path.split("/")
        assert re.fullmatch("[0-9a-f]{1,64}",cache_hash)
        assert all(re.fullmatch(r"[a-zA-Z0-9._+\-]+",v) for v in (group,name,version,artifact))
        old=values[(group,name,version)].get(artifact)
        assert old in (None,h),"Ambiguous observed artifact bytes"
        values[(group,name,version)][artifact]=h
    ns="https://schema.gradle.org/dependency-verification"
    ET.register_namespace("",ns);ET.register_namespace("xsi","http://www.w3.org/2001/XMLSchema-instance")
    root=ET.Element("{"+ns+"}verification-metadata",{"{http://www.w3.org/2001/XMLSchema-instance}schemaLocation":ns+" "+ns+"/dependency-verification-1.3.xsd"})
    config=ET.SubElement(root,"{"+ns+"}configuration")
    ET.SubElement(config,"{"+ns+"}verify-metadata").text="true"
    ET.SubElement(config,"{"+ns+"}verify-signatures").text="false"
    components=ET.SubElement(root,"{"+ns+"}components")
    for (g,n,v),items in sorted(values.items()):
        comp=ET.SubElement(components,"{"+ns+"}component",{"group":g,"name":n,"version":v})
        for name,h in sorted(items.items()):
            art=ET.SubElement(comp,"{"+ns+"}artifact",{"name":name})
            ET.SubElement(art,"{"+ns+"}sha256",{"value":h,"origin":"Observed local QA artifact; upstream and configuration review required"})
    ET.indent(root);ET.ElementTree(root).write(dest,encoding="utf-8",xml_declaration=True)
    print(f"Review-only proposal: {len(values)} components; {sum(map(len,values.values()))} artifacts")
if __name__=="__main__":convert(Path(sys.argv[1]),Path(sys.argv[2]))
