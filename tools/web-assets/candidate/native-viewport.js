// Native WebView only: use a finite layout viewport measurement rather than
// chasing the visual viewport (which shrinks during document pinch zoom).
const HEIGHT_PROPERTY='--docx-native-layout-height';
const RETRY_DELAYS=[50,150,300];
function positiveHeight(value){
 return Number.isFinite(value)&&value>=1&&value<=32768?Math.round(value):0;
}
export function installNativeLayoutHeight(view, root){
 let applied=0, frame=null, retry=null, retryIndex=0, active=true;
 function apply(){
  const height=positiveHeight(root.clientHeight)||positiveHeight(view.innerHeight);
  if(!height)return false;
  if(height!==applied){
   root.style.setProperty(HEIGHT_PROPERTY,height+'px');
   applied=height;
  }
  if(retry!==null){view.clearTimeout(retry);retry=null;}
  return true;
 }
 function refresh(){
  if(!active||apply())return;
  // A new WebView can briefly have no layout size. Retry a bounded number
  // of times; load, resize, and opening a document also refresh the size.
  if(retry===null&&retryIndex<RETRY_DELAYS.length){
   retry=view.setTimeout(()=>{retry=null;refresh();},RETRY_DELAYS[retryIndex++]);
  }
 }
 function queueResize(){
  if(!active||frame!==null)return;
  frame=view.requestAnimationFrame(()=>{frame=null;refresh();});
 }
 function pause(){
  active=false;
  if(frame!==null){view.cancelAnimationFrame(frame);frame=null;}
  if(retry!==null){view.clearTimeout(retry);retry=null;}
 }
 function resume(){active=true;refresh();}
 view.addEventListener('pagehide',pause);
 view.addEventListener('pageshow',resume);
 view.addEventListener('resize',queueResize,{passive:true});
 view.addEventListener('load',refresh,{once:true});
 refresh();
 return refresh;
}
