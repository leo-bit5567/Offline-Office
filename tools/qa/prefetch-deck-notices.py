#!/usr/bin/env python3
"""Prefetch exactly the five pinned VCS-only DeckCraft notices, never any engine input."""
import argparse, hashlib, http.client, pathlib, shutil, socket, ssl, time
import urllib.error, urllib.request

# Exact already-reviewed prior notice inventory, not additional dependency sources.
PINNED = {
 ('23f18e03dc49df91622fe2a76176497404e46ced8a715d9d2b67a7446571cca3','accesskit-0.25.1','LICENSE-MIT','https://raw.githubusercontent.com/AccessKit/accesskit/ce8164ba92995cfa86005b6259115e08c8244253/LICENSE-MIT'),
 ('c0c56f26d9c051cac4d200c34c84e7ae9aaa853e01a982a1df08b09931e518ae','alloc-stdlib-0.3.0','LICENSE','https://raw.githubusercontent.com/dropbox/rust-alloc-no-stdlib/0a81fd6928ea3b33c8cd484aa4575d50ffb98012/LICENSE'),
 ('47e00f18b265d350a2860d3899f17dd1c7689b966545e929df8ffa7033f5acdc','i_key_sort-0.12.0','LICENSE.upstream','https://raw.githubusercontent.com/iShape-Rust/iKeySort/688424e09b7758d04e62e350160d164c7384f54b/LICENSE'),
 ('59899c6091b540582ed617e8eeaac4919dc985ccfc35459ee9752b699be5205b','i_overlay-9.1.0','LICENSE-APACHE','https://raw.githubusercontent.com/iShape-Rust/iOverlay/117637e3a65804973da2bfd7c59f42773f4dcc0d/LICENSE-APACHE'),
 ('260cc580f53a756821a0f35475e2cd6da790f8fed0efc058252fe1bed8f2689e','i_overlay-9.1.0','LICENSE-MIT','https://raw.githubusercontent.com/iShape-Rust/iOverlay/117637e3a65804973da2bfd7c59f42773f4dcc0d/LICENSE-MIT'),
}
LIMIT=2*1024*1024
ATTEMPTS=3
TIMEOUT=20

class NoRedirect(urllib.request.HTTPRedirectHandler):
 def redirect_request(self,*args,**kwargs): return None

def inventory(path):
 rows=[]
 for line in path.read_text(encoding='utf-8').splitlines():
  if not line or line.startswith('#'):continue
  fields=tuple(line.split('\t'))
  if len(fields)!=4:raise ValueError('Malformed notice inventory')
  if fields[3]!='archive':rows.append(fields)
 if len(rows)!=5 or set(rows)!=PINNED:raise ValueError('Unexpected VCS notice inventory')
 return sorted(rows)

def transport_failure(err):
 if isinstance(err,urllib.error.HTTPError):return err.code in {408,429} or 500<=err.code<=599
 if isinstance(err,urllib.error.URLError):err=err.reason
 # Certificate, redirect, 4xx, malformed content and digest errors are permanent.
 if isinstance(err,ssl.SSLError):return False
 return isinstance(err,(TimeoutError,ConnectionError,socket.gaierror,http.client.IncompleteRead,http.client.RemoteDisconnected))

def fetch(row,opener,sleep=time.sleep):
 h,p,n,url=row
 if row not in PINNED:raise ValueError('Unreviewed notice source')
 for attempt in range(ATTEMPTS):
  try:
   req=urllib.request.Request(url,headers={'Accept':'text/plain','User-Agent':'OfflineOffice-pinned-notice-prefetch'})
   with opener.open(req,timeout=TIMEOUT) as response:
    if response.status!=200 or response.geturl()!=url:raise ValueError('Unexpected notice response')
    b=response.read(LIMIT+1)
  except (OSError,http.client.HTTPException) as exc:
   if attempt+1==ATTEMPTS or not transport_failure(exc):raise
   sleep(1+attempt)
   continue
  # Proven exact bytes only. Integrity failures never retry or create output.
  if len(b)>LIMIT or hashlib.sha256(b).hexdigest()!=h:raise ValueError('Pinned notice integrity mismatch')
  return b
 raise RuntimeError('Unreachable notice fetch state')

def prefetch(rows,dest,opener,sleep=time.sleep):
 if dest.exists() or dest.is_symlink() or any(p.is_symlink() for p in dest.absolute().parents):raise ValueError('Refuse existing or symlinked notice destination')
 if len(rows)!=5 or set(rows)!=PINNED:raise ValueError('Unexpected VCS notice inventory')
 results=[(pathlib.Path(p)/n,fetch(row,opener,sleep)) for row in rows for _,p,n,_ in [row]]
 # A transport/hash failure leaves no destination; check all inputs before writing.
 dest.mkdir(mode=0o700,parents=False,exist_ok=False)
 try:
  for rel,b in results:
   dst=dest/rel;dst.parent.mkdir(mode=0o700,parents=True,exist_ok=True)
   with dst.open('xb') as f:f.write(b)
 except BaseException:
  shutil.rmtree(dest);raise

def main():
 parser=argparse.ArgumentParser(description=__doc__)
 parser.add_argument('inventory',type=pathlib.Path);parser.add_argument('destination',type=pathlib.Path);a=parser.parse_args()
 try:prefetch(inventory(a.inventory),a.destination,urllib.request.build_opener(NoRedirect()))
 except (ValueError,OSError,http.client.HTTPException):raise SystemExit('Pinned VCS notice prefetch failed closed')
 print('Verified exactly five pinned VCS notice sources, ready for offline collection')
if __name__=='__main__':main()
