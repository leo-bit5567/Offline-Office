
# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

from pathlib import Path
import sys
if len(sys.argv)!=3: raise SystemExit('usage: font-memory-audit.py historical-raw.wasm pinned-craft-fonts-root')
b=Path(sys.argv[1]).read_bytes();p=8;mem=bytearray(64*1024*1024);segments=0;passive=[]
def leb(signed=False):
 global p
 n=0;k=0
 while True:
  x=b[p];p+=1;n|=(x&127)<<k;k+=7
  if x<128:
   if signed and x&64:n-=1<<k
   return n
while p<len(b):
 sec=b[p];p+=1;l=leb();end=p+l
 if sec==11:
  for _ in range(leb()):
   flag=leb();offset=None
   if flag in (0,2):
    if flag==2:assert leb()==0
    assert b[p]==0x41;p+=1;offset=leb(True);assert b[p]==0x0b;p+=1
   elif flag!=1: raise ValueError(flag)
   size=leb();data=b[p:p+size];p+=size;segments+=1
   if offset is not None:assert 0<=offset and offset+size<=len(mem);mem[offset:offset+size]=data
   else:passive.append(data)
  assert p==end
 p=end
print('segments',segments,'passive',len(passive))
for f in (Path(sys.argv[2])/'fonts/inter').glob('*.ttf'):
 d=f.read_bytes();print(f.name,'memory offset',mem.find(d),'passive matches',[i for i,x in enumerate(passive) if d in x]);print('prefix',mem.find(d[:512]),'suffix',mem.find(d[-512:]))
