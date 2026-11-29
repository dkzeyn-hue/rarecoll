package com.collection.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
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
    val accent: Color,
    val isChat: Boolean = false,
    val allowMemberVideo: Boolean = false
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

data class ChatMessage(
    val id: String,
    val author: String,
    val body: String,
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
    val coroutineScope = rememberCoroutineScope()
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
    var searchQuery by remember { mutableStateOf("") }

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

    // Media Review Dialog States
    var previewPhotoUrl by remember { mutableStateOf<String?>(null) }
    var previewPhotoTitle by remember { mutableStateOf("") }
    var previewVideoUrl by remember { mutableStateOf<String?>(null) }
    var previewVideoTitle by remember { mutableStateOf("") }

    // Community Member Video Upload States
    var pendingVideoUri by remember { mutableStateOf<Uri?>(null) }
    var uploadDialogVisible by remember { mutableStateOf(false) }
    var memberVideoTitle by remember { mutableStateOf("") }
    var memberVideoBody by remember { mutableStateOf("") }
    var uploadingVideo by remember { mutableStateOf(false) }
    var uploadErrorMsg by remember { mutableStateOf("") }

    val videoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pendingVideoUri = uri
            uploadDialogVisible = true
        }
    }

    val shelves = remember {
        listOf(
            Shelf("rare", "Rare Collection", "Curated photos, videos and posts", "✦", MetallicSilver),
            Shelf("gang", "Gang", "Photos, videos and written posts", "◈", PlatinumWhite),
            Shelf("night", "ညဉ့်ငှက်နဲ့လူပျို", "Photos, videos and written posts", "☾", TitaniumGray),
            Shelf("htankyaml", "Htan Kya Ml", "Live member chat & discussion room", "💬", MetallicSilver, isChat = true),
            Shelf("community", "Community Lounge", "Post videos directly to community", "🌐", PlatinumWhite, allowMemberVideo = true)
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
                val qParam = if (searchQuery.isNotBlank()) "&q=" + URLEncoder.encode(searchQuery, "UTF-8") else ""
                val u = base.trimEnd('/') + "/posts?collection=" + URLEncoder.encode(id, "UTF-8") + qParam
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
            message = if (posts.isEmpty()) "No posts yet. Be the first to share!" else ""
        } catch (e: Exception) {
            posts = emptyList()
            message = e.message ?: "Unable to connect"
        } finally {
            busy = false
        }
    }

    LaunchedEffect(selected?.id, base, searchQuery) {
        val s = selected ?: return@LaunchedEffect
        if (!s.isChat) {
            refresh(s.id)
        }
    }

    LaunchedEffect(selected?.id, base) {
        val s = selected ?: return@LaunchedEffect
        if (!s.isChat) {
            while (true) {
                delay(15000)
                refresh(s.id)
            }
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
                                        .padding(top = 22.dp, bottom = 26.dp),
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

                                Text("EXPLORE CHANNELS", color = MetallicSilver, fontSize = 9.5.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "Choose your channel",
                                    color = PlatinumWhite,
                                    fontSize = 25.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 18.dp)
                                )

                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(bottom = 20.dp)
                                ) {
                                    items(shelves) { s ->
                                        Surface(
                                            onClick = { selected = s },
                                            shape = RoundedCornerShape(20.dp),
                                            color = GraphitePanel,
                                            border = BorderStroke(1.dp, Brush.linearGradient(listOf(SubtleBorder, OledBlack))),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(96.dp)
                                        ) {
                                            Row(
                                                Modifier.padding(16.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    Modifier
                                                        .size(48.dp)
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(GraphiteElevated)
                                                        .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(s.symbol, color = MetallicSilver, fontSize = 24.sp)
                                                }
                                                Spacer(Modifier.width(16.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text(s.title, color = PlatinumWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                                        if (s.isChat) {
                                                            Spacer(Modifier.width(8.dp))
                                                            Surface(
                                                                color = MetallicSilver.copy(alpha = 0.2f),
                                                                shape = RoundedCornerShape(6.dp)
                                                            ) {
                                                                Text("LIVE CHAT", color = MetallicSilver, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                                            }
                                                        } else if (s.allowMemberVideo) {
                                                            Spacer(Modifier.width(8.dp))
                                                            Surface(
                                                                color = PlatinumWhite.copy(alpha = 0.2f),
                                                                shape = RoundedCornerShape(6.dp)
                                                            ) {
                                                                Text("MEMBER VIDEO", color = PlatinumWhite, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                                            }
                                                        }
                                                    }
                                                    Spacer(Modifier.height(3.dp))
                                                    Text(s.sub, color = TitaniumGray, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MetallicSilver)
                                            }
                                        }
                                    }
                                }

                                Text(
                                    "COMMUNITY LOUNGE ALLOWS MEMBER VIDEO UPLOADS",
                                    color = DeepGrayText,
                                    fontSize = 8.5.sp,
                                    letterSpacing = 2.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .padding(bottom = 16.dp)
                                )
                            }
                        } else {
                            val s = selected!!
                            if (s.isChat) {
                                HtanKyaMlChatScreen(
                                    channelTitle = s.title,
                                    serverUrl = base,
                                    prefs = prefs,
                                    onBack = { selected = null },
                                    onOpenSettings = { settings = true }
                                )
                            } else {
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
                                            Text("CHANNEL FEED", color = TitaniumGray, fontSize = 9.sp, letterSpacing = 2.sp)
                                        }
                                        IconButton(onClick = {
                                            coroutineScope.launch {
                                                refresh(s.id)
                                            }
                                        }) {
                                            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = MetallicSilver)
                                        }
                                        IconButton(onClick = { settings = true }) {
                                            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = MetallicSilver)
                                        }
                                    }

                                    // Community Member Video Upload Action Card
                                    if (s.allowMemberVideo) {
                                        Surface(
                                            onClick = { videoPickerLauncher.launch("video/*") },
                                            shape = RoundedCornerShape(16.dp),
                                            color = GraphiteElevated,
                                            border = BorderStroke(1.dp, MetallicSilver),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 12.dp)
                                        ) {
                                            Row(
                                                Modifier.padding(16.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    Modifier
                                                        .size(42.dp)
                                                        .background(MetallicSilver.copy(alpha = 0.2f), CircleShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Default.VideoCall, contentDescription = null, tint = PlatinumWhite, modifier = Modifier.size(24.dp))
                                                }
                                                Spacer(Modifier.width(14.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text("Share Video in Community", color = PlatinumWhite, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                                    Text("Upload video directly from your device (Up to 500MB)", color = TitaniumGray, fontSize = 11.sp)
                                                }
                                                Icon(Icons.Default.AddCircle, contentDescription = null, tint = MetallicSilver)
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        placeholder = { Text("Search channel posts...", color = TitaniumGray) },
                                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TitaniumGray) },
                                        trailingIcon = {
                                            if (searchQuery.isNotBlank()) {
                                                IconButton(onClick = { searchQuery = "" }) {
                                                    Icon(Icons.Default.Clear, contentDescription = "Clear", tint = TitaniumGray)
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().height(52.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = PlatinumWhite,
                                            unfocusedTextColor = MetallicSilver,
                                            focusedBorderColor = MetallicSilver,
                                            unfocusedBorderColor = SubtleBorder,
                                            focusedContainerColor = GraphitePanel,
                                            unfocusedContainerColor = GraphitePanel
                                        )
                                    )

                                    Spacer(Modifier.height(12.dp))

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
                                                Text(if (s.allowMemberVideo) "Community shared videos" else "Posts published by admins", color = TitaniumGray, fontSize = 11.sp)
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
                                                    if (message.isNotBlank()) message else "No content matches your search.",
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

        // Member Video Upload Dialog
        if (uploadDialogVisible && pendingVideoUri != null) {
            AlertDialog(
                onDismissRequest = { if (!uploadingVideo) uploadDialogVisible = false },
                containerColor = GraphiteElevated,
                title = { Text("Share Video in Community", color = PlatinumWhite, fontWeight = FontWeight.Bold) },
                text = {
                    Column {
                        Text("Add a title and description for your community video:", color = TitaniumGray, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = memberVideoTitle,
                            onValueChange = { memberVideoTitle = it },
                            singleLine = true,
                            placeholder = { Text("Video title...", color = TitaniumGray) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = PlatinumWhite,
                                unfocusedTextColor = MetallicSilver,
                                focusedBorderColor = MetallicSilver,
                                unfocusedBorderColor = SubtleBorder
                            )
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = memberVideoBody,
                            onValueChange = { memberVideoBody = it },
                            placeholder = { Text("Write something about this video...", color = TitaniumGray) },
                            maxLines = 3,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = PlatinumWhite,
                                unfocusedTextColor = MetallicSilver,
                                focusedBorderColor = MetallicSilver,
                                unfocusedBorderColor = SubtleBorder
                            )
                        )
                        if (uploadErrorMsg.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(uploadErrorMsg, color = Color(0xFFE57373), fontSize = 12.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            uploadingVideo = true
                            uploadErrorMsg = ""
                            coroutineScope.launch(Dispatchers.IO) {
                                try {
                                    val uri = pendingVideoUri!!
                                    val inputStream = ctx.contentResolver.openInputStream(uri)
                                    val tempFile = File(ctx.cacheDir, "upload_${System.currentTimeMillis()}.mp4")
                                    val outputStream = FileOutputStream(tempFile)
                                    inputStream?.copyTo(outputStream)
                                    inputStream?.close()
                                    outputStream.close()

                                    val requestFile = tempFile.asRequestBody("video/mp4".toMediaTypeOrNull())
                                    val body = MultipartBody.Builder()
                                        .setType(MultipartBody.FORM)
                                        .addFormDataPart("collection_id", "community")
                                        .addFormDataPart("title", memberVideoTitle)
                                        .addFormDataPart("body", memberVideoBody)
                                        .addFormDataPart("upload", tempFile.name, requestFile)
                                        .build()

                                    val req = Request.Builder()
                                        .url(base.trimEnd('/') + "/community/posts")
                                        .post(body)
                                        .build()

                                    http.newCall(req).execute().use { r ->
                                        if (r.isSuccessful) {
                                            withContext(Dispatchers.Main) {
                                                uploadingVideo = false
                                                uploadDialogVisible = false
                                                pendingVideoUri = null
                                                memberVideoTitle = ""
                                                memberVideoBody = ""
                                                refresh("community")
                                            }
                                        } else {
                                            withContext(Dispatchers.Main) {
                                                uploadingVideo = false
                                                uploadErrorMsg = "Upload failed (${r.code})"
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    withContext(Dispatchers.Main) {
                                        uploadingVideo = false
                                        uploadErrorMsg = e.message ?: "Upload error"
                                    }
                                }
                            }
                        },
                        enabled = !uploadingVideo,
                        colors = ButtonDefaults.buttonColors(containerColor = MetallicSilver, contentColor = OledBlack)
                    ) {
                        if (uploadingVideo) {
                            CircularProgressIndicator(color = OledBlack, modifier = Modifier.size(20.dp))
                        } else {
                            Text("UPLOAD VIDEO", fontWeight = FontWeight.Bold)
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { if (!uploadingVideo) uploadDialogVisible = false },
                        colors = ButtonDefaults.textButtonColors(contentColor = TitaniumGray)
                    ) {
                        Text("CANCEL")
                    }
                }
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
                        Text("Community Lounge allows direct member video uploads.", color = TitaniumGray, fontSize = 11.sp)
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

/**
 * Htan Kya Ml Live Chat Room Screen (Members can chat and pick their name)
 */
@Composable
fun HtanKyaMlChatScreen(
    channelTitle: String,
    serverUrl: String,
    prefs: android.content.SharedPreferences,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var myName by remember { mutableStateOf(prefs.getString("chat_username", "") ?: "") }
    var namePrompt by remember { mutableStateOf(myName.isBlank()) }
    var tempName by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var inputMessage by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }

    suspend fun loadMessages() {
        try {
            val u = serverUrl.trimEnd('/') + "/channels/htankyaml/chat"
            val jsonStr = withContext(Dispatchers.IO) {
                http.newCall(Request.Builder().url(u).build()).execute().use { r ->
                    if (r.isSuccessful) r.body?.string() ?: "{}" else "{}"
                }
            }
            val arr = JSONObject(jsonStr).optJSONArray("items")
            val list = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            ChatMessage(
                                id = o.optString("id"),
                                author = o.optString("author"),
                                body = o.optString("body"),
                                date = o.optString("created_at")
                            )
                        )
                    }
                }
            }
            messages = list
        } catch (e: Exception) {
            // ignore
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            loadMessages()
            delay(3000)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(OledBlack)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PlatinumWhite)
            }
            Column(Modifier.weight(1f)) {
                Text(channelTitle, color = PlatinumWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(if (myName.isNotBlank()) "Chatting as: $myName" else "Pick a name to chat", color = MetallicSilver, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = { namePrompt = true }) {
                Icon(Icons.Default.Edit, contentDescription = "Change Name", tint = MetallicSilver)
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = MetallicSilver)
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = GraphitePanel,
            border = BorderStroke(1.dp, SubtleBorder),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Chat, contentDescription = null, tint = MetallicSilver, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Htan Kya Ml Live Chat", color = PlatinumWhite, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                    Text("Chatting is allowed only in this channel. Be respectful.", color = TitaniumGray, fontSize = 11.sp)
                }
            }
        }

        if (messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No chat messages yet. Say hello!", color = TitaniumGray, fontSize = 13.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 10.dp)
            ) {
                items(messages, key = { it.id }) { m ->
                    val isMe = m.author == myName
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isMe) GraphiteElevated else GraphitePanel,
                            border = BorderStroke(0.8.dp, if (isMe) MetallicSilver else SubtleBorder),
                            modifier = Modifier.widthIn(max = 280.dp)
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(
                                    m.author,
                                    color = if (isMe) MetallicSilver else PlatinumWhite,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(m.body, color = SilverText, fontSize = 13.5.sp)
                            }
                        }
                        Text(
                            m.date.take(16).replace("T", " "),
                            color = DeepGrayText,
                            fontSize = 8.5.sp,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = GraphitePanel,
            border = BorderStroke(1.dp, SubtleBorder),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp, top = 8.dp)
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputMessage,
                    onValueChange = { inputMessage = it },
                    placeholder = { Text(if (myName.isNotBlank()) "Type a message..." else "Pick a name first...", color = TitaniumGray) },
                    modifier = Modifier.weight(1f),
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = PlatinumWhite,
                        unfocusedTextColor = MetallicSilver,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent
                    )
                )
                IconButton(
                    onClick = {
                        if (myName.isBlank()) {
                            namePrompt = true
                            return@IconButton
                        }
                        if (inputMessage.isBlank()) return@IconButton
                        val textToSend = inputMessage
                        inputMessage = ""
                        sending = true
                        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                            try {
                                val client = OkHttpClient()
                                val formBody = okhttp3.FormBody.Builder()
                                    .add("author", myName)
                                    .add("body", textToSend)
                                    .build()
                                val req = Request.Builder()
                                    .url(serverUrl.trimEnd('/') + "/channels/htankyaml/chat")
                                    .post(formBody)
                                    .build()
                                client.newCall(req).execute().use { r ->
                                    if (r.isSuccessful) {
                                        loadMessages()
                                    }
                                }
                            } catch (e: Exception) {
                                // ignore
                            } finally {
                                sending = false
                            }
                        }
                    }
                ) {
                    if (sending) {
                        CircularProgressIndicator(color = MetallicSilver, modifier = Modifier.size(20.dp))
                    } else {
                        Icon(Icons.Default.Send, contentDescription = "Send", tint = MetallicSilver)
                    }
                }
            }
        }
    }

    if (namePrompt) {
        AlertDialog(
            onDismissRequest = { if (myName.isNotBlank()) namePrompt = false },
            containerColor = GraphiteElevated,
            title = { Text("Choose Your Chat Name", color = PlatinumWhite, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Enter a display name so others in Htan Kya Ml know who you are:", color = TitaniumGray, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = tempName,
                        onValueChange = { tempName = it },
                        singleLine = true,
                        placeholder = { Text("e.g. Mg Mg", color = TitaniumGray) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = PlatinumWhite,
                            unfocusedTextColor = MetallicSilver,
                            focusedBorderColor = MetallicSilver,
                            unfocusedBorderColor = SubtleBorder
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (tempName.isNotBlank()) {
                            myName = tempName.trim()
                            prefs.edit().putString("chat_username", myName).apply()
                            namePrompt = false
                        }
                    }
                ) {
                    Text("START CHATTING", color = MetallicSilver, fontWeight = FontWeight.Bold)
                }
            }
        )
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
    onVideoClick: (String) -> Unit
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

            Spacer(Modifier.height(8.dp))
            Text(post.date.take(16).replace("T", " "), color = DeepGrayText, fontSize = 10.sp)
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
