import { createDocxAdapter } from './vendor/richdoc/src/adapters/docx/index.ts';
import { createRichEditor } from './vendor/richdoc/src/core/editor.ts';
import { unzipSync } from 'fflate';
import DOMPurify from 'dompurify';
import './style.css';
import './native-status.css';
import {installNativeLayoutHeight} from './native-viewport.js';
const maxBytes=2*1024*1024, maxInflated=24*1024*1024;
const mount=document.querySelector('#editor'), status=document.querySelector('#status'), saveBtn=document.querySelector('#save');
const nativeChannel=window.AndroidDocChannel;
if(nativeChannel && !window.AndroidDocBridge)window.AndroidDocBridge={ready:()=>nativeChannel.postMessage(JSON.stringify({type:'ready'})),error:(message)=>nativeChannel.postMessage(JSON.stringify({type:'error',message:String(message)})),saveBase64:(base64)=>nativeChannel.postMessage(JSON.stringify({type:'saveBase64',base64}))};
const statusHeader=status.parentElement;
let refreshNativeLayout=null;
if (nativeChannel) {
 saveBtn.hidden=true; document.documentElement.classList.add('docx-native-channel'); document.body.classList.add('docx-native-channel');
 statusHeader.tabIndex=0;
 refreshNativeLayout=installNativeLayoutHeight(window,document.documentElement);
}
let editor=null, busy=false, fileName='document.docx';
const show=s=>{if(status.textContent!==s){status.textContent=s;if(nativeChannel)statusHeader.scrollTop=0;}};
function report(e){const message=e instanceof Error?e.message:String(e);show(message);window.AndroidDocBridge?.error?.(message)}
// Import DOM only through a sanitizer. Richdoc's data-* OOXML preservation metadata stays intact.
DOMPurify.addHook('uponSanitizeAttribute', (_node, data)=>{
 const n=data.attrName.toLowerCase(), v=data.attrValue.trim();
 if(n==='src'||n==='poster'||n==='xlink:href'||n==='href') {
  if(!v.startsWith('#')&&!/^blob:/i.test(v)&&!/^data:image\/(?:png|jpeg|gif|webp|bmp|svg\+xml);/i.test(v))data.keepAttr=false;
 }
 if(n==='srcset'||n==='target'||n==='formaction'||n==='ping'||n==='background')data.keepAttr=false;
});
function cleanHtml(html){return DOMPurify.sanitize(html||'',{FORBID_TAGS:['script','iframe','frame','object','embed','form','input','button','link','meta','base','foreignobject','style','audio','video','source'],FORBID_ATTR:['srcdoc'],ALLOW_DATA_ATTR:true})}
function sanitizedAdapter(bytes,files){
 const a=createDocxAdapter(bytes,files), old=a.read.bind(a);
 a.read=()=>{const p=old();p.body=cleanHtml(p.body);p.header=cleanHtml(p.header);p.footer=cleanHtml(p.footer);if(p.bodyRest){const rest=p.bodyRest;p.bodyRest=(n)=>cleanHtml(rest(n))}for(const key of ['headerFirst','headerEven','footerFirst','footerEven'])if(p[key])p[key].html=cleanHtml(p[key].html);for(const q of Object.values(p.sectionBands||{}))q.html=cleanHtml(q.html);for(const q of p.notes||[])q.html=cleanHtml(q.html);return p};
 return a;
}
function validate(bytes){
 if(bytes.byteLength===0||bytes.byteLength>maxBytes)throw Error('DOCX must be 1 byte to 2 MiB.');
 let total=0,count=0;const names=new Set();
 const files=unzipSync(bytes,{filter:f=>{const name=f.name,fold=name.toLowerCase();if(++count>512||(total+=f.originalSize)>maxInflated||f.originalSize>maxInflated||name.startsWith('/')||name.includes('\\')||name.includes('%')||name.includes(':')||name.includes('\0')||name.split('/').some(s=>s==='.'||s==='..')||names.has(fold))throw Error('DOCX archive exceeds safe limits.');names.add(fold);return true;}});
 if(!files['[Content_Types].xml']||!files['word/document.xml'])throw Error('Not a valid DOCX document.');
 const decoder=new TextDecoder('utf-8',{fatal:true});
 const types=decoder.decode(files['[Content_Types].xml']);
 if(!types.includes('application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml')||/macroEnabled|vbaProject|activeX|oleObject/i.test(types))throw Error('Unsupported DOCX active package.');
 for(const [name,data] of Object.entries(files)){
  if(/vbaProject|vbaData|(?:^|\/)activeX\/|(?:^|\/)embeddings\//i.test(name))throw Error('Unsupported active DOCX part.');
  if(/\.(?:xml|rels)$/i.test(name)){const xml=decoder.decode(data);if(/<!DOCTYPE|<!ENTITY|\x00/i.test(xml))throw Error('Unsafe or unsupported DOCX XML.');}
 }
 return files;
}
async function openBytes(bytes,name){
 refreshNativeLayout?.();
 const files=validate(bytes);editor?.destroy();editor=null;mount.replaceChildren();saveBtn.disabled=true;fileName=name||'document.docx';
 editor=createRichEditor(mount,sanitizedAdapter(bytes,files),{author:'Local editor',fileName,assist:false,fonts:{remote:false,local:false},spellcheck:false,paginated:true,onChange:()=>{show('Unsaved edits');nativeChannel?.postMessage(JSON.stringify({type:'dirty'}))},onSave:()=>{if(!nativeChannel)void save().catch(()=>{})}});
 if(editor.isReadOnly()){editor.destroy();editor=null;mount.replaceChildren();throw Error('DOCX could not be opened for safe editing.');}
 show('DOCX opened • local editing');saveBtn.disabled=false;
}
async function open(url){
 refreshNativeLayout?.();
 if(busy)throw Error('Editor is busy.');busy=true;saveBtn.disabled=true;
 try {const u=new URL(url,location.href);if(u.origin!==location.origin||u.pathname!=='/document/current.docx'||u.search||u.hash)throw Error('Invalid local document URL.');const resp=await fetch(u,{cache:'no-store',credentials:'omit',redirect:'error'});if(!resp.ok)throw Error('Unable to read local document.');if(Number(resp.headers.get('content-length'))>maxBytes)throw Error('DOCX exceeds 2 MiB.');const reader=resp.body.getReader(), chunks=[];let total=0;while(true){const {value,done}=await reader.read();if(done)break;total+=value.length;if(total>maxBytes){await reader.cancel();throw Error('DOCX exceeds 2 MiB.');}chunks.push(value)}const bytes=new Uint8Array(total);let n=0;for(const c of chunks){bytes.set(c,n);n+=c.length}await openBytes(bytes,'document.docx');}
 catch(e){report(e);throw e}finally{busy=false;saveBtn.disabled=!editor;}
}
async function save(requestId){
 if(!editor||busy)throw Error('No editable DOCX or editor is busy.');busy=true;saveBtn.disabled=true;show('Preparing copy…');
 try{const bytes=await editor.getBytes();validate(bytes);if(window.AndroidDocBridge?.saveBase64){let bin='';for(let i=0;i<bytes.length;i+=0x4000)bin+=String.fromCharCode(...bytes.subarray(i,i+0x4000));if(requestId&&nativeChannel)nativeChannel.postMessage(JSON.stringify({type:"saveBase64",requestId,base64:btoa(bin)}));else window.AndroidDocBridge.saveBase64(btoa(bin));show('Copy sent to Android for saving');}else{const obj=URL.createObjectURL(new Blob([bytes],{type:'application/vnd.openxmlformats-officedocument.wordprocessingml.document'}));const a=document.createElement('a');a.href=obj;a.download='edited-'+fileName;a.click();setTimeout(()=>URL.revokeObjectURL(obj),1000);show('Copy downloaded');}return true;}catch(e){report(e);throw e}finally{busy=false;saveBtn.disabled=!editor;}
}
// Document hyperlinks never navigate the editor (same-origin bridge remains protected).
mount.addEventListener('click',e=>{if(e.target instanceof Element && e.target.closest('a'))e.preventDefault()},true);mount.addEventListener('auxclick',e=>{if(e.target instanceof Element && e.target.closest('a'))e.preventDefault()},true);
saveBtn.addEventListener('click',()=>void save().catch(()=>{}));
if(!window.AndroidDocBridge){const file=document.querySelector('#file'),button=document.querySelector('#openFile');button.hidden=false;button.onclick=()=>file.click();file.onchange=async()=>{try{const f=file.files?.[0];if(!f)return;if(f.size>maxBytes)throw Error('DOCX exceeds 2 MiB.');await openBytes(new Uint8Array(await f.arrayBuffer()),f.name);}catch(e){report(e)}}}
async function snapshot(requestId){if(!/^[a-f0-9-]{36}$/.test(requestId)||!nativeChannel)return;const send=(kind,base64)=>nativeChannel.postMessage(JSON.stringify({type:kind,requestId,...(base64?{base64}:{})}));if(!editor||busy){send('snapshotFailed');return}busy=true;try{const bytes=await editor.getBytes();validate(bytes);let bin='';for(let i=0;i<bytes.length;i+=16384)bin+=String.fromCharCode(...bytes.subarray(i,i+16384));send('snapshot',btoa(bin))}catch(e){send('snapshotFailed')}finally{busy=false}}
window.OfficeDoc={open,save,snapshot};show('Ready to open a local DOCX');window.AndroidDocBridge?.ready?.();
