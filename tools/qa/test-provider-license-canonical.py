#!/usr/bin/env python3
"""Explicit temporary synthetic negatives; never inspect or write a real SDK receipt."""
import hashlib,importlib.util,pathlib,shutil,tempfile,unittest,xml.etree.ElementTree as ET
HERE=pathlib.Path(__file__).parent
spec=importlib.util.spec_from_file_location("provider","%s/check-provider-sdk-licenses.py"%HERE)
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)

class Check(unittest.TestCase):
    def expect(self,reason,f):
        with self.assertRaises(m.LicenseGateError) as caught:f()
        self.assertEqual(str(caught.exception),reason)
    def test_exact_seven_canonical(self):
        self.assertEqual(m.reviewed_terms(),{m.CANONICAL_SHA1})
        self.assertEqual(len(m.FILES),7)
        for k in m.FILES:
            p=HERE/"sdk-package-metadata"/(k+".xml")
            node=ET.parse(p).getroot().find("license")
            self.assertEqual(hashlib.sha256(p.read_bytes()).hexdigest(),m.METADATA_SHA256[k])
            self.assertEqual(hashlib.sha1(node.text.encode()).hexdigest(),"efa68a6b3c661d18699d5c026771d5911cdc2f83")
            self.assertEqual(hashlib.sha1(m.canonical_terms(node.text).encode()).hexdigest(),"24333f8a63b6825ea9c5514f83c2829b004d1fee")
    def test_java_whitespace_semantics(self):
        self.assertEqual(m.canonical_terms("  a  b\n\t c\n\n d  "),"a b c\n\nd")
        self.assertEqual(m.canonical_terms("\u00a0 a \u00a0"),"\u00a0 a \u00a0")
    def test_missing_raw_wrong_modified_line(self):
        with tempfile.TemporaryDirectory() as t:
            root=pathlib.Path(t);self.expect("provider_sdk_license_missing",lambda:m.accepted(root))
            d=root/"licenses";d.mkdir();p=d/m.TERMS_ID
            self.expect("provider_sdk_license_missing",lambda:m.accepted(root))
            for bad in (b"\n",b"0"*40+b"\n",b"efa68a6b3c661d18699d5c026771d5911cdc2f83\n",
                        m.CANONICAL_SHA1.encode()+b" \n",b"\t"+m.CANONICAL_SHA1.encode()+b"\n",
                        b"prefix "+m.CANONICAL_SHA1.encode()+b" suffix\n"):
                p.write_bytes(bad)
                self.expect("provider_sdk_license_hash_mismatch",lambda:m.accepted(root))
                self.assertEqual(p.read_bytes(),bad)
    def test_only_exact_existing_record_copied(self):
        with tempfile.TemporaryDirectory() as t:
            base=pathlib.Path(t);root=base/"synthetic-sdk";root.mkdir();d=root/"licenses";d.mkdir();p=d/m.TERMS_ID
            # Deliberately test line framing and untouched historical lines; purely temporary synthetic data.
            for content in (m.CANONICAL_SHA1.encode(),b"0"*40+b"\r\n"+m.CANONICAL_SHA1.encode()+b"\r\n"):
                p.write_bytes(content);before=p.read_bytes()
                verified=m.accepted(root);self.assertEqual(verified,{m.TERMS_ID:before})
                private=pathlib.Path(tempfile.mkdtemp(dir=base));m.copy_existing(verified,private)
                self.assertEqual((private/"licenses"/m.TERMS_ID).read_bytes(),before)
                self.assertEqual(p.read_bytes(),before)
                self.expect("provider_sdk_license_copy_blocked",lambda:m.copy_existing(verified,private))
    def test_symlink_root_directory_and_file(self):
        with tempfile.TemporaryDirectory() as t:
            base=pathlib.Path(t);root=base/"sdk";root.mkdir();other=base/"other";other.mkdir()
            (other/m.TERMS_ID).write_text(m.CANONICAL_SHA1+"\n")
            alias=base/"alias";alias.symlink_to(root,target_is_directory=True)
            self.expect("provider_sdk_path_not_approved",lambda:m.accepted(alias))
            d=root/"licenses";d.symlink_to(other,target_is_directory=True)
            self.expect("provider_sdk_license_unsafe",lambda:m.accepted(root))
            d.unlink();d.mkdir();p=d/m.TERMS_ID;p.symlink_to(other/m.TERMS_ID)
            self.expect("provider_sdk_license_unsafe",lambda:m.accepted(root))
    def test_mutated_missing_and_symlink_metadata(self):
        with tempfile.TemporaryDirectory() as t:
            root=pathlib.Path(t);meta=root/"metadata";shutil.copytree(HERE/"sdk-package-metadata",meta)
            p=meta/"cmdline.xml";original=p.read_bytes()
            # Even whitespace-only metadata file changes require new reviewed full-file pins.
            p.write_bytes(original+b"\n");self.expect("pinned_metadata_invalid",lambda:m.reviewed_terms(meta))
            p.write_bytes(original.replace(b"Terms and Conditions",b"Changed synthetic terms",1))
            self.expect("pinned_metadata_invalid",lambda:m.reviewed_terms(meta))
            p.unlink();self.expect("pinned_metadata_invalid",lambda:m.reviewed_terms(meta))
            p.symlink_to(HERE/"sdk-package-metadata"/"cmdline.xml")
            self.expect("pinned_metadata_invalid",lambda:m.reviewed_terms(meta))
    def test_oversize_or_non_ascii_receipt(self):
        with tempfile.TemporaryDirectory() as t:
            root=pathlib.Path(t);d=root/"licenses";d.mkdir();p=d/m.TERMS_ID
            for b in (b"x"*65537,b"\xff\n"+m.CANONICAL_SHA1.encode()):
                p.write_bytes(b);self.expect("provider_sdk_license_unsafe",lambda:m.accepted(root))
if __name__=="__main__":unittest.main()
