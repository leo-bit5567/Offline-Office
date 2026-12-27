package org.example.officeshell

import java.io.File
import java.io.InputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** A staged immutable source and actual readable PDF, independent of edit eligibility. */
class PdfSession private constructor(val staged:File,val reader:PdfReadDocument,val sourceSize:Long):DocumentSession {
    private val closed=AtomicBoolean(false)
    override val family=Family.PDF
    override fun close(){
        if(closed.compareAndSet(false,true)){
            reader.close()
            // Reader owns its descriptor; unlinking our private staging never changes the original.
            staged.delete()
        }
    }
    /** Only explicit edit requests materialize a bounded source byte array. */
    fun readEditSource():ByteArray {
        if(closed.get())throw PdfReadFailure(PdfReadFailure.Kind.CLOSED,"This PDF is closed.")
        if(sourceSize<=0||sourceSize>EDIT_LIMIT)throw PdfReadFailure(PdfReadFailure.Kind.STORAGE_LIMIT,"This PDF can be read, but verified editing is limited to 16 MiB.")
        if(staged.length()!=sourceSize)throw PdfReadFailure(PdfReadFailure.Kind.READ_IO,"The private PDF source changed; reopen the original first.")
        val data=ByteArray(sourceSize.toInt())
        try{
            staged.inputStream().use{input->
                var at=0
                while(at<data.size){
                    val n=input.read(data,at,data.size-at)
                    if(n<=0)throw PdfReadFailure(PdfReadFailure.Kind.READ_IO,"The private PDF source could not be read completely.")
                    at+=n
                }
                if(input.read()!=-1)throw PdfReadFailure(PdfReadFailure.Kind.READ_IO,"The private PDF source changed; reopen the original first.")
            }
            return data
        }catch(e:Exception){data.fill(0);throw e}
    }
    companion object {
        const val READ_LIMIT=PdfReadPolicy.READ_LIMIT
        const val EDIT_LIMIT=PdfReadPolicy.EDIT_LIMIT
        // Preserve existing verified Copy / native edit contract.
        const val LIMIT=EDIT_LIMIT
        fun load(input:InputStream,dir:File):PdfSession {
            var staged:File?=null
            var reader:PdfReadDocument?=null
            try{
                input.use{stream->
                    if(!dir.mkdirs()&&!dir.isDirectory)throw PdfReadFailure(PdfReadFailure.Kind.READ_IO,"Private PDF storage is unavailable.")
                    val f=File.createTempFile("pdf-reader-",".pdf",dir)
                    staged=f
                    var nextDiskCheck=0L
                    f.outputStream().use{out->
                        PdfReadPolicy.copyBounded(stream,out){total->
                            if(total>=nextDiskCheck){
                                val available=dir.usableSpace
                                if(available>0L&&available<PdfReadPolicy.DISK_RESERVE_BYTES)
                                    throw PdfReadFailure(PdfReadFailure.Kind.STORAGE_LIMIT,"Not enough local storage to open this PDF safely.")
                                nextDiskCheck=total+4L*1024*1024
                            }
                        }
                    }
                }
                val file=staged?:throw PdfReadFailure(PdfReadFailure.Kind.READ_IO,"Private PDF storage is unavailable.")
                val prefix=ByteArray(minOf(file.length(),PdfReadPolicy.HEADER_PROBE_BYTES.toLong()).toInt())
                file.inputStream().use{stream->
                    var at=0;while(at<prefix.size){val n=stream.read(prefix,at,prefix.size-at);if(n<=0)break;at+=n}
                }
                if(!PdfReadPolicy.hasPdfHeader(prefix))throw PdfReadFailure(PdfReadFailure.Kind.NOT_PDF,"This file does not contain a PDF header.")
                val opened=PdfReadDocument.open(file)
                reader=opened
                val result=PdfSession(file,opened,file.length())
                staged=null;reader=null
                return result
            }catch(e:PdfReadFailure){throw e}
             catch(e:OutOfMemoryError){throw PdfReadFailure(PdfReadFailure.Kind.MEMORY_LIMIT,"Not enough memory to open this PDF.",e)}
             catch(e:IOException){throw PdfReadFailure(PdfReadFailure.Kind.READ_IO,"The PDF could not be read into private local storage.",e)}
             catch(e:Exception){throw PdfReadFailure(PdfReadFailure.Kind.READ_IO,"Could not read the selected PDF.",e)}
            finally{reader?.close();staged?.delete()}
        }
    }
}
