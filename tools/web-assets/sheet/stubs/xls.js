const disabled=()=>{throw new Error('Legacy XLS/XLSB not supported')};
export class XlsPasswordError extends Error{};
export const looksLikeXls=()=>false,readXls=disabled,writeXls=disabled,xlsCanWrite=()=>false,xlsPasswordState=()=>null,xlsSaveWarnings=()=>[];
export const looksLikeXlsbFiles=()=>false,readXlsb=disabled,writeXlsb=disabled,xlsbSaveWarnings=()=>[];
