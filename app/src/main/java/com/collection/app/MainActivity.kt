package com.collection.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

// --- Ultra-Premium OLED & Luxury Metallic Palette ---
private val OledBlack = Color(0xFF050505)
private val GraphitePanel = Color(0xFF171717)
private val GraphiteElevated = Color(0xFF1E1E22)
private val MetallicSilver = Color(0xFFC0C0C0)
private val TitaniumGray = Color(0xFF8E8E93)
private val SubtleBorder = Color(0xFF2C2C30)
private val PlatinumWhite = Color(0xFFF2F2F7)
private val DeepGrayText = Color(0xFF636366)
private val SilverText = Color(0xFFD1D1D6)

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
    val mediaUrls: List<String>,
    val date: String
)

enum class MediaFilter { ALL, PHOTOS, VIDEOS }
enum class AppState { SPLASH, LOADING, MAIN }

fun isVideoUrl(url: String): Boolean {
    return url.endsWith(".mp4", ignoreCase = true) ||
            url.endsWith(".webm", ignoreCase = true) ||
            url.endsWith(".mov", ignoreCase = true)
}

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
    val savedServerUrlStr = if (savedServerUrl.isNullOrBlank()) "https://rarecoll-1.onrender.com" else savedServerUrl
    var base by remember { mutableStateOf(savedServerUrlStr) }
    var settings by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Shelf?>(null) }
    var posts by remember { mutableStateOf<List<Post>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var mediaFilter by remember { mutableStateOf(MediaFilter.ALL) }

    // Cinematic Intro & Loading States
    var appState by remember { mutableStateOf(AppState.SPLASH) }
    var loadingProgress by remember { mutableFloatStateOf(0f) }
    var loadingTextIndex by remember { mutableIntStateOf(0) }

    val loadingTexts = listOf(
        "INITIALIZING EXPERIENCE",
        "PREPARING YOUR COLLECTION",
        "CRAFTING SOMETHING RARE",
        "ALMOST READY"
    )

    // Run Cinematic Intro & Loading Sequence once on startup
    LaunchedEffect(Unit) {
        delay(1500)
        appState = AppState.LOADING

        val steps = 40
        for (i in 1..steps) {
            delay(35)
            loadingProgress = i / steps.toFloat()
            if (i == 11) loadingTextIndex = 1
            if (i == 24) loadingTextIndex = 2
            if (i == 33) loadingTextIndex = 3
        }
        delay(250)
        appState = AppState.MAIN
    }

    // Media Review & Comments Dialog States
    var previewPhotoUrl by remember { mutableStateOf<String?>(null) }
    var previewPhotoTitle by remember { mutableStateOf("") }
    var previewVideoUrl by remember { mutableStateOf<String?>(null) }
    var previewVideoTitle by remember { mutableStateOf("") }
    var activeCommentsPostId by remember { mutableStateOf<String?>(null) }

    val shelves = remember {
        listOf(
            Shelf("rare", "Rare Collection", "Curated photos, videos and posts", "✦", MetallicSilver),
            Shelf("gang", "Gang", "Photos, videos and written posts", "◈", PlatinumWhite),
            Shelf("night", "ညဉ့်ငှက်နဲ့လူပျို", "Photos, videos and written posts", "☾", TitaniumGray)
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
                        val jsonUrls = o.optJSONArray("media_urls")
                        val urls = buildList {
                            if (jsonUrls != null) {
                                for (j in 0 until jsonUrls.length()) {
                                    val rel = jsonUrls.getString(j)
                                    add(if (rel.startsWith("http")) rel else base.trimEnd('/') + rel)
                                }
                            } else if (!o.isNull("media_url")) {
                                val rel = o.getString("media_url")
                                add(if (rel.startsWith("http")) rel else base.trimEnd('/') + rel)
                            }
                        }
                        add(
                            Post(
                                id = o.optString("id"),
                                title = o.optString("title"),
                                body = o.optString("body"),
                                kind = o.optString("media_type"),
                                media = urls.firstOrNull(),
                                mediaUrls = urls,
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
            MediaFilter.PHOTOS -> posts.filter { p -> p.mediaUrls.any { !isVideoUrl(it) } || p.kind == "image" }
            MediaFilter.VIDEOS -> posts.filter { p -> p.mediaUrls.any { isVideoUrl(it) } || p.kind == "video" }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = OledBlack,
            surface = GraphitePanel,
            primary = MetallicSilver,
            secondary = TitaniumGray
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = OledBlack) {
            Crossfade(targetState = appState, animationSpec = tween(700)) { state ->
                when (state) {
                    AppState.SPLASH -> CinematicIntroScreen()
                    AppState.LOADING -> CinematicLoadingScreen(progress = loadingProgress, statusText = loadingTexts[loadingTextIndex])
                    AppState.MAIN -> {
                        if (selected == null) {
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .background(Brush.verticalGradient(listOf(GraphitePanel, OledBlack, OledBlack)))
                                    .statusBarsPadding()
                                    .padding(horizontal = 24.dp)
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = 22.dp, bottom = 30.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "RARE COLLECTION",
                                            color = PlatinumWhite,
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.Black,
                                            letterSpacing = 3.5.sp
                                        )
                                        Text(
                                            "NOTHING ORDINARY. ONLY RARE.",
                                            color = TitaniumGray,
                                            fontSize = 8.5.sp,
                                            letterSpacing = 2.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    IconButton(onClick = { settings = true }) {
                                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = MetallicSilver)
                                    }
                                }

                                Text("EXPLORE", color = MetallicSilver, fontSize = 9.5.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "Choose your collection",
                                    color = PlatinumWhite,
                                    fontSize = 25.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 22.dp)
                                )

                                shelves.forEach { s ->
                                    Surface(
                                        onClick = { selected = s },
                                        shape = RoundedCornerShape(22.dp),
                                        color = GraphitePanel,
                                        border = BorderStroke(1.dp, Brush.linearGradient(listOf(SubtleBorder, OledBlack))),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(112.dp)
                                    ) {
                                        Row(
                                            Modifier.padding(18.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(56.dp)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(GraphiteElevated)
                                                    .border(1.dp, SubtleBorder, RoundedCornerShape(18.dp)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(s.symbol, color = MetallicSilver, fontSize = 28.sp)
                                            }
                                            Spacer(Modifier.width(16.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(s.title, color = PlatinumWhite, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                                Spacer(Modifier.height(4.dp))
                                                Text(s.sub, color = TitaniumGray, fontSize = 11.sp)
                                            }
                                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MetallicSilver)
                                        }
                                    }
                                    Spacer(Modifier.height(14.dp))
                                }

                                Spacer(Modifier.weight(1f))
                                Text(
                                    "LUXURY EDITION • MEMBER COMMENTS ENABLED",
                                    color = DeepGrayText,
                                    fontSize = 8.5.sp,
                                    letterSpacing = 2.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .padding(bottom = 24.dp)
                                )
                            }
                        } else {
                            val s = selected!!
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .background(OledBlack)
                                    .statusBarsPadding()
                                    .padding(horizontal = 18.dp)
                            ) {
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
                                        Text("COLLECTION FEED", color = TitaniumGray, fontSize = 9.sp, letterSpacing = 2.sp)
                                    }
                                    IconButton(onClick = { settings = true }) {
                                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = MetallicSilver)
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = GraphitePanel,
                                    border = BorderStroke(1.dp, SubtleBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(s.symbol, color = MetallicSilver, fontSize = 28.sp)
                                        Spacer(Modifier.width(14.dp))
                                        Column {
                                            Text("Latest updates", color = PlatinumWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                            Text("Posts published by admins", color = TitaniumGray, fontSize = 11.sp)
                                        }
                                    }
                                }

                                Spacer(Modifier.height(14.dp))

                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    FilterChipItem("All (${posts.size})", mediaFilter == MediaFilter.ALL) { mediaFilter = MediaFilter.ALL }
                                    FilterChipItem("Photos (${posts.count { p -> p.mediaUrls.any { !isVideoUrl(it) } || p.kind == "image" }})", mediaFilter == MediaFilter.PHOTOS) { mediaFilter = MediaFilter.PHOTOS }
                                    FilterChipItem("Videos (${posts.count { p -> p.mediaUrls.any { isVideoUrl(it) } || p.kind == "video" }})", mediaFilter == MediaFilter.VIDEOS) { mediaFilter = MediaFilter.VIDEOS }
                                }

                                if (filteredPosts.isEmpty()) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            if (busy) {
                                                CircularProgressIndicator(color = MetallicSilver, modifier = Modifier.size(32.dp))
                                            } else {
                                                Icon(Icons.Default.Collections, contentDescription = null, tint = TitaniumGray, modifier = Modifier.size(42.dp))
                                            }
                                            Spacer(Modifier.height(12.dp))
                                            Text(
                                                if (message.isNotBlank()) message else "No content matches this filter.",
                                                color = PlatinumWhite,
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
                                                },
                                                onCommentClick = {
                                                    activeCommentsPostId = p.id
                                                }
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

        if (previewPhotoUrl != null) {
            PhotoViewerDialog(
                url = previewPhotoUrl!!,
                title = previewPhotoTitle,
                onDismiss = { previewPhotoUrl = null }
            )
        }

        if (previewVideoUrl != null) {
            VideoViewerDialog(
                url = previewVideoUrl!!,
                title = previewVideoTitle,
                onDismiss = { previewVideoUrl = null }
            )
        }

        if (activeCommentsPostId != null) {
            CommentsDialog(
                postId = activeCommentsPostId!!,
                serverUrl = base,
                onDismiss = { activeCommentsPostId = null }
            )
        }

        if (settings) {
            var url by remember { mutableStateOf(base) }
            AlertDialog(
                onDismissRequest = { settings = false },
                containerColor = GraphiteElevated,
                title = { Text("Connection Settings", color = PlatinumWhite, fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text("Server base URL", color = TitaniumGray, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it },
                            singleLine = true,
                            placeholder = { Text("https://rarecoll-1.onrender.com", color = TitaniumGray) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = PlatinumWhite,
                                unfocusedTextColor = MetallicSilver,
                                focusedBorderColor = MetallicSilver,
                                unfocusedBorderColor = SubtleBorder
                            )
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("Members are read-only. Admin uploads are managed at /panel in a browser.", color = TitaniumGray, fontSize = 11.sp)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        base = url.trim().trimEnd('/')
                        prefs.edit().putString("server_url", base).apply()
                        settings = false
                    }) {
                        Text("SAVE", color = MetallicSilver, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { settings = false }) {
                        Text("CLOSE", color = TitaniumGray)
                    }
                }
            )
        }
    }
}

@Composable
fun CinematicIntroScreen() {
    Box(
        Modifier
            .fillMaxSize()
            .background(OledBlack),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp)
        ) {
            Box(
                Modifier
                    .size(160.dp)
                    .clip(CircleShape)
                    .background(GraphitePanel)
                    .border(1.5.dp, MetallicSilver, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher),
                    contentDescription = "Rare Collection Mascot",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(28.dp))

            Text(
                "RARE COLLECTION",
                color = PlatinumWhite,
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 4.sp,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(6.dp))

            Text(
                "NOTHING ORDINARY. ONLY RARE.",
                color = TitaniumGray,
                fontSize = 10.sp,
                letterSpacing = 3.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(48.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = GraphitePanel,
                border = BorderStroke(1.dp, SubtleBorder),
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "CRAFTED WITH PASSION",
                        color = TitaniumGray,
                        fontSize = 9.sp,
                        letterSpacing = 2.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Designed & Developed by",
                        color = PlatinumWhite,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "@Jgkiz",
                        color = MetallicSilver,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "TELEGRAM DEVELOPER",
                        color = DeepGrayText,
                        fontSize = 8.5.sp,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun CinematicLoadingScreen(progress: Float, statusText: String) {
    Box(
        Modifier
            .fillMaxSize()
            .background(OledBlack),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 36.dp)
        ) {
            Box(
                Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(GraphitePanel)
                    .border(1.dp, SubtleBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(24.dp))

            Text(
                "RARE COLLECTION",
                color = PlatinumWhite,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp
            )

            Spacer(Modifier.height(36.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(1.5.dp)),
                color = MetallicSilver,
                trackColor = GraphiteElevated,
            )

            Spacer(Modifier.height(18.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    statusText,
                    color = TitaniumGray,
                    fontSize = 10.sp,
                    letterSpacing = 2.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "${(progress * 100).toInt()}%",
                    color = PlatinumWhite,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}

@Composable
fun FilterChipItem(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) GraphiteElevated else GraphitePanel,
        border = BorderStroke(1.dp, if (selected) MetallicSilver else SubtleBorder),
        modifier = Modifier.height(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(
                label,
                color = if (selected) PlatinumWhite else TitaniumGray,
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
    onVideoClick: (String) -> Unit,
    onCommentClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = GraphitePanel,
        border = BorderStroke(1.dp, SubtleBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            if (post.title.isNotBlank()) {
                Text(post.title, color = PlatinumWhite, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
            }
            if (post.body.isNotBlank()) {
                Text(post.body, color = MetallicSilver, fontSize = 13.5.sp, modifier = Modifier.padding(top = 6.dp))
            }

            if (post.mediaUrls.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                TelegramMediaAlbumGrid(
                    mediaUrls = post.mediaUrls,
                    onPhotoClick = onPhotoClick,
                    onVideoClick = onVideoClick
                )
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = SubtleBorder.copy(alpha = 0.5f))
            Spacer(Modifier.height(4.dp))

            // Discussion & Comments Button
            Surface(
                onClick = onCommentClick,
                shape = RoundedCornerShape(10.dp),
                color = GraphiteElevated,
                border = BorderStroke(0.8.dp, SubtleBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.ChatBubbleOutline, contentDescription = null, tint = MetallicSilver, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Member Comments & Discussion", color = PlatinumWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(post.date.take(16).replace("T", " "), color = DeepGrayText, fontSize = 10.sp)
        }
    }
}

/**
 * Member Comments Dialog
 */
@Composable
fun CommentsDialog(postId: String, serverUrl: String, onDismiss: () -> Unit) {
    var comments by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var authorInput by remember { mutableStateOf("") }
    var bodyInput by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }

    suspend fun loadComments() {
        try {
            val u = serverUrl.trimEnd('/') + "/posts/$postId/comments"
            val jsonStr = withContext(Dispatchers.IO) {
                http.newCall(Request.Builder().url(u).build()).execute().use { r ->
                    if (r.isSuccessful) r.body?.string() ?: "{}" else "{}"
                }
            }
            val arr = JSONObject(jsonStr).optJSONArray("items")
            val list = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        add(arr.getJSONObject(i))
                    }
                }
            }
            comments = list
        } catch (e: Exception) {
            comments = emptyList()
        }
    }

    LaunchedEffect(postId) {
        loadComments()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.925f)
                .fillMaxHeight(0.8f)
                .clip(RoundedCornerShape(22.dp)),
            color = GraphitePanel,
            border = BorderStroke(1.dp, SubtleBorder)
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(20.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.ChatBubble, contentDescription = null, tint = MetallicSilver, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Member Comments", color = PlatinumWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = PlatinumWhite)
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = SubtleBorder)
                Spacer(Modifier.height(12.dp))

                if (comments.isEmpty()) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No comments yet. Be the first to share your thoughts!", color = TitaniumGray, fontSize = 13.sp, textAlign = TextAlign.Center)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(comments, key = { it.optString("id") }) { c ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = GraphiteElevated,
                                border = BorderStroke(0.8.dp, SubtleBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(c.optString("author").ifBlank { "Member" }, color = PlatinumWhite, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text(c.optString("created_at").take(16).replace("T", " "), color = DeepGrayText, fontSize = 10.sp)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(c.optString("body"), color = SilverText, fontSize = 13.5.sp)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = SubtleBorder)
                Spacer(Modifier.height(12.dp))

                Column(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = authorInput,
                        onValueChange = { authorInput = it },
                        singleLine = true,
                        placeholder = { Text("Your Name (optional)", color = TitaniumGray) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PlatinumWhite,
                            unfocusedTextColor = MetallicSilver,
                            focusedBorderColor = MetallicSilver,
                            unfocusedBorderColor = SubtleBorder
                        )
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = bodyInput,
                        onValueChange = { bodyInput = it },
                        placeholder = { Text("Write a comment...", color = TitaniumGray) },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PlatinumWhite,
                            unfocusedTextColor = MetallicSilver,
                            focusedBorderColor = MetallicSilver,
                            unfocusedBorderColor = SubtleBorder
                        )
                    )
                    if (errorMessage.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(errorMessage, color = Color(0xFFE57373), fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (bodyInput.isBlank()) {
                                errorMessage = "Comment cannot be empty"
                                return@Button
                            }
                            sending = true
                            errorMessage = ""
                            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                                try {
                                    val client = OkHttpClient()
                                    val formBody = okhttp3.FormBody.Builder()
                                        .add("author", authorInput.ifBlank { "Member" })
                                        .add("body", bodyInput)
                                        .build()
                                    val req = Request.Builder()
                                        .url(serverUrl.trimEnd('/') + "/posts/$postId/comments")
                                        .post(formBody)
                                        .build()
                                    client.newCall(req).execute().use { r ->
                                        if (r.isSuccessful) {
                                            withContext(Dispatchers.Main) {
                                                bodyInput = ""
                                                sending = false
                                                loadComments()
                                            }
                                        } else {
                                            withContext(Dispatchers.Main) {
                                                sending = false
                                                errorMessage = "Failed to post comment"
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    withContext(Dispatchers.Main) {
                                        sending = false
                                        errorMessage = e.message ?: "Connection error"
                                    }
                                }
                            }
                        },
                        enabled = !sending,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MetallicSilver, contentColor = OledBlack),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        if (sending) {
                            CircularProgressIndicator(color = OledBlack, modifier = Modifier.size(20.dp))
                        } else {
                            Text("POST COMMENT", fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Telegram-Style Media Album Grid
 */
@Composable
fun TelegramMediaAlbumGrid(
    mediaUrls: List<String>,
    onPhotoClick: (String) -> Unit,
    onVideoClick: (String) -> Unit
) {
    val size = mediaUrls.size
    when (size) {
        1 -> {
            Box(Modifier.fillMaxWidth().height(240.dp)) {
                SingleMediaCell(url = mediaUrls[0], onPhotoClick = onPhotoClick, onVideoClick = onVideoClick)
            }
        }
        2 -> {
            Row(Modifier.fillMaxWidth().height(180.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight()) { SingleMediaCell(mediaUrls[0], onPhotoClick, onVideoClick, isGrid = true) }
                Box(Modifier.weight(1f).fillMaxHeight()) { SingleMediaCell(mediaUrls[1], onPhotoClick, onVideoClick, isGrid = true) }
            }
        }
        3 -> {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(170.dp)) { SingleMediaCell(mediaUrls[0], onPhotoClick, onVideoClick, isGrid = true) }
                Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { SingleMediaCell(mediaUrls[1], onPhotoClick, onVideoClick, isGrid = true) }
                    Box(Modifier.weight(1f).fillMaxHeight()) { SingleMediaCell(mediaUrls[2], onPhotoClick, onVideoClick, isGrid = true) }
                }
            }
        }
        else -> {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth().height(130.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { SingleMediaCell(mediaUrls[0], onPhotoClick, onVideoClick, isGrid = true) }
                    Box(Modifier.weight(1f).fillMaxHeight()) { SingleMediaCell(mediaUrls[1], onPhotoClick, onVideoClick, isGrid = true) }
                }
                Row(Modifier.fillMaxWidth().height(130.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight()) { SingleMediaCell(mediaUrls[2], onPhotoClick, onVideoClick, isGrid = true) }
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        val extra = size - 3
                        SingleMediaCell(mediaUrls[3], onPhotoClick, onVideoClick, isGrid = true)
                        if (extra > 1) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .clickable {
                                        val url = mediaUrls[3]
                                        if (isVideoUrl(url)) {
                                            onVideoClick(url)
                                        } else {
                                            onPhotoClick(url)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "+$extra",
                                    color = PlatinumWhite,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SingleMediaCell(
    url: String,
    onPhotoClick: (String) -> Unit,
    onVideoClick: (String) -> Unit,
    isGrid: Boolean = false
) {
    val ctx = LocalContext.current
    val isVideo = isVideoUrl(url)

    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(if (isGrid) 10.dp else 14.dp))
            .background(OledBlack)
            .border(0.8.dp, SubtleBorder, RoundedCornerShape(if (isGrid) 10.dp else 14.dp))
            .clickable {
                if (isVideo) onVideoClick(url) else onPhotoClick(url)
            }
    ) {
        if (!isVideo) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val videoRequest = remember(url) {
                ImageRequest.Builder(ctx)
                    .data(url)
                    .decoderFactory(VideoFrameDecoder.Factory())
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = videoRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = 0.4f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = GraphiteElevated,
                    border = BorderStroke(1.dp, PlatinumWhite),
                    modifier = Modifier.size(if (isGrid) 34.dp else 48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = PlatinumWhite,
                            modifier = Modifier.size(if (isGrid) 18.dp else 28.dp)
                        )
                    }
                }
            }
        }
    }
}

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
                    Icon(Icons.Default.Download, contentDescription = "Open / Download", tint = MetallicSilver)
                }
            }

            Surface(
                color = GraphiteElevated.copy(alpha = 0.9f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(0.8.dp, SubtleBorder),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
            ) {
                Text(
                    "Pinch to zoom • Double tap to reset",
                    color = TitaniumGray,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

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
                    Text("Cinematic Video Review", color = MetallicSilver, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open External Player", tint = MetallicSilver)
                }
            }
        }
    }
}
