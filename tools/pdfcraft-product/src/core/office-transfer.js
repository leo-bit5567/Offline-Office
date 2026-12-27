// Local editor transport only. Each encoded chunk fits modest WebMessage
// payloads; native acks each chunk before another can be queued.
export const LEGACY_CAP=2*1024*1024, LARGE_CAP=8*1024*1024, PDF_CAP=16*1024*1024;
const CHUNK=96*1024;
// Fixed startup reasons only. Never send a provider exception, document name
// or contents across the diagnostic protocol.
export class OfficeOpenError extends Error {
 constructor(code,message){super(message);this.code=code}
}
export const openError=(code,message)=>new OfficeOpenError(code,message);
export const openCode=(error,fallback='OPEN_FAILED')=>error instanceof OfficeOpenError?error.code:fallback;
export function safeCap(value){
 if(value!==LEGACY_CAP&&value!==LARGE_CAP&&value!==PDF_CAP)throw openError('OPEN_LIMIT','Invalid local editor budget');
 return value;
}
export async function readOffice(response,cap){
 safeCap(cap);if(!response.ok)throw openError('OPEN_FETCH','Unable to read local document');
 const declared=response.headers.get('content-length');
 // Android's exact staged-file response includes the length. A WebView
 // provider may not supply a ReadableStream for its intercepted response.
 const known=declared===null?null:Number(declared);
 if(known!==null&&(!Number.isSafeInteger(known)||known<=0||known>cap))throw openError('OPEN_LIMIT','Document exceeds safe size limit');
 let reader=null;
 try{if(response.body&&typeof response.body.getReader==='function')reader=response.body.getReader()}catch(_){}
 if(!reader){
  // Only an exact bounded local response can use the mature Blob/ArrayBuffer
  // read path. No unbounded fallback when Content-Length is unavailable.
  if(known===null)throw openError('OPEN_STREAM','The local reader did not expose a bounded response');
  let bytes;
  try{bytes=new Uint8Array(await response.arrayBuffer())}catch(_){throw openError('OPEN_STREAM','Unable to read the local file')}
  if(bytes.length>cap)throw openError('OPEN_LIMIT','Document exceeds safe size limit');
  if(bytes.length!==known)throw openError('OPEN_LENGTH','Incomplete local document read');
  return bytes;
 }
 const target=known===null?null:new Uint8Array(known),chunks=[];
 let n=0;
 try{
  for(;;){
   let next;try{next=await reader.read()}catch(_){throw openError('OPEN_STREAM','Unable to read the local file')}
   const {value,done}=next;if(done)break;
   if(!value||!Number.isSafeInteger(value.length)||value.length>cap-n||(target&&value.length>target.length-n)){
    try{await reader.cancel()}catch(_){}
    if(value&&value.length>cap-n)throw openError('OPEN_LIMIT','Document exceeds safe size limit');
    throw openError('OPEN_LENGTH','Local file length does not match the response')
   }
   if(target)target.set(value,n);else chunks.push(value);n+=value.length;
  }
  if(!n||(target&&n!==target.length))throw openError('OPEN_LENGTH','Incomplete local document read');
  if(target)return target;
  const result=new Uint8Array(n);let off=0;for(const chunk of chunks){result.set(chunk,off);off+=chunk.length}return result;
 }finally{try{reader.releaseLock()}catch(_){}}
}
export async function fetchOffice(url,cap){
 let response;
 try{response=await fetch(url,{cache:'no-store',credentials:'omit',redirect:'error'})}
 catch(_){throw openError('OPEN_FETCH','Unable to read the local file')}
 return readOffice(response,cap);
}
// The same 96 KiB chunk size and exact sequence as the outbound native
// Save Copy transport. This is a one-attempt, native-only fallback for a
// verified local transport failure; the normal pinned editor still opens
// the resulting bytes through its existing bounded validation.
export function createOpenReceiver(channel,before,open,after){
 let incoming=null,used=false;
 const clear=()=>{if(incoming){incoming.bytes.fill(0);incoming=null;after()}};
 const start=(id,size,cap)=>{
  if(used||incoming||!channel()||!/^[0-9a-f-]{36}$/.test(id)||!Number.isSafeInteger(size)||size<1)return false;
  try{safeCap(cap);if(size>cap||!before(cap))return false;incoming={id,bytes:new Uint8Array(size),off:0,index:0};used=true;return true}
  catch(_){after();return false}
 };
 const chunk=(id,index,encoded)=>{
  const r=incoming;if(!r||id!==r.id)return false;
  const expected=Math.min(CHUNK,r.bytes.length-r.off);
  if(index!==r.index||expected<1||typeof encoded!=='string'||encoded.length!==4*Math.ceil(expected/3)){clear();return false}
  try{
   const b=atob(encoded);if(b.length!==expected||btoa(b)!==encoded){clear();return false}
   for(let i=0;i<b.length;i++)r.bytes[r.off+i]=b.charCodeAt(i);
   r.off+=expected;r.index++;return true
  }catch(_){clear();return false}
 };
 const end=(id,count)=>{
  const r=incoming;if(!r||id!==r.id)return false;
  if(r.off!==r.bytes.length||r.index!==count){clear();return false}
  incoming=null;
  void Promise.resolve().then(()=>open(r.bytes)).then(
    ()=>{after();channel()?.postMessage(JSON.stringify({type:'opened',token:id}))},
    error=>{after();channel()?.postMessage(JSON.stringify({type:'openFailed',token:id,reason:openCode(error)}))}
  ).catch(()=>{});
  return true
 };
 const abort=id=>{if(incoming?.id===id)clear()};
 return {start,chunk,end,abort};
}
export function legacyBase64(bytes){
 if(bytes.length<1||bytes.length>LEGACY_CAP)throw Error('Editor requires chunked transfer for this document');
 let binary='';for(let i=0;i<bytes.length;i+=16384)binary+=String.fromCharCode(...bytes.subarray(i,i+16384));return btoa(binary);
}
export async function sendOffice(channel,id,operation,bytes,cap,pageCount){
 safeCap(cap);
 if(!channel||!/^[0-9a-f-]{36}$/.test(id)||!['save','snapshot'].includes(operation)||bytes.length<1||bytes.length>cap)throw Error('Invalid Office transfer');
 if(pageCount!==undefined&&(!Number.isSafeInteger(pageCount)||pageCount<1||pageCount>10000||cap!==PDF_CAP))throw Error("Invalid PDF page count");
 const previous=channel.onmessage;let expected=null,resolveAck=null,timer=null;
 channel.onmessage=event=>{if(expected!==null&&event.data===expected){clearTimeout(timer);expected=null;const done=resolveAck;resolveAck=null;done?.()}};
 async function send(payload,seq){
  if(expected!==null)throw Error('Office transfer busy');
  await new Promise((resolve,reject)=>{
   expected=`${id}:${seq}`;resolveAck=resolve;
   timer=setTimeout(()=>{expected=null;resolveAck=null;reject(Error('Local Office transfer timed out'))},3500);
   try{channel.postMessage(JSON.stringify({...payload,requestId:id}))}catch(error){clearTimeout(timer);expected=null;resolveAck=null;reject(error)}
  });
 }
 try{
  await send({type:'transferStart',operation,size:bytes.length,...(pageCount===undefined?{}:{pageCount})},-1);
  let index=0;
  for(let off=0;off<bytes.length;off+=CHUNK){
   const chunk=bytes.subarray(off,Math.min(off+CHUNK,bytes.length));
   // No monolithic string. 96 KiB / 3 * 4 = 128 KiB Base64 per message.
   let binary='';for(let i=0;i<chunk.length;i+=16384)binary+=String.fromCharCode(...chunk.subarray(i,i+16384));
   await send({type:'transferChunk',index,base64:btoa(binary)},index);index++;
  }
  await send({type:'transferEnd',count:index},index);
 }finally{clearTimeout(timer);expected=null;resolveAck=null;channel.onmessage=previous??null}
}
