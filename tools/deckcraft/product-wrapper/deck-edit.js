// Source-owned product operations; the independent native DeckProductPolicy verifies
// the eventual Save Copy. Unrelated ZIP entries remain byte-identical.
import {strFromU8,strToU8,zlibSync} from './assets/fflate.js';
const P='http://schemas.openxmlformats.org/presentationml/2006/main',A='http://schemas.openxmlformats.org/drawingml/2006/main',R='http://schemas.openxmlformats.org/officeDocument/2006/relationships',REL='http://schemas.openxmlformats.org/package/2006/relationships',CT='http://schemas.openxmlformats.org/package/2006/content-types';
const TABLE='http://schemas.openxmlformats.org/drawingml/2006/table';
const PRES='ppt/presentation.xml',RELS='ppt/_rels/presentation.xml.rels',TYPES='[Content_Types].xml',SLIDE_TYPE='application/vnd.openxmlformats-officedocument.presentationml.slide+xml';
const slidePattern=/^ppt\/slides\/slide[1-9][0-9]*\.xml$/,layoutPattern=/^ppt\/slideLayouts\/slideLayout[1-9][0-9]*\.xml$/;
const kids=e=>Array.from(e?.children||[]), children=(e,ns,n)=>kids(e).filter(x=>x.namespaceURI===ns&&x.localName===n);
const one=(e,ns,n)=>{const x=children(e,ns,n);return x.length===1?x[0]:null};
const all=(e,ns,n)=>Array.from(e?.getElementsByTagNameNS(ns,n)||[]);
const fail=m=>{throw Error(m)};
function parse(s){if(/<!DOCTYPE|<!ENTITY|\x00/i.test(s))fail('Unsafe XML');const d=new DOMParser().parseFromString(s,'application/xml');if(d.querySelector('parsererror'))fail('Malformed XML');return d;}
function xml(f,p){if(!f[p])fail('Missing package part');return parse(strFromU8(f[p]));}
const encoded=d=>strToU8(new XMLSerializer().serializeToString(d));
const pathRel=p=>p.slice(0,p.lastIndexOf('/')+1)+'_rels/'+p.split('/').pop()+'.rels';
function resolve(base,target){if(!target||/[\\:%?#]/.test(target))fail('Unsupported relationship target');const out=target.startsWith('/')?[]:base.split('/').slice(0,-1).filter(Boolean);for(const seg of target.replace(/^\//,'').split('/')){if(!seg||seg==='.')continue;if(seg==='..'){if(!out.length)fail('Invalid relationship');out.pop()}else out.push(seg)}return out.join('/')}
function plainAttrs(e,ks){const keys=Array.from(e.attributes).filter(a=>a.namespaceURI!=='http://www.w3.org/2000/xmlns/').map(a=>a.namespaceURI?null:a.name);return keys.length===ks.length&&ks.every(k=>keys.includes(k));}
function getDeck(f){const pd=xml(f,PRES),rd=xml(f,RELS),cd=xml(f,TYPES),list=one(pd.documentElement,P,'sldIdLst');if(!list||rd.documentElement.namespaceURI!==REL||cd.documentElement.namespaceURI!==CT)fail('Missing presentation metadata');
 const rels=children(rd.documentElement,REL,'Relationship'),m=new Map();for(const r of rels){const id=r.getAttribute('Id');if(!id||m.has(id))fail('Duplicate presentation relationship');m.set(id,r)}
 const refs=children(list,P,'sldId').map(e=>{const id=e.getAttribute('id'),rid=e.getAttributeNS(R,'id'),r=m.get(rid);if(!r||r.getAttribute('Type')!==R+'/slide'||!['', 'Internal'].includes(r.getAttribute('TargetMode')||''))fail('Invalid slide link');const path=resolve(PRES,r.getAttribute('Target'));if(!slidePattern.test(path)||!f[path])fail('Invalid slide part');return {id,rid,path,e,r}});if(!refs.length||new Set(refs.map(x=>x.id)).size!==refs.length||new Set(refs.map(x=>x.path)).size!==refs.length)fail('Invalid slide identities');
 return {pd,rd,cd,list,refs,rels};}
function structural(d){if(all(d.pd.documentElement,P,'custShowLst').length||all(d.pd.documentElement,P,'extLst').length||Array.from(d.list.childNodes).some(n=>!(n.nodeType===3&&!n.nodeValue.trim()||n.nodeType===1&&n.namespaceURI===P&&n.localName==='sldId')))fail('This deck has custom shows, sections or extensions; structural edits are unavailable.');}
function slideTree(doc){const root=doc.documentElement,t=one(one(root,P,'cSld'),P,'spTree'),ids=all(root,P,'cNvPr').map(n=>n.getAttribute('id'));if(root.namespaceURI!==P||root.localName!=='sld'||!t||ids.some(x=>!x)||new Set(ids).size!==ids.length)fail('Unverifiable shape tree');return t;}
const prop=sp=>one(one(sp,P,({sp:'nvSpPr',pic:'nvPicPr',graphicFrame:'nvGraphicFramePr'})[sp.localName]),P,'cNvPr');
function number(v,positive){return /^-?(0|[1-9][0-9]{0,8})$/.test(String(v))&&Number(v)>=(positive?1:-100000000)&&Number(v)<=100000000}
function geom(sp){if(!sp||!['sp','pic'].includes(sp.localName)||all(sp,P,'ph').length||all(sp,A,'hlinkClick').length||all(sp,A,'hlinkMouseOver').length)return null;const x=one(one(sp,P,'spPr'),A,'xfrm'),off=one(x,A,'off'),ext=one(x,A,'ext');if(!x||!off||!ext||kids(x).length!==2||kids(x)[0]!==off||kids(x)[1]!==ext||!plainAttrs(off,['x','y'])||!plainAttrs(ext,['cx','cy'])||!['x','y'].every(k=>number(off.getAttribute(k),false))||!['cx','cy'].every(k=>number(ext.getAttribute(k),true)))return null;return {off,ext};}
function shapeById(tree,id){return kids(tree).find(s=>s.namespaceURI===P&&['sp','pic'].includes(s.localName)&&prop(s)?.getAttribute('id')===id);}
function fillNode(sp){
 if(!sp||sp.localName!=='sp'||!geom(sp))return null;const pr=one(sp,P,'spPr'),fills=kids(pr).filter(n=>n.namespaceURI===A&&['noFill','solidFill','gradFill','blipFill','pattFill','grpFill'].includes(n.localName));if(fills.length!==1)return null;const f=fills[0];
 if(f.localName==='noFill'&&plainAttrs(f,[])&&!f.childNodes.length)return f;
 const rgb=one(f,A,'srgbClr');return f.localName==='solidFill'&&plainAttrs(f,[])&&f.childNodes.length===1&&rgb&&plainAttrs(rgb,['val'])&&!rgb.childNodes.length&&/^[0-9A-Fa-f]{6}$/.test(rgb.getAttribute('val'))?f:null;
}
function deletable(root,sp){
 if(!sp||sp.localName!=='sp'||!geom(sp)||all(root,P,'timing').length||all(root,P,'cxnSp').length||all(root,P,'extLst').length||all(sp,A,'fld').length||all(sp,P,'extLst').length)return false;
 return [sp,...sp.getElementsByTagName('*')].every(e=>[...e.attributes].every(a=>a.namespaceURI!==R));
}
function supportsShapeRemoval(f,path){
 if(!f[pathRel(path)])return true;const root=xml(f,pathRel(path)).documentElement;
 const safe=new Set(['slideLayout','notesSlide','image','chart','hyperlink'].map(x=>R+'/'+x));
 return root.namespaceURI===REL&&root.localName==='Relationships'&&kids(root).every(e=>e.namespaceURI===REL&&e.localName==='Relationship'&&safe.has(e.getAttribute('Type')));
}
export function objectTargets(f,path){
 const d=xml(f,path),t=slideTree(d),out=[];
 for(const sp of kids(t).filter(n=>n.namespaceURI===P&&['sp','pic'].includes(n.localName))){const id=prop(sp)?.getAttribute('id');if(!id||!geom(sp))continue;out.push({kind:'object',objectType:sp.localName,id,path,text:'',name:prop(sp).getAttribute('name')||id,deletable:supportsShapeRemoval(f,path)&&deletable(d.documentElement,sp),fill:!!fillNode(sp)})}
 return out;
}
export function selectionGeometry(f,target){if(!['shape','object'].includes(target?.kind))return null;const doc=xml(f,target.path),tree=slideTree(doc),g=geom(shapeById(tree,target.id));if(!g)return null;return Object.fromEntries(['x','y','cx','cy'].map(k=>[k,Number((k==='x'||k==='y'?g.off:g.ext).getAttribute(k))]));}
export function editSelection(f,target,styles,geometry,fill=''){
 if(target.kind==='notes')return f;
 const styleKeys=Object.keys(styles),geoKeys=Object.keys(geometry);if(!styleKeys.length&&!geoKeys.length&&!fill)return f;
 const doc=xml(f,target.path),tree=slideTree(doc);let changed=false;
 if(styleKeys.length){
  const t=all(doc.documentElement,A,'t')[target.ordinal];if(!t||t.prefix!=='a'||t.parentElement?.localName!=='r')fail('Stale or unsupported ordinary run');
  const run=t.parentElement;let rPr=one(run,A,'rPr');
  for(const k of styleKeys){const v=styles[k];if(!(['b','i'].includes(k)&&['0','1'].includes(v)||k==='u'&&['none','sng'].includes(v)||k==='sz'&&/^[1-9][0-9]{2,4}$/.test(v)&&Number(v)>=100&&Number(v)<=40000))fail('Invalid formatting value');
   if(!rPr){rPr=doc.createElementNS(A,'a:rPr');run.insertBefore(rPr,t)}
   if(rPr.getAttribute(k)!==v){rPr.setAttribute(k,v);changed=true;}
  }
 }
 const sp=['shape','object'].includes(target.kind)?shapeById(tree,target.id):null;
 if(geoKeys.length){const g=geom(sp);if(!g)fail('Layout is inherited or complex; move/resize is unavailable');
  for(const k of geoKeys){if(!['x','y','cx','cy'].includes(k)||!number(geometry[k],k==='cx'||k==='cy'))fail('Invalid position or size');const el=['x','y'].includes(k)?g.off:g.ext,v=String(geometry[k]);if(el.getAttribute(k)!==v){el.setAttribute(k,v);changed=true;}}
 }
 if(fill){
  const previous=fillNode(sp);if(!previous||!(fill==='none'||/^[0-9A-F]{6}$/.test(fill)))fail('Complex shape fill cannot be changed safely');
  const next=doc.createElementNS(A,fill==='none'?'a:noFill':'a:solidFill');
  if(fill!=='none'){const rgb=doc.createElementNS(A,'a:srgbClr');rgb.setAttribute('val',fill);next.appendChild(rgb)}
  if(!previous.isEqualNode(next)){previous.parentNode.replaceChild(next,previous);changed=true;}
 }
 return changed?{...f,[target.path]:encoded(doc)}:f;
}
function box(id,x,y,w,h,text='New text box',type='textbox'){
 if(![x,y].every(v=>number(v,false))||![w,h].every(v=>number(v,true))||!['textbox','rect','ellipse'].includes(type))fail('Invalid shape geometry');
 const name=type==='textbox'?'Text box':type==='rect'?'Rectangle':'Ellipse',tx=type==='textbox'?' txBox="1"':'',preset=type==='textbox'?'rect':type;
 const fill=type==='textbox'?'<a:noFill/>':'<a:solidFill><a:srgbClr val="B8D8FF"/></a:solidFill>';
 const model=parse('<p:sp xmlns:p="'+P+'" xmlns:a="'+A+'"><p:nvSpPr><p:cNvPr id="'+id+'" name="'+name+' '+id+'"/><p:cNvSpPr'+tx+'/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x="'+x+'" y="'+y+'"/><a:ext cx="'+w+'" cy="'+h+'"/></a:xfrm><a:prstGeom prst="'+preset+'"><a:avLst/></a:prstGeom>'+fill+'<a:ln><a:noFill/></a:ln></p:spPr><p:txBody><a:bodyPr wrap="square"/><a:lstStyle/><a:p><a:r><a:rPr sz="1800"/><a:t/></a:r><a:endParaRPr/></a:p></p:txBody></p:sp>');all(model.documentElement,A,'t')[0].textContent=text;return model.documentElement;
}
function slideSize(f){const d=xml(f,PRES),s=one(d.documentElement,P,'sldSz'),w=Number(s?.getAttribute('cx')),h=Number(s?.getAttribute('cy'));if(!Number.isSafeInteger(w)||!Number.isSafeInteger(h)||w<100000||h<100000||w>100000000||h>100000000)fail('Unsupported slide size');return [w,h]}
function nextShapeId(d,floor=1){const ids=all(d.documentElement,P,'cNvPr').map(n=>Number(n.getAttribute('id')));const max=Math.max(1,floor,...ids);if(!Number.isSafeInteger(max)||max>=999999999||ids.some(x=>!Number.isSafeInteger(x)||x<1))fail('Unsupported shape IDs');return max+1;}
function newBox(f,d,t,text,type='textbox',floor=1){const [w,h]=slideSize(f),n=box(nextShapeId(d,floor),Math.round(w*.1),Math.round(h*.15),Math.round(w*(type==='textbox'?.8:.42)),Math.round(h*(type==='textbox'?.18:.28)),text,type);t.appendChild(d.importNode(n,true));}
export function shapeIdFloor(f,path){if(!f[path])return 1;const d=xml(f,path);return nextShapeId(d)-1;}
export function addTextBox(f,path,type='textbox',floor=1){const d=xml(f,path),t=slideTree(d);newBox(f,d,t,type==='textbox'?'New text box':type==='rect'?'Rectangle':'Ellipse',type,floor);return {...f,[path]:encoded(d)}}
export function removeObject(f,path,id){
 const d=xml(f,path),t=slideTree(d),sp=shapeById(t,id);if(!supportsShapeRemoval(f,path)||!deletable(d.documentElement,sp))fail('Linked, placeholder or complex shapes cannot be removed safely.');t.removeChild(sp);return {...f,[path]:encoded(d)};
}
export function addTable(f,path,rows,cols,floor=1){
 if(!Number.isInteger(rows)||!Number.isInteger(cols)||rows<1||cols<1||rows>8||cols>8)fail('Table must contain 1–8 rows and columns.');
 const d=xml(f,path),t=slideTree(d),id=nextShapeId(d,floor),[w,h]=slideSize(f),x=Math.round(w*.1),y=Math.round(h*.15),cw=Math.round(w*.8/cols),rh=Math.round(h*.55/rows);
 const grid='<a:gridCol w="'+cw+'"/>',cell='<a:tc><a:txBody><a:bodyPr/><a:lstStyle/><a:p><a:r><a:rPr sz="1400"/><a:t/></a:r></a:p></a:txBody><a:tcPr/></a:tc>',row='<a:tr h="'+rh+'">'+cell.repeat(cols)+'</a:tr>';
 const model=parse('<p:graphicFrame xmlns:p="'+P+'" xmlns:a="'+A+'"><p:nvGraphicFramePr><p:cNvPr id="'+id+'" name="Table '+id+'"/><p:cNvGraphicFramePr><a:graphicFrameLocks noGrp="1"/></p:cNvGraphicFramePr><p:nvPr/></p:nvGraphicFramePr><p:xfrm><a:off x="'+x+'" y="'+y+'"/><a:ext cx="'+cw*cols+'" cy="'+rh*rows+'"/></p:xfrm><a:graphic><a:graphicData uri="'+TABLE+'"><a:tbl><a:tblPr firstRow="1" bandRow="1"/><a:tblGrid>'+grid.repeat(cols)+'</a:tblGrid>'+row.repeat(rows)+'</a:tbl></a:graphicData></a:graphic></p:graphicFrame>');
 all(model.documentElement,A,'t').forEach((n,i)=>n.textContent='Cell '+(Math.floor(i/cols)+1)+','+(i%cols+1));
 t.appendChild(d.importNode(model.documentElement,true));return {...f,[path]:encoded(d)};
}
function boundedImageDimensions(bytes,type){
 const dv=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);
 if(type==='image/png'){
  if(bytes.length<33||![137,80,78,71,13,10,26,10].every((v,i)=>bytes[i]===v)||dv.getUint32(8)!==13||dv.getUint32(12)!==0x49484452)fail('Invalid PNG signature');
  return [dv.getUint32(16),dv.getUint32(20)];
 }
 if(type!=='image/jpeg'||bytes.length<12||bytes[0]!==255||bytes[1]!==216)fail('Choose a PNG or JPEG image');
 for(let i=2,segments=0;i+4<bytes.length&&segments++<256;){
  if(bytes[i++]!==255)fail('Invalid JPEG marker');while(i<bytes.length&&bytes[i]===255)i++;
  const marker=bytes[i++];if(marker===0xda||marker===0xd9||i+2>bytes.length)break;
  const n=dv.getUint16(i);if(n<2||i+n>bytes.length)fail('Invalid JPEG segment');
  if([0xc0,0xc1,0xc2].includes(marker)){if(n<8||bytes[i+2]!==8)fail('Unsupported JPEG');return [dv.getUint16(i+5),dv.getUint16(i+3)]}
  i+=n;
 }
 fail('No supported JPEG dimensions');
}
const crcTable=Uint32Array.from({length:256},(_,i)=>{let c=i;for(let k=0;k<8;k++)c=c&1?0xedb88320^(c>>>1):c>>>1;return c>>>0;});
function chunk(type,data){
 const b=new Uint8Array(data.length+12),d=new DataView(b.buffer);d.setUint32(0,data.length);b.set(strToU8(type),4);b.set(data,8);let c=0xffffffff;for(let i=4;i<data.length+8;i++)c=crcTable[(c^b[i])&255]^(c>>>8);d.setUint32(data.length+8,(c^0xffffffff)>>>0);return b;
}
function encodePng(rgba,w,h){
 const stride=w*4,raw=new Uint8Array((stride+1)*h),header=new Uint8Array(13),dv=new DataView(header.buffer);dv.setUint32(0,w);dv.setUint32(4,h);header[8]=8;header[9]=6;
 for(let y=0;y<h;y++)raw.set(rgba.subarray(y*stride,(y+1)*stride),y*(stride+1)+1);
 const chunks=[new Uint8Array([137,80,78,71,13,10,26,10]),chunk('IHDR',header),chunk('IDAT',zlibSync(raw,{level:6})),chunk('IEND',new Uint8Array())];
 const len=chunks.reduce((n,c)=>n+c.length,0);if(len>1024*1024)fail('Normalized image exceeds 1 MiB. Choose a smaller image.');
 const png=new Uint8Array(len);let offset=0;for(const c of chunks){png.set(c,offset);offset+=c.length;}return png;
}
export async function readLocalImage(file){
 if(!file||!['image/png','image/jpeg'].includes(file.type)||!file.size||file.size>2097152)fail('Choose a PNG or JPEG under 2 MiB.');
 const bytes=new Uint8Array(await file.arrayBuffer()),[w,h]=boundedImageDimensions(bytes,file.type);
 if(!w||!h||w>2048||h>2048||w*h>2500000)fail('Image exceeds bounded pixel dimensions.');
 const bitmap=await createImageBitmap(new Blob([bytes],{type:file.type}));try{
  if(!bitmap.width||!bitmap.height||!(bitmap.width===w&&bitmap.height===h||bitmap.width===h&&bitmap.height===w))fail('Image dimensions changed during decode');
  const scale=Math.min(1,1024/Math.max(bitmap.width,bitmap.height)),width=Math.max(1,Math.round(bitmap.width*scale)),height=Math.max(1,Math.round(bitmap.height*scale));
  const c=document.createElement('canvas');c.width=width;c.height=height;const ctx=c.getContext('2d',{willReadFrequently:true});if(!ctx)fail('Local image decoder unavailable');ctx.drawImage(bitmap,0,0,width,height);
  const png=encodePng(ctx.getImageData(0,0,width,height).data,width,height);return {png,width,height};
 }finally{bitmap.close();}
}
export function addImage(f,path,image,floor=1){
 const d=xml(f,path),t=slideTree(d),id=nextShapeId(d,floor),[w,h]=slideSize(f),rel=xml(f,pathRel(path)),types=xml(f,TYPES);
 if(rel.documentElement.namespaceURI!==REL||rel.documentElement.localName!=='Relationships'||types.documentElement.namespaceURI!==CT)fail('Image relationship metadata unavailable');
 const ids=children(rel.documentElement,REL,'Relationship').map(e=>e.getAttribute('Id'));if(ids.some(id=>!id)||new Set(ids).size!==ids.length)fail('Duplicate relationship');
 let count=1;while(count<=9999&&Object.keys(f).some(n=>n.toLowerCase()===('ppt/media/officeImage'+count+'.png').toLowerCase()))count++;
 if(count>9999)fail('No unused image part');const media='ppt/media/officeImage'+count+'.png';
 let r=1;while(ids.includes('rId'+r))r++;const rid='rId'+r;
 const scale=Math.min(w*.75/image.width,h*.65/image.height),cx=Math.max(1,Math.round(image.width*scale)),cy=Math.max(1,Math.round(image.height*scale)),x=Math.round((w-cx)/2),y=Math.round((h-cy)/2);
 const model=parse('<p:pic xmlns:p="'+P+'" xmlns:a="'+A+'" xmlns:r="'+R+'"><p:nvPicPr><p:cNvPr id="'+id+'" name="Picture '+id+'"/><p:cNvPicPr><a:picLocks noChangeAspect="1"/></p:cNvPicPr><p:nvPr/></p:nvPicPr><p:blipFill><a:blip r:embed="'+rid+'"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x="'+x+'" y="'+y+'"/><a:ext cx="'+cx+'" cy="'+cy+'"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr></p:pic>');
 t.appendChild(d.importNode(model.documentElement,true));rel.documentElement.appendChild(make(rel,REL,'Relationship',{Id:rid,Type:R+'/image',Target:'../media/'+media.split('/').pop()}));
 types.documentElement.appendChild(make(types,CT,'Override',{PartName:'/'+media,ContentType:'image/png'}));
 return {...f,[path]:encoded(d),[pathRel(path)]:encoded(rel),[TYPES]:encoded(types),[media]:image.png};
}
function nextId(used,low,high){for(let n=low;n<=high;n++)if(!used.has(n))return n;fail('No unused package ID');}
function nextPart(f){for(let i=1;i<=9999;i++){const p='ppt/slides/slide'+i+'.xml';if(!Object.keys(f).some(k=>k.toLowerCase()===p.toLowerCase()||k.toLowerCase()===pathRel(p).toLowerCase()))return p;}fail('No unused slide part');}
function simpleLayout(f,path){const doc=xml(f,pathRel(path)),r=kids(doc.documentElement);if(doc.documentElement.namespaceURI!==REL||r.length!==1||r[0].namespaceURI!==REL||r[0].localName!=='Relationship'||!plainAttrs(r[0],['Id','Type','Target'])||r[0].getAttribute('Type')!==R+'/slideLayout')fail('This slide has notes or linked objects; it cannot be removed safely.');const l=resolve(path,r[0].getAttribute('Target'));if(!layoutPattern.test(l)||!f[l])fail('No supported slide layout');return l;}
const make=(d,ns,q,attrs)=>{const e=d.createElementNS(ns,q);for(const [k,v] of Object.entries(attrs))e.setAttribute(k,v);return e;};
function override(d,path){const a=children(d.documentElement,CT,'Override').filter(n=>n.getAttribute('PartName')==='/'+path);if(a.length!==1||a[0].getAttribute('ContentType')!==SLIDE_TYPE)fail('Unverifiable slide content type');return a[0];}
export function addSlide(f,afterPath,reserved=new Set()){
 const d=getDeck(f);structural(d);const prev=d.refs.find(x=>x.path===afterPath);if(!prev)fail('Stale slide');
 const relations=xml(f,pathRel(afterPath)),layouts=children(relations.documentElement,REL,'Relationship').filter(r=>r.getAttribute('Type')===R+'/slideLayout'&&(!r.getAttribute('TargetMode')||r.getAttribute('TargetMode')==='Internal'));
 if(layouts.length!==1)fail('No unique layout for new slide');const layout=resolve(afterPath,layouts[0].getAttribute('Target'));if(!layoutPattern.test(layout)||!f[layout])fail('Unsupported slide layout');
 // Avoid reusing removed original part/relationship/slide IDs during an editing session.
 const path=nextPart({...Object.fromEntries([...reserved].filter(x=>typeof x==='string'&&x.startsWith('ppt/')).map(x=>[x,true])),...f});
 const usedIds=new Set(d.refs.map(x=>Number(x.id)));for(const x of reserved)if(typeof x==='number')usedIds.add(x);
 const usedRids=new Set(d.rels.map(x=>Number((x.getAttribute('Id')||'').replace(/^rId/,''))));for(const x of reserved)if(typeof x==='string'&&/^rId\d+$/.test(x))usedRids.add(Number(x.slice(3)));
 const id=nextId(usedIds,256,2147483647),rid='rId'+nextId(usedRids,1,1000000);
 const e=make(d.pd,P,'p:sldId',{id:String(id)});e.setAttributeNS(R,'r:id',rid);d.list.insertBefore(e,prev.e.nextSibling);
 d.rd.documentElement.appendChild(make(d.rd,REL,'Relationship',{Id:rid,Type:R+'/slide',Target:'slides/'+path.split('/').pop()}));
 d.cd.documentElement.appendChild(make(d.cd,CT,'Override',{PartName:'/'+path,ContentType:SLIDE_TYPE}));
 const sd=parse('<p:sld xmlns:p="'+P+'" xmlns:a="'+A+'" showMasterSp="0"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>');
 newBox(f,sd,slideTree(sd),'New slide');
 const lr=parse('<Relationships xmlns="'+REL+'"><Relationship Id="rId1" Type="'+R+'/slideLayout" Target="../slideLayouts/'+layout.split('/').pop()+'"/></Relationships>');
 return {files:{...f,[PRES]:encoded(d.pd),[RELS]:encoded(d.rd),[TYPES]:encoded(d.cd),[path]:encoded(sd),[pathRel(path)]:encoded(lr)},path};
}
export function reserveDeck(f){const d=getDeck(f);return new Set([...Object.keys(f),...d.refs.map(x=>Number(x.id)),...d.rels.map(x=>x.getAttribute('Id'))]);}
export function reorderSlide(f,path,delta){
 const d=getDeck(f);structural(d);const i=d.refs.findIndex(x=>x.path===path);if(i<0||i+delta<0||i+delta>=d.refs.length)fail('Slide is already at the edge');const src=d.refs[i].e,dest=d.refs[i+delta].e;
 d.list.insertBefore(src,delta<0?dest:dest.nextSibling);return {...f,[PRES]:encoded(d.pd)};
}
export function removeSlide(f,path){
 const d=getDeck(f);structural(d);const r=d.refs.find(x=>x.path===path);if(!r||d.refs.length<2)fail('Keep at least one slide');
 simpleLayout(f,path);
 for(const name of Object.keys(f).filter(n=>n.endsWith('.rels')&&n!==RELS&&n!==pathRel(path))){const src=name==='_rels/.rels'?'':name.slice(0,name.lastIndexOf('/_rels/'))+'/'+name.split('/').pop().replace(/\.rels$/,'');for(const rel of children(xml(f,name).documentElement,REL,'Relationship'))if(rel.getAttribute('TargetMode')!=='External'&&resolve(src,rel.getAttribute('Target'))===path)fail('Another slide or object links to this slide.');}
 d.list.removeChild(r.e);d.rd.documentElement.removeChild(r.r);d.cd.documentElement.removeChild(override(d.cd,path));
 const out={...f,[PRES]:encoded(d.pd),[RELS]:encoded(d.rd),[TYPES]:encoded(d.cd)};delete out[path];delete out[pathRel(path)];return out;
}

// Deliberately isolated, preservation-first chart profile. The native Save Copy
// validator independently checks the exact original/edited pair.
const C='http://schemas.openxmlformats.org/drawingml/2006/chart',S='http://schemas.openxmlformats.org/spreadsheetml/2006/main';
const CHART='ppt/charts/chart1.xml',CRELS='ppt/charts/_rels/chart1.xml.rels',BOOK='ppt/embeddings/Microsoft_Excel_Sheet1.xlsx',SHEET='xl/worksheets/sheet1.xml';
const BOOK_PARTS=['[Content_Types].xml','_rels/.rels','xl/_rels/workbook.xml.rels',SHEET,'xl/workbook.xml','xl/sharedStrings.xml','xl/styles.xml','xl/theme/theme1.xml','docProps/core.xml','docProps/app.xml'];
const req=(ok)=>{if(!ok)fail('Unsupported or ambiguous chart data; no changes made.')};
const ci=v=>typeof v==='string'&&/^(?:0|-?[1-9][0-9]{0,5})$/.test(v);
const co=(e,ns,n)=>{const x=one(e,ns,n);req(x);return x};
const exactList=(a,b)=>a.length===b.length&&a.every((v,i)=>v===b[i]);
const sameSet=(a,b)=>exactList([...a].sort(),[...b].sort());
const sameBytes=(a,b)=>!!a&&!!b&&a.length===b.length&&a.every((v,i)=>v===b[i]);
function chartRels(parts){
 const out=[];
 for(const [n,raw] of Object.entries(parts)){
  req(!/vbaProject|vbaData|activeX|macrosheets|queryTables|externalLinks|connections\.xml|oleObject|customXml|_xmlsignatures/i.test(n));
  if(!/\.(xml|rels)$/i.test(n))continue;
  const root=parse(strFromU8(raw)).documentElement;
  if(!/\.rels$/i.test(n))continue;
  req(n==='_rels/.rels'||n.endsWith('.rels')&&n.includes('/_rels/'));
  const source=n==='_rels/.rels'?'':n.replace('/_rels/','/').slice(0,-5);req(!source||parts[source]);
  const rs=children(root,REL,'Relationship');
  req(root.namespaceURI===REL&&root.localName==='Relationships'&&rs.length===kids(root).length&&new Set(rs.map(x=>x.getAttribute('Id'))).size===rs.length);
  for(const r of rs){
   const target=r.getAttribute('Target');
   req((plainAttrs(r,['Id','Type','Target'])||plainAttrs(r,['Id','Type','Target','TargetMode']))&&r.getAttribute('Id')?.trim()&&['','Internal'].includes(r.getAttribute('TargetMode')||'')&&target?.trim()&&!/[\\:%?#\x00-\x1f]/.test(target)&&!target.startsWith('//'));
   const path=resolve(source,target);req(parts[path]);out.push([n,r,path,source])
  }
 }
 return out;
}
function chartContentType(parts,path,type){
 const root=xml(parts,'[Content_Types].xml').documentElement,over=children(root,CT,'Override'),defs=children(root,CT,'Default');
 req(root.namespaceURI===CT&&root.localName==='Types'&&new Set(over.map(e=>e.getAttribute('PartName'))).size===over.length&&new Set(defs.map(e=>e.getAttribute('Extension'))).size===defs.length);
 const v=over.find(e=>e.getAttribute('PartName')==='/'+path)||defs.find(e=>e.getAttribute('Extension')===path.split('.').pop());
 req(v?.getAttribute('ContentType')===type);
}
const chartReferences=(root,id)=>[root,...root.getElementsByTagName('*')].filter(e=>[...e.attributes].some(a=>a.namespaceURI===R&&a.value===id));
const ordinary=e=>{req([...e.childNodes].every(n=>n.nodeType===3));return e.textContent};
function chartCache(ref,kind){
 const cache=co(ref,C,kind+'Cache'),points=children(cache,C,'pt');
 req(co(cache,C,'ptCount').getAttribute('val')===String(points.length)&&points.every((p,i)=>p.getAttribute('idx')===String(i)));
 return points.map(p=>ordinary(co(p,C,'v')));
}
function inspectChart(f,unpackBook){
 req(sameSet(Object.keys(f).filter(n=>n.toLowerCase().startsWith('ppt/charts/')),[CHART,CRELS]));
 req(sameSet(Object.keys(f).filter(n=>n.toLowerCase().includes('/embeddings/')),[BOOK]));
 chartContentType(f,CHART,'application/vnd.openxmlformats-officedocument.drawingml.chart+xml');chartContentType(f,BOOK,'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet');
 const rels=chartRels(f),links=rels.filter(([,r,p])=>r.getAttribute('Type')===R+'/chart'||p===CHART||p===CRELS),books=rels.filter(([,r,p])=>r.getAttribute('Type')===R+'/package'||p===BOOK);
 req(links.length===1&&/^ppt\/slides\/_rels\/slide[1-9][0-9]*\.xml\.rels$/.test(links[0][0])&&links[0][1].getAttribute('Type')===R+'/chart'&&links[0][1].getAttribute('Target')==='../charts/chart1.xml');
 const path=links[0][0].replace('/_rels/','/').slice(0,-5),slideRoot=xml(f,path).documentElement,chartRef=all(slideRoot,C,'chart');
 req(getDeck(f).refs.some(r=>r.path===path)&&chartRef.length===1&&chartRef[0].getAttributeNS(R,'id')===links[0][1].getAttribute('Id')&&chartRef[0].parentElement?.namespaceURI===A&&chartRef[0].parentElement.localName==='graphicData'&&chartRef[0].parentElement.getAttribute('uri')===C);
 const ref=chartRef[0],data=ref.parentElement,graphic=data.parentElement,frame=graphic?.parentElement,tree=frame?.parentElement;
 req(kids(data).length===1&&kids(data)[0]===ref&&graphic?.namespaceURI===A&&graphic.localName==='graphic'&&frame?.namespaceURI===P&&frame.localName==='graphicFrame'&&tree?.namespaceURI===P&&tree.localName==='spTree'&&exactList(chartReferences(slideRoot,links[0][1].getAttribute('Id')),[ref]));
 req(Object.keys(f).filter(n=>n.startsWith('ppt/')&&n.endsWith('.xml')&&n!==CHART).reduce((a,n)=>a+all(xml(f,n),C,'chart').length,0)===1);
 req(books.length===1&&books[0][0]===CRELS&&books[0][1].getAttribute('Type')===R+'/package'&&rels.filter(([n])=>n===CRELS).length===1&&books[0][1].getAttribute('Target')==='../embeddings/Microsoft_Excel_Sheet1.xlsx');
 const chart=xml(f,CHART).documentElement;
 req(chart.namespaceURI===C&&chart.localName==='chartSpace'&&kids(chart).every(e=>e.namespaceURI===C&&['date1904','chart','txPr','externalData'].includes(e.localName))&&![...chart.getElementsByTagName('*')].some(e=>['extLst','pivotSource','pivotFmt','protection','userShapes','dPt','trendline','errBars','multiLvlStrRef'].includes(e.localName)));
 const ext=co(chart,C,'externalData');req(ext.getAttributeNS(R,'id')===books[0][1].getAttribute('Id')&&co(ext,C,'autoUpdate').getAttribute('val')==='0');
 req(exactList(chartReferences(chart,books[0][1].getAttribute('Id')),[ext]));const area=co(co(chart,C,'chart'),C,'plotArea');req(kids(area).every(e=>e.namespaceURI===C&&['layout','barChart','catAx','valAx'].includes(e.localName)));
 const bar=co(area,C,'barChart');req(co(bar,C,'barDir').getAttribute('val')==='col'&&co(bar,C,'grouping').getAttribute('val')==='clustered'&&all(chart,C,'ser').length===1);
 req(kids(bar).every(e=>e.namespaceURI===C&&['barDir','grouping','ser','axId'].includes(e.localName))&&children(bar,C,'axId').length===2);
 const series=co(bar,C,'ser'),tx=co(co(series,C,'tx'),C,'strRef'),cat=co(co(series,C,'cat'),C,'strRef'),val=co(co(series,C,'val'),C,'numRef');
 req(exactList(kids(series).map(e=>e.namespaceURI===C?e.localName:''),['idx','order','tx','cat','val'])&&co(series,C,'idx').getAttribute('val')==='0'&&co(series,C,'order').getAttribute('val')==='0');
 const names=chartCache(tx,'str'),cats=chartCache(cat,'str'),values=chartCache(val,'num'),n=values.length,last=n+1;req(n>=2&&n<=50&&names.length===1&&cats.length===n&&values.every(ci));
 const formulas=['Sheet1!$B$1','Sheet1!$A$2:$A$'+last,'Sheet1!$B$2:$B$'+last];
 req(exactList(all(chart,C,'f').map(ordinary),formulas)&&exactList([tx,cat,val].map(r=>ordinary(co(r,C,'f'))),formulas)&&ordinary(co(co(val,C,'numCache'),C,'formatCode'))==='General');
 const book=unpackBook(f[BOOK]);req(sameSet(Object.keys(book),BOOK_PARTS));
 chartContentType(book,'xl/workbook.xml','application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml');chartContentType(book,SHEET,'application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml');
 const wr=chartRels(book),expected=['worksheet|worksheets/sheet1.xml','theme|theme/theme1.xml','styles|styles.xml','sharedStrings|sharedStrings.xml'];
 req(sameSet(wr.filter(([n])=>n.startsWith('xl/')).map(([n,r])=>{req(n==='xl/_rels/workbook.xml.rels'&&r.getAttribute('Type').startsWith(R+'/'));return r.getAttribute('Type').slice(R.length+1)+'|'+r.getAttribute('Target')}),expected));
 req(wr.filter(([n])=>n.startsWith('xl/')).length===4&&wr.filter(([,r])=>r.getAttribute('Type')===R+'/officeDocument').length===1&&wr.some(([,r,p])=>r.getAttribute('Type')===R+'/officeDocument'&&p==='xl/workbook.xml'));const wb=xml(book,'xl/workbook.xml').documentElement;req(wb.namespaceURI===S&&wb.localName==='workbook'&&kids(wb).every(e=>e.namespaceURI===S&&['fileVersion','workbookPr','bookViews','sheets','calcPr'].includes(e.localName))&&![...wb.getElementsByTagName('*')].some(e=>['definedNames','workbookProtection','externalReferences','extLst'].includes(e.localName)));
 const sd=co(co(wb,S,'sheets'),S,'sheet');req(sd.getAttribute('name')==='Sheet1'&&['','visible'].includes(sd.getAttribute('state')||'')&&wr.some(([n,r])=>n==='xl/_rels/workbook.xml.rels'&&r.getAttribute('Id')===sd.getAttributeNS(R,'id')&&r.getAttribute('Target')==='worksheets/sheet1.xml'));
 const xfs=children(co(xml(book,'xl/styles.xml').documentElement,S,'cellXfs'),S,'xf');req(xfs.length===2&&xfs[1].getAttribute('numFmtId')==='0');
 const ws=xml(book,SHEET).documentElement;req(ws.namespaceURI===S&&ws.localName==='worksheet'&&kids(ws).every(e=>e.namespaceURI===S&&['dimension','sheetViews','sheetFormatPr','cols','sheetData','pageMargins'].includes(e.localName))&&![...ws.getElementsByTagName('*')].some(e=>['f','sheetProtection','extLst'].includes(e.localName)));
 req(co(ws,S,'dimension').getAttribute('ref')==='A1:B'+last);
 const categoryAddrs=Array.from({length:n},(_,i)=>'A'+(i+2)),valueAddrs=Array.from({length:n},(_,i)=>'B'+(i+2));
 const cells=all(ws,S,'c'),by=new Map(cells.map(e=>[e.getAttribute('r'),e]));req(cells.length===2*n+1&&sameSet([...by.keys()],['B1',...categoryAddrs,...valueAddrs]));
 const rows=children(co(ws,S,'sheetData'),S,'row');req(exactList(rows.map(r=>r.getAttribute('r')),Array.from({length:last},(_,i)=>String(i+1)))&&exactList(rows.flatMap(kids),cells)&&rows.every(row=>kids(row).every(e=>e.namespaceURI===S&&e.localName==='c'&&e.getAttribute('r').slice(1)===row.getAttribute('r'))));
 const ss=xml(book,'xl/sharedStrings.xml').documentElement,items=children(ss,S,'si');req(ss.namespaceURI===S&&ss.localName==='sst'&&items.length>=1&&items.length<=last&&kids(ss).length===items.length&&items.every(e=>kids(e).length===1)&&ss.getAttribute('count')===String(last)&&ss.getAttribute('uniqueCount')===String(items.length));
 const shared=items.map(si=>ordinary(co(si,S,'t')));req(new Set(shared).size===shared.length);
 function raw(addr){const cell=by.get(addr);req(kids(cell).length===1);return ordinary(co(cell,S,'v'))}
 const used=new Set();
 function string(addr){const v=raw(addr);req(by.get(addr).getAttribute('t')==='s'&&/^(0|[1-9][0-9]?)$/.test(v)&&Number(v)<shared.length);used.add(Number(v));return shared[Number(v)]}
 req(string('B1')===names[0]&&exactList(categoryAddrs.map(string),cats)&&used.size===shared.length);
 values.forEach((v,i)=>{const addr='B'+(i+2),e=by.get(addr);req(plainAttrs(e,['r','s'])&&e.getAttribute('s')==='1'&&raw(addr)===v)});
 const rawChart=strFromU8(f[CHART]),regions=[...rawChart.matchAll(/<c:numCache>[\s\S]*?<\/c:numCache>/g)];req(regions.length===1);
 values.forEach((v,i)=>{const chartSpan='<c:pt idx="'+i+'"><c:v>'+v+'</c:v></c:pt>',cellSpan='<c r="B'+(i+2)+'" s="1"><v>'+v+'</v></c>';once(regions[0][0],chartSpan,chartSpan);once(strFromU8(book[SHEET]),cellSpan,cellSpan)});
 return {path,book,values,cats,name:names[0]};
}
function once(raw,old,next){const at=raw.indexOf(old);req(at>=0&&raw.indexOf(old,at+old.length)<0);return raw.slice(0,at)+next+raw.slice(at+old.length)}
function chartEdit(original,model,i,value,packBook,unpackBook){
 req(Number.isInteger(i)&&i>=0&&i<model.values.length&&ci(value));
 if(value===model.values[i])return original;
 const old=model.values[i],raw=strFromU8(original[CHART]),matches=[...raw.matchAll(/<c:numCache>[\s\S]*?<\/c:numCache>/g)];req(matches.length===1);
 const m=matches[0],span=v=>'<c:pt idx="'+i+'"><c:v>'+v+'</c:v></c:pt>';
 const chart=raw.slice(0,m.index)+once(m[0],span(old),span(value))+raw.slice(m.index+m[0].length);
 const cell=v=>'<c r="B'+(i+2)+'" s="1"><v>'+v+'</v></c>',sheet=once(strFromU8(model.book[SHEET]),cell(old),cell(value));
 const book=packBook({...model.book,[SHEET]:strToU8(sheet)});
 const next={...original,[CHART]:strToU8(chart),[BOOK]:book};
 const verified=inspectChart(next,unpackBook);req(verified.values.every((v,j)=>v===(j===i?value:model.values[j])));
 return next;
}
export function isChartEdit(original,current){
 return !!original&&!!current&&(!sameBytes(original[CHART],current[CHART])||!sameBytes(original[BOOK],current[BOOK]))&&!!original[CHART]&&!!original[BOOK];
}
function chartSession(original,current,unpackBook,packBook){
 req(sameSet(Object.keys(original),Object.keys(current))&&Object.keys(original).every(n=>n===CHART||n===BOOK||sameBytes(original[n],current[n])));
 const model=inspectChart(original,unpackBook),now=inspectChart(current,unpackBook);
 req(model.values.length===now.values.length);
 const changed=model.values.map((v,i)=>v!==now.values[i]?i:-1).filter(i=>i>=0);
 req(changed.length<=1);
 if(!changed.length)req(sameBytes(original[CHART],current[CHART])&&sameBytes(original[BOOK],current[BOOK]));
 else{const expected=chartEdit(original,model,changed[0],now.values[changed[0]],packBook,unpackBook);req(sameBytes(expected[CHART],current[CHART])&&sameBytes(expected[BOOK],current[BOOK]))}
 return {model,now,changed};
}
export function chartTargets(original,current,path,unpackBook,packBook){
 try{const {now,changed}=chartSession(original,current,unpackBook,packBook);if(now.path!==path)return [];return now.values.flatMap((value,i)=>changed.length&&changed[0]!==i?[]:[{kind:'chart',path,id:String(i),text:value,name:'Chart data · '+now.name+' · '+now.cats[i]}])}catch(_){return []}
}
export function editChartTarget(original,current,target,value,unpackBook,packBook){
 const {model,now,changed}=chartSession(original,current,unpackBook,packBook),i=Number(target.id);
 req(now.path===target.path&&Number.isInteger(i)&&i>=0&&i<now.values.length&&now.values[i]===target.text&&(!changed.length||changed[0]===i)&&ci(value));
 return chartEdit(original,model,i,value,packBook,unpackBook);
}
