import {readFileSync,writeFileSync} from 'node:fs';
import {runInThisContext} from 'node:vm';
import {createHash,webcrypto} from 'node:crypto';
import {resolve} from 'node:path';
const [stage,original,edited,out] = process.argv.slice(2).map(x=>resolve(x));
const origin='https://appassets.androidplatform.net',path='/assets/deck/assets/',wasmUrl=origin+path+'deckcraft_wasm_bg.wasm';
const wasm=readFileSync(stage+'/deckcraft_wasm_bg.wasm'),worker=readFileSync(stage+'/worker.js'),font=readFileSync(stage+'/NotoSansArabic-BtkkNFXq.ttf');
const hashes=[
 [worker,'0c44db6e5a88be73de6ce0ee5a3259f1dcb610625580111dc26f05e114b42358'],
 [wasm,'e28009615c0fe71bf9f38b2bcc4bda5334d84f1654c264eb96326de56420e8cc'],
 [font,'63111b5b2e074dd48cc67692e0a2726d86ee94c1c37fe8598257b7b4e87e869e']
];
for(const [b,h] of hashes)if(createHash('sha256').update(b).digest('hex')!==h)throw Error('Pinned worker input mismatch');
if(!globalThis.crypto)globalThis.crypto=webcrypto;
let fetchCount=0;
globalThis.fetch=async(url,options)=>{
 if(String(url)!==wasmUrl||options?.credentials!=='omit'||options?.mode!=='same-origin')throw Error('Host test refuses external or unexpected fetch');
 fetchCount++;
 const r=new Response(wasm,{status:200,headers:{'content-type':'application/wasm'}});
 Object.defineProperty(r,'url',{value:wasmUrl});
 return r;
};
function newWorker(){
 let sequence=0;const pending=new Map();
 globalThis.self={location:{origin,pathname:path+'worker.js',search:'',hash:''},postMessage(result){
  const p=pending.get(result.id);if(!p)throw Error('Unexpected response');pending.delete(result.id);
  if(result.ok)p.resolve(result.value);else p.reject(Error(result.message+' ['+result.code+']'));
 }};
 runInThisContext(worker.toString('utf8'), {filename:'verified-local-deck-worker.js'});
 return function call(op){return new Promise((resolve,reject)=>{
  const id=++sequence;const timer=setTimeout(()=>{pending.delete(id);reject(Error('Worker timed out'))},30000);
  pending.set(id,{resolve:v=>{clearTimeout(timer);resolve(v)},reject:e=>{clearTimeout(timer);reject(e)}});
  globalThis.self.onmessage({data:{id,...op}});
 });};
}
async function render(call,file,name){
 const bytes=new Uint8Array(readFileSync(file));
 const info=await call({op:'load',name:'document.pptx',bytes});
 if(info.lostSlides?.length||info.damagedMedia?.length)throw Error('Lost/damaged document');
 const r=await call({op:'render',index:0,scale:1,edit:false});
 if(!r.width||!r.height||r.rgba.length!==r.width*r.height*4)throw Error('Invalid RGBA frame');
 writeFileSync(out+'/'+name+'.rgba',r.rgba);
 writeFileSync(out+'/'+name+'.json',JSON.stringify({width:r.width,height:r.height,load:info}));
 console.log(name,r.width,r.height,r.rgba.length,JSON.stringify(info).slice(0,300));
}
let call=newWorker();await call({op:'open'});await call({op:'addFont',bytes:new Uint8Array(font)});
await render(call,original,'original');await render(call,edited,'edited-same-worker');
call=newWorker();await call({op:'open'});await call({op:'addFont',bytes:new Uint8Array(font)});await render(call,edited,'edited-cold-worker');
if(fetchCount!==2)throw Error('Unexpected local WASM fetch count');
console.log('Actual pinned worker/WASM rendered three frames via local-only host shim; not browser or Android UI');
