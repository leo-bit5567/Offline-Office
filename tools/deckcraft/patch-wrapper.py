#!/usr/bin/env python3
"""Apply narrow new worker URL / explicit playback disclosure to exact project-owned v9 wrapper."""

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

import hashlib,pathlib,sys
src=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2]);assert out.is_dir()
expected={'app.js':'aa88a882720043dc9de596e12cfacc62ee7a4305f3153a2cc243062ba38cf245','notes.js':'cf5c3d5af37b15aaa489ce508d01f10fd6338ca949f26f0503982c48704ba6e0','index.html':'138df3067fbb1e24c121a2d4905e6a2ad41578bda051276c1b92378d194d1e73','style.css':'7d00380906ea64a32be64310dfd919146f48707428d8ef0acfcd8f4a490b784e'}
for n,h in expected.items():
 p=src/n;b=p.read_bytes();assert hashlib.sha256(b).hexdigest()==h,n;assert not (out/n).exists(),n
 if n=='app.js':
  old=b'./assets/worker-BinmvJnj.js';assert b.count(old)==1;b=b.replace(old,b'./assets/worker.js')
 if n=='index.html':
  old=b'Other objects, hyperlinks, fields and charts are preview-only.';assert b.count(old)==1;b=b.replace(old,old+b' Embedded audio and video remain in the copied package; playback, editing and generating new poster frames are unavailable. Existing poster images may be shown.')
 (out/n).write_bytes(b)
