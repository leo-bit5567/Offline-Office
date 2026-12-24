#!/usr/bin/env python3
"""Read existing provider SDK license record only, following the official canonical text hash."""
import hashlib,os,re,stat,sys,xml.etree.ElementTree as ET
from pathlib import Path

HERE=Path(__file__).parent
APPROVED_PROVIDER=Path("/usr/local/lib/android/sdk")
TERMS_ID="android-sdk-license"
CANONICAL_SHA1="24333f8a63b6825ea9c5514f83c2829b004d1fee"
# Exact reviewed package metadata, independently also covered by the candidate content-tree lock.
METADATA_SHA256={
    'buildtools':'9691c1fc1473ef06b0a3d6dcfb660f37bcd8d4da74ab352ea7249f9b3c8e5be6',
    'cmdline':'118fcdec0468becf6107a6c8fc94acd729a0f79e967b1a08af2143ef3e69728d',
    'emulator':'3d7dda7efb83d5f057cf156e7b071fa4a647dc219fcf006cd438b6d6be49580d',
    'image':'8e1475bbfaae3438438a8330a1c67a1b2d99c9e2413483424f941a8ecfe19a3f',
    'ndk':'5cd565f1ad32e726c472a28e25e7d16b3840396093ee6476ca812cc4029c01e7',
    'platform':'ff8a9a37da736e861fa8985bc894000277639b6d53e93af1027b6ca85973ed4b',
    'platformtools':'c01889cfe4789a6dc20ce050eea7acb01b13c133364bc507a27dd43d086fb1fa',
}
FILES=tuple(METADATA_SHA256)
class LicenseGateError(ValueError):
    """Fixed content-free diagnostic state."""
def fail(reason):raise LicenseGateError(reason)
def canonical_terms(text):
    # Official com.android.repository.impl.meta.TrimStringAdapter, applied by JAXB
    # to LicenseType.value before License.getLicenseHash(). Java regex \s here is ASCII.
    text=re.sub(r"(?<=\s)[ \t]*","",text,flags=re.ASCII)
    text=re.sub(r"(?<!\n)\n(?!\n)"," ",text)
    text=re.sub(r" +"," ",text)
    # Java String.trim() removes only codepoints <= U+0020, not Unicode whitespace.
    return text.strip("".join(chr(c) for c in range(33)))
def reviewed_terms(metadata_dir=HERE/"sdk-package-metadata"):
    required=set()
    if not metadata_dir.is_dir() or metadata_dir.is_symlink():fail("pinned_metadata_invalid")
    for name,pin in METADATA_SHA256.items():
        try:
            path=metadata_dir/(name+".xml")
            if not path.is_file() or path.is_symlink() or path.stat().st_size>131072:fail("pinned_metadata_invalid")
            data=path.read_bytes()
            if hashlib.sha256(data).hexdigest()!=pin:fail("pinned_metadata_invalid")
            if b"<!DOCTYPE" in data or b"<!ENTITY" in data:fail("pinned_metadata_invalid")
            root=ET.fromstring(data);local=root.findall("localPackage")
            if len(local)!=1:fail("pinned_metadata_invalid")
            ref=local[0].find("uses-license")
            if ref is None or ref.get("ref")!=TERMS_ID:fail("pinned_metadata_invalid")
            nodes=[n for n in root.findall("license") if n.get("id")==TERMS_ID]
            if len(nodes)!=1 or nodes[0].text is None:fail("pinned_metadata_invalid")
            digest=hashlib.sha1(canonical_terms(nodes[0].text).encode("utf-8")).hexdigest()
            if digest!=CANONICAL_SHA1:fail("pinned_metadata_invalid")
            required.add(digest)
        except (OSError,ET.ParseError,TypeError,AttributeError):fail("pinned_metadata_invalid")
    if len(FILES)!=7 or required!={CANONICAL_SHA1}:fail("pinned_metadata_invalid")
    return required
def require_receipt(data,required):
    if not isinstance(data,bytes) or len(data)>65536:fail("provider_sdk_license_unsafe")
    try:lines=set(re.split(r"\r\n|\r|\n",data.decode("ascii")))
    except UnicodeDecodeError:fail("provider_sdk_license_unsafe")
    if not required<=lines:fail("provider_sdk_license_hash_mismatch")

def accepted(provider_sdk,metadata_dir=HERE/"sdk-package-metadata"):
    required=reviewed_terms(metadata_dir)
    # Refuse symlink root/dir/receipt; open via directory descriptors so the file
    # cannot be redirected by a path substitution between a check and its read.
    if provider_sdk.is_symlink():fail("provider_sdk_path_not_approved")
    try:
        root_fd=os.open(provider_sdk,os.O_RDONLY|os.O_DIRECTORY|os.O_NOFOLLOW)
    except OSError:fail("provider_sdk_path_not_approved")
    try:
        try:dir_fd=os.open("licenses",os.O_RDONLY|os.O_DIRECTORY|os.O_NOFOLLOW,dir_fd=root_fd)
        except FileNotFoundError:fail("provider_sdk_license_missing")
        except OSError:fail("provider_sdk_license_unsafe")
        try:
            try:fd=os.open(TERMS_ID,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK,dir_fd=dir_fd)
            except FileNotFoundError:fail("provider_sdk_license_missing")
            except OSError:fail("provider_sdk_license_unsafe")
            try:
                info=os.fstat(fd)
                if not stat.S_ISREG(info.st_mode) or info.st_size>65536:fail("provider_sdk_license_unsafe")
                with os.fdopen(fd,"rb",closefd=False) as receipt:data=receipt.read(65537)
                if len(data)>65536:fail("provider_sdk_license_unsafe")
            finally:os.close(fd)
        finally:os.close(dir_fd)
    finally:os.close(root_fd)
    # Official License.checkAccepted requires a whole line matching the exact hash;
    # no stripping or accepting an embedded token on an arbitrary whitespace line.
    require_receipt(data,required)
    # Retain ALL original bytes, including any other pre-existing receipt lines.
    # No receipt content is generated or written to the provider SDK.
    return {TERMS_ID:data}
def copy_existing(records,dest_sdk):
    if set(records)!={TERMS_ID} or not dest_sdk.is_dir() or dest_sdk.is_symlink():fail("provider_sdk_license_copy_blocked")
    require_receipt(records[TERMS_ID],{CANONICAL_SHA1})
    # Private isolated SDK must be separate from the provider. Never overwrite.
    dest_real=dest_sdk.resolve()
    if dest_real==APPROVED_PROVIDER or APPROVED_PROVIDER in dest_real.parents:fail("provider_sdk_license_copy_blocked")
    try:
        dest=dest_sdk/"licenses";dest.mkdir(exist_ok=False)
        with (dest/TERMS_ID).open("xb") as receipt:receipt.write(records[TERMS_ID])
    except OSError:fail("provider_sdk_license_copy_blocked")
def main():
    try:
        if len(sys.argv) not in (2,3):fail("provider_sdk_path_not_approved")
        provider=Path(sys.argv[1])
        if provider!=APPROVED_PROVIDER or provider.resolve()!=APPROVED_PROVIDER:fail("provider_sdk_path_not_approved")
        records=accepted(provider)
        if len(sys.argv)==3:copy_existing(records,Path(sys.argv[2]))
        print("Existing provider SDK license record verified")
    except LicenseGateError as e:
        sys.exit("Provider SDK license gate blocked: "+str(e)+"; no acceptance performed")
    except (OSError,ValueError,TypeError,AttributeError):
        sys.exit("Provider SDK license gate blocked: provider_sdk_license_unsafe; no acceptance performed")
if __name__=="__main__":main()
