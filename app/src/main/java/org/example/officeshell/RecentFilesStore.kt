package org.example.officeshell

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * Metadata only, app-private (no document bytes). Retain solely explicit
 * OpenDocument or verified CreateDocument read grants; VIEW/SEND transient sources never request persistence.
 * All potentially blocking resolver calls belong on an IO dispatcher.
 */
class RecentFilesStore(context:Context) {
    private val app=context.applicationContext
    private val resolver=app.contentResolver
    private val prefs=app.getSharedPreferences("local_recent_files_v1",Context.MODE_PRIVATE)
    companion object { const val MAX=12 }
    private fun validUri(uri:Uri)=uri.scheme=="content" && !uri.authority.isNullOrBlank() && uri.toString().length<=2048
    private fun readable(uri:Uri)=try{resolver.persistedUriPermissions.any{it.uri==uri && it.isReadPermission}}catch(_:Exception){false}
    private fun raw():List<OfficeRecent> {
        val arr=try{JSONArray(prefs.getString("entries","[]"))}catch(_:Exception){JSONArray()}
        return (0 until minOf(arr.length(),MAX)).mapNotNull{index->
            try{val o=arr.getJSONObject(index);val name=o.getString("name");val uri=Uri.parse(o.getString("uri"));val kind=OfficeFormat.valueOf(o.getString("format"));if(name.length !in 1..255||!validUri(uri)||kind==OfficeFormat.OTHER)null else OfficeRecent(name,uri,kind,true,o.optBoolean("ownedGrant",false))}catch(_:Exception){null}
        }.distinctBy{it.source}
    }
    private fun persist(entries:List<OfficeRecent>){
        val arr=JSONArray();entries.take(MAX).forEach{e->arr.put(JSONObject().put("name",e.name).put("uri",e.source.toString()).put("format",e.format.name).put("ownedGrant",e.ownedGrant))}
        check(prefs.edit().putString("entries",arr.toString()).commit()){"Could not persist recent metadata"}
    }
    @Synchronized fun load():List<OfficeRecent>{
        val before=raw(); val after=before.filter{readable(it.source)}
        if(after!=before)persist(after)
        return after
    }
    @Synchronized fun record(uri:Uri,name:String,format:OfficeFormat,explicitPicker:Boolean):OfficeRecent {
        val safeName=name.take(255)
        if(!validUri(uri)||safeName.isBlank()||format==OfficeFormat.OTHER)return OfficeRecent(safeName,uri,format)
        val before=load()
        val prior=before.firstOrNull{it.source==uri}
        if(!explicitPicker&&prior==null)return OfficeRecent(safeName,uri,format)
        val alreadyOwned=prior?.ownedGrant==true
        // Never acquire persistence from a transient external intent or a recovery identity.
        var acquired=false
        if(explicitPicker&&!readable(uri))try{resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);acquired=true}catch(_:Exception){}
        if(!readable(uri))return OfficeRecent(safeName,uri,format)
        val entry=OfficeRecent(safeName,uri,format,true,acquired||alreadyOwned)
        val all=listOf(entry)+before.filter{it.source!=uri}
        try{
            persist(all)
        }catch(e:Exception){
            if(acquired&&!alreadyOwned)runCatching{resolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
            throw e
        }
        // Only release grants owned by our bounded recent metadata.
        all.drop(MAX).filter{it.ownedGrant}.forEach{old->runCatching{resolver.releasePersistableUriPermission(old.source,Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
        return entry
    }
    @Synchronized fun forget(uri:Uri){
        val before=raw()
        if(before.none{it.source==uri})return
        persist(before.filter{it.source!=uri})
        if(before.any{it.source==uri&&it.ownedGrant})runCatching { resolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
}
