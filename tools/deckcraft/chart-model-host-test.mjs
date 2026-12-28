import {readFileSync,writeFileSync} from 'node:fs';
import {spawnSync} from 'node:child_process';
import {unzipSync,zipSync,strFromU8,strToU8} from './assets/fflate.js';
import {chartTargets,editChartTarget,isChartEdit} from './deck-edit.js';
// Test-only adapter: Python's namespace-aware XML tree parser supplies the
// DOM read operations used by the chart model. Not browser/worker evidence.
const parser=`import sys,json,xml.etree.ElementTree as E
def split(s):
 if s.startswith('{'):return s[1:].split('}',1)
 return [None,s]
def conv(e):
 ns,n=split(e.tag);return dict(ns=ns,n=n,text=''.join(e.itertext()),attrs=[dict(ns=split(k)[0],name=split(k)[1],v=v) for k,v in e.attrib.items()],children=[conv(c) for c in e])
try:print(json.dumps(conv(E.fromstring(sys.stdin.read()))))
except Exception:sys.exit(1)`;
function wrap(x){const e={namespaceURI:x.ns,localName:x.n,textContent:x.text,children:x.children.map(wrap),attributes:x.attrs.map(a=>({namespaceURI:a.ns,name:a.name,value:a.v})),getAttribute(k){return x.attrs.find(a=>!a.ns&&a.name===k)?.v??null},getAttributeNS(ns,k){return x.attrs.find(a=>a.ns===ns&&a.name===k)?.v??null},getElementsByTagNameNS(ns,n){return this.children.flatMap(c=>[...(c.namespaceURI===ns&&c.localName===n?[c]:[]),...c.getElementsByTagNameNS(ns,n)])},getElementsByTagName(n){return this.children.flatMap(c=>[...(n==='*'||c.localName===n?[c]:[]),...c.getElementsByTagName(n)])}};e.children.forEach(c=>c.parentElement=e);e.childNodes=e.children.length?e.children.map(c=>({...c,nodeType:1})):(x.text?[{nodeType:3}]:[]);return e}
globalThis.DOMParser=class{parseFromString(raw){const r=spawnSync('python3',['-c',parser],{input:raw,encoding:'utf8'});if(r.status!==0)return {querySelector:()=>true};const root=wrap(JSON.parse(r.stdout));return {documentElement:root,querySelector:()=>null,getElementsByTagNameNS:(ns,n)=>[...(root.namespaceURI===ns&&root.localName===n?[root]:[]),...root.getElementsByTagNameNS(ns,n)]}}};
const original=unzipSync(readFileSync('fixture.pptx')),unpack=b=>unzipSync(b),pack=b=>zipSync(b,{level:5,mtime:new Date(2000,0,1)}),path='ppt/slides/slide1.xml';
const t=chartTargets(original,original,path,unpack,pack);if(t.length!==3)throw Error('profile rejected');
const changed=editChartTarget(original,original,t[1],'42',unpack,pack);
if(!isChartEdit(original,changed))throw Error('missing dirty mode');
const tt=chartTargets(original,changed,path,unpack,pack);if(tt.length!==1||tt[0].text!=='42')throw Error('chart targets changed');
const back=editChartTarget(original,changed,tt[0],'2',unpack,pack);if(back!==original)throw Error('no-op not exact');
for(const bad of [{...t[0],text:'1'}, {...tt[0],text:'2'}]){let threw=false;try{editChartTarget(original,changed,bad,'21',unpack,pack)}catch(_){threw=true}if(!threw)throw Error('stale/multi index accepted')}
const modified={...original,[path]:strToU8(strFromU8(original[path]).replace('Synthetic chart data','Mixed edit'))};if(chartTargets(original,modified,path,unpack,pack).length)throw Error('mixed edit accepted');
writeFileSync('../model-changed.pptx',pack(changed));
console.log('PASS actual JS model: three targets, one edit, exact undo, stale/mixed rejection');
