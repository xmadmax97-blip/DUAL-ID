package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.extensions.ExtensionManager
import com.example.model.DeckId
import com.example.model.ExtensionCompatLevel
import com.example.model.ExtensionImportState
import com.example.model.InstalledExtension
import com.example.ui.components.DeckBadge
import com.example.ui.components.deckAccent
import com.example.ui.components.deckAccentContainer
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalCrimsonContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.WarningGold

@Composable
fun ExtensionsScreen(
    selectedDeck: DeckId,
    extensionsA: List<InstalledExtension>,
    extensionsB: List<InstalledExtension>,
    importState: ExtensionImportState,
    extensionManager: ExtensionManager,
    activePopup: InstalledExtension?,
    inspectedExt: InstalledExtension?,
    onSelectDeck: (DeckId) -> Unit,
    onImportZip: (DeckId, android.net.Uri) -> Unit,
    onClearImportState: () -> Unit,
    onToggleExtension: (DeckId, String, Boolean) -> Unit,
    onDeleteExtension: (DeckId, String) -> Unit,
    onOpenPopup: (InstalledExtension) -> Unit,
    onClosePopup: () -> Unit,
    onInspect: (InstalledExtension?) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = deckAccent(selectedDeck)
    val accentContainer = deckAccentContainer(selectedDeck)
    val currentList = if (selectedDeck == DeckId.A) extensionsA else extensionsB

    // Zero-permission Storage Access Framework picker for .zip extensions
    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportZip(selectedDeck, uri)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBase),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Import .zip button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Extension Manager",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Isolated Quetta / Chrome .zip extensions per deck",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = {
                        zipPicker.launch(
                            arrayOf(
                                "application/zip",
                                "application/x-zip-compressed",
                                "application/octet-stream",
                                "*/*"
                            )
                        )
                    },
                    enabled = importState !is ExtensionImportState.Importing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = ObsidianBase
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("import_zip_button")
                ) {
                    if (importState is ExtensionImportState.Importing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = ObsidianBase
                        )
                    } else {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.import_zip))
                }
            }

            // Deck A / Deck B Segmented Switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SlateSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DeckSelectorTab(
                    deckId = DeckId.A,
                    count = extensionsA.size,
                    selected = selectedDeck == DeckId.A,
                    onClick = { onSelectDeck(DeckId.A) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ext_tab_a")
                )
                DeckSelectorTab(
                    deckId = DeckId.B,
                    count = extensionsB.size,
                    selected = selectedDeck == DeckId.B,
                    onClick = { onSelectDeck(DeckId.B) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ext_tab_b")
                )
            }

            // Import status banner
            when (importState) {
                is ExtensionImportState.Success -> {
                    StatusBanner(
                        icon = Icons.Rounded.CheckCircle,
                        text = "Installed \"${importState.extensionName}\" into ${importState.deckId.displayName}.",
                        tint = SignalEmerald,
                        bg = SignalEmeraldContainer,
                        onDismiss = onClearImportState
                    )
                }
                is ExtensionImportState.Error -> {
                    StatusBanner(
                        icon = Icons.Rounded.ErrorOutline,
                        text = importState.message,
                        tint = SignalCrimson,
                        bg = SignalCrimsonContainer,
                        onDismiss = onClearImportState
                    )
                }
                else -> Unit
            }

            // Compatibility info strip
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SlateSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.ext_compat_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Extensions list or Empty State
            if (currentList.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = SlateSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(accentContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderZip,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text(
                                text = "${stringResource(R.string.ext_empty_title)} in ${selectedDeck.displayName}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.ext_empty_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = {
                                    zipPicker.launch(
                                        arrayOf(
                                            "application/zip",
                                            "application/x-zip-compressed",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.FolderZip, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Choose .zip for ${selectedDeck.displayName}", color = accent)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(currentList, key = { it.id }) { ext ->
                        ExtensionItemCard(
                            ext = ext,
                            extensionManager = extensionManager,
                            onToggle = { enabled -> onToggleExtension(selectedDeck, ext.id, enabled) },
                            onDelete = { onDeleteExtension(selectedDeck, ext.id) },
                            onOpenPopup = { onOpenPopup(ext) },
                            onInspect = { onInspect(ext) }
                        )
                    }
                }
            }
        }
    }

    // Popup Viewer Dialog
    if (activePopup != null) {
        val popupUrl = extensionManager.getPopupUrl(activePopup)
        if (popupUrl != null) {
            ExtensionPopupDialog(
                ext = activePopup,
                popupUrl = popupUrl,
                extensionManager = extensionManager,
                onDismiss = onClosePopup
            )
        } else {
            onClosePopup()
        }
    }

    // Manifest Inspector Dialog
    if (inspectedExt != null) {
        ExtensionInspectorDialog(
            ext = inspectedExt,
            onDismiss = { onInspect(null) }
        )
    }
}

