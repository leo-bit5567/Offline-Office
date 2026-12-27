package org.example.officeshell.recovery

import org.example.officeshell.*
import java.io.File

/**
 * v6 adapter links actual existing engine validators. No Android imports.
 * Pass app-private noBackupFilesDir/recovery; maintain stable ID in host index.
 */
class V6Recovery(private val root: File) {
    private val checks = File(root,"validation")
    private val sessions = File(root,"documents")
    init { check(checks.mkdirs() || checks.isDirectory) }

    fun openText(id:String,original:ByteArray?) =
        RecoveryStore(sessions,TextAdapter.EDIT_LIMIT).open(id,original) {
            require(TextAdapter.load(it.inputStream()).editable) {"Unsupported text snapshot"}
        }

    fun openOffice(id:String,kind:OfficeKind,original:ByteArray?) =
        RecoveryStore(sessions,DocxPolicy.maxBytes(kind)).open(id,original,
            { bytes -> temp(kind.extension,bytes) { DocxPolicy.validate(it,kind) } },
            { before,after ->
                if(!before.contentEquals(after)) {
                    temp(kind.extension,before) { a -> temp(kind.extension,after) { b -> when(kind){OfficeKind.PPTX->DeckExportPolicy.verify(a,b);OfficeKind.ODT,OfficeKind.ODS->OdfPackagePolicy.verify(a,b,kind.extension);else->OfficePreservationPolicy.verify(a,b,kind)} } }
                }
            })

    private fun validateEpub(bytes:ByteArray){
        EpubSession.load(bytes.inputStream(),checks).use { /* actual parser validates structural safety */ }
    }
    /** Preflight a NEW indexed EPUB before any persistent document directory
     * is allocated. The normal RecoveryStore byte checks/validation remain
     * authoritative for original publication, snapshots and restore. */
    internal fun prepareNewEpub(original:ByteArray):ByteArray {
        require(original.size<=EpubSession.LIMIT){"Snapshot exceeds recovery limit"}
        return original.copyOf().also(::validateEpub)
    }
    fun openEpub(id:String,original:ByteArray?) =
        RecoveryStore(sessions,EpubSession.LIMIT).open(id,original,::validateEpub)

    private fun <T> temp(extension:String,bytes:ByteArray,use:(File)->T):T {
        val file=File.createTempFile("validate-",".$extension",checks)
        return try { file.writeBytes(bytes);use(file) } finally { file.delete() }
    }
}
