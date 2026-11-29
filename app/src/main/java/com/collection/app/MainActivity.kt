package com.collection.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

// --- Premium OLED & Monochromatic Cinematic Gray Palette ---
private val OledBlack = Color(0xFF000000)
private val OledBg = Color(0xFF060608)
private val OledPanel = Color(0xFF101014)
private val OledElevated = Color(0xFF17171E)
private val OledCardBorder = Color(0xFF24242E)
private val MetallicHighlight = Color(0xFF40404E)

private val PlatinumWhite = Color(0xFFEDEDF2)
private val SilverText = Color(0xFFC5C5D0)
private val MutedGray = Color(0xFF787885)
private val SteelIcon = Color(0xFF9E9EA8)

private val http = OkHttpClient()

data class Shelf(
    val id: String,
    val title: String,
    val sub: String,
    val symbol: String,
    val accent: Color
)

data class Post(
    val id: String,
    val title: String,
    val body: String,
    val kind: String,
    val media: String?,
    val date: String
)

enum class MediaFilter { ALL, PHOTOS, VIDEOS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CollectionApp()
        }
    }
}

@Composable
fun CollectionApp() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("collection", 0) }
    val savedServerUrl = prefs.getString("server_url", "")
    var base by remember { mutableStateOf(if (savedServerUrl.isNullOrBlank()) "https://rarecoll-1.onrender.com" else savedServerUrl) }
    var settings by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Shelf?>(null) }
    var posts by remember { mutableStateOf<List<Post>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var mediaFilter by remember { mutableStateOf(MediaFilter.ALL) }

    // Media Review Dialog States
    var previewPhotoUrl by remember { mutableStateOf<String?>(null) }
    var previewPhotoTitle by remember { mutableStateOf("") }
    var previewVideoUrl by remember { mutableStateOf<String?>(null) }
    var previewVideoTitle by remember { mutableStateOf("") }

    val shelves = remember {
        listOf(
            Shelf("rare", "Rare Collection", "Curated photos, videos and posts", "✦", PlatinumWhite),
            Shelf("gang", "Gang", "Photos, videos and written posts", "◈", SilverText),
            Shelf("night", "ညဉ့်ငှက်နဲ့လူပျို", "Photos, videos and written posts", "☾", SteelIcon)
        )
    }

    suspend fun refresh(id: String) {
        if (base.isBlank()) {
            posts = emptyList()
            message = "Set the server URL in Settings to connect."
            return
        }
        busy = true
        try {
            val arr = withContext(Dispatchers.IO) {
                val u = base.trimEnd('/') + "/posts?collection=" + URLEncoder.encode(id, "UTF-8")
                http.newCall(Request.Builder().url(u).build()).execute().use { r ->
                    if (!r.isSuccessful) throw Exception("Server error ${r.code}")
                    JSONObject(r.body?.string() ?: "{}").optJSONArray("items")
                }
            }
            posts = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            Post(
                                id = o.optString("id"),
                                title = o.optString("title"),
                                body = o.optString("body"),
                                kind = o.optString("media_type"),
                                media = if (o.isNull("media_url")) null else base.trimEnd('/') + o.optString("media_url"),
                                date = o.optString("created_at")
                            )
                        )
                    }
                }
            }
            message = if (posts.isEmpty()) "No posts yet. Admin uploads will appear here." else ""
        } catch (e: Exception) {
            posts = emptyList()
            message = e.message ?: "Unable to connect"
        } finally {
            busy = false
        }
    }

    LaunchedEffect(selected?.id, base) {
        val s = selected ?: return@LaunchedEffect
        while (true) {
            refresh(s.id)
            delay(15000)
        }
    }

    val filteredPosts = remember(posts, mediaFilter) {
        when (mediaFilter) {
            MediaFilter.ALL -> posts
            MediaFilter.PHOTOS -> posts.filter { it.kind == "image" }
            MediaFilter.VIDEOS -> posts.filter { it.kind == "video" }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = OledBlack,
            surface = OledPanel,
            primary = PlatinumWhite,
            secondary = SilverText
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = OledBlack) {
            if (selected == null) {
                // Shelf Selection Screen - Premium OLED & Gray Texture
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0xFF0F0F14), OledBlack, OledBlack)))
                        .statusBarsPadding()
                        .padding(horizontal = 22.dp)
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp, bottom = 28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "COLLECTION",
                                color = PlatinumWhite,
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 3.5.sp
                            )
                            Text(
                                "CINEMATIC PRIVATE SPACE",
                                color = MutedGray,
                                fontSize = 8.5.sp,
                                letterSpacing = 2.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(onClick = { settings = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = SteelIcon)
                        }
                    }

                    Text("EXPLORE", color = SilverText, fontSize = 9.5.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Choose your collection",
                        color = PlatinumWhite,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 6.dp, bottom = 22.dp)
                    )

                    shelves.forEach { s ->
                        Surface(
                            onClick = { selected = s },
                            shape = RoundedCornerShape(20.dp),
                            color = OledPanel,
                            border = BorderStroke(1.dp, Brush.linearGradient(listOf(MetallicHighlight, OledCardBorder))),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(108.dp)
                        ) {
                            Row(
                                Modifier.padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Brush.radialGradient(listOf(OledElevated, OledPanel)))
                                        .border(1.dp, OledCardBorder, RoundedCornerShape(16.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(s.symbol, color = PlatinumWhite, fontSize = 26.sp)
                                }
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(s.title, color = PlatinumWhite, fontSize = 16.5.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(4.dp))
                                    Text(s.sub, color = MutedGray, fontSize = 11.sp)
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = SilverText)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                    }

                    Spacer(Modifier.weight(1f))
                    Text(
                        if (base.isBlank()) "SERVER NOT CONFIGURED" else "OLED MONOCHROME • AUTO REFRESH",
                        color = MutedGray,
                        fontSize = 8.5.sp,
                        letterSpacing = 1.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 24.dp)
                    )
                }
            } else {
                // Collection Media Feed Screen
                val s = selected!!
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(OledBlack)
                        .statusBarsPadding()
                        .padding(horizontal = 18.dp)
                ) {
                    // Header Bar
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { selected = null }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PlatinumWhite)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(s.title, color = PlatinumWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("COLLECTION FEED", color = MutedGray, fontSize = 9.sp, letterSpacing = 2.sp)
                        }
                        IconButton(onClick = { settings = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = SteelIcon)
                        }
                    }

                    // OLED Metallic Banner Card
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = OledPanel,
                        border = BorderStroke(1.dp, Brush.linearGradient(listOf(MetallicHighlight, OledCardBorder))),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(s.symbol, color = PlatinumWhite, fontSize = 28.sp)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text("Latest updates", color = PlatinumWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Tap photos or videos for full cinematic review", color = MutedGray, fontSize = 11.sp)
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Media Filter Chips
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChipItem("All (${posts.size})", mediaFilter == MediaFilter.ALL) { mediaFilter = MediaFilter.ALL }
                        FilterChipItem("Photos (${posts.count { it.kind == "image" }})", mediaFilter == MediaFilter.PHOTOS) { mediaFilter = MediaFilter.PHOTOS }
                        FilterChipItem("Videos (${posts.count { it.kind == "video" }})", mediaFilter == MediaFilter.VIDEOS) { mediaFilter = MediaFilter.VIDEOS }
                    }

                    // Posts List
                    if (filteredPosts.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                if (busy) {
                                    CircularProgressIndicator(color = PlatinumWhite, modifier = Modifier.size(32.dp))
                                } else {
                                    Icon(Icons.Default.Collections, contentDescription = null, tint = MutedGray, modifier = Modifier.size(42.dp))
                                }
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    if (message.isNotBlank()) message else "No content matches this filter.",
                                    color = SilverText,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(filteredPosts, key = { it.id }) { p ->
                                PostCardItem(
                                    post = p,
                                    onPhotoClick = { url ->
                                        previewPhotoUrl = url
                                        previewPhotoTitle = p.title.ifBlank { "Photo Review" }
                                    },
                                    onVideoClick = { url ->
                                        previewVideoUrl = url
                                        previewVideoTitle = p.title.ifBlank { "Video Review" }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Photo Review Viewer Dialog
        if (previewPhotoUrl != null) {
            PhotoViewerDialog(
                url = previewPhotoUrl!!,
                title = previewPhotoTitle,
                onDismiss = { previewPhotoUrl = null }
            )
        }

        // Video Review Viewer Dialog
        if (previewVideoUrl != null) {
            VideoViewerDialog(
                url = previewVideoUrl!!,
                title = previewVideoTitle,
                onDismiss = { previewVideoUrl = null }
            )
        }

        // Settings Dialog
        if (settings) {
            var url by remember { mutableStateOf(base) }
            AlertDialog(
                onDismissRequest = { settings = false },
                containerColor = OledElevated,
                title = { Text("Connection Settings", color = PlatinumWhite, fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text("Server base URL", color = MutedGray, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            singleLine = true,
                            placeholder = { Text("https://your-tunnel.trycloudflare.com", color = MutedGray) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = PlatinumWhite,
                                unfocusedTextColor = SilverText,
                                focusedBorderColor = PlatinumWhite,
                                unfocusedBorderColor = OledCardBorder
                            )
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("Members are read-only. Admin uploads are managed at /panel in a browser.", color = MutedGray, fontSize = 11.sp)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        base = url.trim().trimEnd('/')
                        prefs.edit().putString("server_url", base).apply()
                        settings = false
                    }) {
                        Text("SAVE", color = PlatinumWhite, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { settings = false }) {
                        Text("CLOSE", color = MutedGray)
                    }
                }
            )
        }
    }
}

@Composable
fun FilterChipItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) OledElevated else OledPanel,
        border = BorderStroke(1.dp, if (selected) MetallicHighlight else OledCardBorder),
        modifier = Modifier.height(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(
                label,
                color = if (selected) PlatinumWhite else MutedGray,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

@Composable
fun PostCardItem(
    post: Post,
    onPhotoClick: (String) -> Unit,
    onVideoClick: (String) -> Unit
) {
    val ctx = LocalContext.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = OledPanel,
        border = BorderStroke(1.dp, OledCardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            if (post.title.isNotBlank()) {
                Text(post.title, color = PlatinumWhite, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
            }
            if (post.body.isNotBlank()) {
                Text(post.body, color = SilverText, fontSize = 13.5.sp, modifier = Modifier.padding(top = 6.dp))
            }

            if (post.media != null) {
                Spacer(Modifier.height(10.dp))
                if (post.kind == "image") {
                    // Photo Card
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(OledBlack)
                            .border(1.dp, OledCardBorder, RoundedCornerShape(14.dp))
                            .clickable { onPhotoClick(post.media) }
                    ) {
                        AsyncImage(
                            model = post.media,
                            contentDescription = post.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 340.dp)
                        )
                        // Metallic Badge Overlay
                        Surface(
                            color = OledBlack.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.8.dp, MetallicHighlight),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.ZoomIn, contentDescription = null, tint = PlatinumWhite, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Full Photo Review", color = PlatinumWhite, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else if (post.kind == "video") {
                    // Video Card
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(OledBlack)
                            .border(1.dp, OledCardBorder, RoundedCornerShape(14.dp))
                            .clickable { onVideoClick(post.media) }
                    ) {
                        val videoRequest = remember(post.media) {
                            ImageRequest.Builder(ctx)
                                .data(post.media)
                                .decoderFactory(VideoFrameDecoder.Factory())
                                .crossfade(true)
                                .build()
                        }
                        AsyncImage(
                            model = videoRequest,
                            contentDescription = "Video Thumbnail",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(210.dp)
                        )
                        // Dark Overlay & Silver Play Button
                        Box(
                            Modifier
                                .matchParentSize()
                                .background(Color.Black.copy(alpha = 0.4f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = OledElevated,
                                border = BorderStroke(1.dp, PlatinumWhite),
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play Video", tint = PlatinumWhite, modifier = Modifier.size(32.dp))
                                }
                            }
                        }
                        // Video Metallic Badge
                        Surface(
                            color = OledBlack.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.8.dp, MetallicHighlight),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Movie, contentDescription = null, tint = PlatinumWhite, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("In-App Video Review", color = PlatinumWhite, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Secondary external player option button
                    Surface(
                        onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(post.media)))
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = OledElevated,
                        border = BorderStroke(0.8.dp, OledCardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = MutedGray, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open in External Player", color = MutedGray, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(post.date.take(16).replace("T", " "), color = MutedGray, fontSize = 10.sp)
        }
    }
}

/**
 * Interactive Full Screen Photo Review Dialog
 */
@Composable
fun PhotoViewerDialog(url: String, title: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(OledBlack)
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            if (scale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1f) {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offsetX,
                            translationY = offsetY
                        )
                )
            }

            // Top Control Bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .background(Brush.verticalGradient(listOf(OledBlack.copy(alpha = 0.9f), Color.Transparent)))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = PlatinumWhite)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    color = PlatinumWhite,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }) {
                    Icon(Icons.Default.Download, contentDescription = "Open / Download", tint = SilverText)
                }
            }

            // Bottom Tip
            Surface(
                color = OledElevated.copy(alpha = 0.85f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.8.dp, OledCardBorder),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
            ) {
                Text(
                    "Pinch to zoom • Double tap to reset",
                    color = MutedGray,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/**
 * In-App Full Screen Video Review Player Dialog using Media3 ExoPlayer.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoViewerDialog(url: String, title: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var exoPlayer by remember { mutableStateOf<ExoPlayer?>(null) }

    DisposableEffect(url) {
        val player = ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
        exoPlayer = player
        onDispose {
            player.release()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(OledBlack)
        ) {
            AndroidView(
                factory = { context ->
                    PlayerView(context).apply {
                        useController = true
                        setShowNextButton(false)
                        setShowPreviousButton(false)
                        player = exoPlayer
                    }
                },
                update = { view ->
                    view.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize()
            )

            // Top Control Overlay
            Row(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .background(Brush.verticalGradient(listOf(OledBlack.copy(alpha = 0.9f), Color.Transparent)))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close Player", tint = PlatinumWhite)
                }
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        color = PlatinumWhite,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("Cinematic Video Review", color = SilverText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open External Player", tint = SilverText)
                }
            }
        }
    }
}
