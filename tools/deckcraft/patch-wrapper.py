#!/usr/bin/env python3
"""Verify the exact historical input and stage the reviewed product visual wrapper."""
import hashlib,pathlib,sys
src=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2]);assert out.is_dir()
historical={'app.js':'aa88a882720043dc9de596e12cfacc62ee7a4305f3153a2cc243062ba38cf245','notes.js':'cf5c3d5af37b15aaa489ce508d01f10fd6338ca949f26f0503982c48704ba6e0','index.html':'138df3067fbb1e24c121a2d4905e6a2ad41578bda051276c1b92378d194d1e73','style.css':'7d00380906ea64a32be64310dfd919146f48707428d8ef0acfcd8f4a490b784e'}
for n,h in historical.items():
 b=(src/n).read_bytes();assert hashlib.sha256(b).hexdigest()==h,n
product=pathlib.Path(__file__).resolve().parent/'product-wrapper'
expected={'app.js': '7c3a655774fa951113935d86259e91321a1cfbd29b5b04a95a12d19abc8cff70', 'deck-edit.js': 'f94495bcf3af0d8b7f6c55198c15865cc530473aa146826048e81d936b0792bd', 'index.html': '8e520b83e800ba6fc9019b47f13e6baa70f5fea1c77a67287bb52538a58e55a2', 'style.css': '90e5c832476b3bb20c3d298afeb10a53b925965da742ccf45ec6ea8e53652e13'}
for n,h in expected.items():
 p=product/n;b=p.read_bytes();assert hashlib.sha256(b).hexdigest()==h,n;assert not (out/n).exists(),n
 (out/n).write_bytes(b)
assert not (out/'notes.js').exists()
(out/'notes.js').write_bytes((src/'notes.js').read_bytes())
