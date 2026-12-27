import {defineConfig} from "vite";
import {fileURLToPath} from "node:url";
const at=(s:string)=>fileURLToPath(new URL(s,import.meta.url));
export default defineConfig({
 base:"./",
 resolve:{alias:[
 {find:/^craftbridge\/pdf\/worker\?worker$/,replacement:at("./vendor/craftbridge/src/pdf/worker.ts")+"?worker"},
 {find:"craftbridge/pdf",replacement:at("./vendor/craftbridge/src/pdf/index.ts")},
 {find:"fontshelf",replacement:at("./vendor/fontshelf/src/index.ts")}
 ]},
 build:{target:"chrome91",assetsInlineLimit:0,sourcemap:false},
 worker:{format:"es"},
 define:{__REMOTE_FONTS__:"false"}
});
