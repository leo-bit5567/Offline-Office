import assert from 'node:assert/strict';
import {installNativeLayoutHeight} from './native-viewport.js';
const PROPERTY='--docx-native-layout-height';
function harness(client,inner){
 let next=1,events=new Map(),frames=new Map(),timers=new Map(),writes=[],scheduled=[],layout={client,inner};
 const root={get clientHeight(){return layout.client},style:{setProperty(name,value){writes.push([name,value]);}}};
 const view={
  get innerHeight(){return layout.inner},
  get visualViewport(){throw Error('must never read visual viewport')},
  requestAnimationFrame(fn){const id=next++;frames.set(id,fn);return id;},
  cancelAnimationFrame(id){frames.delete(id);},
  setTimeout(fn,delay){const id=next++;timers.set(id,fn);scheduled.push(delay);return id;},
  clearTimeout(id){timers.delete(id);},
  addEventListener(name,fn,opts){assert(!events.has(name));events.set(name,{fn,once:opts?.once});}
 };
 const fire=name=>{const e=events.get(name);if(!e)return;if(e.once)events.delete(name);e.fn();};
 function tick(map){const e=map.entries().next().value;if(!e)return false;map.delete(e[0]);e[1]();return true;}
 const refresh=installNativeLayoutHeight(view,root);
 return {layout,writes,frames,timers,scheduled,events,fire,refresh,frame:()=>tick(frames),timer:()=>tick(timers)};
}
let cases=0;
{
 const h=harness(440,540);assert.deepEqual(h.writes,[[PROPERTY,'440px']]);assert.equal(h.timers.size,0);
 h.fire('load');h.fire('pageshow');h.refresh();assert.equal(h.writes.length,1);++cases;
}
{
 const h=harness(0,359.6);assert.deepEqual(h.writes,[[PROPERTY,'360px']]);assert.equal(h.timers.size,0);++cases;
}
{
 const h=harness(0,0);assert.equal(h.writes.length,0);assert.equal(h.timers.size,1);
 h.timer();assert.equal(h.writes.length,0);h.layout.client=412;h.timer();
 assert.deepEqual(h.writes,[[PROPERTY,'412px']]);assert.equal(h.timers.size,0);assert.deepEqual(h.scheduled,[50,150]);++cases;
}
{
 const h=harness(0,NaN);for(const v of [Infinity,-1,32769,'400']){h.layout.client=v;h.layout.inner=v;h.refresh();assert.equal(h.writes.length,0)}
 assert.equal(h.timers.size,1);while(h.timer()){}assert.deepEqual(h.scheduled,[50,150,300]);h.refresh();assert.equal(h.timers.size,0);assert.equal(h.writes.length,0);
 h.layout.client=440;h.fire('resize');h.frame();assert.deepEqual(h.writes,[[PROPERTY,'440px']]);++cases;
}
{
 const h=harness(440,440);h.layout.client=220;
 for(let i=0;i<20;i++)h.fire('resize');assert.equal(h.frames.size,1);assert.equal(h.writes.length,1);h.frame();
 assert.deepEqual(h.writes,[[PROPERTY,'440px'],[PROPERTY,'220px']]);h.fire('resize');h.frame();assert.equal(h.writes.length,2);
 h.layout.client=440;h.fire('resize');h.frame();assert.deepEqual(h.writes.at(-1),[PROPERTY,'440px']);++cases;
}
{
 const h=harness(440,440);h.layout.client=0;h.layout.inner=NaN;h.fire('resize');h.frame();assert.equal(h.writes.length,1);assert.equal(h.timers.size,1);
 h.layout.client=440;h.fire('resize');h.frame();assert.equal(h.writes.length,1);assert.equal(h.timers.size,0);++cases;
}
{
 const h=harness(0,0);h.fire('resize');assert.equal(h.frames.size,1);h.fire('pagehide');assert.equal(h.frames.size,0);assert.equal(h.timers.size,0);
 h.layout.client=320;h.refresh();h.fire('resize');assert.equal(h.writes.length,0);assert.equal(h.frames.size,0);
 h.fire('pageshow');assert.deepEqual(h.writes,[[PROPERTY,'320px']]);assert.equal(h.timers.size,0);
 h.layout.client=280;h.fire('resize');h.fire('pagehide');assert.equal(h.frames.size,0);h.layout.client=300;h.fire('pageshow');assert.deepEqual(h.writes.at(-1),[PROPERTY,'300px']);++cases;
}
{
 const h=harness(0,0);h.layout.inner=420;h.fire('load');assert.deepEqual(h.writes,[[PROPERTY,'420px']]);assert.equal(h.timers.size,0);++cases;
}
{
 const h=harness(32768,440);assert.deepEqual(h.writes,[[PROPERTY,'32768px']]);h.layout.client=1;h.refresh();assert.deepEqual(h.writes.at(-1),[PROPERTY,'1px']);++cases;
}
console.log(cases+' native viewport scheduler cases PASS');
