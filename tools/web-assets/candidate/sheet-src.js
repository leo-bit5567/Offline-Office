import {createSheetEditor} from './vendor/sheetedit/src/core/editor.ts';
import {unzipSync,strFromU8} from 'fflate';
import './style.css';
import './sheet-short-height.css';
import './sheet-touch-actions.css';
import {LARGE_CAP,safeCap,fetchOffice,legacyBase64,sendOffice,OfficeOpenError,openError,openCode,createOpenReceiver} from "./office-transfer.js";
let maxBytes=LARGE_CAP; const maxInflated=24*1024*1024; // bounded expansion

const mount=document.querySelector('#editor'), status=document.querySelector('#status'), saveBtn=document.querySelector('#save');
let nativeChannel;
function bindNative(){
 const channel=window.AndroidDocChannel;
 if(!channel||typeof channel.postMessage!=='function')return false;
 nativeChannel=channel;
 if(!window.AndroidDocBridge)window.AndroidDocBridge={ready:()=>nativeChannel.postMessage(JSON.stringify({type:'ready'})),error:()=>nativeChannel.postMessage(JSON.stringify({type:'error'})),saveBase64:base64=>nativeChannel.postMessage(JSON.stringify({type:'saveBase64',base64}))};
 saveBtn.hidden=true;document.querySelector('#openFile').hidden=true;return true;
}
bindNative();
let editor=null, busy=false, fileName='document.xlsx';
const show=s=>status.textContent=s;
function report(e){const message=e instanceof Error?e.message:String(e);show(message);window.AndroidDocBridge?.error?.()}
// XLSX only: reject unsupported containers, executable and data-connection packages.
function validate(bytes){
 if(bytes.byteLength===0||bytes.byteLength>maxBytes)throw openError('OPEN_LIMIT','XLSX exceeds safe size limit.');
 let total=0,count=0; const paths=new Set();
 const files=unzipSync(bytes,{filter:f=>{if(++count>512||(total+=f.originalSize)>maxInflated||f.originalSize>maxInflated)throw openError('OPEN_LIMIT','XLSX archive exceeds safe limits.');if(f.name.includes('..')||f.name.startsWith('/')||f.name.includes('\\')||paths.has(f.name))throw openError('OPEN_UNSAFE','Unsafe or ambiguous XLSX package path.');paths.add(f.name);return true;}});
 if(!files['[Content_Types].xml']||!files['xl/workbook.xml'])throw openError('OPEN_PACKAGE','Not a valid XLSX workbook.');
 const types=strFromU8(files['[Content_Types].xml']);if(!types.includes('application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml')||/macroEnabled|vbaProject|activeX|macroSheet|queryTable|connections\+xml/i.test(types))throw openError('OPEN_UNSAFE','Unsupported XLSX: macros, controls or data connections.');
 if(Object.keys(files).some(n=>/vbaProject|vbaData|(?:^|\/)macrosheets\/|(?:^|\/)activeX\/|(?:^|\/)queryTables\/|(?:^|\/)connections\.xml$|(?:^|\/)externalLinks\/|(?:^|\/)embeddings\//i.test(n)))throw openError('OPEN_UNSAFE','Unsupported workbook: macros, external connections or embedded objects.');
 // Macro/Power Query definitions may hide in custom XML. Reject DataMashup in plain or UTF-16 XML.
 for(const [name,data] of Object.entries(files))if(/^customXml\/.*\.xml$/i.test(name)){const raw=strFromU8(data).replace(/\x00/g,'');if(/DataMashup/i.test(raw))throw openError('OPEN_UNSAFE','Power Query not supported.');}
 return files;
}
async function openBytes(bytes,name){
 let files;try{files=validate(bytes)}catch(e){throw e instanceof OfficeOpenError?e:openError('OPEN_ZIP','Invalid or unsupported Office ZIP package')}
 editor?.destroy();editor=null;mount.replaceChildren();saveBtn.disabled=true;fileName=name||'workbook.xlsx';
 try{editor=createSheetEditor(mount,bytes,{fileName,fonts:{remote:false,local:false},onChange:()=>{show('Unsaved edits');nativeChannel?.postMessage(JSON.stringify({type:'dirty'}))}},files); }catch(_){mount.replaceChildren();throw openError('OPEN_MOUNT','The document reader could not create an editable view')}
 if(mount.querySelector('.sheetedit-error')||!editor.sheetNames().length){editor.destroy();editor=null;mount.replaceChildren();throw openError('OPEN_READONLY','XLSX could not be opened safely.');}
 show('XLSX opened • local editing');saveBtn.disabled=false;
}
async function open(url,limit=LARGE_CAP){
 if(busy)throw Error('Editor is busy.');maxBytes=safeCap(limit);busy=true;saveBtn.disabled=true;
 try {const u=new URL(url,location.href);if(u.origin!==location.origin||u.pathname!=='/document/current.xlsx'||u.search||u.hash)throw openError('OPEN_URL','Invalid local document URL.');const bytes=await fetchOffice(u,maxBytes);await openBytes(bytes,'document.xlsx');}
 catch(e){show(e instanceof Error?e.message:'Unable to open the document');throw e}finally{busy=false;saveBtn.disabled=!editor;}
}
async function save(requestId,chunked=false){
 if(!editor||busy)throw Error('No editable XLSX or editor is busy.');busy=true;saveBtn.disabled=true;show('Preparing copy…');
 try{const bytes=await editor.getBytes();validate(bytes);if(window.AndroidDocBridge?.saveBase64){if(requestId&&nativeChannel&&chunked)await sendOffice(nativeChannel,requestId,'save',bytes,maxBytes);else if(requestId&&nativeChannel)nativeChannel.postMessage(JSON.stringify({type:'saveBase64',requestId,base64:legacyBase64(bytes)}));else window.AndroidDocBridge.saveBase64(legacyBase64(bytes));show('Copy sent to Android for saving');}else{const obj=URL.createObjectURL(new Blob([bytes],{type:'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'}));const a=document.createElement('a');a.href=obj;a.download='edited-'+fileName;a.click();setTimeout(()=>URL.revokeObjectURL(obj),1000);show('Copy downloaded');}return true;}catch(e){report(e);throw e}finally{busy=false;saveBtn.disabled=!editor;}
}
// Document hyperlinks never navigate the editor (same-origin bridge remains protected).
mount.addEventListener('click',e=>{if(e.target instanceof Element && e.target.closest('a'))e.preventDefault()},true);mount.addEventListener('auxclick',e=>{if(e.target instanceof Element && e.target.closest('a'))e.preventDefault()},true);
saveBtn.addEventListener('click',()=>void save().catch(()=>{}));
if(!window.AndroidDocBridge){const file=document.querySelector('#file'),button=document.querySelector('#openFile');button.hidden=false;button.onclick=()=>file.click();file.onchange=async()=>{try{const f=file.files?.[0];if(!f)return;if(f.size>maxBytes)throw openError('OPEN_LIMIT','XLSX exceeds safe size limit.');await openBytes(new Uint8Array(await f.arrayBuffer()),f.name);}catch(e){report(e)}}}
async function snapshot(requestId,chunked=false){if(!/^[a-f0-9-]{36}$/.test(requestId)||!nativeChannel)return;const send=(type,base64)=>nativeChannel.postMessage(JSON.stringify({type,requestId,...(base64?{base64}:{})}));if(!editor||busy){send('snapshotFailed');return}busy=true;try{const bytes=await editor.getBytes();validate(bytes);if(chunked)await sendOffice(nativeChannel,requestId,'snapshot',bytes,maxBytes);else send('snapshot',legacyBase64(bytes))}catch(e){send('snapshotFailed')}finally{busy=false}}
const localOpen=createOpenReceiver(()=>nativeChannel,cap=>{if(busy)return false;maxBytes=cap;busy=true;saveBtn.disabled=true;return true},bytes=>openBytes(bytes,'document.xlsx'),()=>{busy=false;saveBtn.disabled=!editor});
window.OfficeDoc={open,save,snapshot,bindNative,openFailureCode:openCode,openStart:localOpen.start,openChunk:localOpen.chunk,openEnd:localOpen.end,openAbort:localOpen.abort};show('Ready to open a local XLSX');window.AndroidDocBridge?.ready?.();
