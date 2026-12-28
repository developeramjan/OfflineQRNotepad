package com.offlineqr.notepad

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.offlineqr.notepad.data.NotepadFormatter
import com.offlineqr.notepad.data.NotepadRepository
import com.offlineqr.notepad.generator.QrGeneratorScreen
import com.offlineqr.notepad.scanner.ScannerScreen
import com.offlineqr.notepad.ui.NotepadScreen
import com.offlineqr.notepad.ui.OfflineQRNotepadTheme

private enum class AppTab {
    SCANNER,
    NOTEPAD,
    GENERATOR
}

class MainActivity : ComponentActivity() {

    private lateinit var repository: NotepadRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        repository = NotepadRepository(applicationContext)

        setContent {
            OfflineQRNotepadTheme {
                OfflineQRNotepadApp(repository = repository)
            }
        }
    }
}

@Composable
private fun OfflineQRNotepadApp(repository: NotepadRepository) {
    var currentTab by rememberSaveable { mutableStateOf(AppTab.SCANNER) }
    var qrPrefill by remember { mutableStateOf("") }
    val entries by repository.entries.collectAsState()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == AppTab.SCANNER,
                    onClick = { currentTab = AppTab.SCANNER },
                    icon = { Icon(Icons.Default.QrCodeScanner, contentDescription = "স্ক্যানার") },
                    label = { Text("স্ক্যানার") }
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.NOTEPAD,
                    onClick = { currentTab = AppTab.NOTEPAD },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (entries.isNotEmpty()) {
                                    Badge {
                                        Text(NotepadFormatter.toBengaliDigits(entries.size))
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Default.Description, contentDescription = "নোটপ্যাড")
                        }
                    },
                    label = { Text("নোটপ্যাড") }
                )
                NavigationBarItem(
                    selected = currentTab == AppTab.GENERATOR,
                    onClick = { currentTab = AppTab.GENERATOR },
                    icon = { Icon(Icons.Default.QrCode2, contentDescription = "কিউআর তৈরি") },
                    label = { Text("কিউআর তৈরি") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            when (currentTab) {
                AppTab.SCANNER -> ScannerScreen(
                    repository = repository,
                    onOpenNotepad = { currentTab = AppTab.NOTEPAD }
                )

                AppTab.NOTEPAD -> NotepadScreen(
                    repository = repository,
                    onCreateQrForText = { text ->
                        qrPrefill = text
                        currentTab = AppTab.GENERATOR
                    }
                )

                AppTab.GENERATOR -> QrGeneratorScreen(
                    repository = repository,
                    prefillText = qrPrefill,
                    onPrefillConsumed = { qrPrefill = "" }
                )
            }
        }
    }
}
