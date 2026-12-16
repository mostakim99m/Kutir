package com.litebox.app.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.litebox.app.Shortcuts
import com.litebox.app.data.AppStore
import com.litebox.app.data.LiteApp
import kotlinx.coroutines.launch
import java.util.UUID

private val suggestions = listOf(
    "YouTube" to "https://m.youtube.com",
    "Wikipedia" to "https://www.wikipedia.org",
    "Reddit" to "https://www.reddit.com",
    "X" to "https://x.com",
    "GitHub" to "https://github.com",
    "Google News" to "https://news.google.com",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(store: AppStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<LiteApp?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<LiteApp?>(null) }

    fun openApp(app: LiteApp) {
        context.startActivity(Shortcuts.launchIntent(context, app))
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(title = { Text("LiteBox", fontWeight = FontWeight.Bold) })
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = null; editorOpen = true },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Add app") },
            )
        },
    ) { padding ->
        if (store.apps.isEmpty()) {
            EmptyState(
                modifier = Modifier.padding(padding),
                onPick = { name, url ->
                    val app = LiteApp(UUID.randomUUID().toString(), name, url)
                    store.upsert(app)
                },
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(96.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(store.apps, key = { it.id }) { app ->
                    Box {
                        AppTile(
                            app = app,
                            onClick = { openApp(app) },
                            onLongClick = { menuFor = app.id },
                        )
                        DropdownMenu(
                            expanded = menuFor == app.id,
                            onDismissRequest = { menuFor = null },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Add to home screen") },
                                leadingIcon = { Icon(Icons.Default.Home, null) },
                                onClick = {
                                    menuFor = null
                                    scope.launch {
                                        val ok = Shortcuts.pin(context, app)
                                        Toast.makeText(
                                            context,
                                            if (ok) "Confirm the shortcut on your home screen"
                                            else "Your launcher doesn't support pinned shortcuts",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Edit") },
                                leadingIcon = { Icon(Icons.Default.Edit, null) },
                                onClick = { menuFor = null; editing = app; editorOpen = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Delete") },
                                leadingIcon = { Icon(Icons.Default.Delete, null) },
                                onClick = { menuFor = null; deleteTarget = app },
                            )
                        }
                    }
                }
            }
        }
    }

    if (editorOpen) {
        EditorDialog(
            initial = editing,
            onDismiss = { editorOpen = false },
            onSave = { store.upsert(it); editorOpen = false },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${target.name}?") },
            text = { Text("This removes the app from LiteBox. Home screen shortcuts will stop working.") },
            confirmButton = {
                TextButton(onClick = { store.delete(target.id); deleteTarget = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(app: LiteApp, onClick: () -> Unit, onLongClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(app, 64.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            app.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun AppIcon(app: LiteApp, size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        SubcomposeAsyncImage(
            model = app.faviconUrl,
            contentDescription = null,
            modifier = Modifier.size(size * 0.6f),
            loading = { Initial(app, size) },
            error = { Initial(app, size) },
        )
    }
}

@Composable
private fun Initial(app: LiteApp, size: Dp) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = app.name.firstOrNull()?.uppercase() ?: "L",
            fontSize = (size.value * 0.4f).sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyState(modifier: Modifier, onPick: (String, String) -> Unit) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("No apps yet", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Turn any website into a lightweight app. Tap \"Add app\" or pick a suggestion.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            suggestions.forEach { (name, url) ->
                SuggestionChip(onClick = { onPick(name, url) }, label = { Text(name) })
            }
        }
    }
}

@Composable
private fun EditorDialog(initial: LiteApp?, onDismiss: () -> Unit, onSave: (LiteApp) -> Unit) {
    var url by remember { mutableStateOf(initial?.url ?: "") }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var desktop by remember { mutableStateOf(initial?.desktopMode ?: false) }
    var dark by remember { mutableStateOf(initial?.forceDark ?: false) }
    var noImages by remember { mutableStateOf(initial?.blockImages ?: false) }
    var fullscreen by remember { mutableStateOf(initial?.fullscreen ?: false) }
    var keepOn by remember { mutableStateOf(initial?.keepScreenOn ?: false) }
    var js by remember { mutableStateOf(initial?.javascript ?: true) }

    val normalized = LiteApp.normalizeUrl(url)
    val valid = LiteApp.isValidUrl(normalized)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add web app" else "Edit web app") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Website URL") },
                    placeholder = { Text("example.com") },
                    singleLine = true,
                    isError = url.isNotBlank() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                SwitchRow("Desktop site", "Request the desktop version", desktop) { desktop = it }
                SwitchRow("Force dark", "Darken pages that have no dark theme", dark) { dark = it }
                SwitchRow("Data saver", "Don't load images", noImages) { noImages = it }
                SwitchRow("Fullscreen", "Hide status & navigation bars", fullscreen) { fullscreen = it }
                SwitchRow("Keep screen on", "Prevent the screen from sleeping", keepOn) { keepOn = it }
                SwitchRow("JavaScript", "Turn off only if you know why", js) { js = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val host = Uri.parse(normalized).host.orEmpty().removePrefix("www.")
                    onSave(
                        LiteApp(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            name = name.trim().ifBlank { host.ifBlank { "Web app" } },
                            url = normalized,
                            desktopMode = desktop,
                            forceDark = dark,
                            blockImages = noImages,
                            fullscreen = fullscreen,
                            keepScreenOn = keepOn,
                            javascript = js,
                        )
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
