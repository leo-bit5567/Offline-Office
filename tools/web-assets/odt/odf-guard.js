// Strict proof input: ordinary packaged ODF only, not encrypted/signed/active or external.
export function guardedOdf(bytes,unzip,kind,old){
 const max=2*1024*1024,expanded=24*1024*1024,mt='application/vnd.oasis.opendocument.'+(kind==='odt'?'text':'spreadsheet');
 if(!bytes.length||bytes.length>max)throw Error('ODF compressed limit');const h=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);if(bytes.length<38||h.getUint32(0,true)!==0x04034b50||h.getUint16(8,true)!==0||h.getUint16(26,true)!==8||h.getUint16(28,true)!==0||new TextDecoder().decode(bytes.subarray(30,38))!=='mimetype')throw Error('ODF mimetype must be first and stored');let count=0,total=0,names=new Set();
 const files=unzip(bytes,{filter:f=>{if(++count>512||(total+=f.originalSize)>expanded||f.originalSize>expanded||names.has(f.name.toLowerCase())||f.name.startsWith('/')||f.name.includes('\\')||f.name.split('/').some(s=>s==='..'||s==='.'||s.includes(':')||s.includes('\0')))throw Error('Unsafe ODF ZIP');names.add(f.name.toLowerCase());return true}});
 const td=new TextDecoder('utf-8',{fatal:true});let dec=f=>td.decode(f);
 if(!files.mimetype||dec(files.mimetype)!==mt||!files['content.xml']||!files['META-INF/manifest.xml'])throw Error('Incorrect ODF document type');
 const byName=new Set(Object.keys(files));
 for(const [name,data] of Object.entries(files)){
  if(/(?:^|\/)(?:Basic|Scripts|ObjectReplacements)(?:\/|$)|(?:^|\/)Object\s*\d+(?:\/|$)|signatures\.xml$|\.ole$|\.exe$|\.js$|\.svg$/i.test(name))throw Error('Active or unsupported ODF package part');
  if(!/\.xml$/i.test(name))continue;
  const xml=dec(data);if(/<!DOCTYPE|<!ENTITY/i.test(xml))throw Error('Unsafe XML declaration');let doc=new DOMParser().parseFromString(xml,'application/xml');if(doc.querySelector('parsererror'))throw Error('Malformed ODF XML');
  for(const e of doc.getElementsByTagName('*')){
   if(['encryption-data','event-listener','event-listeners','script','applet','plugin','object','object-ole','floating-frame','dde-connection','dde-links','database-source-sql','database-source-table','database-source-query','table-source'].includes(e.localName))throw Error('Active or external ODF structure');
   for(const a of e.attributes){
    if(a.localName==='href'&&a.namespaceURI==='http://www.w3.org/1999/xlink'){
     const val=a.value;if(!val.startsWith('#')&&!byName.has(val.replace(/^\.\//,'')))throw Error('External or unresolved ODF reference');
    }
    if(a.localName==='formula'&&(/(?:WEBSERVICE|DDE|HYPERLINK|FILTERXML|RTD|COM.MICROSOFT.STOCKHISTORY)\s*\(/i.test(a.value)||/https?:|file:|ftp:|smb:|\[[^\]]*#/.test(a.value)))throw Error('External spreadsheet formula');
   }
  }
 }
 if(old){
  // Stop a serializer from silently dropping a protected image, table, style, note, field, or revision.
  const inventory=map=>{let m=new Map();for(const n of ['content.xml','styles.xml']){if(!map[n])continue;let d=new DOMParser().parseFromString(dec(map[n]),'application/xml');for(const e of d.getElementsByTagName('*')){let k=e.localName;let v='';if(k==='image')v=e.getAttributeNS('http://www.w3.org/1999/xlink','href')||'';else if(['table','style','frame','note','annotation','changed-region','named-range','named-expression','content-validation','bookmark','bookmark-start','bookmark-end'].includes(k))v=Array.from(e.attributes).filter(a=>['name','id','change-id'].includes(a.localName)).map(a=>a.value).join('|');else continue;let key=n+'|'+k+'|'+v;m.set(key,(m.get(key)||0)+1)}}return m};
  const before=inventory(old),after=inventory(files);for(const [k,v] of before)if((after.get(k)||0)<v)throw Error('ODF export lost protected structure');
  for(const [n,b] of Object.entries(old)){if(!files[n])throw Error('ODF export lost package part');if(!['content.xml','styles.xml','META-INF/manifest.xml'].includes(n)&&(!b.every((v,i)=>files[n][i]===v)||b.length!==files[n].length))throw Error('ODF export changed opaque part')}}
 return files;
}
