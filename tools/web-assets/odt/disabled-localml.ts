export const TRANSLATE_LANGS=[]; export const DEFAULT_TRANSLATE_MODEL=''; export const canGenerate=()=>false; export const canRunGenerate=()=>false; export const supportsGeneration=()=>false; export const runTranslate=async()=>{throw Error('Offline AI disabled')}; export const runGenerate=runTranslate;
export const chatTasksAvailable=async()=>false;
