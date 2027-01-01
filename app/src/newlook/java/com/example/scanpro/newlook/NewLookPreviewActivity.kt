package com.example.scanpro.newlook

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.scanpro.AppViewModel
import com.example.scanpro.MainActivity
import com.example.scanpro.R
import com.example.scanpro.core.designsystem.PageThumbnail
import com.example.scanpro.core.designsystem.ScanProTheme
import com.example.scanpro.feature.library.LibraryViewModel
import com.example.scanpro.model.ThemeMode
import com.example.scanpro.scanner.ui.CameraScannerScreen
import dagger.hilt.android.AndroidEntryPoint
import java.text.DateFormat
import java.util.Date

/**
 * The camera-first home with the real camera and the real papers, to try it before it replaces anything. Debug builds
 * only (this file and its manifest are not in a release build). It is not exported and has no icon, so nothing outside
 * the app can open it; the way in from inside the app is part of step 2 (docs/NEW_LOOK.md).
 *
 * It shows the real camera and the real papers. Opening a paper, the tools, Files or Settings hands over to the app
 * itself. With the app lock switched on it shows no paper at all and sends the person to the app, which asks for the
 * lock; papers in locked or hidden folders are never listed.
 */
@AndroidEntryPoint
class NewLookPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val app: AppViewModel = hiltViewModel()
            val library: LibraryViewModel = hiltViewModel()
            val theme by app.themeMode.collectAsStateWithLifecycle()
            val lock by app.appLockEnabled.collectAsStateWithLifecycle()
            ScanProTheme(themeMode = theme ?: ThemeMode.LIGHT) {
                when (lock) {
                    null -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                    true -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.newlook_locked), color = MaterialTheme.colorScheme.onBackground)
                            Button(onClick = { openApp(Intent.ACTION_MAIN) }, modifier = Modifier.padding(top = 16.dp), shape = RoundedCornerShape(24.dp)) { Text(stringResource(R.string.app_name)) }
                        }
                    }
                    false -> {
                        val overview by library.overview.collectAsStateWithLifecycle()
                        val locked by library.lockedFolders.collectAsStateWithLifecycle()
                        val defaultFilter by app.defaultFilter.collectAsStateWithLifecycle()
                        val reviewMode by app.reviewMode.collectAsStateWithLifecycle()
                        val folders by app.saveFolders.collectAsStateWithLifecycle()
                        val date = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
                        val papers = overview.recent.filter { it.folderName !in locked }.map {
                            NewLookPaper(it.id, it.title, pluralStringResource(R.plurals.newlook_pages, it.pageCount, it.pageCount) + ", " + date.format(Date(it.updatedAt)), it.coverPath, it.folderName)
                        }
                        val tools = listOf(
                            NewLookTool("merge", stringResource(R.string.tools_card_merge), "", featured = true),
                            NewLookTool("compress", stringResource(R.string.big_file_compress), "", featured = true),
                            NewLookTool("edit", stringResource(R.string.tools_ux3_label_edit_pdf), "", featured = true),
                            NewLookTool("sign", stringResource(R.string.tools_card_sign), "", featured = true)
                        )
                        // A saved scan leaves the camera in its finished state; a new key starts it afresh for the next paper.
                        var session by remember { mutableIntStateOf(0) }
                        CameraFirstHome(
                            papers = papers, tools = tools,
                            camera = { slot ->
                                Box(slot) {
                                    key(session) {
                                        CameraScannerScreen(
                                            defaultFilter = defaultFilter, reviewMode = reviewMode, folders = folders, onClose = { finish() },
                                            // Google's scanner is not offered here: the new look is about the app's own camera.
                                            offerGoogleScanner = false, onFallbackScanner = {},
                                            onComplete = { uris, mode, crops, filters, adjustments, name, folder, imagesFolder ->
                                                app.importCameraSession(uris, mode, crops, filters, adjustments, name, folder, imagesFolder)
                                                session++
                                            }
                                        )
                                    }
                                }
                            },
                            thumbnail = { paper, m -> PageThumbnail(path = paper.coverPath, modifier = m, shape = RoundedCornerShape(0.dp), contentDescription = null) },
                            actions = CameraFirstActions(
                                openPaper = { id -> openApp(MainActivity.ACTION_OPEN_DOCUMENT) { putExtra(MainActivity.EXTRA_DOCUMENT_ID, id) } },
                                sharePaper = { id -> openApp(MainActivity.ACTION_OPEN_DOCUMENT) { putExtra(MainActivity.EXTRA_DOCUMENT_ID, id) } },
                                openTool = { openApp(MainActivity.ACTION_OPEN_TOOLS) },
                                openAllTools = { openApp(MainActivity.ACTION_OPEN_TOOLS) },
                                openAllFiles = { openApp(MainActivity.ACTION_OPEN_FILES) },
                                openSettings = { openApp(MainActivity.ACTION_OPEN_SETTINGS) }
                            )
                        )
                    }
                }
            }
        }
    }

    private fun openApp(action: String, extras: Intent.() -> Unit = {}) {
        startActivity(Intent(this, MainActivity::class.java).setAction(action).apply(extras))
    }
}
