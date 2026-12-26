// Host-only exact extracted source probe; no app/device or DOM mutation.
const assert=require('node:assert/strict'), fs=require('node:fs'), vm=require('node:vm'), path=require('node:path');
const src=fs.readFileSync(path.join(__dirname,'../app/src/main/java/org/example/officeshell/WebEditorProtocol.kt'),'utf8');
const probe=src.split('internal const val XLSX_SURFACE_PROBE = "')[1].split('"')[0];
const legacy="(function(){const e=document.querySelector('.sheetedit-grid');if(!e)return 'MISSING_PRIMARY';const r=e.getBoundingClientRect();if(r.width>0&&r.height>0)return true;if(!Number.isFinite(r.width)||!Number.isFinite(r.height)||r.width<0||r.height<0)return false;if(r.width===0&&r.height===0)return 'ZERO_BOTH';if(r.width===0)return 'ZERO_WIDTH';if(r.height===0)return 'ZERO_HEIGHT';return false;})()";
function harness({w=100,h=0,heights=[420,420,384,384,0,0],inner=420,visual=420,media=false,fault=null}={}){
  let queries=0,primaryReads=0,ancestorReads=0,mediaReads=0;
  const node=(name,tag,parent,height)=>({classList:{contains:x=>x===name},tagName:tag,parentElement:parent,
    getBoundingClientRect(){ancestorReads++;return {height}}});
  const root=node('','HTML',null,heights[0]),body=node('','BODY',root,heights[1]),mount=node('','MAIN',body,heights[2]);mount.id='editor';
  const wrap=node('sheetedit-wrap','DIV',mount,heights[3]),area=node('sheetedit-gridarea','DIV',wrap,heights[4]),band=node('sheetedit-colband','DIV',area,heights[5]);
  const grid={parentElement:band,getBoundingClientRect(){primaryReads++;return{width:w,height:h}}};band.firstElementChild=grid;
  if(fault==='chain')band.parentElement=wrap;
  if(fault==='first')band.firstElementChild=null;
  if(fault==='right')band.classList.contains=x=>x==='sheetedit-colband'||x==='sheetedit-colband-right';
  if(fault==='ancestor')area.getBoundingClientRect=()=>{throw Error('model exception')};
  const context={document:{documentElement:root,body,querySelector(selector){queries++;assert.equal(selector,'.sheetedit-grid');return fault==='missing'?null:grid}},
    window:{innerHeight:inner,visualViewport:{height:visual},matchMedia(q){mediaReads++;assert.equal(q,'(min-height:180px) and (max-height:340px)');if(fault==='media')throw Error('model exception');return{matches:media}}}};
  if(fault==='no_visual')delete context.window.visualViewport;
  return {run:s=>vm.runInNewContext(s,context,{timeout:1000}),count:()=>[queries,primaryReads,ancestorReads,mediaReads]};
}
let checks=0;
for(const w of [0,1,-1,Infinity,-Infinity,NaN,undefined,null,0.01])
 for(const h of [0,1,-1,Infinity,-Infinity,NaN,undefined,null,0.01]){
   const a=harness({w,h}), b=harness({w,h}), prior=a.run(legacy), now=b.run(probe);
   assert.equal(now===true,prior===true);
   if(prior==='ZERO_HEIGHT')assert.equal(now,'ZERO_HEIGHT|T:T:N:PPPPZZ');
   else {assert.equal(now,prior);assert.deepEqual(b.count(),a.count());}
   checks++;
 }
for(const [input,expected] of [
  [{inner:0,visual:0,heights:[0,0,0,0,0,0]},'Z:Z:N:ZZZZZZ'],
  [{inner:179.99,visual:30,heights:[100,100,64,64,0,0]},'S:S:N:PPPPZZ'],
  [{inner:180,visual:340,media:true,heights:[180,180,144,327,0,0]},'C:C:Y:PPPPZZ'],
  [{inner:340.01,visual:341},'T:T:N:PPPPZZ'],
  [{inner:-1,visual:NaN,heights:[Infinity,-1,0,1,0,NaN]},'X:X:N:XXZPZX'],
  [{fault:'no_visual'},'T:X:N:PPPPZZ']
 ]){const b=harness(input);assert.equal(b.run(probe),'ZERO_HEIGHT|'+expected);assert.deepEqual(b.count(),[1,1,6,1]);checks++;}
for(const fault of ['chain','first','right','ancestor','media']){const b=harness({fault});assert.equal(b.run(probe),'ZERO_HEIGHT');assert.equal(b.count()[0],1);checks++;}
const m=harness({fault:'missing'});assert.equal(m.run(probe),'MISSING_PRIMARY');assert.deepEqual(m.count(),[1,0,0,0]);checks++;
// Positive original branch must not inspect even a broken ancestor or CSS viewport.
for(const fault of ['chain','first','right','ancestor','media','no_visual']){const b=harness({w:100,h:100,fault});assert.equal(b.run(probe),true);assert.deepEqual(b.count(),[1,1,0,0]);checks++;}
console.log('Exact XLSX layout probe host checks PASS:',checks);
