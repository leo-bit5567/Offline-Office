package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test

class PdfCraftLocalPolicyTest {
    private val assets=setOf("worker-fsa.js","pdfcraft_bg-xyz.wasm","NotoSansArabic-ba.ttf","index-abc.css","index-abc.js")
    private fun route(path:String,main:Boolean=false,method:String="GET",host:String="appassets.androidplatform.net",scheme:String="https",port:Int=-1,user:String?=null,query:String?=null,fragment:String?=null)=PdfCraftLocalPolicy.route(method,scheme,host,port,user,query,fragment,path,main,assets)
    @Test fun exactLocalResourcesOnly(){
        assertEquals("pdfcraft/index.html",route("/assets/pdfcraft/index.html",true))
        assertEquals("/document/current.pdf",route("/document/current.pdf"))
        assets.forEach{assertEquals("pdfcraft/assets/$it",route("/assets/pdfcraft/assets/$it"))}
        listOf("/assets/pdfcraft/index.html","/assets/docx/index.html","/document/current.docx","/document/else.pdf","/assets/pdfcraft/assets/../index.html","/assets/pdfcraft/assets/%2e%2e/index.html","/assets/pdfcraft/assets/worker-other.js","/assets/pdfcraft/assets/index-abc.js.map","/assets/pdfcraft/assets/%77orker-fsa.js").forEach{assertNull(it,route(it))}
        assertNull(route("/document/current.pdf",true));assertNull(route("/assets/pdfcraft/assets/worker-fsa.js",true))
    }
    @Test fun rejectUntrustedRequestComponents(){
        val p="/document/current.pdf"
        assertNull(route(p,method="POST"));assertNull(route(p,scheme="http"));assertNull(route(p,host="evil.example"));assertNull(route(p,port=444));assertNull(route(p,user="name"));assertNull(route(p,query=""));assertNull(route(p,fragment="x"))
        assertEquals(p,route(p,port=443))
    }
    @Test fun strictResourceTypes(){
        assertEquals("application/wasm",PdfCraftLocalPolicy.mime("pdfcraft/assets/pdfcraft_bg-xyz.wasm"))
        assertEquals("font/ttf",PdfCraftLocalPolicy.mime("pdfcraft/assets/NotoSansArabic-ba.ttf"))
        assertFalse(PdfCraftLocalPolicy.CSP.contains("'unsafe-eval'"));assertTrue(PdfCraftLocalPolicy.CSP.contains("connect-src 'self'"));assertTrue(PdfCraftLocalPolicy.CSP.contains("frame-src 'none'"))
        assertFalse(PdfCraftLocalPolicy.packagedName("x.js.map"));assertFalse(PdfCraftLocalPolicy.packagedName("../x.js"));assertFalse(PdfCraftLocalPolicy.packagedName("x..js"))
    }
}
