#!/usr/bin/env python3

# Assertion-based source/test gate: optimized Python removes asserts. Refuse it.
if not __debug__:
    raise SystemExit("QA gate requires Python assertions enabled")

# Reconstruct v9 wrapper-only modifications from recovered project source, not a binary overlay.
import pathlib,sys,hashlib,json
root=pathlib.Path(__file__).parent

def once(s,a,b):
 assert s.count(a)==1,(a,s.count(a));return s.replace(a,b)
def recovery(s,kind):
 if kind=='docx': change,get,guard,validate,idle,save='onChange:()=>uB(`Unsaved edits`)','sB.getBytes()','!sB||cB','mB(bytes)','cB','gB'
 else: change,get,guard,validate,idle,save='onChange:()=>U3(`Unsaved edits`)','B3.getBytes()','!B3||V3','G3(bytes)','V3','q3'
 f=change.split('=>')[1];s=once(s,change,f'onChange:()=>{{{f};window.AndroidDocChannel?.postMessage(JSON.stringify({{type:"dirty"}}))}}')
 s+='''\n/* OfflineOffice host integration: recovery snapshots are never save-to-provider operations. */\nwindow.OfficeDoc.snapshot=async function(id){if(!/^[a-f0-9-]{36}$/.test(id))return;const channel=window.AndroidDocChannel;if(!channel)return;const send=(kind,base64)=>channel.postMessage(JSON.stringify({type:kind,requestId:id,...(base64?{base64}:{})}));if(GUARD){send('snapshotFailed');return}BUSY=true;try{const bytes=await GET;VALIDATE;let bin='';for(let i=0;i<bytes.length;i+=16384)bin+=String.fromCharCode(...bytes.subarray(i,i+16384));send('snapshot',btoa(bin))}catch(e){send('snapshotFailed')}finally{BUSY=false}};\n'''.replace('GUARD',guard).replace('BUSY',idle).replace('GET',get).replace('VALIDATE',validate)
 s=once(s,f'async function {save}()',f'async function {save}(requestId)');s=once(s,'window.AndroidDocBridge.saveBase64(btoa(t))','requestId&&window.AndroidDocChannel?window.AndroidDocChannel.postMessage(JSON.stringify({type:"saveBase64",requestId,base64:btoa(t)})):window.AndroidDocBridge.saveBase64(btoa(t))');return s

def ods(s):
 i=s.index('function G3(');j=s.index('async function K3(',i);k=s.index('var P3=2097152');head=s[:k];guard=(root.parent/'odt'/'odf-guard.js').read_text().replace('export function guardedOdf','function guardedOdf');guard=guard.splitlines(True)[0]*2+guard; # historical duplicate comments, required for byte-exact v9
 tail=s[k:i]+guard+'\nlet odfOriginal=null;function G3(e){return guardedOdf(e,C0,"ods",odfOriginal)}'+s[j:];tail=once(tail,'let n=G3(e);if(B3','odfOriginal=null;let n=G3(e);odfOriginal=Object.fromEntries(Object.entries(n).map(([k,v])=>[k,v.slice()]));if(B3');tail=tail.replace('XLSX','ODS').replace('document.xlsx','document.ods').replace('workbook.xlsx','workbook.ods').replace('/document/current.xlsx','/document/current.ods').replace('application/vnd.openxmlformats-officedocument.spreadsheetml.sheet','application/vnd.oasis.opendocument.spreadsheet');return head+tail

def transform(b,fmt):
 s=recovery(b.decode('utf-8'),fmt)
 if fmt=='ods':s=ods(s)
 return s.encode('utf-8')
if __name__=='__main__':
 docx,sheet=map(pathlib.Path,sys.argv[1:]);
 for rec in json.loads((root/'patches.json').read_text()):
  fmt=rec['format'];b=((docx if fmt=='docx' else sheet)/rec['base']).read_bytes();assert hashlib.sha256(b).hexdigest()==rec['base_sha256'];a=transform(b,fmt);got=hashlib.sha256(a).hexdigest();print(fmt,got,'exact',got==rec['result_sha256']);assert got==rec['result_sha256']
