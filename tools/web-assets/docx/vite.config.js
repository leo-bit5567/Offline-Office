import {defineConfig} from 'vite';
import {fileURLToPath} from 'node:url';
const path = p=>fileURLToPath(new URL(p,import.meta.url));
export default defineConfig({base:'./',resolve:{alias:{fontshelf:path('./vendor/fontshelf/src/index.ts')}},plugins:[{name:'omit-disabled-writing-assist',resolveId(id){if(id.startsWith('localml/'))return '\0disabled-localml';},load(id){if(id==='\0disabled-localml')return 'export const TRANSLATE_LANGS=[]; export const DEFAULT_TRANSLATE_MODEL=""; export const chatTasksAvailable=async()=>false; export const runTranslate=async()=>{throw Error("Not bundled")}; export const runGenerate=runTranslate;';}}],build:{target:'chrome102',assetsInlineLimit:0,reportCompressedSize:false}});
