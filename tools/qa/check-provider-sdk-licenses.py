#!/usr/bin/env python3
"""Check existing provider-issued SDK license records only; never generate or accept licenses."""
import hashlib,sys,xml.etree.ElementTree as ET
from pathlib import Path

HERE=Path(__file__).parent
FILES=("cmdline","platform","buildtools","platformtools","emulator","image","ndk")

def accepted(provider_sdk,metadata_dir=HERE/"sdk-package-metadata"):
    required={}
    for name in FILES:
        root=ET.parse(metadata_dir/(name+".xml")).getroot()
        pkg=root.find("localPackage")
        ref=pkg.find("uses-license").get("ref")
        if ref not in {"android-sdk-license"}:
            raise ValueError("unreviewed SDK license reference")
        nodes=[n for n in root.findall("license") if n.get("id")==ref]
        if len(nodes)!=1:raise ValueError("missing reviewed license")
        digest=hashlib.sha1(nodes[0].text.encode("utf-8")).hexdigest()
        required.setdefault(ref,set()).add(digest)
    # SHA1 is the SDK's own acceptance text identifier, not archive integrity.
    # A provider pre-existing record is copied verbatim; no synthesized hash gets written.
    found={}
    for ref,hashes in required.items():
        p=provider_sdk/"licenses"/ref
        if not p.is_file() or p.is_symlink() or p.stat().st_size>65536:raise ValueError("missing provider license")
        data=p.read_bytes()
        if not hashes<=set(data.decode("ascii").split()):raise ValueError("provider license version mismatch")
        found[ref]=data
    return found

def main():
    try:
        provider=Path(sys.argv[1])
        if provider.resolve()!=Path("/usr/local/lib/android/sdk"):raise ValueError("not provider SDK")
        records=accepted(provider)
        if len(sys.argv)==3:
            dest=Path(sys.argv[2])/"licenses"
            dest.mkdir(exist_ok=False)
            for ref,data in records.items():
                (dest/ref).write_bytes(data)
        print("Existing provider SDK license record verified")
    except (OSError,ValueError,TypeError,AttributeError,ET.ParseError,IndexError):
        sys.exit("Provider android-sdk-license missing or does not match exact reviewed terms; no acceptance performed")
if __name__=="__main__":main()
