package org.example.officeshell

/** Fixed diagnostic categories only; never report arbitrary URLs or names. Does not authorize requests. */
object WebLocalResourcePolicy {
    fun classify(mainFrame:Boolean,scheme:String?,host:String?,path:String?,folder:String,extension:String):String {
        if(mainFrame)return "main_frame"
        if(scheme!="https"||host!="appassets.androidplatform.net")return "nonlocal"
        if(path=="/document/current.$extension")return "document"
        if(path=="/favicon.ico")return "favicon"
        if(path==null||!path.startsWith("/assets/$folder/"))return "unknown_local"
        return when(path.substringAfterLast('.').lowercase()) {
            "js","mjs"->"script"
            "css"->"stylesheet"
            "html"->"html"
            "wasm","br"->"wasm"
            "ttf","woff","woff2"->"font"
            "png","jpg","jpeg","svg","webp","gif","ico"->"image"
            else->"other_asset"
        }
    }
    fun isRequired(route:String)=route in setOf("main_frame","document","script","stylesheet","html","wasm")
}
