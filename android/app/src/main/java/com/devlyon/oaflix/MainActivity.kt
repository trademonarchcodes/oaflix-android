package com.devlyon.oaflix

import android.os.Bundle
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF080808)
private val Panel = Color(0xFF181818)
private val PanelSoft = Color(0xFF242424)
private val Accent = Color(0xFFE50914)
private val Cyan = Color(0xFFFF3B45)
private val Muted = Color(0xFF9CA7BB)
private val White = Color(0xFFF8F9FC)

data class Movie(
    val id: String, val title: String, val synopsis: String?, val poster: String?, val video: String?,
    val backdrop: String? = null, val genres: List<String> = emptyList(),
    val director: String? = null, val producer: String? = null,
    val runtimeMinutes: Int? = null, val contentRating: String? = null,
    val cast: List<String> = emptyList(), val featured: Boolean = false, val videoPath: String? = null, val trailer: String? = null
)

private val viewerTabs = listOf("Home", "Discover", "My List", "Downloads", "Profile")
private val tabMarks = mapOf("Home" to "⌂", "Discover" to "⌕", "My List" to "♡", "Downloads" to "↓", "Profile" to "◉")

class MainActivity : ComponentActivity() {
    private val api by lazy { OaflixApi(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var email by remember { mutableStateOf("") }
            var password by remember { mutableStateOf("") }
            var signedIn by remember { mutableStateOf(api.hasSession()) }
            var showLoginReveal by remember { mutableStateOf(false) }
            var creatingAccount by remember { mutableStateOf(false) }
            var busy by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf("") }
            var notice by remember { mutableStateOf("") }
            var movies by remember { mutableStateOf<List<Movie>>(emptyList()) }
            var likedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
            var viewedIds by remember { mutableStateOf<List<String>>(emptyList()) }
            var watchPositions by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
            var offlineEntries by remember { mutableStateOf<List<OfflineEntry>>(emptyList()) }
            var offlineUris by remember { mutableStateOf<Map<String, Uri>>(emptyMap()) }
            var featureMessage by remember { mutableStateOf("") }
            val offlineManager = remember { OfflineDownloadManager(this@MainActivity) }
            var selected by remember { mutableStateOf<Movie?>(null) }
            var playingTrailer by remember { mutableStateOf(false) }
            var query by remember { mutableStateOf("") }
            var selectedTab by remember { mutableStateOf("Home") }
            var updateMessage by remember { mutableStateOf("Check for the latest official OAFLIX release.") }
            var checkingUpdate by remember { mutableStateOf(false) }
            val updater = remember { UpdateManager(this@MainActivity) {
                updateMessage = it
                checkingUpdate = false
            } }
            DisposableEffect(Unit) { updater.register(); onDispose { updater.unregister() } }

            LaunchedEffect(showLoginReveal) {
                if (showLoginReveal) {
                    delay(3500)
                    showLoginReveal = false
                }
            }

            LaunchedEffect(selected?.id) {
                playingTrailer = false
                selected?.id?.let { id ->
                    withContext(Dispatchers.IO) { runCatching { api.recordMovieView(id) } }
                    viewedIds = listOf(id) + viewedIds.filterNot { it == id }
                }
            }

            LaunchedEffect(selectedTab) {
                if (selectedTab == "Downloads" && signedIn) {
                    while (true) {
                        offlineEntries = withContext(Dispatchers.IO) { offlineManager.list() }
                        offlineUris = offlineEntries.filter { it.status == "Ready" }
                            .mapNotNull { entry ->
                                withContext(Dispatchers.IO) { offlineManager.localUri(entry.movie.id) }
                                    ?.let { entry.movie.id to it }
                            }.toMap()
                        delay(2000)
                    }
                }
            }

            LaunchedEffect(signedIn) {
                if (signedIn) {
                    busy = true
                    try {
                        val loaded = withContext(Dispatchers.IO) {
                            Triple(api.movies(), api.likedMovieIds(), api.watchProgress())
                        }
                        movies = loaded.first
                        likedIds = loaded.second
                        watchPositions = loaded.third
                        viewedIds = withContext(Dispatchers.IO) { api.viewedMovieIds() }
                        offlineEntries = withContext(Dispatchers.IO) { offlineManager.list() }
                        offlineUris = offlineEntries.filter { it.status == "Ready" }
                            .mapNotNull { entry -> offlineManager.localUri(entry.movie.id)?.let { entry.movie.id to it } }.toMap()
                        error = ""
                    } catch (e: Exception) {
                        error = e.message ?: "Could not load your OAFLIX account."
                        if (!api.hasSession()) signedIn = false
                    }
                    busy = false
                } else {
                    selectedTab = "Home"
                }
            }

            val videoUrl = selected?.let { movie ->
                if (playingTrailer) movie.trailer else offlineUris[movie.id]?.toString() ?: movie.video
            }
            val player = remember(videoUrl) {
                if (videoUrl.isNullOrBlank()) null else ExoPlayer.Builder(this@MainActivity).build().apply {
                    setMediaItem(MediaItem.fromUri(videoUrl))
                    prepare()
                    playWhenReady = true
                }
            }
            LaunchedEffect(player, selected?.id, playingTrailer) {
                val id = selected?.id
                // Trailer playback must never seek to or overwrite the feature's resume position.
                if (!playingTrailer && player != null && id != null) {
                    val resumeAt = watchPositions[id] ?: 0L
                    if (resumeAt > 0L) player.seekTo(resumeAt)
                    while (player != null && id == selected?.id && !playingTrailer) {
                        delay(15_000)
                        if (player.isPlaying) {
                            val position = player.currentPosition
                            val duration = player.duration.coerceAtLeast(0L)
                            withContext(Dispatchers.IO) { runCatching { api.saveWatchProgress(id, position, duration) } }
                            watchPositions = if (duration > 0 && position >= duration - 30_000L)
                                watchPositions - id else watchPositions + (id to position)
                        }
                    }
                }
            }
            DisposableEffect(player, selected?.id, playingTrailer) {
                val activeId = selected?.id
                val isFeaturePlayback = !playingTrailer
                onDispose {
                    // Persist only feature-film progress, never trailer timestamps.
                    val position = if (isFeaturePlayback) player?.currentPosition ?: 0L else 0L
                    val duration = if (isFeaturePlayback) player?.duration?.coerceAtLeast(0L) ?: 0L else 0L
                    if (activeId != null && position > 0L) {
                        lifecycleScope.launch {
                            withContext(Dispatchers.IO) { runCatching { api.saveWatchProgress(activeId, position, duration) } }
                        }
                    }
                    player?.release()
                }
            }

            MaterialTheme(colorScheme = darkColorScheme(
                background = Ink, surface = Panel, surfaceVariant = PanelSoft,
                primary = Accent, secondary = Cyan,
                onBackground = White, onSurface = White
            )) {
                Surface(Modifier.fillMaxSize(), color = Ink) {
                    if (!signedIn) {
                        AuthScreen(
                            email = email, onEmail = { email = it },
                            password = password, onPassword = { password = it },
                            creatingAccount = creatingAccount,
                            onToggleMode = { creatingAccount = !creatingAccount; error = ""; notice = "" },
                            busy = busy, error = error, notice = notice,
                            onSubmit = {
                                busy = true; error = ""; notice = ""
                                lifecycleScope.launch {
                                    try {
                                        val result = withContext(Dispatchers.IO) {
                                            if (creatingAccount) api.signUp(email.trim(), password)
                                            else { api.signIn(email.trim(), password); "Welcome back to OAFLIX!" }
                                        }
                                        if (api.hasSession()) { showLoginReveal = true; signedIn = true } else notice = result
                                    } catch (e: Exception) {
                                        error = e.message ?: "Authentication failed."
                                    }
                                    busy = false
                                }
                            },
                            onForgotPassword = {
                                if (email.isBlank()) error = "Enter your email address first."
                                else {
                                    busy = true; error = ""; notice = ""
                                    lifecycleScope.launch {
                                        try {
                                            withContext(Dispatchers.IO) { api.requestPasswordReset(email.trim()) }
                                            notice = "Password reset email sent. Check your inbox."
                                        } catch (e: Exception) {
                                            error = e.message ?: "Could not send the reset email."
                                        }
                                        busy = false
                                    }
                                }
                            }
                        )
                    } else if (showLoginReveal) {
                        LoginRevealScreen()
                    } else if (selected != null) {
                        MovieDetail(
                            movie = selected!!, player = player,
                            isLiked = selected!!.id in likedIds,
                            downloadStatus = offlineEntries.firstOrNull { it.movie.id == selected!!.id }?.status,
                            message = featureMessage,
                            onToggleLike = {
                                val target = selected!!
                                val next = target.id !in likedIds
                                lifecycleScope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { api.setMovieLiked(target.id, next) }
                                        likedIds = if (next) likedIds + target.id else likedIds - target.id
                                        featureMessage = if (next) "Added to My List." else "Removed from My List."
                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not update My List." }
                                }
                            },
                            onPlayTrailer = { playingTrailer = true },
                            onDownload = {
                                val target = selected!!
                                lifecycleScope.launch {
                                    try {
                                        val url = withContext(Dispatchers.IO) { api.offlineVideoUrl(target) }
                                        featureMessage = withContext(Dispatchers.IO) { offlineManager.enqueue(target, url) }
                                        offlineEntries = withContext(Dispatchers.IO) { offlineManager.list() }
                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not start download." }
                                }
                            },
                            onBack = { selected = null; playingTrailer = false }
                        )
                    } else {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val wide = maxWidth >= 700.dp
                            Row(Modifier.fillMaxSize()) {
                                if (wide) Sidebar(selectedTab) { selectedTab = it }
                                Column(Modifier.weight(1f).fillMaxHeight()) {
                                    AppHeader(
                                        onUpdates = { selectedTab = "App Updates" },
                                        onSignOut = { api.signOut(); signedIn = false; selected = null }
                                    )
                                    Box(Modifier.weight(1f).fillMaxWidth()) {
                                    when (selectedTab) {
                                        "Home" -> HomeScreen(
                                            movies, movies.filter { it.id in watchPositions.keys }, watchPositions,
                                            movies.filter { it.id in likedIds }, busy, error, { selected = it }, { selectedTab = "Discover" }
                                        )
                                        "Discover" -> DiscoverScreen(movies, query, { query = it }, { selected = it }, {
                                             lifecycleScope.launch {
                                                 busy = true
                                                 try { movies = withContext(Dispatchers.IO) { api.movies() }; error = "" }
                                                 catch (e: Exception) { error = e.message ?: "Could not refresh the catalogue." }
                                                 busy = false
                                             }
                                         }, busy)
                                        "My List" -> MovieCollectionScreen(
                                            "My List", movies.filter { it.id in likedIds },
                                            { selected = it }, emptyText = "Save a film with the ♡ button and it will appear here."
                                        )
                                        "Downloads" -> DownloadsScreen(
                                            offlineEntries,
                                            onPlay = { entry ->
                                                lifecycleScope.launch {
                                                    val uri = withContext(Dispatchers.IO) { offlineManager.localUri(entry.movie.id) }
                                                    if (uri != null) {
                                                        offlineUris = offlineUris + (entry.movie.id to uri)
                                                        selected = entry.movie
                                                    }
                                                }
                                            },
                                            onRemove = { id ->
                                                lifecycleScope.launch {
                                                    withContext(Dispatchers.IO) { offlineManager.remove(id) }
                                                    offlineEntries = withContext(Dispatchers.IO) { offlineManager.list() }
                                                    offlineUris = offlineUris - id
                                                }
                                            },
                                            onRefresh = {
                                                lifecycleScope.launch {
                                                    offlineEntries = withContext(Dispatchers.IO) { offlineManager.list() }
                                                }
                                            }
                                        )
                                        "Profile" -> ProfileScreen(
                                            { selectedTab = "App Updates" },
                                            { selectedTab = "History" },
                                            { api.signOut(); signedIn = false }
                                        )
                                        "History" -> MovieCollectionScreen(
                                            "Watch history",
                                            viewedIds.mapNotNull { id -> movies.firstOrNull { it.id == id } },
                                            { selected = it },
                                            emptyText = "Movies you open will appear here."
                                        )
                                        "App Updates" -> UpdatesScreen(updateMessage, checkingUpdate, {
                                            checkingUpdate = true
                                            updateMessage = "Checking the official OAFLIX release…"
                                            updater.checkAndDownload()
                                        })
                                        else -> HomeScreen(movies, movies.filter { it.id in watchPositions.keys }, watchPositions, movies.filter { it.id in likedIds }, busy, error, { selected = it }, { selectedTab = "Discover" })
                                    }
                                    }
                                    if (!wide) {
                                        NavigationBar(
                                            modifier = Modifier.fillMaxWidth(),
                                            containerColor = Color(0xFF111111),
                                            contentColor = White,
                                            tonalElevation = 18.dp
                                        ) {
                                            viewerTabs.forEach { tab ->
                                                val active = selectedTab == tab
                                                NavigationBarItem(
                                                    selected = active,
                                                    onClick = { selectedTab = tab },
                                                    icon = {
                                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                            Text(tabMarks[tab] ?: "•", fontSize = if (active) 23.sp else 21.sp,
                                                                color = if (active) Cyan else Muted)
                                                            if (active) Box(Modifier.padding(top = 2.dp).width(17.dp).height(2.dp)
                                                                .clip(RoundedCornerShape(2.dp)).background(Accent))
                                                        }
                                                    },
                                                    label = { Text(tab, fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium) },
                                                    alwaysShowLabel = true,
                                                    colors = NavigationBarItemDefaults.colors(
                                                        selectedIconColor = Cyan,
                                                        selectedTextColor = White,
                                                        indicatorColor = Accent.copy(alpha = 0.14f),
                                                        unselectedIconColor = Muted,
                                                        unselectedTextColor = Muted
                                                    )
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
    }
}

@Composable
private fun AuthScreen(
    email: String, onEmail: (String) -> Unit, password: String, onPassword: (String) -> Unit,
    creatingAccount: Boolean, onToggleMode: () -> Unit, busy: Boolean, error: String, notice: String,
    onSubmit: () -> Unit, onForgotPassword: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1B090A), Ink)))) {
        Column(Modifier.fillMaxWidth().widthIn(max = 440.dp).align(Alignment.Center).padding(horizontal = 28.dp), verticalArrangement = Arrangement.Center) {
            androidx.compose.foundation.Image(painterResource(R.drawable.oaflix_logo), "OAFLIX", Modifier.height(86.dp).width(220.dp))
            Text("YOUR NEXT OBSESSION STARTS HERE", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(34.dp))
            Text(if (creatingAccount) "Enter a new world." else "Welcome back.", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = White)
            Text(if (creatingAccount) "Create your free OAFLIX account." else "Your next obsession is waiting.", color = Muted, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(email, onEmail, label = { Text("Email address") }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(14.dp))
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(password, onPassword, label = { Text("Password") }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(14.dp))
            if (error.isNotBlank()) Text(error, color = Color(0xFFFF8296), modifier = Modifier.padding(top = 12.dp))
            if (notice.isNotBlank()) Text(notice, color = Color(0xFF8BE0B2), modifier = Modifier.padding(top = 12.dp))
            Spacer(Modifier.height(18.dp))
            Button(onClick = onSubmit, enabled = !busy && email.isNotBlank() && password.length >= if (creatingAccount) 8 else 6, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                Text(if (busy) "PLEASE WAIT…" else if (creatingAccount) "CREATE FREE ACCOUNT" else "SIGN IN", fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
            if (!creatingAccount) TextButton(onClick = onForgotPassword, enabled = !busy, modifier = Modifier.align(Alignment.End)) { Text("Forgot password?", color = Muted) }
            TextButton(onClick = onToggleMode, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(if (creatingAccount) "Already a member? Sign in" else "New to OAFLIX? Create account", color = White) }
            Text("Free to watch. No subscriptions.", color = Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
        }
    }
}

@Composable
private fun AppHeader(onUpdates: () -> Unit, onSignOut: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Ink).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Image(painterResource(R.drawable.ic_launcher_foreground), "OAFLIX", Modifier.size(38.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("OAFLIX", fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
            Text("A NEW WORLD AWAITS", color = Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
        }
        Text("UPDATES", color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(PanelSoft).clickable(onClick = onUpdates).padding(horizontal = 13.dp, vertical = 10.dp))
        Spacer(Modifier.width(8.dp))
        Text("SIGN OUT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onSignOut).padding(8.dp))
    }
}

@Composable
private fun Sidebar(selected: String, onSelect: (String) -> Unit) {
    Column(Modifier.width(224.dp).fillMaxHeight().background(Panel).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 14.dp)) {
            androidx.compose.foundation.Image(painterResource(R.drawable.ic_launcher_foreground), "OAFLIX", Modifier.size(38.dp))
            Spacer(Modifier.width(9.dp))
            Text("OAFLIX", fontSize = 23.sp, fontWeight = FontWeight.Black)
        }
        Text("YOUR ENTERTAINMENT UNIVERSE", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp, modifier = Modifier.padding(bottom = 24.dp))
        val tabs = viewerTabs + listOf("App Updates")
        tabs.forEach { tab ->
            val active = selected == tab
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (active) Accent.copy(alpha = 0.15f) else Color.Transparent).clickable { onSelect(tab) }.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tabMarks[tab] ?: "↻", color = if (active) Accent else Muted, fontSize = 19.sp)
                Spacer(Modifier.width(12.dp))
                Text(tab, color = if (active) White else Muted, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
            }
            Spacer(Modifier.height(5.dp))
        }
        Spacer(Modifier.weight(1f))
        Text("Developed by DEVLYON", color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun HomeScreen(
    movies: List<Movie>, continueWatching: List<Movie>, positions: Map<String, Long>,
    likedMovies: List<Movie>, busy: Boolean, error: String, onMovie: (Movie) -> Unit, onDiscover: () -> Unit
) {
    val hero = movies.firstOrNull { it.featured } ?: movies.firstOrNull()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 12.dp)) {
                Text("YOUR NEXT OBSESSION STARTS HERE", color = Cyan, fontSize = 9.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.7.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("A NEW WORLD AWAITS.", fontSize = 25.sp, lineHeight = 30.sp,
                        fontWeight = FontWeight.Black, color = White, modifier = Modifier.weight(1f))
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Accent, strokeWidth = 2.dp)
                }
            }
        }
        if (hero != null) {
            item {
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(440.dp)
                        .clip(RoundedCornerShape(26.dp)).background(Panel)
                        .clickable { onMovie(hero) }
                ) {
                    AsyncImage(
                        model = hero.backdrop ?: hero.poster,
                        contentDescription = hero.title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color(0x33080A12), Ink.copy(alpha = 0.98f)),
                            startY = 180f)
                    ))
                    Column(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(22.dp)
                    ) {
                        Text("OAFLIX SPOTLIGHT", color = Cyan, fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                        Text(hero.title, color = White, fontSize = 30.sp, lineHeight = 35.sp,
                            fontWeight = FontWeight.Black, maxLines = 2,
                            modifier = Modifier.padding(top = 8.dp))
                        val details = listOfNotNull(hero.contentRating, hero.runtimeMinutes?.let { "$it MIN" },
                            hero.genres.takeIf { it.isNotEmpty() }?.take(2)?.joinToString("  •  "))
                        if (details.isNotEmpty()) Text(details.joinToString("   •   "), color = Color(0xFFD5DCEC),
                            fontSize = 10.sp, modifier = Modifier.padding(top = 7.dp))
                        if (!hero.synopsis.isNullOrBlank()) Text(hero.synopsis, color = Color(0xFFD5DCEC),
                            fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 9.dp))
                        Row(Modifier.fillMaxWidth().padding(top = 17.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { onMovie(hero) }, modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(13.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = White, contentColor = Ink)) {
                                Text("▶  WATCH NOW", fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                            }
                            OutlinedButton(onClick = { onMovie(hero) }, modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(13.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = White)) {
                                Text("MORE INFO", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        } else if (!busy) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 28.dp)
                    .clip(RoundedCornerShape(22.dp)).background(Panel).padding(22.dp)) {
                    Text("✦", color = Accent, fontSize = 30.sp)
                    Text(if (error.isNotBlank()) "Your library is taking a moment." else "A new world awaits.",
                        color = White, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp))
                    Text(if (error.isNotBlank()) error else "Your movie universe will appear here as titles are published.",
                        color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 7.dp))
                    Text("EXPLORE OAFLIX  →", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onDiscover).padding(top = 18.dp))
                }
            }
        }
        if (continueWatching.isNotEmpty()) {
            item { HomeSectionHeading("PICK UP WHERE YOU LEFT OFF", "Continue watching") }
            item { MovieRail(continueWatching, onMovie) }
        }
        // OaflixApi returns the catalogue newest-first (created_at DESC).
        val recentlyAdded = movies.filter { it.id != hero?.id }.take(12)
        if (recentlyAdded.isNotEmpty()) {
            item { HomeSectionHeading("FRESH TO OAFLIX", "Recently added") }
            item { MovieRail(recentlyAdded, onMovie) }
        }
        val featured = movies.filter { it.featured && it.id != hero?.id }
        if (featured.isNotEmpty()) {
            item { HomeSectionHeading("HANDPICKED FOR YOU", "Featured on OAFLIX") }
            item { MovieRail(featured, onMovie) }
        }
        val tasteSeeds = (likedMovies + continueWatching).distinctBy { it.id }
        val tasteGenres = tasteSeeds.flatMap { it.genres }.distinct()
        val recommendations = movies.filter { candidate ->
            candidate.id !in tasteSeeds.map { it.id }.toSet() &&
                tasteGenres.any { it in candidate.genres }
        }.take(12)
        if (recommendations.isNotEmpty()) {
            item { HomeSectionHeading("BASED ON WHAT YOU LOVE", "Recommended for you") }
            item { MovieRail(recommendations, onMovie) }
        }
        if (movies.isNotEmpty()) {
            item { HomeSectionHeading("THE OAFLIX COLLECTION", "Explore the library") }
            items(movies.filterNot { it.id == hero?.id }) { movie -> MovieRow(movie, onMovie) }
        }
        item {
            Text("YOUR ENTERTAINMENT UNIVERSE  •  DEVELOPED BY DEVLYON",
                color = Muted.copy(alpha = 0.65f), fontSize = 8.sp, letterSpacing = 1.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun HomeSectionHeading(kicker: String, title: String) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 23.dp, bottom = 12.dp)) {
        Text(kicker, color = Cyan, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        Text(title, color = White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(top = 3.dp))
    }
}
@Composable
private fun MovieRail(movies: List<Movie>, onMovie: (Movie) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        items(movies) { movie ->
            Column(Modifier.width(146.dp).clickable { onMovie(movie) }) {
                Box(Modifier.fillMaxWidth().height(205.dp).clip(RoundedCornerShape(15.dp)).background(Panel)) {
                    AsyncImage(model = movie.poster, contentDescription = movie.title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxWidth().height(64.dp).align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Ink.copy(alpha = 0.85f)))))
                    if (movie.featured) Text("OAFLIX PICK", color = White, fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp,
                        modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                            .clip(RoundedCornerShape(6.dp)).background(Accent.copy(alpha = 0.92f))
                            .padding(horizontal = 7.dp, vertical = 5.dp))
                }
                Text(movie.title, color = White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                    maxLines = 1, modifier = Modifier.padding(top = 8.dp))
                Text(movie.genres.take(2).joinToString("  •  ").ifBlank { "Discover on OAFLIX" },
                    color = Muted, fontSize = 9.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

@Composable
private fun MovieRow(movie: Movie, onMovie: (Movie) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
        .clip(RoundedCornerShape(16.dp)).background(Panel).clickable { onMovie(movie) }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(model = movie.poster, contentDescription = movie.title,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.size(82.dp, 116.dp).clip(RoundedCornerShape(11.dp)).background(PanelSoft))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(movie.title, color = White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2)
            val meta = listOfNotNull(movie.contentRating, movie.runtimeMinutes?.let { "$it min" },
                movie.genres.firstOrNull()).joinToString("  •  ")
            if (meta.isNotBlank()) Text(meta, color = Cyan, fontSize = 9.sp,
                modifier = Modifier.padding(top = 5.dp))
            Text(movie.synopsis ?: "Discover this title on OAFLIX.", color = Muted,
                maxLines = 2, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
            Text("EXPLORE TITLE  →", color = Accent, fontSize = 9.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 9.dp))
        }
    }
}

