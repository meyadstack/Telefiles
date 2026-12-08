package com.telefiles.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.TdLibManager
import com.telefiles.app.data.formatBytes
import com.telefiles.app.ui.theme.Slate900
import com.telefiles.app.ui.theme.TelefilesBlue
import java.io.File

@Composable
fun PreviewDialog(
    file: FileItem,
    items: List<FileItem>,
    tdlib: TdLibManager,
    onSelect: (FileItem) -> Unit,
    onDownload: (FileItem) -> Unit,
    onShare: (FileItem) -> Unit,
    onDelete: (FileItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val index = items.indexOfFirst { it.id == file.id }
    val hasPrev = index > 0
    val hasNext = index in 0 until items.lastIndex

    var scale by remember(file.id) { mutableFloatStateOf(1f) }
    var offset by remember(file.id) { mutableStateOf(Offset.Zero) }
    var localFile by remember(file.id) { mutableStateOf<File?>(null) }
    var downloadProgress by remember(file.id) { mutableFloatStateOf(0f) }
    var loadError by remember(file.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.id) {
        if (file.mediaKind == "image") {
            localFile = null
            loadError = null
            downloadProgress = 0.05f
            try {
                localFile = tdlib.downloadFileToLocalCache(file) { pct -> downloadProgress = pct }
            } catch (e: Exception) {
                loadError = e.message ?: "Failed to load image from Telegram"
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF060A12))
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0B1120))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        text = file.name,
                        color = Color.White,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(formatBytes(file.size))
                            if (file.width != null && file.height != null) append(" · ${file.width}×${file.height}")
                            if (items.size > 1 && index >= 0) append(" · ${index + 1}/${items.size}")
                        },
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                    )
                }
                IconButton(onClick = { onShare(file) }) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White)
                }
                IconButton(
                    onClick = {
                        onDismiss()
                        onDelete(file)
                    },
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFF87171))
                }
                Button(
                    onClick = { onDownload(file) },
                    colors = ButtonDefaults.buttonColors(containerColor = TelefilesBlue, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Save", fontSize = 12.sp)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (file.mediaKind == "image") {
                    when {
                        localFile != null -> {
                            AsyncImage(
                                model = localFile,
                                contentDescription = file.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(file.id) {
                                        detectTransformGestures { _, pan, zoom, _ ->
                                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                            scale = nextScale
                                            offset = if (nextScale > 1f) offset + pan else Offset.Zero
                                        }
                                    }
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = offset.x,
                                        translationY = offset.y,
                                    ),
                            )
                        }
                        loadError != null -> {
                            Text(loadError!!, color = Color(0xFFFCA5A5), fontSize = 13.sp, modifier = Modifier.padding(24.dp))
                        }
                        else -> {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = TelefilesBlue)
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "Loading from Telegram (${(downloadProgress * 100).toInt()}%)...",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Slate900,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(fileKindIcon(file.mediaKind), contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(file.name, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text("${file.mimeType} · ${formatBytes(file.size)}", color = Color(0xFF94A3B8), fontSize = 12.sp)
                            Spacer(Modifier.height(18.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { onDownload(file) },
                                    colors = ButtonDefaults.buttonColors(containerColor = TelefilesBlue, contentColor = Color.White),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download")
                                }
                                Button(
                                    onClick = { onShare(file) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = Color.White),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Share")
                                }
                            }
                        }
                    }
                }

                if (hasPrev) {
                    Surface(
                        onClick = { onSelect(items[index - 1]) },
                        shape = CircleShape,
                        color = Slate900.copy(alpha = 0.8f),
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 12.dp)
                            .size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous", tint = Color.White)
                        }
                    }
                }

                if (hasNext) {
                    Surface(
                        onClick = { onSelect(items[index + 1]) },
                        shape = CircleShape,
                        color = Slate900.copy(alpha = 0.8f),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp)
                            .size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}
