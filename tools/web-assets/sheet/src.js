import {createSheetEditor} from './vendor/sheetedit/src/core/editor.ts';
import {unzipSync,strFromU8} from 'fflate';
import './style.css';
const maxBytes=2*1024*1024, maxInflated=24*1024*1024;
const mount=document.querySelector('#editor'), status=document.querySelector('#status'), saveBtn=document.querySelector('#save');
const nativeChannel=window.AndroidDocChannel;
if(nativeChannel && !window.AndroidDocBridge)window.AndroidDocBridge={ready:()=>nativeChannel.postMessage(JSON.stringify({type:'ready'})),error:(message)=>nativeChannel.postMessage(JSON.stringify({type:'error',message:String(message)})),saveBase64:(base64)=>nativeChannel.postMessage(JSON.stringify({type:'saveBase64',base64}))};
if (nativeChannel) saveBtn.hidden=true;
let editor=null, busy=false, fileName='document.xlsx';
const show=s=>status.textContent=s;
function report(e){const message=e instanceof Error?e.message:String(e);show(message);window.AndroidDocBridge?.error?.(message)}
// XLSX only: reject unsupported containers, executable and data-connection packages.
function validate(bytes){
 if(bytes.byteLength===0||bytes.byteLength>maxBytes)throw Error('XLSX must be 1 byte to 2 MiB.');
 let total=0,count=0; const paths=new Set();
 const files=unzipSync(bytes,{filter:f=>{if(++count>512||(total+=f.originalSize)>maxInflated||f.originalSize>maxInflated||f.name.includes('..')||f.name.startsWith('/')||f.name.includes('\\')||paths.has(f.name))throw Error('XLSX archive exceeds safe limits.');paths.add(f.name);return true;}});
 if(!files['[Content_Types].xml']||!files['xl/workbook.xml'])throw Error('Not a valid XLSX workbook.');
 const types=strFromU8(files['[Content_Types].xml']);if(!types.includes('application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml')||/macroEnabled|vbaProject|activeX|macroSheet|queryTable|connections\+xml/i.test(types))throw Error('Unsupported XLSX: macros, controls or data connections.');
 if(Object.keys(files).some(n=>/vbaProject|vbaData|(?:^|\/)macrosheets\/|(?:^|\/)activeX\/|(?:^|\/)queryTables\/|(?:^|\/)connections\.xml$|(?:^|\/)externalLinks\/|(?:^|\/)embeddings\//i.test(n)))throw Error('Unsupported workbook: macros, external connections or embedded objects.');
 // Macro/Power Query definitions may hide in custom XML. Reject DataMashup in plain or UTF-16 XML.
 for(const [name,data] of Object.entries(files))if(/^customXml\/.*\.xml$/i.test(name)){const raw=strFromU8(data).replace(/\x00/g,'');if(/DataMashup/i.test(raw))throw Error('Power Query not supported.');}
 return files;
}
async function openBytes(bytes,name){
 const files=validate(bytes);editor?.destroy();editor=null;mount.replaceChildren();saveBtn.disabled=true;fileName=name||'workbook.xlsx';
 editor=createSheetEditor(mount,bytes,{fileName,fonts:{remote:false,local:false},onChange:()=>show('Unsaved edits')},files);
 if(mount.querySelector('.sheetedit-error')||!editor.sheetNames().length){editor.destroy();editor=null;mount.replaceChildren();throw Error('XLSX could not be opened safely.');}
 show('XLSX opened • local editing');saveBtn.disabled=false;
}
async function open(url){
 if(busy)throw Error('Editor is busy.');busy=true;saveBtn.disabled=true;
 try {const u=new URL(url,location.href);if(u.origin!==location.origin||u.pathname!=='/document/current.xlsx'||u.search||u.hash)throw Error('Invalid local document URL.');const resp=await fetch(u,{cache:'no-store',credentials:'omit',redirect:'error'});if(!resp.ok)throw Error('Unable to read local document.');if(Number(resp.headers.get('content-length'))>maxBytes)throw Error('XLSX exceeds 2 MiB.');const reader=resp.body.getReader(), chunks=[];let total=0;while(true){const {value,done}=await reader.read();if(done)break;total+=value.length;if(total>maxBytes){await reader.cancel();throw Error('XLSX exceeds 2 MiB.');}chunks.push(value)}const bytes=new Uint8Array(total);let n=0;for(const c of chunks){bytes.set(c,n);n+=c.length}await openBytes(bytes,'document.xlsx');}
 catch(e){report(e);throw e}finally{busy=false;saveBtn.disabled=!editor;}
}
async function save(){
 if(!editor||busy)throw Error('No editable XLSX or editor is busy.');busy=true;saveBtn.disabled=true;show('Preparing copy…');
 try{const bytes=await editor.getBytes();validate(bytes);if(window.AndroidDocBridge?.saveBase64){let bin='';for(let i=0;i<bytes.length;i+=0x4000)bin+=String.fromCharCode(...bytes.subarray(i,i+0x4000));window.AndroidDocBridge.saveBase64(btoa(bin));show('Copy sent to Android for saving');}else{const obj=URL.createObjectURL(new Blob([bytes],{type:'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'}));const a=document.createElement('a');a.href=obj;a.download='edited-'+fileName;a.click();setTimeout(()=>URL.revokeObjectURL(obj),1000);show('Copy downloaded');}return true;}catch(e){report(e);throw e}finally{busy=false;saveBtn.disabled=!editor;}
}
// Document hyperlinks never navigate the editor (same-origin bridge remains protected).
mount.addEventListener('click',e=>{if(e.target instanceof Element && e.target.closest('a'))e.preventDefault()},true);mount.addEventListener('auxclick',e=>{if(e.target instanceof Element && e.target.closest('a'))e.preventDefault()},true);
saveBtn.addEventListener('click',()=>void save().catch(()=>{}));
if(!window.AndroidDocBridge){const file=document.querySelector('#file'),button=document.querySelector('#openFile');button.hidden=false;button.onclick=()=>file.click();file.onchange=async()=>{try{const f=file.files?.[0];if(!f)return;if(f.size>maxBytes)throw Error('XLSX exceeds 2 MiB.');await openBytes(new Uint8Array(await f.arrayBuffer()),f.name);}catch(e){report(e)}}}
window.OfficeDoc={open,save};show('Ready to open a local XLSX');window.AndroidDocBridge?.ready?.();
