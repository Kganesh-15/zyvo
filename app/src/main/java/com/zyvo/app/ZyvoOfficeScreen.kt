package com.zyvo.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.IOException

private enum class ZyvoOfficeTool(val label: String, val extension: String, val mimeType: String) {
    Docs("Docs", "txt", "text/plain"),
    Sheets("Sheets · CSV", "csv", "text/csv"),
    Slides("Slides · Markdown", "md", "text/markdown"),
    Pdf("PDF viewer", "pdf", "application/pdf")
}

@Composable
internal fun ZyvoOfficeScreen(context: Context) {
    val officeDirectory = remember {
        File(context.filesDir, "office").apply { mkdirs() }
    }
    var files by remember { mutableStateOf(officeDirectory.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()) }
    var selectedTool by remember { mutableStateOf(ZyvoOfficeTool.Docs) }
    var currentFile by remember { mutableStateOf<File?>(null) }
    var fileToDelete by remember { mutableStateOf<File?>(null) }
    var title by remember { mutableStateOf("Untitled") }
    var content by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    fun refreshFiles() {
        files = officeDirectory.listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    fun openPdf(uri: Uri) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).apply {
                    setDataAndType(uri, "application/pdf")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            )
        } catch (_: ActivityNotFoundException) {
            message = "Install a PDF viewer to open this file."
        }
    }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            if (selectedTool == ZyvoOfficeTool.Pdf) {
                openPdf(uri)
            } else {
                try {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > 5 * 1024 * 1024) throw IOException("Choose a text-based file smaller than 5 MB.")
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    } ?: throw IOException("The selected file could not be opened.")
                    content = bytes.toString(Charsets.UTF_8)
                    title = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')?.take(80)
                        ?.ifBlank { "Imported file" } ?: "Imported file"
                    currentFile = null
                    message = "Imported into Zyvo Office Lite. Save a local copy or export it."
                } catch (error: IOException) {
                    message = error.message ?: "The selected file could not be read."
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                    ?: throw IOException("The export destination could not be opened.")
                message = "Exported successfully."
            } catch (error: IOException) {
                message = error.message ?: "The file could not be exported."
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(ZyvoBackground),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Zyvo Office Lite", color = ZyvoTextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Create and edit local text documents, CSV sheets, and Markdown slide outlines. Full DOCX/XLSX/PPTX editing needs a configured Office server.",
                    color = ZyvoMuted,
                    fontSize = 12.sp
                )
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZyvoOfficeTool.values().forEach { tool ->
                    Button(
                        onClick = {
                            selectedTool = tool
                            currentFile = null
                            title = "Untitled"
                            content = ""
                            message = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedTool == tool) ZyvoPurple else ZyvoPanelLight
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) { Text(tool.label, fontSize = 12.sp) }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        title = "Untitled"
                        currentFile = null
                        content = ""
                        message = "New ${selectedTool.label} file."
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
                ) { Text("New") }
                Button(
                    onClick = {
                        if (selectedTool == ZyvoOfficeTool.Pdf) {
                            openLauncher.launch(arrayOf("application/pdf"))
                        } else {
                            openLauncher.launch(arrayOf("text/*", "application/json"))
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
                ) { Text(if (selectedTool == ZyvoOfficeTool.Pdf) "Open PDF" else "Import") }
                Button(
                    onClick = {
                        if (selectedTool != ZyvoOfficeTool.Pdf) {
                            val safeName = title.trim().replace(Regex("[^A-Za-z0-9._ -]"), "_")
                                .trim('.', ' ').take(60).ifBlank { "Untitled" }
                            val target = currentFile ?: File(officeDirectory, "$safeName.${selectedTool.extension}")
                            try {
                                target.writeText(content, Charsets.UTF_8)
                                currentFile = target
                                title = target.nameWithoutExtension
                                refreshFiles()
                                message = "Saved on this device."
                            } catch (error: IOException) {
                                message = error.message ?: "The file could not be saved."
                            }
                        }
                    },
                    enabled = selectedTool != ZyvoOfficeTool.Pdf,
                    colors = ButtonDefaults.buttonColors(containerColor = ZyvoPurple)
                ) { Text("Save") }
            }
        }
        item {
            Button(
                onClick = {
                    if (selectedTool != ZyvoOfficeTool.Pdf) {
                        val safeName = title.trim().replace(Regex("[^A-Za-z0-9._ -]"), "_")
                            .trim('.', ' ').take(60).ifBlank { "Untitled" }
                        exportLauncher.launch("$safeName.${selectedTool.extension}")
                    }
                },
                enabled = selectedTool != ZyvoOfficeTool.Pdf,
                colors = ButtonDefaults.buttonColors(containerColor = ZyvoBlue)
            ) { Text("Export ${selectedTool.extension.uppercase()}") }
        }
        item {
            Surface(color = ZyvoPanel, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, color = ZyvoTextPrimary, fontWeight = FontWeight.Bold)
                    when (selectedTool) {
                        ZyvoOfficeTool.Docs -> Text("Plain-text document editor", color = ZyvoMuted, fontSize = 11.sp)
                        ZyvoOfficeTool.Sheets -> {
                            val rows = content.lineSequence().filter { it.isNotBlank() }.toList()
                            val columns = rows.maxOfOrNull { it.split(',').size } ?: 0
                            Text("CSV spreadsheet · ${rows.size} rows · $columns columns", color = ZyvoMuted, fontSize = 11.sp)
                        }
                        ZyvoOfficeTool.Slides -> {
                            val slideCount = if (content.isBlank()) 0 else content.split(Regex("(?m)^---\\s*$")).size
                            Text("Markdown slide outline · $slideCount slides · separate slides with ---", color = ZyvoMuted, fontSize = 11.sp)
                        }
                        ZyvoOfficeTool.Pdf -> Text(
                            "PDF files open in an installed viewer. Add a hosted editor to enable PDF annotations inside Zyvo.",
                            color = ZyvoMuted,
                            fontSize = 11.sp
                        )
                    }
                    if (selectedTool != ZyvoOfficeTool.Pdf) {
                        ZyvoField(
                            value = title,
                            onValueChange = { title = it.take(80) },
                            label = "File name",
                            singleLine = true
                        )
                        ZyvoField(
                            value = content,
                            onValueChange = { content = it.take(250_000) },
                            label = when (selectedTool) {
                                ZyvoOfficeTool.Docs -> "Document text"
                                ZyvoOfficeTool.Sheets -> "CSV rows (comma-separated values)"
                                ZyvoOfficeTool.Slides -> "Slide outline (Markdown)"
                                ZyvoOfficeTool.Pdf -> "PDF"
                            },
                            minLines = 12
                        )
                    }
                    message?.let { Text(it, color = ZyvoBlue, fontSize = 12.sp) }
                }
            }
        }
        item { Text("On-device files", color = ZyvoTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        if (files.isEmpty()) item {
            ZyvoMessageCard("No Office Lite files", "Create a document, CSV sheet, or slide outline to get started.")
        }
        items(files, key = { it.name }) { file ->
            Surface(color = ZyvoPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(file.name, color = ZyvoTextPrimary, fontWeight = FontWeight.SemiBold)
                        Text("${file.extension.uppercase()} · ${file.length()} bytes", color = ZyvoMuted, fontSize = 11.sp)
                    }
                    Button(
                        onClick = {
                            try {
                                content = file.readText(Charsets.UTF_8)
                                title = file.nameWithoutExtension
                                currentFile = file
                                selectedTool = ZyvoOfficeTool.values().firstOrNull { it.extension == file.extension }
                                    ?: ZyvoOfficeTool.Docs
                                message = "Opened ${file.name}."
                            } catch (error: IOException) {
                                message = error.message ?: "The saved file could not be opened."
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ZyvoPanelLight)
                    ) { Text("Open") }
                    TextButton(onClick = { fileToDelete = file }) {
                        Text("Delete", color = Color(0xFFD7465F))
                    }
                }
            }
        }
        fileToDelete?.let { file ->
            item {
                AlertDialog(
                    onDismissRequest = { fileToDelete = null },
                    title = { Text("Delete ${file.name}?") },
                    text = { Text("This removes the local Office Lite copy from this device.") },
                    confirmButton = {
                        TextButton(onClick = {
                            if (file.delete()) {
                                if (currentFile == file) {
                                    currentFile = null
                                    title = "Untitled"
                                    content = ""
                                }
                                refreshFiles()
                                message = "Local file deleted."
                            } else {
                                message = "The local file could not be deleted."
                            }
                            fileToDelete = null
                        }) { Text("Delete", color = Color(0xFFD7465F)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { fileToDelete = null }) { Text("Cancel") }
                    }
                )
            }
        }
    }
}
