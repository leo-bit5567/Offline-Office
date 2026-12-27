package org.example.officeshell

/** No arbitrary asset path, query, navigation, or private file URI crosses this boundary. */
internal object PdfCraftLocalPolicy {
    const val ORIGIN="https://appassets.androidplatform.net"
    const val INDEX="$ORIGIN/assets/pdfcraft/index.html"
    const val DOCUMENT="/document/current.pdf"
    const val CSP="default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data: blob:; connect-src 'self'; worker-src 'self' blob:; object-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'; media-src 'none'"
    private val assetName=Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,159}\\.(js|css|wasm|ttf|otf|woff2?)")
    fun packagedName(name:String)=assetName.matches(name)&&!name.contains("..")
    fun route(method:String,scheme:String?,host:String?,port:Int,userInfo:String?,query:String?,fragment:String?,encodedPath:String?,main:Boolean,assets:Set<String>):String? {
        if(method!="GET"||scheme!="https"||host!="appassets.androidplatform.net"||port !in setOf(-1,443)||userInfo!=null||query!=null||fragment!=null)return null
        if(main)return if(encodedPath=="/assets/pdfcraft/index.html")"pdfcraft/index.html" else null
        if(encodedPath==DOCUMENT)return DOCUMENT
        val prefix="/assets/pdfcraft/assets/"
        if(encodedPath==null||!encodedPath.startsWith(prefix))return null
        val name=encodedPath.removePrefix(prefix)
        return if(packagedName(name)&&name in assets)"pdfcraft/assets/$name" else null
    }
    fun mime(path:String)=when(path.substringAfterLast('.')){
        "html"->"text/html";"js"->"application/javascript";"css"->"text/css";"wasm"->"application/wasm";"ttf"->"font/ttf";"otf"->"font/otf";"woff"->"font/woff";"woff2"->"font/woff2";"pdf"->"application/pdf";else->"application/octet-stream"
    }
}