@Composable
private fun LoginRevealScreen() {
    Box(Modifier.fillMaxSize().background(
        Brush.radialGradient(listOf(Color(0xFF3A080D), Ink), radius = 900f)
    ), contentAlignment = Alignment.Center) {
        Text("✦       ·      ✧       ·       ✦", color = Cyan.copy(alpha = 0.82f),
            fontSize = 24.sp, modifier = Modifier.align(Alignment.Center).offset(y = (-76).dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.foundation.Image(painterResource(R.drawable.ic_launcher_foreground), "OAFLIX", Modifier.size(68.dp))
            Spacer(Modifier.height(10.dp))
            Text("OAFLIX", color = White, fontSize = 48.sp,
                fontWeight = FontWeight.Black, letterSpacing = 5.sp)
            Spacer(Modifier.height(12.dp))
            Text("YOUR NEXT OBSESSION STARTS HERE", color = Cyan,
                fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        }
        Text("A NEW WORLD AWAITS", color = Muted, fontSize = 9.sp,
            letterSpacing = 2.sp, modifier = Modifier.align(Alignment.Center).offset(y = 78.dp))
    }
}

@Composable
private fun DiscoverScreen(movies: List<Movie>, query: String, onQuery: (String) -> Unit, onMovie: (Movie) -> Unit, onRefresh: () -> Unit, refreshing: Boolean) {
    var genre by remember { mutableStateOf("All") }
    val genres = listOf("All") + movies.flatMap { it.genres }.distinct().sorted()
    val filtered = movies.filter { movie ->
        (genre == "All" || genre in movie.genres) &&
        (query.isBlank() || movie.title.contains(query, true) ||
            (movie.synopsis?.contains(query, true) == true) ||
            (movie.director?.contains(query, true) == true) ||
            movie.cast.any { it.contains(query, true) })
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Discover", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text("Find something extraordinary.", color = Muted, modifier = Modifier.padding(top = 4.dp))
            }
            TextButton(onClick = onRefresh, enabled = !refreshing) {
                Text(if (refreshing) "SYNCING…" else "REFRESH", color = Cyan, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(query, onQuery, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Search titles, cast or directors") }, shape = RoundedCornerShape(14.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
            items(genres) { item ->
                FilterChip(selected = genre == item, onClick = { genre = item }, label = { Text(item) })
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered) { MovieRow(it, onMovie) }
            if (filtered.isEmpty()) item {
                Text(if (movies.isEmpty()) "New discoveries will appear here as the library grows." else "No titles match this search yet.", color = Muted, modifier = Modifier.padding(16.dp))
            }
        }
    }
}@Composable
private fun MovieDetail(
    movie: Movie, player: ExoPlayer?, isLiked: Boolean, downloadStatus: String?, message: String,
    onToggleLike: () -> Unit, onPlayTrailer: () -> Unit, onDownload: () -> Unit, onBack: () -> Unit
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 28.dp)) {
        item {
            Text("←  BACK", color = Accent, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 18.dp, vertical = 14.dp))
        }
        item {
            AsyncImage(model = movie.backdrop ?: movie.poster, contentDescription = movie.title,
                modifier = Modifier.fillMaxWidth().height(190.dp).background(Panel))
        }
        item {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                Text(movie.title, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                val metadata = listOfNotNull(movie.contentRating, movie.runtimeMinutes?.let { "$it min" }, movie.genres.takeIf { it.isNotEmpty() }?.joinToString(" • "))
                if (metadata.isNotEmpty()) Text(metadata.joinToString("  •  "), color = Cyan, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
                Text(movie.synopsis ?: "Discover this title on OAFLIX.", color = Muted, modifier = Modifier.padding(top = 12.dp))
                if (!movie.director.isNullOrBlank()) Text("Director  ${movie.director}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                if (movie.cast.isNotEmpty()) Text("Starring  ${movie.cast.joinToString(", ")}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                if (!movie.trailer.isNullOrBlank()) {
                    OutlinedButton(onClick = onPlayTrailer, modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)) {
                        Text("▶  WATCH TRAILER", fontWeight = FontWeight.Bold)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onToggleLike, modifier = Modifier.weight(1f)) {
                        Text(if (isLiked) "♥  IN MY LIST" else "♡  MY LIST")
                    }
                    Button(onClick = onDownload, enabled = movie.video != null && downloadStatus == null, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                        Text(downloadStatus ?: "↓  DOWNLOAD")
                    }
                }
                if (message.isNotBlank()) Text(message, color = Cyan, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                if (player == null) Text("This title is not available to stream yet.", color = Muted, modifier = Modifier.padding(top = 18.dp))
                else {
                    AndroidView(factory = { context -> PlayerView(context).apply {
                        this.player = player
                        useController = true
                        controllerAutoShow = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    } }, modifier = Modifier.fillMaxWidth().height(235.dp).padding(top = 18.dp))
                }
            }
        }
    }
}@Composable
private fun EmptyFeatureScreen(title: String, description: String, mark: String) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(mark, color = Accent, fontSize = 54.sp)
        Text(title, fontSize = 23.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
        Text(description, color = Muted, modifier = Modifier.padding(top = 8.dp))
        Text("MORE FEATURES ARE COMING", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 22.dp))
    }
}

