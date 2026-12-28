package com.offlineqr.notepad.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offlineqr.notepad.data.NotepadFormatter
import com.offlineqr.notepad.data.NotepadRepository
import com.offlineqr.notepad.data.SaveStatus
import com.offlineqr.notepad.data.ScannedEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotepadScreen(
    repository: NotepadRepository,
    onCreateQrForText: (String) -> Unit
) {
    val context = LocalContext.current
    val entries by repository.entries.collectAsState()
    val notepadText by repository.notepadText.collectAsState()
    val publicPath by repository.lastSyncedPublicPath.collectAsState()

    var showRawNotepad by remember { mutableStateOf(false) }
    var editableRawText by remember { mutableStateOf(notepadText) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var manualInput by remember { mutableStateOf("") }

    LaunchedEffect(notepadText) {
        editableRawText = notepadText
    }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            val ok = repository.exportToCustomUri(uri)
            Toast.makeText(
                context,
                if (ok) "নোটপ্যাড ফাইল (.txt) সফলভাবে সেভ হয়েছে!" else "ফাইল সেভ করা যায়নি",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    manualInput = ""
                    showAddDialog = true
                },
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Default.Add, contentDescription = "লিংক যোগ করুন", tint = Color.White)
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .padding(bottom = innerPadding.calculateBottomPadding())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "অফলাইন নোটপ্যাড",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "মোট সংরক্ষিত: ${NotepadFormatter.toBengaliDigits(entries.size)}টি সিরিয়াল লিংক",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "ডেভেলপার: সৈয়দ রমজান ইসলাম • কোড নেম: ডেভেলপার রমজান (developeramjan)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (entries.isNotEmpty()) {
                    IconButton(onClick = { showClearConfirm = true }) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "সব মুছুন",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Phone file path card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ফোনে নোটপ্যাড ফাইল লোকেশন:",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                        )
                        Text(
                            text = publicPath,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Quick notepad file actions row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        val synced = repository.syncToPhoneNotepad()
                        Toast.makeText(
                            context,
                            if (synced) {
                                "হ্যাঁ, নোটপ্যাড সেভ হয়েছে!\n$publicPath"
                            } else {
                                "অ্যাপ নোটপ্যাডে সেভ হয়েছে। 'অন্য ফোল্ডারে সেভ' ব্যবহার করে এক্সপোর্ট করুন।"
                            },
                            Toast.LENGTH_LONG
                        ).show()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("ফোনে সেভ", fontSize = 12.sp, maxLines = 1)
                }

                OutlinedButton(
                    onClick = { saveAsLauncher.launch(NotepadRepository.NOTEPAD_FILE_NAME) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.SaveAs, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save As .txt", fontSize = 12.sp, maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        val uri = repository.getShareableNotepadUri()
                        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "text/plain")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        try {
                            context.startActivity(
                                Intent.createChooser(viewIntent, "নোটপ্যাড অ্যাপে খুলুন")
                            )
                        } catch (_: Exception) {
                            Toast.makeText(
                                context,
                                "কোনো নোটপ্যাড অ্যাপ পাওয়া যায়নি",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("খুলুন", fontSize = 12.sp, maxLines = 1)
                }
            }

            // Copy all & Share buttons when entries exist
            if (entries.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            copyToClipboard(context, notepadText)
                            Toast.makeText(
                                context,
                                "সব সিরিয়াল লিংক কপি হয়েছে!",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("সব কপি করুন", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            val uri = repository.getShareableNotepadUri()
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_TEXT, notepadText)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(
                                Intent.createChooser(shareIntent, "নোটপ্যাড ফাইল শেয়ার করুন")
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("শেয়ার (.txt)", fontSize = 12.sp)
                    }
                }
            }

            // Toggle: Serial List vs Raw Notepad .txt View
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !showRawNotepad,
                    onClick = { showRawNotepad = false },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = {
                        Icon(
                            Icons.Default.FormatListNumbered,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                ) {
                    Text("সিরিয়াল লিস্ট")
                }
                SegmentedButton(
                    selected = showRawNotepad,
                    onClick = { showRawNotepad = true },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = {
                        Icon(
                            Icons.Default.Description,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                ) {
                    Text("নোটপ্যাড (.txt)")
                }
            }

            // Content area
            if (!showRawNotepad) {
                if (entries.isEmpty()) {
                    EmptyNotepadPlaceholder(modifier = Modifier.weight(1f))
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 76.dp)
                    ) {
                        items(entries, key = { "${it.serial}_${it.content}" }) { entry ->
                            SerialEntryCard(
                                entry = entry,
                                onCopy = {
                                    copyToClipboard(context, entry.content)
                                    Toast.makeText(
                                        context,
                                        "সিরিয়াল #${NotepadFormatter.toBengaliDigits(entry.serial)} কপি হয়েছে",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onOpenLink = {
                                    val url = if (entry.content.startsWith("www.", ignoreCase = true)) {
                                        "https://${entry.content}"
                                    } else {
                                        entry.content
                                    }
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "লিংক খোলা যায়নি", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onMakeQr = { onCreateQrForText(entry.content) },
                                onDelete = {
                                    repository.deleteBySerial(entry.serial)
                                    Toast.makeText(
                                        context,
                                        "মুছে ফেলা হয়েছে এবং সিরিয়াল আপডেট হয়েছে",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                        }
                    }
                }
            } else {
                // Authentic editable Notepad (.txt) view
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = editableRawText,
                        onValueChange = { editableRawText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            lineHeight = 22.sp
                        ),
                        placeholder = {
                            Text(
                                "1. https://example.com/link-1\n2. https://example.com/link-2",
                                fontFamily = FontFamily.Monospace
                            )
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                    Button(
                        onClick = {
                            repository.updateFromRawNotepad(editableRawText)
                            Toast.makeText(
                                context,
                                "হ্যাঁ, নোটপ্যাড সিরিয়াল অনুযায়ী সেভ হয়েছে!",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("নোটপ্যাড পরিবর্তন সেভ করুন")
                    }
                    Spacer(Modifier.height(52.dp))
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("নতুন লিংক যোগ করুন") },
            text = {
                OutlinedTextField(
                    value = manualInput,
                    onValueChange = { manualInput = it },
                    label = { Text("লিংক বা কোড লিখুন") },
                    singleLine = false,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val res = repository.addEntry(manualInput, "ম্যানুয়াল")
                        val msg = when (res.status) {
                            SaveStatus.SAVED -> "হ্যাঁ, লিংক সেভ হয়েছে! (সিরিয়াল #${res.entry?.serial})"
                            SaveStatus.DUPLICATE_SKIPPED -> "এই লিংকটি আগেই সেভ করা আছে"
                            SaveStatus.EMPTY_IGNORED -> "দয়া করে একটি লিংক লিখুন"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        if (res.status != SaveStatus.EMPTY_IGNORED) {
                            showAddDialog = false
                        }
                    }
                ) {
                    Text("সেভ করুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("বাতিল")
                }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("সব লিংক মুছে ফেলবেন?") },
            text = { Text("নোটপ্যাডের সব সংরক্ষিত সিরিয়াল লিংক স্থায়ীভাবে মুছে যাবে।") },
            confirmButton = {
                Button(
                    onClick = {
                        repository.clearAll()
                        showClearConfirm = false
                        Toast.makeText(context, "নোটপ্যাড খালি করা হয়েছে", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("হ্যাঁ, মুছুন")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("না")
                }
            }
        )
    }
}

@Composable
private fun SerialEntryCard(
    entry: ScannedEntry,
    onCopy: () -> Unit,
    onOpenLink: () -> Unit,
    onMakeQr: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = NotepadFormatter.toBengaliDigits(entry.serial),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.content,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "সিরিয়াল #${entry.serial}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (NotepadFormatter.isWebLink(entry.content)) {
                    IconButton(onClick = onOpenLink, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Default.OpenInBrowser,
                            contentDescription = "লিংক খুলুন",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                IconButton(onClick = onCopy, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "কপি",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onMakeQr, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Default.QrCode,
                        contentDescription = "QR বানান",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "মুছুন",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyNotepadPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                modifier = Modifier.size(56.dp)
            )
            Text(
                text = "এখনো কোনো লিংক সেভ করা হয়নি",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "স্ক্যানার ট্যাবে গিয়ে QR কোড বা বারকোড স্ক্যান করুন — সাথে সাথে ১, ২, ৩ সিরিয়ালে এখানে এবং ফোনের নোটপ্যাড ফাইলে সেভ হয়ে যাবে।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Offline QR Notepad", text))
}
