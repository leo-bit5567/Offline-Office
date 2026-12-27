#!/usr/bin/env python3
"""Restore reviewed source-only postimages from exact, already fetched public source pins."""
import argparse
import hashlib
import json
import pathlib
import subprocess

def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()

def relative(value):
    p=pathlib.PurePosixPath(value)
    if p.is_absolute() or '..' in p.parts or not p.parts:
        raise ValueError('Unexpected relative path')
    return p

def main():
    p=argparse.ArgumentParser()
    p.add_argument('--omnitext',required=True,type=pathlib.Path)
    p.add_argument('--craftbridge',required=True,type=pathlib.Path)
    p.add_argument('--fontshelf',required=True,type=pathlib.Path)
    p.add_argument('--out',required=True,type=pathlib.Path,help='New directory only; never overwrite existing source')
    a=p.parse_args()
    here=pathlib.Path(__file__).resolve().parent
    manifest=json.loads((here/'upstream-source-reconstruction.json').read_text())
    patch=here/'upstream-source-adaptations.patch'
    if sha(patch)!=manifest['adaptation_patch_sha256']:
        raise ValueError('Adaptation patch hash mismatch')
    roots={key:getattr(a,key).resolve() for key in ('omnitext','craftbridge','fontshelf')}
    for name,root in roots.items():
        head=subprocess.check_output(['git','-C',str(root),'rev-parse','HEAD'],text=True).strip()
        if head!=manifest['upstreams'][name]['commit']:
            raise ValueError('Wrong upstream commit: '+name)
    records=manifest['files']
    if len(records)!=106 or len({r['product_path'] for r in records})!=106 or sum(r['adapted'] for r in records)!=25:
        raise ValueError('Unexpected source inventory')
    a.out.mkdir(parents=True,exist_ok=False)
    for r in records:
        target=relative(r['product_path'])
        if not str(target).startswith('tools/pdfcraft-product/'):
            raise ValueError('Unexpected product subtree')
        source=roots[r['upstream']]/relative(r['upstream_path'])
        if source.is_symlink() or not source.is_file() or sha(source)!=r['upstream_sha256']:
            raise ValueError('Upstream input differs: '+str(target))
        dest=a.out/target
        dest.parent.mkdir(parents=True,exist_ok=True)
        dest.write_bytes(source.read_bytes())
    subprocess.run(['git','apply','--check',str(patch)],cwd=a.out,check=True)
    subprocess.run(['git','apply',str(patch)],cwd=a.out,check=True)
    for r in records:
        if sha(a.out/relative(r['product_path']))!=r['candidate_sha256']:
            raise ValueError('Reconstruction differs: '+r['product_path'])
    print('106/106 verified source postimages; no binary inputs or Android runtime verification')

if __name__=='__main__':
    main()
