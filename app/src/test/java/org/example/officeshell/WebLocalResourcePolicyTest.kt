package org.example.officeshell
import org.junit.Assert.*
import org.junit.Test
class WebLocalResourcePolicyTest {
    private fun route(path:String?, main:Boolean=false,host:String="appassets.androidplatform.net")=WebLocalResourcePolicy.classify(main,"https",host,path,"docx","docx")
    @Test fun requiredLoads(){for(p in listOf("/document/current.docx","/assets/docx/assets/main.js","/assets/docx/assets/main.css","/assets/docx/index.html"))assertTrue(WebLocalResourcePolicy.isRequired(route(p))); assertTrue(WebLocalResourcePolicy.isRequired(route("/unrecognized",true)))}
    @Test fun nonRequiredBlockedRemainNonFatal(){for(p in listOf("/favicon.ico","/whatever","/assets/other/main.js","/assets/docx/assets/font.ttf","/assets/docx/assets/image.png"))assertFalse(WebLocalResourcePolicy.isRequired(route(p)));assertEquals("nonlocal",route("/assets/docx/assets/main.js",host="example.invalid"))}
    @Test fun classificationNeverLeaksPath(){assertEquals("other_asset",route("/assets/docx/private-name.secret"));assertEquals("unknown_local",route("/private-name"))}
}
