#!/usr/bin/env python3
"""Verify the exact historical input and stage the reviewed product visual wrapper."""
import hashlib,pathlib,sys
src=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2]);assert out.is_dir()
historical={'app.js':'aa88a882720043dc9de596e12cfacc62ee7a4305f3153a2cc243062ba38cf245','notes.js':'cf5c3d5af37b15aaa489ce508d01f10fd6338ca949f26f0503982c48704ba6e0','index.html':'138df3067fbb1e24c121a2d4905e6a2ad41578bda051276c1b92378d194d1e73','style.css':'7d00380906ea64a32be64310dfd919146f48707428d8ef0acfcd8f4a490b784e'}
for n,h in historical.items():
 b=(src/n).read_bytes();assert hashlib.sha256(b).hexdigest()==h,n
product=pathlib.Path(__file__).resolve().parent/'product-wrapper'
expected={'app.js': '0e445fc4740b243e40e4fb77252f9770c9c992aa371ca8c67b82738ba01e7547', 'deck-edit.js': '32964760513cfc1e148591c1185e110b0f4713e09427c078ae3a985027442ba2', 'index.html': '8e520b83e800ba6fc9019b47f13e6baa70f5fea1c77a67287bb52538a58e55a2', 'style.css': '90e5c832476b3bb20c3d298afeb10a53b925965da742ccf45ec6ea8e53652e13'}
for n,h in expected.items():
 p=product/n;b=p.read_bytes();assert hashlib.sha256(b).hexdigest()==h,n;assert not (out/n).exists(),n
 (out/n).write_bytes(b)
assert not (out/'notes.js').exists()
(out/'notes.js').write_bytes((src/'notes.js').read_bytes())
