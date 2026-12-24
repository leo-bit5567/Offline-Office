// Offline Office adaptation of Craftbridge src/deck/worker.ts at 15b6799 (MIT).
// Raw WASM, no Brotli/CacheStorage/remote URL, limited preview protocol.
import init, { Deck } from './deckcraft_wasm.js';
import { Engine, toEngineError, type WasmModule } from './engine';
import type { Request, Reply } from './protocol';
const ORIGIN='https://appassets.androidplatform.net';
const ROOT='/assets/deck/assets/';
const WASM=ORIGIN+ROOT+'deckcraft_wasm_bg.wasm';
const FONT_SHA='63111b5b2e074dd48cc67692e0a2726d86ee94c1c37fe8598257b7b4e87e869e';
const scope=self as unknown as {location:Location;onmessage:((e:MessageEvent<Request>)=>void)|null;postMessage:(r:Reply,t?:Transferable[])=>void};
let engine:Engine|null=null;
let ready:Promise<unknown>|null=null;
const wasm:WasmModule={create:()=>new Deck()};
async function wasmModule():Promise<Response>{
 if(scope.location.origin!==ORIGIN || scope.location.pathname!==ROOT+'worker.js' || scope.location.search || scope.location.hash)throw Error('Local worker origin denied');
 const r=await fetch(WASM,{cache:'no-store',credentials:'omit',redirect:'error',mode:'same-origin'});
 if(!r.ok||r.url!==WASM||r.headers.get('content-type')?.split(';')[0]!=='application/wasm')throw Error('Local WASM response denied');
 return r;
}
function only(call:Record<string,unknown>,keys:string[]){if(Object.keys(call).some(k=>!keys.includes(k)))throw Error('Unsupported preview request');}
async function validate(call:Record<string,unknown>){
 switch(call.op){
 case 'open':only(call,['op']);return;
 case 'load':only(call,['op','name','bytes']);if(call.name!=='document.pptx'||!(call.bytes instanceof Uint8Array)||!call.bytes.length||call.bytes.length>2097152)throw Error('Unsupported preview document');return;
 case 'addFont':only(call,['op','bytes']);if(!(call.bytes instanceof Uint8Array)||call.bytes.length!==844676)throw Error('Unsupported preview font');{
 const h=new Uint8Array(await crypto.subtle.digest('SHA-256',call.bytes));if(Array.from(h,x=>x.toString(16).padStart(2,'0')).join('')!==FONT_SHA)throw Error('Unsupported preview font');}return;
 case 'render':only(call,['op','index','scale','edit']);if(typeof call.index!=='number'||!Number.isSafeInteger(call.index)||call.index<0||call.index>511||call.scale!==1||call.edit!==false)throw Error('Unsupported preview render');return;
 default:throw Error('Preview only: unsupported operation');
 }
}
// Queue media/document requests to avoid racing initialization or replacing the preview instance.
let queue=Promise.resolve();
scope.onmessage=e=>{const {id,...call}=e.data;queue=queue.then(async()=>{try{
 if(!Number.isSafeInteger(id)||id<0)throw Error('Invalid request ID');await validate(call as unknown as Record<string,unknown>);
 if(call.op==='open'){ready??=init({module_or_path:wasmModule()});await ready;engine??=new Engine(wasm);}
 if(!engine)throw Error('Preview not opened');
 const {value,transfer}=engine.handle(call);scope.postMessage({id,ok:true,value},transfer??[]);
 }catch(err){const error=toEngineError(err);scope.postMessage({id,ok:false,code:error.code,message:error.message});}});};
