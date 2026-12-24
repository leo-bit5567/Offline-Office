import config from './vite.config.js';
import {writeFileSync} from 'node:fs';
export default {...config,plugins:[...config.plugins,{name:'audit-runtime-graph',generateBundle(_,bundle){let graph={};for(const [n,c] of Object.entries(bundle))if(c.type==='chunk')graph[n]=Object.entries(c.modules).map(([id,m])=>({id:id.replace(process.cwd()+'/',''),renderedLength:m.renderedLength,originalLength:m.originalLength}));writeFileSync('RUNTIME-GRAPH.json',JSON.stringify(graph,null,2))}}]};
