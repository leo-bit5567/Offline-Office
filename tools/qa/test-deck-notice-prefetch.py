#!/usr/bin/env python3
"""Mocked host-only prefetch failures and exact inventory/integration controls; no real fetch."""
import hashlib, http.client, importlib.util, io, pathlib, ssl, tempfile, unittest, urllib.error
from unittest.mock import patch
HERE=pathlib.Path(__file__).resolve().parent
ROOT=HERE.parents[1]
spec=importlib.util.spec_from_file_location('notice_prefetch',HERE/'prefetch-deck-notices.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
def digest(b):return hashlib.sha256(b).hexdigest()
class Response:
 def __init__(self,url,b,status=200):self.url=url;self.b=b;self.status=status
 def __enter__(self):return self
 def __exit__(self,*args):return False
 def geturl(self):return self.url
 def read(self,n):return self.b[:n]
class Opener:
 def __init__(self,results):self.results=list(results);self.calls=[]
 def open(self,req,timeout):
  self.calls.append((req.full_url,timeout));r=self.results.pop(0)
  if isinstance(r,BaseException):raise r
  return r
class Tests(unittest.TestCase):
 def setUp(self):
  self.row=(digest(b'notice'),'test-0.1.0','LICENSE','https://raw.githubusercontent.com/test/project/012345/LICENSE')
  self.body=b'notice';self.url=self.row[3]
  self.p=patch.object(m,'PINNED',{self.row});self.p.start();self.addCleanup(self.p.stop)
 def test_retry_transport_only(self):
  for error in (TimeoutError(),ConnectionResetError(),urllib.error.URLError(TimeoutError()),http.client.IncompleteRead(b''),urllib.error.HTTPError(self.url,429,'busy',{},None),urllib.error.HTTPError(self.url,503,'busy',{},None)):
   op=Opener([error,Response(self.url,self.body)]);delays=[];self.assertEqual(m.fetch(self.row,op,delays.append),self.body);self.assertEqual(len(op.calls),2);self.assertEqual(delays,[1])
 def test_retry_exhausted(self):
  op=Opener([TimeoutError(),TimeoutError(),TimeoutError()]);delays=[]
  with self.assertRaises(TimeoutError):m.fetch(self.row,op,delays.append)
  self.assertEqual(delays,[1,2]);self.assertEqual(len(op.calls),3)
 def test_no_retry_hash_or_oversize_or_redirect(self):
  for resp in (Response(self.url,b'changed'),Response(self.url,b'x'*(m.LIMIT+1)),Response('https://else.invalid/',self.body)):
   op=Opener([resp]);with_error=lambda:m.fetch(self.row,op,lambda _:self.fail('No retry expected'))
   with self.assertRaises(ValueError):with_error()
   self.assertEqual(len(op.calls),1)
 def test_no_retry_permanent_http_or_tls(self):
  for err in (urllib.error.HTTPError(self.url,404,'missing',{},None),urllib.error.HTTPError(self.url,302,'redirect',{},None),urllib.error.URLError(ssl.SSLError('bad cert'))):
   op=Opener([err]);with_error=lambda:m.fetch(self.row,op,lambda _:self.fail('No retry expected'))
   with self.assertRaises(OSError):with_error()
   self.assertEqual(len(op.calls),1)
 def test_unreviewed_url_not_requested(self):
  op=Opener([])
  with self.assertRaises(ValueError):m.fetch((self.row[0],self.row[1],self.row[2],'https://else.invalid/'),op)
  self.assertEqual(op.calls,[])
 def test_no_output_on_later_hash_failure_and_exact_success(self):
  bodies=[bytes([48+i]) for i in range(5)];rows=[(digest(b),f'test-{i}','LICENSE',self.url+str(i)) for i,b in enumerate(bodies)]
  with patch.object(m,'PINNED',set(rows)),tempfile.TemporaryDirectory() as td:
   dest=pathlib.Path(td)/'stage';bad=Opener([Response(r[3],b) for r,b in zip(rows,bodies[:4]+[b'bad'])]);good=Opener([Response(r[3],b) for r,b in zip(rows,bodies)])
   with self.assertRaises(ValueError):m.prefetch(rows,dest,bad)
   self.assertFalse(dest.exists());m.prefetch(rows,dest,good)
   self.assertEqual({str(p.relative_to(dest)):p.read_bytes() for p in dest.rglob('*') if p.is_file()},{f'{r[1]}/{r[2]}':b for r,b in zip(rows,bodies)})
   with self.assertRaises(ValueError):m.prefetch(rows,dest,Opener([]))
   link=pathlib.Path(td)/'link';link.symlink_to(dest,target_is_directory=True)
   with self.assertRaises(ValueError):m.prefetch(rows,link/'new',Opener([]))
class RealInventory(unittest.TestCase):
 def test_exact_five_and_reject_duplicates(self):
  path=ROOT/'tools/web-assets/deck/pins/NOTICE-INVENTORY.tsv';rows=m.inventory(path);self.assertEqual(len(rows),5)
  with tempfile.TemporaryDirectory() as td:
   p=pathlib.Path(td)/'bad';p.write_text(path.read_text()+'\t'.join(rows[0])+'\n')
   with self.assertRaises(ValueError):m.inventory(p)
 def test_runner_uses_only_prefetched_notices(self):
  p=(HERE/'prepare-deckcraft.sh').read_text();r=(HERE/'run-public-qa.sh').read_text();collector=(ROOT/'tools/deckcraft/build-local-qa.sh').read_text()
  self.assertLess(p.index('deck_mark notice_prefetch'),p.index('deck_mark cargo_fetch'));self.assertIn('prefetch-deck-notices.py',p)
  self.assertIn('unset ALLOW_PINNED_NOTICE_FETCH\nexport EXTRA_NOTICE_ROOT="$WORK/deck-deps/vcs-notices"',r);self.assertNotIn('export ALLOW_PINNED_NOTICE_FETCH=YES',r)
  self.assertIn('NOTICE_ARGS+=(--extra-root "$EXTRA_NOTICE_ROOT")',collector)
if __name__=='__main__':unittest.main()
