import { createDocxAdapter } from './vendor/richdoc/src/adapters/docx/index.ts';
import { createRichEditor } from './vendor/richdoc/src/core/editor.ts';
import { unzipSync } from 'fflate';
import DOMPurify from 'dompurify';
import './style.css';
import './native-status.css';
import {installNativeLayoutHeight} from './native-viewport.js';
import {LARGE_CAP,safeCap,fetchOffice,legacyBase64,sendOffice,OfficeOpenError,openError,openCode,createOpenReceiver} from "./office-transfer.js";
let maxBytes=LARGE_CAP; const maxInflated=24*1024*1024;
const mount=document.querySelector('#editor'), status=document.querySelector('#status'), saveBtn=document.querySelector('#save');
let nativeChannel;
const statusHeader=status.parentElement;
let refreshNativeLayout=null;
function bindNative(){
 const channel=window.AndroidDocChannel;
 if(!channel||typeof channel.postMessage!=='function')return false;
 nativeChannel=channel;
 if(!window.AndroidDocBridge)window.AndroidDocBridge={ready:()=>nativeChannel.postMessage(JSON.stringify({type:'ready'})),error:()=>nativeChannel.postMessage(JSON.stringify({type:'error'})),saveBase64:base64=>nativeChannel.postMessage(JSON.stringify({type:'saveBase64',base64}))};
 saveBtn.hidden=true;document.querySelector('#openFile').hidden=true;
 document.documentElement.classList.add('docx-native-channel');document.body.classList.add('docx-native-channel');statusHeader.tabIndex=0;
 if(!refreshNativeLayout)refreshNativeLayout=installNativeLayoutHeight(window,document.documentElement);
 return true;
}
bindNative();
let editor=null, busy=false, fileName='document.docx';
const show=s=>{if(status.textContent!==s){status.textContent=s;if(nativeChannel)statusHeader.scrollTop=0;}};
function report(e){const message=e instanceof Error?e.message:String(e);show(message);window.AndroidDocBridge?.error?.()}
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
 if(bytes.byteLength===0||bytes.byteLength>maxBytes)throw openError('OPEN_LIMIT','DOCX exceeds safe size limit.');
 let total=0,count=0;const names=new Set();
 const files=unzipSync(bytes,{filter:f=>{const name=f.name,fold=name.toLowerCase();if(++count>512||(total+=f.originalSize)>maxInflated||f.originalSize>maxInflated)throw openError('OPEN_LIMIT','DOCX archive exceeds safe limits.');if(name.startsWith('/')||name.includes('\\')||name.includes('%')||name.includes(':')||name.includes('\0')||name.split('/').some(s=>s==='.'||s==='..')||names.has(fold))throw openError('OPEN_UNSAFE','Unsafe or ambiguous DOCX package path.');names.add(fold);return true;}});
 if(!files['[Content_Types].xml']||!files['word/document.xml'])throw openError('OPEN_PACKAGE','Not a valid DOCX document.');
 const decoder=new TextDecoder('utf-8',{fatal:true});
 const decode=data=>{try{return decoder.decode(data)}catch(_){throw openError('OPEN_ENCODING','Unsupported Office XML encoding')}};
 const types=decode(files['[Content_Types].xml']);
 if(!types.includes('application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml')||/macroEnabled|vbaProject|activeX|oleObject/i.test(types))throw openError('OPEN_UNSAFE','Unsupported DOCX active package.');
 for(const [name,data] of Object.entries(files)){
  if(/vbaProject|vbaData|(?:^|\/)activeX\/|(?:^|\/)embeddings\//i.test(name))throw openError('OPEN_UNSAFE','Unsupported active DOCX part.');
  if(/\.(?:xml|rels)$/i.test(name)){const xml=decode(data);if(/<!DOCTYPE|<!ENTITY|\x00/i.test(xml))throw openError('OPEN_UNSAFE','Unsafe or unsupported DOCX XML.');}
 }
 return files;
}
async function openBytes(bytes,name){
 refreshNativeLayout?.();
 let files;try{files=validate(bytes)}catch(e){throw e instanceof OfficeOpenError?e:openError('OPEN_ZIP','Invalid or unsupported Office ZIP package')}
 editor?.destroy();editor=null;mount.replaceChildren();saveBtn.disabled=true;fileName=name||'document.docx';
 try{editor=createRichEditor(mount,sanitizedAdapter(bytes,files),{author:'Local editor',fileName,assist:false,fonts:{remote:false,local:false},spellcheck:false,paginated:true,onChange:()=>{show('Unsaved edits');nativeChannel?.postMessage(JSON.stringify({type:'dirty'}))},onSave:()=>{if(!nativeChannel)void save().catch(()=>{})}}); }catch(_){mount.replaceChildren();throw openError('OPEN_MOUNT','The document reader could not create an editable view')}
 if(editor.isReadOnly()){editor.destroy();editor=null;mount.replaceChildren();throw openError('OPEN_READONLY','DOCX could not be opened for safe editing.');}
 show('DOCX opened • local editing');saveBtn.disabled=false;
}
async function open(url,limit=LARGE_CAP){
 refreshNativeLayout?.();
 if(busy)throw Error('Editor is busy.');maxBytes=safeCap(limit);busy=true;saveBtn.disabled=true;
 try {const u=new URL(url,location.href);if(u.origin!==location.origin||u.pathname!=='/document/current.docx'||u.search||u.hash)throw openError('OPEN_URL','Invalid local document URL.');const bytes=await fetchOffice(u,maxBytes);await openBytes(bytes,'document.docx');}
 catch(e){show(e instanceof Error?e.message:'Unable to open the document');throw e}finally{busy=false;saveBtn.disabled=!editor;}
}
async function save(requestId,chunked=false){
 if(!editor||busy)throw Error('No editable DOCX or editor is busy.');busy=true;saveBtn.disabled=true;show('Preparing copy…');
 try{const bytes=await editor.getBytes();validate(bytes);if(window.AndroidDocBridge?.saveBase64){if(requestId&&nativeChannel&&chunked)await sendOffice(nativeChannel,requestId,'save',bytes,maxBytes);else if(requestId&&nativeChannel)nativeChannel.postMessage(JSON.stringify({type:'saveBase64',requestId,base64:legacyBase64(bytes)}));else window.AndroidDocBridge.saveBase64(legacyBase64(bytes));show('Copy sent to Android for saving');}else{const obj=URL.createObjectURL(new Blob([bytes],{type:'application/vnd.openxmlformats-officedocument.wordprocessingml.document'}));const a=document.createElement('a');a.href=obj;a.download='edited-'+fileName;a.click();setTimeout(()=>URL.revokeObjectURL(obj),1000);show('Copy downloaded');}return true;}catch(e){report(e);throw e}finally{busy=false;saveBtn.disabled=!editor;}
}
// Document hyperlinks never navigate the editor (same-origin bridge remains protected).
mount.addEventListener('click',e=>{if(e.target instanceof Element && e.target.closest('a'))e.preventDefault()},true);mount.addEventListener('auxclick',e=>{if(e.target instanceof Element && e.target.closest('a'))e.preventDefault()},true);
saveBtn.addEventListener('click',()=>void save().catch(()=>{}));
if(!window.AndroidDocBridge){const file=document.querySelector('#file'),button=document.querySelector('#openFile');button.hidden=false;button.onclick=()=>file.click();file.onchange=async()=>{try{const f=file.files?.[0];if(!f)return;if(f.size>maxBytes)throw openError('OPEN_LIMIT','DOCX exceeds safe size limit.');await openBytes(new Uint8Array(await f.arrayBuffer()),f.name);}catch(e){report(e)}}}
async function snapshot(requestId,chunked=false){if(!/^[a-f0-9-]{36}$/.test(requestId)||!nativeChannel)return;const send=(kind,base64)=>nativeChannel.postMessage(JSON.stringify({type:kind,requestId,...(base64?{base64}:{})}));if(!editor||busy){send('snapshotFailed');return}busy=true;try{const bytes=await editor.getBytes();validate(bytes);if(chunked)await sendOffice(nativeChannel,requestId,'snapshot',bytes,maxBytes);else send('snapshot',legacyBase64(bytes))}catch(e){send('snapshotFailed')}finally{busy=false}}
const localOpen=createOpenReceiver(()=>nativeChannel,cap=>{if(busy)return false;maxBytes=cap;busy=true;saveBtn.disabled=true;return true},bytes=>openBytes(bytes,'document.docx'),()=>{busy=false;saveBtn.disabled=!editor});
window.OfficeDoc={open,save,snapshot,bindNative,openFailureCode:openCode,openStart:localOpen.start,openChunk:localOpen.chunk,openEnd:localOpen.end,openAbort:localOpen.abort};show('Ready to open a local DOCX');window.AndroidDocBridge?.ready?.();
