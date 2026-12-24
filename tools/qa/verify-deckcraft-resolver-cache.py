#!/usr/bin/env python3
"""Check resolver-only archive completion against the unchanged locked source graph."""
from pathlib import Path
import hashlib,re,sys,tomllib
def require(ok,msg):
    if not ok: raise ValueError(msg)
def verify(home,lock_path,extra_manifest,tree,normal_tree,expected_normal,source_root):
    lock=tomllib.loads(lock_path.read_text('utf-8'))['package']
    locked={}
    for p in lock:
        if p.get('source')=='registry+https://github.com/rust-lang/crates.io-index':
            name=p['name']+'-'+p['version']+'.crate'
            require(name not in locked,'Ambiguous registry package in Cargo.lock')
            require(re.fullmatch(r'[0-9a-f]{64}',p['checksum']) is not None,'Malformed pinned SHA')
            locked[name]=p['checksum']
    extras={}
    for line in extra_manifest.read_text('utf-8').splitlines():
        h,n=line.split()
        require(re.fullmatch(r'[A-Za-z0-9_+.-]+\.crate',n) is not None and n not in extras,'Unsafe duplicate archive name')
        require(h==locked.get(n),'Resolver archive differs from Cargo.lock')
        extras[n]=h
    require(len(extras)==38,'Expected exact resolver-only inventory')
    # Verify existing cache archives against official registry checksums; no alternate source or mutation.
    archives={}
    for path in (home/'registry/cache').glob('*/*.crate'):
        require(path.is_file() and not path.is_symlink(),'Unexpected cache entry type')
        n=path.name;require(n not in archives and n in locked,'Unknown or duplicate registry archive')
        with path.open('rb') as f:actual=hashlib.file_digest(f,'sha256').hexdigest()
        require(actual==locked[n],'Cargo cache checksum mismatch')
        archives[n]=actual
    require(all(archives.get(n)==h for n,h in extras.items()),'Resolver-only archive missing')
    rows=tree.read_text('utf-8').splitlines()
    active=set()
    for line in rows:
        m=re.match(r'^([^ ]+) v([^ |]+)(?: |\|)',line)
        require(m is not None,'Malformed target graph row')
        active.add(m.group(1)+'-'+m.group(2)+'.crate')
    require(not (active & set(extras)),'Resolver-only archive entered emitted WASM graph')
    require(not any(re.match(r'^(?:craft-video|craft-audio|symphonia[^ ]*|rav1e|av-scenechange) v',line) for line in rows),'Unexpected audio/video decoder or resolver-only codec in target')
    root=str(source_root.resolve())
    actual={l.replace(root,'<deckcraft-source>').removesuffix(' (*)') for l in normal_tree.read_text('utf-8').splitlines()}
    expected=set(expected_normal.read_text('utf-8').splitlines())
    require(len(expected)==236 and actual==expected,'Restricted normal target inventory differs')
    return len(archives),len(extras),len(actual)
if __name__=='__main__':
    try:
        if len(sys.argv)!=8:raise ValueError('Expected seven arguments')
        a=verify(*map(Path,sys.argv[1:]))
        print('Pinned cache archives verified: %d; resolver-only: %d; restricted normal rows: %d.'%a)
    except Exception:sys.exit('DeckCraft resolver cache/graph verification failed closed')
