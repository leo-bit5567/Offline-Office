#!/usr/bin/env python3
"""Collect/check conservative pinned-tree notices into a NEW private directory.
Never writes project assets, never claims redistribution clearance.
"""
import argparse, hashlib, io, json, pathlib, re, subprocess, tarfile, urllib.request
P=pathlib.Path(__file__).resolve().parent
ap=argparse.ArgumentParser(description=__doc__)
ap.add_argument('--cargo-home',required=True,type=pathlib.Path,help='Cargo home with locked .crate archives and git checkouts')
ap.add_argument('--deckcraft',type=pathlib.Path,required=True)
ap.add_argument('--craftbridge',type=pathlib.Path,required=True)
ap.add_argument('--craft-fonts',type=pathlib.Path,required=True)
ap.add_argument('--output',type=pathlib.Path,required=True)
ap.add_argument('--extra-root',type=pathlib.Path,help='Existing exact VCS notices (crate-version/path); verified by SHA')
ap.add_argument('--fetch-missing',action='store_true',help='Allow HTTPS fetch of five explicit pinned VCS notice URLs only')
a=ap.parse_args()
if a.output.exists(): raise SystemExit('Refuse existing output directory')
def sha(b):return hashlib.sha256(b).hexdigest()
def checked(b,h,label):
 if sha(b)!=h:raise ValueError('SHA mismatch: '+label)
 return b
def safe(s):
 p=pathlib.PurePosixPath(s)
 if not s or p.is_absolute() or '..' in p.parts or '\\' in s:raise ValueError('Unsafe relative path: '+s)
 return p
rows=json.loads((P/'pins/runtime-dependency-manifest.json').read_text('utf-8'))
registry={r['name']+'-'+r['version']:r for r in rows if r.get('archive_sha256')}
checks={}
for line in (P/'pins/NOTICE-INVENTORY.tsv').read_text('utf-8').splitlines():
 if line and not line.startswith('#'):
  h,p,n,source=line.split('\t');safe(p);safe(n);checks.setdefault(p,[]).append((h,n,source))
if set(checks)!=set(registry):raise ValueError('Inventory/manifest mismatch')
res={}
for pkg,r in sorted(registry.items()):
 matches=sorted((a.cargo_home/'registry/cache').glob('*/'+pkg+'.crate'))
 if not matches:raise FileNotFoundError('Missing locked crate archive: '+pkg)
 archive=checked(matches[0].read_bytes(),r['archive_sha256'],pkg)
 with tarfile.open(fileobj=io.BytesIO(archive),mode='r:gz') as t:
  for h,rel,source in checks[pkg]:
   if source=='archive':
    m=t.getmember(pkg+'/'+rel)
    if not m.isfile() or m.size>2*1024*1024:raise ValueError('Not a bounded regular notice: '+pkg+'/'+rel)
    b=t.extractfile(m).read()
   elif a.extra_root and (a.extra_root/pkg/rel).is_file(): b=(a.extra_root/pkg/rel).read_bytes()
   elif a.fetch_missing and source.startswith('https://raw.githubusercontent.com/'):
    with urllib.request.urlopen(source,timeout=20) as f:b=f.read(2*1024*1024+1)
    if len(b)>2*1024*1024:raise ValueError('Oversize notice')
   else:raise FileNotFoundError('Exact VCS notice required: '+pkg+'/'+rel+' ('+source+')')
   res[pathlib.Path('registry')/pkg/rel]=checked(b,h,pkg+'/'+rel)
roots={'DeckCraft':a.deckcraft,'Craftbridge':a.craftbridge,'craft-fonts':a.craft_fonts}
for label,rev in [('craft-libs-fork','f2f338a0b3f6603b838c809cea0ac7ea6cfbf05d'),('craft-libs-upstream','82ae5969349f2f70175011e01983eea32e4ae905'),('egui','07c20531f89717e461c0f387dd1f9649553f9321')]:
 for candidate in sorted((a.cargo_home/'git/checkouts').glob('*/'+rev[:7])):
  got=subprocess.check_output(['git','-C',str(candidate),'rev-parse','HEAD'],text=True).strip()
  if got==rev:roots[label]=candidate;break
 if label not in roots:raise FileNotFoundError('Missing exact checkout '+label+' '+rev)
for line in (P/'pins/GIT-NOTICE-INVENTORY.tsv').read_text('utf-8').splitlines():
 if not line or line.startswith('#'):continue
 h,label,rev,rel=line.split('\t');safe(label);safe(rel);root=roots[label]
 if subprocess.check_output(['git','-C',str(root),'rev-parse','HEAD'],text=True).strip()!=rev:raise ValueError('Git pin mismatch: '+label)
 b=subprocess.check_output(['git','-C',str(root),'show',rev+':'+rel]);res[pathlib.Path('git')/label/rel]=checked(b,h,label+'/'+rel)
# No in-place overwrite. Check all input first, then write verified copies to a fresh destination.
a.output.mkdir(parents=True,exist_ok=False)
for p,b in sorted(res.items()):
 dst=a.output/p;dst.parent.mkdir(parents=True,exist_ok=True);dst.write_bytes(b)
print(f'Verified {len(registry)} locked registry archives, {sum(map(len,checks.values()))} registry/VCS notice files, {len(res)-sum(map(len,checks.values()))} Git notice files. PRIVATE collection only; unresolved Brotli and linkage/codec audit remain.')