@Composable
private fun DeckSelectorTab(
    deckId: DeckId,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = deckAccent(deckId)
    val accentContainer = deckAccentContainer(deckId)
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accentContainer else SlateSurface)
            .border(
                1.dp,
                if (selected) accent.copy(alpha = 0.6f) else ObsidianBase.copy(alpha = 0f),
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        DeckBadge(deckId = deckId, isActive = selected)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Browser ${deckId.shortLabel}",
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = "($count)",
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) accent.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ExtensionItemCard(
    ext: InstalledExtension,
    extensionManager: ExtensionManager,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onOpenPopup: () -> Unit,
    onInspect: () -> Unit
) {
    val accent = deckAccent(ext.deckId)
    val accentContainer = deckAccentContainer(ext.deckId)
    val iconBitmap = remember(ext.id, ext.iconRelativePath) {
        extensionManager.getExtensionIconFile(ext)?.let { file ->
            runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
        }
    }
    val compatColor = when (ext.compatLevel) {
        ExtensionCompatLevel.FULL_SCRIPT -> SignalEmerald
        ExtensionCompatLevel.POPUP_READY -> accent
        ExtensionCompatLevel.LIMITED_BG -> WarningGold
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SlateSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (ext.enabled) accent.copy(alpha = 0.4f) else HairlineBorder,
                RoundedCornerShape(16.dp)
            )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap,
                            contentDescription = ext.name,
                            modifier = Modifier.size(30.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Extension,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ext.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "v${ext.version} · MV${ext.manifestVersion}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "• ${ext.compatLevel.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = compatColor,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Switch(
                    checked = ext.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianBase,
                        checkedTrackColor = accent
                    ),
                    modifier = Modifier.testTag("ext_toggle_${ext.id}")
                )
            }

            if (ext.description.isNotBlank()) {
                Text(
                    text = ext.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${ext.scriptCount} script(s) · ${formatKb(ext.sizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ext.popupRelativePath != null) {
                        IconButton(onClick = onOpenPopup) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = stringResource(R.string.cd_open_popup),
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    IconButton(onClick = onInspect) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = stringResource(R.string.cd_inspect_ext),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_ext),
                            tint = SignalCrimson,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: androidx.compose.ui.graphics.Color,
    bg: androidx.compose.ui.graphics.Color,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tint.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = tint,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = tint, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ExtensionPopupDialog(
    ext: InstalledExtension,
    popupUrl: String,
    extensionManager: ExtensionManager,
    onDismiss: () -> Unit
) {
    val accent = deckAccent(ext.deckId)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SlateSurface,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .height(480.dp)
                .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SlateElevated)
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        DeckBadge(deckId = ext.deckId)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = ext.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close popup", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val u = request?.url?.toString() ?: return null
                                    return extensionManager.interceptExtensionResource(ext.deckId, u)
                                        ?: super.shouldInterceptRequest(view, request)
                                }
                            }
                            loadUrl(popupUrl)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ExtensionInspectorDialog(
    ext: InstalledExtension,
    onDismiss: () -> Unit
) {
    val accent = deckAccent(ext.deckId)
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = SlateSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, HairlineBorder, RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = ext.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = accent,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                InspectorRow("Assigned Deck", ext.deckId.displayName)
                InspectorRow("Version", "${ext.version} (Manifest v${ext.manifestVersion})")
                InspectorRow("Popup HTML", ext.popupRelativePath ?: "None")
                InspectorRow("Background Worker", ext.backgroundScript ?: "None")
                InspectorRow(
                    "Permissions",
                    if (ext.permissions.isEmpty()) "None" else ext.permissions.joinToString(", ")
                )
                InspectorRow(
                    "Host Permissions",
                    if (ext.hostPermissions.isEmpty()) "None" else ext.hostPermissions.joinToString(", ")
                )
                Text(
                    text = "Content Scripts (${ext.contentScripts.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (ext.contentScripts.isEmpty()) {
                    Text(
                        text = "No content scripts declared.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    ext.contentScripts.forEachIndexed { idx, cs ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ObsidianBase,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "#${idx + 1} · ${cs.runAt}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                                Text(
                                    text = "Matches: ${cs.matches.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (cs.jsFiles.isNotEmpty()) {
                                    Text(
                                        text = "JS: ${cs.jsFiles.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (cs.cssFiles.isNotEmpty()) {
                                    Text(
                                        text = "CSS: ${cs.cssFiles.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun formatKb(bytes: Long): String {
    val kb = bytes / 1024.0
    return if (kb >= 1024.0) String.format(java.util.Locale.US, "%.1f MB", kb / 1024.0)
    else String.format(java.util.Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
}