@Composable
private fun MovieCollectionScreen(title: String, movies: List<Movie>, onMovie: (Movie) -> Unit, emptyText: String) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp)) {
        item { Text(title, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold) }
        if (movies.isEmpty()) item { Text(emptyText, color = Muted, modifier = Modifier.padding(top = 16.dp)) }
        items(movies) { MovieRow(it, onMovie) }
    }
}

@Composable
private fun DownloadsScreen(
    entries: List<OfflineEntry>, onPlay: (OfflineEntry) -> Unit,
    onRemove: (String) -> Unit, onRefresh: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Downloads", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text("Available offline for seven days after completion.", color = Muted, fontSize = 11.sp)
            }
            TextButton(onClick = onRefresh) { Text("REFRESH", color = Cyan) }
        }
        if (entries.isEmpty()) Text("Your offline library is empty. Open a movie and tap Download to save it on this device.", color = Muted, modifier = Modifier.padding(top = 22.dp))
        LazyColumn(contentPadding = PaddingValues(top = 14.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(entries) { entry ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = entry.movie.poster, contentDescription = entry.movie.title, modifier = Modifier.size(58.dp, 82.dp).clip(RoundedCornerShape(8.dp)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.movie.title, fontWeight = FontWeight.Bold, maxLines = 2)
                        Text(if (entry.status == "Ready") "READY • EXPIRES IN 7 DAYS" else "${entry.status} • ${entry.progress}%", color = Cyan, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp))
                        if (entry.status != "Ready") LinearProgressIndicator(progress = { entry.progress / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), color = Accent)
                        else TextButton(onClick = { onPlay(entry) }) { Text("PLAY OFFLINE") }
                    }
                    TextButton(onClick = { onRemove(entry.movie.id) }) { Text("REMOVE", color = Muted) }
                }
            }
        }
    }
}

