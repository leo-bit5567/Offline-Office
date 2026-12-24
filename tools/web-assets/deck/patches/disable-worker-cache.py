#!/usr/bin/env python3

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

# Verified transformation of original official deployed worker bytes only.
import hashlib,sys,pathlib
src=pathlib.Path(sys.argv[1]).read_bytes()
assert hashlib.sha256(src).hexdigest()=="710a3ec9b7646d6b46794a6165f9fab2b58a2fa5842f0a8f5d2aa4f2f72c2168"
old=b'typeof caches>`u`?null:await caches.open(`craftbridge-engines`).catch(()=>null)'
assert src.count(old)==1
result=src.replace(old,b'null')
assert hashlib.sha256(result).hexdigest()=="60996f698a4f28c2eafb40b8d33df8278c66ffbfa40d0e009e248e0d2c08383e"
pathlib.Path(sys.argv[2]).write_bytes(result)
