// No interpreter, parser or CFB engine in offline XLSX build. Calls fail closed.
const disabled=()=>{throw new Error('VBA and ActiveX are not supported')};
export const decompressOvba=disabled,isSigned=()=>false,readVbaProject=disabled,subNames=()=>[],isCfb=()=>false,readCfb=disabled,writeCfb=disabled;