@Composable
private fun ProfileScreen(onUpdates: () -> Unit, onHistory: () -> Unit, onSignOut: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Your account", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("Manage your OAFLIX experience.", color = Muted, modifier = Modifier.padding(top = 5.dp, bottom = 20.dp))
        ProfileAction("Watch history", "Find movies you have recently opened", "◷", onHistory)
        ProfileAction("App Updates", "Check for the latest OAFLIX version", "↻", onUpdates)
        ProfileAction("Sign out", "Sign out of this device", "⇥", onSignOut)
    }
}

@Composable
private fun ProfileAction(title: String, description: String, mark: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp)).background(Panel).clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(mark, color = Accent, fontSize = 23.sp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.Bold); Text(description, color = Muted, fontSize = 11.sp) }
        Text("›", color = Muted, fontSize = 24.sp)
    }
}

@Composable
private fun UpdatesScreen(message: String, checking: Boolean, onCheck: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(22.dp)) {
        Text("App Updates", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("Stay up to date with the latest OAFLIX experience.", color = Muted, modifier = Modifier.padding(top = 5.dp, bottom = 24.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(20.dp)) {
            Text("OAFLIX", fontSize = 25.sp, fontWeight = FontWeight.Black)
            Text("INSTALLED VERSION  ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp, modifier = Modifier.padding(top = 5.dp))
            Spacer(Modifier.height(20.dp))
            Text("One tap. That's all.", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("We'll check the official release, download an available update and open Android's secure installer.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(20.dp))
            Button(onClick = onCheck, enabled = !checking, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text(if (checking) "CHECKING OAFLIX…" else "CHECK FOR UPDATES", fontWeight = FontWeight.Bold) }
            if (checking) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp), color = Accent)
            Text(message, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp))
        }
        Text("Updates are downloaded from the official OAFLIX Android release channel and must pass Android signature verification before installation.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 18.dp))
    }
}

