package com.telefiles.app.ui

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.telefiles.app.data.FileItem
import com.telefiles.app.data.TdLibManager
import com.telefiles.app.data.formatBytes
import com.telefiles.app.data.formatDateTimeShort
import com.telefiles.app.ui.theme.Slate900
import com.telefiles.app.ui.theme.TelefilesBlue
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.absoluteValue

@Composable
fun PreviewDialog(
    initialFile: FileItem,
    items: List<FileItem>,
    tdlib: TdLibManager,
    onDownload: (FileItem) -> Unit,
    onShare: (FileItem) -> Unit,
    onDelete: (FileItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val pageItems = remember(items) {
        if (items.any { it.id == initialFile.id }) items else listOf(initialFile)
    }
    val initialIndex = remember(pageItems) {
        pageItems.indexOfFirst { it.id == initialFile.id }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex) { pageItems.size }

    var chromeVisible by remember { mutableStateOf(true) }
    var currentPageZoomed by remember { mutableStateOf(false) }

    val activeFile = pageItems.getOrElse(pagerState.currentPage) { initialFile }

    LaunchedEffect(pagerState.settledPage) {
        currentPageZoomed = false
    }

    val enterAnim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enterAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 280, easing = TelefilesMotion.SmoothOut),
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = enterAnim.value
                    val s = lerp(0.95f, 1f, enterAnim.value)
                    scaleX = s
                    scaleY = s
                }
                .background(Color(0xFF060A12)),
        ) {
            // Smooth swipeable HorizontalPager (zero mid-swipe recompositions!)
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !currentPageZoomed,
                beyondViewportPageCount = 1,
                pageSpacing = 18.dp,
                key = { pageItems[it].id },
                modifier = Modifier.fillMaxSize(),
            ) { pageIdx ->
                val pageFile = pageItems[pageIdx]
                val pageOffset = ((pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction).absoluteValue

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val clamped = pageOffset.coerceIn(0f, 1f)
                            val scaleFactor = lerp(1f, 0.92f, clamped)
                            scaleX = scaleFactor
                            scaleY = scaleFactor
                            alpha = lerp(1f, 0.55f, clamped)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    PreviewPageContent(
                        file = pageFile,
                        isCurrentPage = pageIdx == pagerState.settledPage,
                        tdlib = tdlib,
                        onZoomStateChanged = { zoomed ->
                            if (pageIdx == pagerState.currentPage) {
                                currentPageZoomed = zoomed
                            }
                        },
                        onSingleTap = { chromeVisible = !chromeVisible },
                        onDownload = { onDownload(pageFile) },
                        onShare = { onShare(pageFile) },
                    )
                }
            }

            // Animated Top Overlay Header
            AnimatedVisibility(
                visible = chromeVisible,
                enter = slideInVertically(tween(260, easing = TelefilesMotion.SmoothOut)) { -it } + fadeIn(tween(240)),
                exit = slideOutVertically(tween(220, easing = TelefilesMotion.SmoothInOut)) { -it } + fadeOut(tween(200)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(2f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xD90B1120))
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                    AnimatedContent(
                        targetState = activeFile,
                        transitionSpec = {
                            fadeIn(tween(220)) togetherWith fadeOut(tween(150))
                        },
                        label = "preview_title",
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    ) { shown ->
                        val dateLabel = formatDateTimeShort(shown.effectiveTimestampMs)
                        Column {
                            Text(
                                text = shown.name,
                                color = Color.White,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    if (dateLabel.isNotBlank()) append("$dateLabel · ")
                                    append(formatBytes(shown.size))
                                    if (pageItems.size > 1) append(" · ${pagerState.currentPage + 1}/${pageItems.size}")
                                },
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = { onShare(activeFile) }) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White)
                    }
                    IconButton(
                        onClick = {
                            onDismiss()
                            onDelete(activeFile)
                        },
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFF87171))
                    }
                    Button(
                        onClick = { onDownload(activeFile) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF5F5F7), contentColor = Color(0xFF111114)),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, tint = Color(0xFF111114), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Save", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF111114))
                    }
                }
            }

            // Bottom Swipe Indicator Pill (hidden during video playback so ExoPlayer seekbar stays unobstructed)
            AnimatedVisibility(
                visible = chromeVisible && pageItems.size > 1 && activeFile.mediaKind != "video",
                enter = slideInVertically(tween(260, easing = TelefilesMotion.SmoothOut)) { it } + fadeIn(tween(240)),
                exit = slideOutVertically(tween(220, easing = TelefilesMotion.SmoothInOut)) { it } + fadeOut(tween(200)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(2f)
                    .navigationBarsPadding()
                    .padding(bottom = 26.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xD90F172A),
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${pageItems.size}  ·  Swipe to browse",
                        color = Color(0xFFE2E8F0),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerSurface(
    videoFile: File,
    isCurrentPage: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val exoPlayer = remember(videoFile.absolutePath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
            prepare()
            playWhenReady = isCurrentPage
        }
    }

    LaunchedEffect(isCurrentPage) {
        exoPlayer.playWhenReady = isCurrentPage
        if (!isCurrentPage) {
            exoPlayer.pause()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exoPlayer
                useController = true
                controllerShowTimeoutMs = 3000
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                setShowNextButton(false)
                setShowPreviousButton(false)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }
        },
        update = { view ->
            if (view.player !== exoPlayer) {
                view.player = exoPlayer
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun PreviewPageContent(
    file: FileItem,
    isCurrentPage: Boolean,
    tdlib: TdLibManager,
    onZoomStateChanged: (Boolean) -> Unit,
    onSingleTap: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val animScale = remember(file.id) { Animatable(1f) }
    var offset by remember(file.id) { mutableStateOf(Offset.Zero) }
    var thumbPath by remember(file.id) { mutableStateOf<String?>(null) }
    var fullFile by remember(file.id) { mutableStateOf<File?>(null) }
    var downloadProgress by remember(file.id) { mutableFloatStateOf(0f) }
    var loadError by remember(file.id) { mutableStateOf<String?>(null) }
    var retryTick by remember(file.id) { mutableIntStateOf(0) }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && animScale.value > 1f) {
            animScale.snapTo(1f)
            offset = Offset.Zero
        }
    }

    LaunchedEffect(file.id) {
        if (file.mediaKind == "image" || file.mediaKind == "video") {
            thumbPath = tdlib.getThumbnailPath(file)
        }
    }

    LaunchedEffect(file.id, isCurrentPage, retryTick) {
        if (fullFile != null) return@LaunchedEffect
        val shouldDownloadFull = file.mediaKind == "image" || (file.mediaKind == "video" && isCurrentPage)
        if (!shouldDownloadFull) return@LaunchedEffect

        loadError = null
        downloadProgress = 0.04f
        try {
            fullFile = tdlib.downloadFileToLocalCache(file) { pct -> downloadProgress = pct }
        } catch (e: Exception) {
            if (file.mediaKind == "video" || thumbPath == null) {
                loadError = e.message ?: "Failed to load ${file.mediaKind} from Telegram"
            }
        }
    }

    if (file.mediaKind == "image") {
        val displayFile: File? = fullFile ?: thumbPath?.let { File(it) }
        when {
            displayFile != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(file.id) {
                            detectTapGestures(
                                onTap = { onSingleTap() },
                                onDoubleTap = {
                                    scope.launch {
                                        val target = if (animScale.value > 1.2f) 1f else 2.5f
                                        if (target == 1f) offset = Offset.Zero
                                        onZoomStateChanged(target > 1.02f)
                                        animScale.animateTo(
                                            targetValue = target,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow,
                                            ),
                                        )
                                    }
                                },
                            )
                        }
                        .pointerInput(file.id) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()

                                    if (pressedCount >= 2) {
                                        val nextScale = (animScale.value * zoomChange).coerceIn(1f, 4f)
                                        scope.launch { animScale.snapTo(nextScale) }
                                        offset = if (nextScale > 1.02f) offset + panChange else Offset.Zero
                                        onZoomStateChanged(nextScale > 1.02f)
                                        event.changes.forEach { if (it.pressed) it.consume() }
                                    } else if (animScale.value > 1.02f && panChange != Offset.Zero) {
                                        val maxPanX = (size.width * (animScale.value - 1f)) / 2f
                                        val maxPanY = (size.height * (animScale.value - 1f)) / 2f
                                        offset = Offset(
                                            x = (offset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                            y = (offset.y + panChange.y).coerceIn(-maxPanY, maxPanY),
                                        )
                                        event.changes.forEach { if (it.pressed) it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })

                                if (animScale.value <= 1.05f && animScale.value != 1f) {
                                    scope.launch {
                                        animScale.animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow))
                                    }
                                    offset = Offset.Zero
                                    onZoomStateChanged(false)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = remember(displayFile.absolutePath) {
                            ImageRequest.Builder(context)
                                .data(displayFile)
                                .crossfade(TelefilesMotion.IMAGE_CROSSFADE_MS)
                                .build()
                        },
                        contentDescription = file.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = animScale.value,
                                scaleY = animScale.value,
                                translationX = offset.x,
                                translationY = offset.y,
                            ),
                    )

                    if (fullFile == null && downloadProgress < 1f) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xAA0F172A),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(end = 16.dp, bottom = 72.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.5.dp,
                                    color = TelefilesBlue,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "HD ${(downloadProgress * 100).toInt()}%",
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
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
    } else if (file.mediaKind == "video") {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 64.dp)
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            when {
                fullFile != null -> {
                    VideoPlayerSurface(
                        videoFile = fullFile!!,
                        isCurrentPage = isCurrentPage,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                loadError != null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(loadError!!, color = Color(0xFFFCA5A5), fontSize = 13.sp)
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { retryTick++ },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF5F5F7), contentColor = Color(0xFF111114)),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text("Retry playback", color = Color(0xFF111114), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                else -> {
                    if (thumbPath != null) {
                        AsyncImage(
                            model = remember(thumbPath) {
                                ImageRequest.Builder(context)
                                    .data(File(thumbPath!!))
                                    .crossfade(true)
                                    .build()
                            },
                            contentDescription = file.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xD90F172A),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(
                                progress = { downloadProgress.coerceIn(0.05f, 1f) },
                                color = TelefilesBlue,
                                trackColor = Color(0xFF334155),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Loading video (${(downloadProgress * 100).toInt()}%)",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = formatBytes(file.size),
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(20.dp),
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
                        onClick = onDownload,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF5F5F7), contentColor = Color(0xFF111114)),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, tint = Color(0xFF111114), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download", fontWeight = FontWeight.SemiBold, color = Color(0xFF111114))
                    }
                    Button(
                        onClick = onShare,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = Color.White),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share", fontWeight = FontWeight.Medium, color = Color.White)
                    }
                }
            }
        }
    }
}
