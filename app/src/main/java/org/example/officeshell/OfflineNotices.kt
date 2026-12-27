package org.example.officeshell

import android.content.res.AssetManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

internal object OfflineNoticeReader {
    private val roots = listOf(
        "android-runtime-licenses", "docx/licenses", "sheet/licenses", "deck/licenses",
        "odt/licenses", "ods/licenses", "pdf/licenses", "pdfcraft/licenses"
    )
    private val validPart = Regex("[A-Za-z0-9_.+@() -]{1,180}")
    private const val maxFiles = 800
    private const val maxDepth = 18
    private const val maxBytes = 2 * 1024 * 1024
    private const val pageChars = 12000

    fun allowed(path: String): Boolean {
        if (path.length > 1024 || path.split('/').any { it == "." || it == ".." || !validPart.matches(it) }) return false
        return path == "pdf/FONT-LICENSE.txt" || roots.any { path.startsWith("$it/") }
    }

    fun index(list: (String) -> List<String>): List<String> {
        val result = mutableListOf<String>()
        var visited = 0
        fun walk(path: String, depth: Int) {
            check(depth <= maxDepth && ++visited <= maxFiles * 5)
            val children = list(path)
            if (children.isEmpty()) {
                if (allowed(path)) {
                    check(result.size < maxFiles)
                    result.add(path)
                }
            } else children.sorted().forEach { child ->
                check(child != "." && child != ".." && validPart.matches(child))
                walk("$path/$child", depth + 1)
            }
        }
        roots.forEach { root -> walk(root, 0) }
        if (list("pdf").contains("FONT-LICENSE.txt")) result.add("pdf/FONT-LICENSE.txt")
        return result.distinct().sorted()
    }

    fun pages(bytes: ByteArray, path: String): List<String> {
        require(allowed(path) && bytes.size <= maxBytes)
        val decoded = if (path == "pdf/licenses/pdfium/freetype.txt")
            bytes.toString(Charsets.ISO_8859_1)
        else Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        val result = mutableListOf<String>()
        var position = 0
        while (position < decoded.length) {
            var end = (position + pageChars).coerceAtMost(decoded.length)
            if (end < decoded.length && Character.isHighSurrogate(decoded[end - 1])) end--
            result.add(decoded.substring(position, end))
            position = end
        }
        if (result.isEmpty()) result.add("")
        return result
    }

    fun read(assets: AssetManager, path: String): List<String> {
        require(allowed(path))
        val data = assets.open(path).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                require(out.size() <= maxBytes - n)
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
        return pages(data, path)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OfflineNotices(onBack: () -> Unit) {
    val assets = LocalContext.current.assets
    var names by remember { mutableStateOf<List<String>?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var pages by remember { mutableStateOf<List<String>?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    LaunchedEffect(assets) {
        try {
            names = withContext(Dispatchers.IO) { OfflineNoticeReader.index { assets.list(it)?.toList().orEmpty() } }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }
    LaunchedEffect(selected) {
        pages = null; index = 0; error = false
        val path = selected ?: return@LaunchedEffect
        try { pages = withContext(Dispatchers.IO) { OfflineNoticeReader.read(assets, path) } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
    Column(Modifier.fillMaxHeight().widthIn(max=OfficeLayoutPolicy.libraryMaxWidth(true).dp).fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { if (selected != null) { selected = null; error = false } else onBack() },
                modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.office_back)) }
            Text(stringResource(R.string.office_notice_title), style = MaterialTheme.typography.titleLarge)
        }
        val path = selected
        val list = names
        val content = pages
        when {
            error -> Text(stringResource(R.string.office_notice_error), color = MaterialTheme.colorScheme.error)
            path != null -> {
                Text(path, style = MaterialTheme.typography.bodyMedium.copy(textDirection=TextDirection.Content))
                if (content == null) CircularProgressIndicator()
                else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { index-- }, enabled = index > 0) { Text(stringResource(R.string.office_previous)) }
                        Text(stringResource(R.string.office_notice_page,index+1,content.size))
                        OutlinedButton(onClick = { index++ }, enabled = index + 1 < content.size) { Text(stringResource(R.string.office_next)) }
                    }
                    key(index, path) {
                        Text(content[index], modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection=TextDirection.Content))
                    }
                }
            }
            list == null -> CircularProgressIndicator()
            else -> {
                OutlinedTextField(filter, { filter = it.take(200) }, label = { Text(stringResource(R.string.office_notice_find)) }, singleLine = true,textStyle=MaterialTheme.typography.bodyLarge.copy(textDirection=TextDirection.Content),
                    modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f)) {
                    items(list.filter { it.contains(filter, ignoreCase = true) }, key = { it }) { name ->
                        OutlinedButton(onClick = { selected = name }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(name,style=MaterialTheme.typography.labelLarge.copy(textDirection=TextDirection.Content))
                        }
                    }
                }
            }
        }
    }
}
}
