package org.example.officeshell

import java.io.File

fun main(args:Array<String>){
    require(args.isNotEmpty()&&args.size%2==0)
    for(i in args.indices step 2){
        val source=File(args[i]);val output=File(args[i+1])
        DeckExportPolicy.verify(source,output)
        println("Verified actual PPTX copy: ${output.name}")
    }
}
