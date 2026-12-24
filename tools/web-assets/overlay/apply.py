#!/usr/bin/env python3

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

import json,hashlib,shutil,sys,pathlib
from rebuild_wrapper import transform
root=pathlib.Path(__file__).parent;docx,sheet,dest=map(pathlib.Path,sys.argv[1:]);dest.mkdir(parents=True,exist_ok=True)
def sha(b):return hashlib.sha256(b).hexdigest()
for rec in json.loads((root/'patches.json').read_text()):
 fmt=rec['format'];base=docx if fmt=='docx' else sheet;target=dest/fmt;shutil.copytree(base,target,dirs_exist_ok=True);p=target/rec['base'];b=p.read_bytes();assert sha(b)==rec['base_sha256'];a=transform(b,fmt);assert sha(a[rec['prefix_size']:])==rec['tail_sha256'];assert sha(a)==rec['result_sha256'];p.write_bytes(a)
 if fmt=='ods':shutil.copyfile(root/'ods-index.html',target/'index.html')
