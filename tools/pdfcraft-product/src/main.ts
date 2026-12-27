import "./upstream.css";
import "./shell.css";
import {PdfCraftInstance} from "./editors/pdfcraft.impl";
import {sendOffice,readOffice} from "./core/office-transfer.js";
import {initI18n} from "./i18n";
import type {HostAPI} from "./core/types";
const surface=document.querySelector<HTMLElement>("#surface")!;
const save=document.querySelector<HTMLButtonElement>("#save")!;
const file=document.querySelector<HTMLInputElement>("#file")!;
const status=document.querySelector<HTMLOutputElement>("#status")!;
const MAX=16*1024*1024;
let editor:PdfCraftInstance|null=null, name="document.pdf", dirty=false, working=false,revision=0;
let pending:{token:string,revision:number}|null=null;
const channel=()=>((window as unknown as {AndroidDocChannel?:{postMessage:(s:string)=>void}}).AndroidDocChannel);
const say=(s:unknown)=>status.textContent=String(s).slice(0,256);
const host={notifications:{info:say,warn:say,error:say},workspace:{}} as unknown as HostAPI;
function draft(){return !!(editor&&(editor.editing||editor.placing||editor.stroke||editor.rubber||editor.selDrag||editor.stepBusy||editor.officeMutating||editor.menu||surface.querySelector("[role=dialog]")));}
function check(bytes:Uint8Array){
 if(bytes.length<8||bytes.length>MAX||new TextDecoder().decode(bytes.subarray(0,5))!=="%PDF-")throw new Error("Invalid or oversized PDF");
}
async function open(bytes:Uint8Array,filename:string,pageLimit=200){
 if(working||dirty||draft()||pending)throw new Error("Save current changes first");
 check(bytes);working=true;save.disabled=true;editor?.dispose();surface.replaceChildren();dirty=false;revision=0;pending=null;name=filename;
 try{
  const instance=new PdfCraftInstance(host);instance.officePageLimit=pageLimit;instance.officeAllowFilePick=!channel();editor=instance;
  instance.mount(surface,{text:"",bytes,binary:true,mime:"application/pdf",filename,model:null,format:null,view:"editor",created:false,onChange:()=>{dirty=true;revision++;say("Edited");channel()?.postMessage(JSON.stringify({type:"dirty"}));}});
  await instance.opening;
  if(!instance.doc||!instance.sizes.length)throw new Error("Could not open PDF (encrypted or unsupported PDF)");
  const start=performance.now();
  while(!surface.querySelector("canvas[width]:not([width='0'])")){
   if(performance.now()-start>30000)throw new Error("PDF pages did not render");
   await new Promise(r=>setTimeout(r,50));
  }
  say("Ready · "+instance.sizes.length+" pages");save.disabled=false;
 }catch(e){editor?.dispose();editor=null;surface.replaceChildren();say(e instanceof Error?e.message:"Unable to open PDF");throw e;}
 finally{working=false;}
}
async function staged(url:string,expectedLength:number,sha256:string,filename:string,pageLimit=200){
 if(pageLimit!==100&&pageLimit!==200)throw new Error("Invalid PDF page budget");
 if(!Number.isSafeInteger(expectedLength)||expectedLength<8||expectedLength>MAX||!(/^[a-f0-9]{64}$/).test(sha256))throw new Error("Invalid staged metadata");
 const local=new URL(url,location.href);
 if(local.origin!==location.origin||local.pathname!=="/document/current.pdf"||local.search||local.hash)throw new Error("Unapproved staged URL");
 const r=await fetch(local,{cache:"no-store",credentials:"omit",redirect:"error"});
 if(!r.ok)throw new Error("Could not read staged PDF");
 // Android's intercepted response might lack a stream; only known exact bounded response can use arrayBuffer.
 if(Number(r.headers.get("content-length"))!==expectedLength)throw new Error("Staged length mismatch");
 const bytes=await readOffice(r,MAX);
 if(bytes.length!==expectedLength)throw new Error("Staged length mismatch");
 const hex=Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256",bytes)),b=>b.toString(16).padStart(2,"0")).join("");
 if(hex!==sha256)throw new Error("Staged checksum mismatch");
 await open(bytes,filename,pageLimit);
}
async function nativeOpen(token:string,url:string,expectedLength:number,sha256:string,filename:string,pageLimit=200){
 if(!channel()||!(/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/).test(token))return false;
 try{await staged(url,expectedLength,sha256,filename,pageLimit);channel()?.postMessage(JSON.stringify({type:"opened",token}));return true;}
 catch{channel()?.postMessage(JSON.stringify({type:"openFailed",token,reason:"OPEN_FAILED"}));return false;}
}
async function bytesForSave():Promise<Uint8Array>{
 if(!editor||working||draft()||pending)throw new Error("Finish the active edit first");
 const current=editor;working=true;current.officeSaving=true;surface.inert=true;surface.classList.add("saving");save.disabled=true;
 try{const bytes=await current.getBytes();check(bytes);return bytes;}
 finally{current.officeSaving=false;working=false;surface.inert=false;surface.classList.remove("saving");save.disabled=false;}
}
async function saveNative(token:string){
 if(!/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(token)||!channel()||!editor||working||draft()||pending)throw new Error("Finish the active edit first");
 const current=editor;working=true;current.officeSaving=true;surface.inert=true;surface.classList.add("saving");save.disabled=true;
 try{
  const pageCount=current.doc?.pageCount;
  if(typeof pageCount!=="number"||!Number.isSafeInteger(pageCount)||pageCount<1||pageCount>current.officePageLimit)throw new Error("Invalid PDF page count");
  const bytes=await current.getBytes();check(bytes);
  pending={token,revision};
  await sendOffice(channel(),token,"save",bytes,MAX,pageCount);
  // Transport success is not durable SAF success. Native confirms separately.
  say("Copy transferred; waiting for save confirmation");
 }catch(error){pending=null;throw error;}
 finally{working=false;current.officeSaving=false;surface.inert=false;surface.classList.remove("saving");save.disabled=false;}
}
function confirmSave(token:string,ok:boolean){
 if(!pending||token!==pending.token)return false;
 if(ok&&revision===pending.revision){dirty=false;say("Copy saved");}
 else if(!ok){say("Copy not saved; changes kept");}
 pending=null;return true;
}
function download(bytes:Uint8Array){
 const link=document.createElement("a");const url=URL.createObjectURL(new Blob([bytes],{type:"application/pdf"}));
 link.href=url;link.download=name.replace(/\.pdf$/i,"")+"-copy.pdf";link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);
 // Browser download is not confirmation of durable SAF write. Remain dirty until native acknowledgement.
}
file.onchange=async()=>{try{const f=file.files?.[0];if(!f)return;if(f.size>MAX)throw new Error("PDF exceeds local limit");await open(new Uint8Array(await f.arrayBuffer()),f.name);}catch(e){say((e as Error).message);}finally{file.value="";}};
save.onclick=async()=>{try{if(channel()){channel()?.postMessage(JSON.stringify({type:"requestSave"}));return;}download(await bytesForSave());say("Copy prepared");}catch(e){say((e as Error).message);}};
await initI18n();
// Native isolated integration contract: no URI or bridge exposing arbitrary files. Native must implement transfer and verify final SAF write.
Object.assign(window,{OfficePdf:channel()?{nativeOpen,saveNative,confirmSave,hasDraft:()=>dirty||draft()||working||!!pending}:{openStaged:staged,bytesForSave,hasDraft:()=>dirty||draft()||working}});
if(channel()){file.hidden=true;channel()?.postMessage(JSON.stringify({type:"ready"}));}
