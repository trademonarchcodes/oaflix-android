package com.devlyon.oaflix

import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.toArgb
import android.os.Bundle
import android.content.pm.ActivityInfo
import android.app.PictureInPictureParams
import android.util.Rational
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.GestureDetector
import android.view.WindowManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.provider.Settings
import android.Manifest
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.NotificationCompat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Logout
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.media3.common.Player
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Ink = Color(0xFF080808)
private val Panel = Color(0xFF181818)
private val PanelSoft = Color(0xFF242424)
private val Accent = Color(0xFFE50914)
private val Cyan = Color(0xFFFF3B45)
private val Muted = Color(0xFF9CA7BB)
private val White = Color(0xFFF8F9FC)

data class ViewerNotification(
    val id: String,
    val title: String,
    val message: String,
    val createdAt: Long,
    val read: Boolean = false,
    val movieId: String? = null
)

private fun loadViewerNotifications(context: android.content.Context): List<ViewerNotification> {
    val raw = context.getSharedPreferences("oaflix_viewer_notifications", android.content.Context.MODE_PRIVATE)
        .getString("items", "[]") ?: "[]"
    return runCatching {
        val array = org.json.JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            ViewerNotification(item.optString("id"), item.optString("title"), item.optString("message"),
                item.optLong("createdAt"), item.optBoolean("read", false),
                item.optString("movieId").takeIf { it.isNotBlank() && it != "null" }).takeIf { it.id.isNotBlank() }
        }
    }.getOrDefault(emptyList())
}

private fun saveViewerNotifications(context: android.content.Context, items: List<ViewerNotification>) {
    val array = org.json.JSONArray()
    items.forEach { item ->
        array.put(org.json.JSONObject().apply {
            put("id", item.id); put("title", item.title); put("message", item.message)
            put("createdAt", item.createdAt); put("read", item.read)
            put("movieId", item.movieId ?: org.json.JSONObject.NULL)
        })
    }
    context.getSharedPreferences("oaflix_viewer_notifications", android.content.Context.MODE_PRIVATE)
        .edit().putString("items", array.toString()).apply()
}

data class Movie(
    val id: String, val title: String, val synopsis: String?, val poster: String?, val video: String?,
    val backdrop: String? = null, val genres: List<String> = emptyList(),
    val director: String? = null, val producer: String? = null,
    val runtimeMinutes: Int? = null, val contentRating: String? = null,
    val contentWarnings: List<String> = emptyList(),
    val cast: List<String> = emptyList(), val featured: Boolean = false, val videoPath: String? = null, val trailer: String? = null, val trailerPath: String? = null,
    val playbackSources: List<PlaybackRendition> = emptyList(), val subtitles: List<ViewerSubtitle> = emptyList(), val audioTracks: List<ViewerAudioTrack> = emptyList(),
    val introStartSeconds: Int? = null, val introEndSeconds: Int? = null,
    val brandIntroVideoPath: String? = null, val introVideoPath: String? = null,
    val contentType: String = "movie", val parentContentId: String? = null,
    val seasonNumber: Int? = null, val episodeNumber: Int? = null,
    val partNumber: Int? = null, val episodeTitle: String? = null, val isAvailable: Boolean = true, val releaseDate: String? = null,
    val isTrailerAvailable: Boolean = isAvailable,
    val recapStartSeconds: Int? = null, val recapEndSeconds: Int? = null,
    val recapVideoPath: String? = null
)

data class PlaybackRendition(val label: String, val height: Int, val path: String, val default: Boolean = false)
data class ViewerSubtitle(val label: String, val language: String, val path: String)
data class ViewerAudioTrack(val label: String, val language: String, val path: String)

private val viewerTabs = listOf("Home", "Shorts", "Discover", "My List", "Downloads", "Profile")
private val tabMarks = mapOf("Home" to "⌂", "Discover" to "⌕", "My List" to "♡", "Downloads" to "↓", "Profile" to "◉")

class MainActivity : ComponentActivity() {
    internal var viewerWalkthroughUi by mutableStateOf<WalkthroughUi?>(null)
        private set
    private fun recordViewerGuide(step:String,event:String) {
        viewerWalkthroughUi?.session?.record(step,event)
    }
    private var isFullscreenPlaybackActive = false
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isFullscreenPlaybackActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()) }
        }
    }
    private val api by lazy { OaflixApi(this) }
    private var pendingPushMovieId by mutableStateOf<String?>(null)
    private var pendingAppUpdateOpen by mutableStateOf(false)
    private var persistActivePlaybackProgress: (() -> Unit)? = null

    override fun onPause() {
        persistActivePlaybackProgress?.invoke()
        super.onPause()
    }

    override fun onStop() {
        persistActivePlaybackProgress?.invoke()
        super.onStop()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingPushMovieId = intent.getStringExtra("push_movie_id")
        pendingAppUpdateOpen = intent.getBooleanExtra("open_app_updates", false)
    }

    private fun showAppUpdateSystemNotification(version: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return false
        val intent = android.content.Intent(this, MainActivity::class.java).apply {
            flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("open_app_updates", true)
        }
        val pending = android.app.PendingIntent.getActivity(this, 80340, intent, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, "oaflix_account")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("MANIFEST " + version + " update available")
            .setContentText("A new official version is ready. Tap to review and update MANIFEST.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("A new official version is ready. Open App Updates in MANIFEST to download it."))
            .setContentIntent(pending).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_DEFAULT).build()
        return runCatching { NotificationManagerCompat.from(this).notify(80340, notification); true }.getOrDefault(false)
    }

    private fun showReleaseSystemNotification(item: ViewerNotification, posterUrl: String?) {
        if (!getSharedPreferences("oaflix_viewer_settings", MODE_PRIVATE).getBoolean("notify_releases", true)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) return
        val intent = android.content.Intent(this, MainActivity::class.java).apply {
            flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("push_movie_id", item.movieId)
            putExtra("push_notification_id", item.id)
        }
        val pending = android.app.PendingIntent.getActivity(
            this, item.id.hashCode(), intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val id = item.id.hashCode()
        // FCM may have already posted this release; don't overwrite its banner with polling's text.
        if (Build.VERSION.SDK_INT >= 23 && getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == id }) return
        val builder = NotificationCompat.Builder(this, "oaflix_releases_v2")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(item.title)
            .setContentText(item.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.message))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        Thread {
            OaflixNotificationArtwork.post(applicationContext, id, builder, item.message) {
                posterUrl ?: item.movieId?.let { api.notificationPosterUrl(it) }
            }
        }.start()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        val sound = Settings.System.DEFAULT_NOTIFICATION_URI
        val audio = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build()
        val channels = listOf(
            NotificationChannel("oaflix_releases_v2", "Movies and featured titles", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Heads-up alerts for new releases and featured movies" },
            NotificationChannel("oaflix_account_v2", "Account and app updates", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Important MANIFEST account information and app updates" },
            NotificationChannel("oaflix_downloads_v2", "Download alerts", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Download progress and completion alerts" }
        )
        channels.forEach { channel ->
            channel.setSound(sound, audio)
            channel.enableVibration(true)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingPushMovieId = intent?.getStringExtra("push_movie_id")
        pendingAppUpdateOpen = intent?.getBooleanExtra("open_app_updates", false) ?: false
        AppUpdateCheckWorker.schedule(this)
        createNotificationChannels()
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = 0
        setContent {
            var email by remember { mutableStateOf("") }
            var accountEmail by remember { mutableStateOf("") }
            var guideAccountId by remember { mutableStateOf(api.localOnboardingAccountId().orEmpty()) }
            var restoredFirstRunSession by remember { mutableStateOf(api.hasSession()) }
            var profileName by remember { mutableStateOf("") }
            var profileAvatar by remember { mutableStateOf("") }
            var accountCreatedAt by remember { mutableStateOf("") }
            var viewedDates by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
            var password by remember { mutableStateOf("") }
            var signedIn by remember { mutableStateOf(api.hasSession()) }
            LaunchedEffect(signedIn) {
                if (signedIn) {
                    com.google.firebase.messaging.FirebaseMessaging.getInstance().token.addOnSuccessListener { fcmToken ->
                        lifecycleScope.launch(Dispatchers.IO) { runCatching { api.registerPushToken(fcmToken) } }
                    }
                }
            }
            var showLaunchIntro by remember { mutableStateOf(true) }
            var showLoginReveal by remember { mutableStateOf(false) }
            var creatingAccount by remember { mutableStateOf(false) }
            var busy by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf("") }
            var notice by remember { mutableStateOf("") }
            var movies by remember { mutableStateOf<List<Movie>>(emptyList()) }
            var likedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
            var reminderIds by remember { mutableStateOf<Set<String>>(emptySet()) }
            var viewedIds by remember { mutableStateOf<List<String>>(emptyList()) }
            var watchPositions by remember { mutableStateOf(api.localWatchPositions()) }
            var watchProgressLoaded by remember { mutableStateOf(false) }
            var offlineEntries by remember { mutableStateOf<List<OfflineEntry>>(emptyList()) }
            var offlineUris by remember { mutableStateOf<Map<String, Uri>>(emptyMap()) }
            var offlineOnlyMode by remember { mutableStateOf(false) }
            var featureMessage by remember { mutableStateOf("") }
            val offlineManager = remember { OfflineDownloadManager(this@MainActivity) }
            var startingDownloads by remember { mutableStateOf<Set<String>>(emptySet()) }
            fun downloadTitle(target: Movie) {
                if (!MovieDetailPolicy.canPlayFeature(target) || target.id in startingDownloads ||
                    offlineEntries.any { it.movie.id == target.id }) return
                startingDownloads = startingDownloads + target.id
                lifecycleScope.launch {
                    try {
                        val assets = withContext(Dispatchers.IO) { api.offlineAssetUrls(target) }
                        featureMessage = withContext(Dispatchers.IO) { offlineManager.enqueue(target, assets) }
                        offlineEntries = withContext(Dispatchers.IO) { offlineManager.list() }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        featureMessage = error.message ?: "Could not start download. Try again."
                    } finally {
                        startingDownloads = startingDownloads - target.id
                    }
                }
            }
            var selected by remember { mutableStateOf<Movie?>(null) }
            var playingTrailer by remember { mutableStateOf(false) }
            var isPlayerOpen by remember { mutableStateOf(false) }
            // Explicit viewing actions restore history when available; a fresh Next starts at the opening.
            var resumeRequested by remember { mutableStateOf(false) }
            var playbackPreparationMessage by remember(selected?.id, playingTrailer, isPlayerOpen) { mutableStateOf("") }
            var playbackPreparing by remember(selected?.id, playingTrailer, isPlayerOpen) { mutableStateOf(false) }
            var playbackFailureRetryable by remember(selected?.id, playingTrailer, isPlayerOpen) { mutableStateOf(false) }
            var recoveryAttempts by remember(selected?.id, playingTrailer, isPlayerOpen) { mutableIntStateOf(0) }
            var recoveryCursor by remember(selected?.id, playingTrailer, isPlayerOpen) { mutableStateOf<ViewerPlaybackPolicy.Cursor?>(null) }
            var probedDurations by remember(selected?.id, playingTrailer, isPlayerOpen) { mutableStateOf<Map<String, Long>>(emptyMap()) }
            var resolvedPlaybackRevision by remember { mutableIntStateOf(0) }
            val watchProgressWrites = remember { Mutex() }
            var refreshingEpisodes by remember(selected?.id) { mutableStateOf(selected?.contentType == "series") }
            var episodeRefreshError by remember(selected?.id) { mutableStateOf(false) }
            var episodeRefreshAttempt by remember { mutableIntStateOf(0) }
            var playbackRetry by remember { mutableIntStateOf(0) }
            var resolvedPlaybackKey by remember(selected?.id, playingTrailer, isPlayerOpen) { mutableStateOf<Pair<String, Boolean>?>(null) }
            var resolvedPlaybackUrl by remember(selected?.id, playingTrailer, isPlayerOpen) { mutableStateOf<String?>(null) }
            var resolvedOpenings by remember(selected?.id, playingTrailer, isPlayerOpen) { mutableStateOf(ViewerOpeningUrls()) }
            var nextCancelled by remember(selected?.id, isPlayerOpen) { mutableStateOf(false) }
            var resolvedSubtitleUrl by remember(selected?.id, playingTrailer, isPlayerOpen) { mutableStateOf<String?>(null) }
            var resolvedSubtitleLabel by remember { mutableStateOf("Subtitles") }
            var resolvedSubtitleLanguage by remember { mutableStateOf("en") }
            var resolvedSubtitleMime by remember { mutableStateOf(androidx.media3.common.MimeTypes.TEXT_VTT) }
            var subtitlePlaybackMessage by remember { mutableStateOf("") }
            var playerQuality by remember { mutableStateOf(getSharedPreferences("oaflix_viewer_settings", MODE_PRIVATE).getString("video_quality", "Auto") ?: "Auto") }
            var subtitleSelection by remember { mutableStateOf("auto") }
            var audioSelection by remember { mutableStateOf<String?>(null) }
            var playbackSpeed by remember { mutableFloatStateOf(1f) }
            var autoPlayNext by remember { mutableStateOf(getSharedPreferences("oaflix_viewer_settings", MODE_PRIVATE).getBoolean("auto_next", true)) }
            var isPlayerLocked by remember { mutableStateOf(false) }
            val audioManager = remember { getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
            var playerBrightness by remember { mutableFloatStateOf((window.attributes.screenBrightness.takeIf { it >= 0f } ?: 0.65f).coerceIn(0.1f, 1f)) }
            var playerVolume by remember { mutableFloatStateOf((audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)).coerceIn(0f, 1f)) }
            var query by remember { mutableStateOf("") }
            var discoverGenre by remember { mutableStateOf<String?>(null) }
            var selectedTab by remember { mutableStateOf("Home") }
            // Load the private offline library before any account/network work.
            LaunchedEffect(Unit) {
                val entries = withContext(Dispatchers.IO) { offlineManager.list() }
                offlineEntries = entries
                offlineUris = entries.filter { it.status == "Ready" }
                    .mapNotNull { entry ->
                        withContext(Dispatchers.IO) { offlineManager.localUri(entry.movie.id) }
                            ?.let { entry.movie.id to it }
                    }.toMap()
                if (!api.hasSession() && entries.any { it.status == "Ready" }) selectedTab = "Downloads"
            }
            LaunchedEffect(Unit) {
                val connectivity = getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                while (true) {
                    val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
                    val online = capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                        capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val hasLocalTitles = offlineEntries.any { it.status == "Ready" }
                    offlineOnlyMode = !online && hasLocalTitles
                    if (offlineOnlyMode && selectedTab != "Downloads") selectedTab = "Downloads"
                    delay(3000)
                }
            }
            LaunchedEffect(offlineOnlyMode, selectedTab, offlineEntries) {
                if (offlineOnlyMode && offlineEntries.any { it.status == "Ready" } && selectedTab != "Downloads") {
                    selectedTab = "Downloads"
                }
            }
            var walkthroughRevision by remember { mutableIntStateOf(0) }
            val walkthrough = remember(signedIn, guideAccountId) {
                if (signedIn && guideAccountId.isNotBlank())
                    WalkthroughSession(this@MainActivity, guideAccountId, "viewer", viewerWalkthroughSteps, true) { walkthroughRevision++ }
                else null
            }
            var firstRunRevision by remember { mutableIntStateOf(0) }
            val firstRun = remember(signedIn, guideAccountId) {
                if (signedIn && guideAccountId.isNotBlank()) FirstRunOnboarding(
                    this@MainActivity, guideAccountId, "viewer",
                    FirstRunOnboarding.isExistingRestoredInstall(this@MainActivity, restoredFirstRunSession)
                ) { firstRunRevision++ } else null
            }
            val firstRunStage = firstRunRevision.let { firstRun?.stage }
            val firstRunBlocksApp = firstRunRevision.let { firstRun?.blocksApp == true }
            val rawWalkthroughStep = walkthroughRevision.let { walkthrough?.current }
            DisposableEffect(firstRun) { onDispose { firstRun?.dismiss() } }
            LaunchedEffect(firstRun, firstRunRevision, rawWalkthroughStep, showLaunchIntro, showLoginReveal) {
                if (!showLaunchIntro && !showLoginReveal) firstRun?.synchronize(rawWalkthroughStep != null, true)
            }
            var previousFirstRunStage by remember(firstRun) { mutableStateOf(firstRunStage) }
            val walkthroughUi = walkthrough?.takeUnless { firstRunBlocksApp }?.let { WalkthroughUi(it, walkthroughRevision, false) }
            SideEffect {viewerWalkthroughUi=walkthroughUi}
            val walkthroughStep = if (firstRunBlocksApp) null else rawWalkthroughStep
            val downloadsOpened = walkthrough?.has("downloads-opened") == true
            LaunchedEffect(pendingPushMovieId, movies, firstRunStage) {
                if (firstRunStage != null && firstRunStage != 6) return@LaunchedEffect
                val pushMovieId = pendingPushMovieId
                if (!pushMovieId.isNullOrBlank() && movies.isNotEmpty()) {
                    movies.firstOrNull { it.id == pushMovieId }?.let { movie ->
                        selected = movie
                        selectedTab = "Home"
                        playingTrailer = false
                    }
                    val notificationId = intent?.getStringExtra("push_notification_id")
                    if (!notificationId.isNullOrBlank()) {
                        runCatching { withContext(Dispatchers.IO) { api.markReleaseNotificationRead(notificationId) } }
                    }
                    pendingPushMovieId = null
                }
            }
            var showSignOutDialog by remember { mutableStateOf(false) }
            val screenBackStack = remember { mutableStateListOf<String>() }
            fun navigateTo(screen: String) {
                if (screen == selectedTab) return
                screenBackStack.add(selectedTab)
                selectedTab = screen
            }
            fun openGenre(genre: String) {
                query = ""
                discoverGenre = genre
                navigateTo("Discover")
            }
            fun openDiscover() {
                discoverGenre = null
                navigateTo("Discover")
            }
            fun goBack() {
                if (selected != null) { selected = null; playingTrailer = false; return }
                // Profile sections always return directly to the Profile page.
                if (selectedTab in listOf("Account", "History", "App Settings", "App Updates", "Help", "Edit Profile", "Notification Preferences", "Viewer Feedback", "Become a Creator")) {
                    selectedTab = "Profile"
                    screenBackStack.clear()
                    return
                }
                if (screenBackStack.isNotEmpty()) selectedTab = screenBackStack.removeAt(screenBackStack.lastIndex)
                else if (selectedTab != "Home") selectedTab = "Home"
            }
            var updateMessage by remember { mutableStateOf("Check for the latest official MANIFEST release.") }
            var updateState by remember { mutableStateOf(UpdateState.IDLE) }
            var updateDownloadProgress by remember { mutableStateOf<UpdateDownloadProgress?>(null) }
            var showOptionalUpdatePrompt by remember { mutableStateOf(false) }
            var optionalUpdatePromptVersion by remember { mutableStateOf("") }
            var forceUpdatePrompt by remember { mutableStateOf(false) }
            fun deferOptionalUpdate() {
                if (optionalUpdatePromptVersion.isBlank()) return
                val prefs = getSharedPreferences("oaflix_app_update_alerts", MODE_PRIVATE)
                prefs.edit()
                    .putInt("defer_count", prefs.getInt("defer_count", 0) + 1)
                    .putString("last_deferred_version", optionalUpdatePromptVersion)
                    .apply()
                showOptionalUpdatePrompt = false
            }
            val viewerNotifications = remember {
                mutableStateListOf<ViewerNotification>().apply { addAll(loadViewerNotifications(this@MainActivity)) }
            }
            fun persistViewerNotifications() = saveViewerNotifications(this@MainActivity, viewerNotifications)
            fun markViewerNotificationRead(id: String) {
                if (id.isBlank()) return
                val index = viewerNotifications.indexOfFirst { it.id == id }
                if (index >= 0 && !viewerNotifications[index].read) {
                    lifecycleScope.launch {
                        try {
                            if (id.matches(Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))) {
                                withContext(Dispatchers.IO) { api.markReleaseNotificationRead(id) }
                            }
                            val latest = viewerNotifications.indexOfFirst { it.id == id }
                            if (latest >= 0) {
                                viewerNotifications[latest] = viewerNotifications[latest].copy(read = true)
                                persistViewerNotifications()
                            }
                        } catch (e: Exception) {
                            featureMessage = e.message ?: "Could not mark this notification as read."
                        }
                    }
                }
            }
            fun refreshViewerData() {
                if (busy) {
                    featureMessage = "Please wait while MANIFEST finishes the current task."
                    return
                }
                lifecycleScope.launch {
                    busy = true
                    error = ""
                    featureMessage = "Refreshing MANIFEST…"
                    try {
                        val refreshedMovies = withContext(Dispatchers.IO) { api.movies() }
                        val refreshedLikes = withContext(Dispatchers.IO) { api.likedMovieIds() }
                        val refreshedReminders = withContext(Dispatchers.IO) { api.reminderMovieIds() }
                        val refreshedProgress = withContext(Dispatchers.IO) { api.watchProgress() }
                        val refreshedViewed = withContext(Dispatchers.IO) { api.viewedMovieIds() }
                        val refreshedDates = withContext(Dispatchers.IO) { api.viewedMovieDates() }
                        val refreshedDownloads = withContext(Dispatchers.IO) { offlineManager.list() }
                        val refreshedNotifications = withContext(Dispatchers.IO) { api.releaseNotifications() }
                        movies = refreshedMovies
                        likedIds = refreshedLikes
                        reminderIds = refreshedReminders
                        watchPositions = refreshedProgress
                        viewedIds = refreshedViewed
                        viewedDates = refreshedDates
                        offlineEntries = refreshedDownloads
                        refreshedNotifications.forEach { remote ->
                            val index = viewerNotifications.indexOfFirst { it.id == remote.id }
                            if (index < 0) viewerNotifications.add(0, remote)
                            else viewerNotifications[index] = remote
                        }
                        persistViewerNotifications()
                        watchProgressLoaded = true
                        featureMessage = "MANIFEST is up to date."
                    } catch (e: Exception) {
                        error = e.message ?: "We couldn't refresh MANIFEST. Please try again."
                        featureMessage = error
                    } finally {
                        busy = false
                    }
                }
            }
            LaunchedEffect(signedIn) {
                if (!signedIn) return@LaunchedEffect
                while (true) {
                    runCatching {
                        withContext(Dispatchers.IO) { api.releaseNotifications() }
                    }.onSuccess { incoming ->
                        incoming.forEach { remote ->
                            val index = viewerNotifications.indexOfFirst { it.id == remote.id }
                            if (index < 0) {
                                viewerNotifications.add(0, remote)
                                if (!remote.read && remote.createdAt >= System.currentTimeMillis() - 120_000L) {
                                    showReleaseSystemNotification(remote, movies.firstOrNull { it.id == remote.movieId }?.poster)
                                }
                            } else if (remote.read && !viewerNotifications[index].read) {
                                viewerNotifications[index] = viewerNotifications[index].copy(read = true)
                            }
                        }
                        persistViewerNotifications()
                    }
                    delay(60_000L)
                }
            }
            val updater = remember { UpdateManager(this@MainActivity) { message, state, progress ->
                updateMessage = message
                updateDownloadProgress = progress
                if (state == UpdateState.IDLE) {
                    getSharedPreferences("oaflix_app_update_alerts", MODE_PRIVATE).edit()
                        .putInt("defer_count", 0).putString("last_deferred_version", "").apply()
                    showOptionalUpdatePrompt = false
                    forceUpdatePrompt = false
                }
                if (state == UpdateState.AVAILABLE || state == UpdateState.REQUIRED_AVAILABLE) {
                    val version = Regex("[0-9]+(\\.[0-9]+){1,3}").find(message)?.value
                    if (!version.isNullOrBlank()) {
                        val id = "app-update-" + version
                        if (viewerNotifications.none { it.id == id }) {
                            viewerNotifications.add(0, ViewerNotification(id, "MANIFEST " + version + " is available",
                                "A new version of MANIFEST is ready. Tap here to view the update and install it.", System.currentTimeMillis()))
                            persistViewerNotifications()
                        }
                        val updatePrefs = getSharedPreferences("oaflix_app_update_alerts", MODE_PRIVATE)
                        val deferCount = updatePrefs.getInt("defer_count", 0)
                        val lastDeferredVersion = updatePrefs.getString("last_deferred_version", "").orEmpty()
                        val forcedByRepeatedDeferrals = UpdateDeferralPolicy.requiresMandatoryUpdate(deferCount, lastDeferredVersion, version)
                        forceUpdatePrompt = state == UpdateState.REQUIRED_AVAILABLE || forcedByRepeatedDeferrals
                        updateState = if (forceUpdatePrompt) UpdateState.REQUIRED_AVAILABLE else state
                        optionalUpdatePromptVersion = version
                        showOptionalUpdatePrompt = !forceUpdatePrompt && lastDeferredVersion != version
                        if (updatePrefs.getString("last_notified_version", "") != version) {
                            if (showAppUpdateSystemNotification(version)) {
                                updatePrefs.edit().putString("last_notified_version", version).apply()
                            }
                        }
                    } else updateState = state
                } else updateState = state
            } }
            DisposableEffect(updater) {
                updater.register()
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) updater.onForeground()
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer); updater.unregister() }
            }
            LaunchedEffect(Unit) {
                // Check immediately on launch, even before sign-in, then refresh periodically while the app is open.
                updater.checkForUpdates()
                while (true) { delay(4 * 60 * 60 * 1000L); updater.checkForUpdates(forceRefresh = true) }
            }
            LaunchedEffect(pendingAppUpdateOpen) {
                if (pendingAppUpdateOpen) { selectedTab = "App Updates"; pendingAppUpdateOpen = false }
            }

            // Play the cinematic MANIFEST reveal on every cold app launch, regardless of auth state.
            LaunchedEffect(Unit) {
                delay(3500)
                showLaunchIntro = false
            }

            LaunchedEffect(showLoginReveal) {
                if (showLoginReveal) {
                    delay(3500)
                    showLoginReveal = false
                }
            }

            LaunchedEffect(selected?.id) {
                if (selected != null) featureMessage = ""
                playingTrailer = false
                subtitleSelection = "auto"
                audioSelection = null
                playbackSpeed = 1f
                selected?.id?.let { id ->
                    withContext(Dispatchers.IO) { runCatching { api.recordMovieView(id) } }
                    viewedIds = listOf(id) + viewedIds.filterNot { it == id }
                    viewedDates = withContext(Dispatchers.IO) { runCatching { api.viewedMovieDates() }.getOrDefault(viewedDates) }
                }
            }

            LaunchedEffect(selected?.id, episodeRefreshAttempt) {
                val series = selected?.takeIf { it.contentType == "series" } ?: return@LaunchedEffect
                refreshingEpisodes = true
                episodeRefreshError = false
                try {
                    val updated = withContext(Dispatchers.IO) { api.movies() }
                    if (selected?.id == series.id) {
                        movies = updated
                        selected = updated.firstOrNull { it.id == series.id }
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (selected?.id == series.id) episodeRefreshError = true
                } finally {
                    if (selected?.id == series.id) refreshingEpisodes = false
                }
            }

            LaunchedEffect(signedIn) {
                while (true) {
                    val entries = withContext(Dispatchers.IO) { offlineManager.list() }
                    offlineEntries = entries
                    offlineUris = entries.filter { it.status == "Ready" }
                        .mapNotNull { entry ->
                            withContext(Dispatchers.IO) { offlineManager.localUri(entry.movie.id) }
                                ?.let { entry.movie.id to it }
                        }.toMap()
                    if (signedIn) entries.filter { it.status == "Ready" }.forEach { entry ->
                        withContext(Dispatchers.IO) {
                            runCatching { api.recordMovieDownload(entry.movie.id, entry.downloadId) }
                        }
                    }
                    delay(15_000)
                }
            }
            LaunchedEffect(selectedTab, selected?.id, isPlayerOpen) {
                if (selectedTab == "Downloads" || (selected != null && !isPlayerOpen)) {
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
                    watchPositions = api.localWatchPositions()
                    watchProgressLoaded = false
                    // Check quietly at sign-in/app start so available updates can notify without a manual check.
                    updater.checkForUpdates()
                    busy = true
                    error = ""
                    try {
                        // Render the catalogue first; profile/history/download metadata loads afterwards.
                        movies = withContext(Dispatchers.IO) { api.movies() }
                        busy = false
                        launch {
                            runCatching { withContext(Dispatchers.IO) { api.likedMovieIds() } }
                                .onSuccess { likedIds = it }
                        }
                        launch {
                            runCatching { withContext(Dispatchers.IO) { api.reminderMovieIds() } }
                                .onSuccess { reminderIds = it }
                        }
                        launch {
                            runCatching { withContext(Dispatchers.IO) { api.watchProgress() } }
                                .onSuccess { watchPositions = it; watchProgressLoaded = true }
                                .onFailure { watchProgressLoaded = true }
                        }
                        launch {
                            runCatching { withContext(Dispatchers.IO) { api.viewedMovieIds() to api.viewedMovieDates() } }
                                .onSuccess { result -> viewedIds = result.first; viewedDates = result.second }
                        }
                        launch {
                            runCatching { withContext(Dispatchers.IO) { api.currentUserDetails() } }
                                .onSuccess { details ->
                                    accountEmail = details["email"].orEmpty()
                                    guideAccountId = details["id"].orEmpty()
                                    accountCreatedAt = details["created_at"].orEmpty()
                                    profileName = details["display_name"].orEmpty().ifBlank { accountEmail.substringBefore("@") }
                                    profileAvatar = details["avatar_url"].orEmpty()
                                }
                        }
                        launch {
                            runCatching { withContext(Dispatchers.IO) { offlineManager.list() } }
                                .onSuccess { entries ->
                                    offlineEntries = entries
                                    offlineUris = entries.filter { it.status == "Ready" }
                                        .mapNotNull { entry ->
                                            withContext(Dispatchers.IO) { offlineManager.localUri(entry.movie.id) }
                                                ?.let { entry.movie.id to it }
                                        }.toMap()
                                }
                        }
                    } catch (e: Exception) {
                        val hasLocalTitles = offlineEntries.any { it.status == "Ready" }
                        if (hasLocalTitles) {
                            offlineOnlyMode = true
                            selectedTab = "Downloads"
                            error = ""
                        } else {
                            error = e.message ?: "Could not load your MANIFEST account."
                        }
                        if (!api.hasSession()) signedIn = false
                        busy = false
                    }
                } else {
                    busy = false
                    selectedTab = if (offlineEntries.any { it.status == "Ready" }) "Downloads" else "Home"
                }
            }

            val playbackQuality = playerQuality
            // The catalogue API orders published content by created_at descending, so the
            // next item in this list is the next older Short. New uploads stay at the top.
            val shortClips = movies.filter { it.contentType == "short_clip" && it.isAvailable }
            val nextShortClip = selected?.takeIf { it.contentType == "short_clip" }?.let { current ->
                val currentIndex = shortClips.indexOfFirst { it.id == current.id }
                if (currentIndex >= 0) shortClips.getOrNull(currentIndex + 1) else shortClips.firstOrNull()
            }
            val nextPlayableContent = selected?.let { current -> when (current.contentType) {
                "movie" -> movies.filter { it.contentType == "movie_part" && it.parentContentId == current.id && it.isAvailable }.sortedBy { it.partNumber ?: 0 }.firstOrNull()
                "episode" -> movies.filter { it.contentType == "episode" && it.parentContentId == current.parentContentId && it.isAvailable }
                    .sortedWith(compareBy<Movie> { it.seasonNumber ?: 0 }.thenBy { it.episodeNumber ?: 0 })
                    .let { items ->
                        val currentIndex = items.indexOfFirst { it.id == current.id }
                        if (currentIndex >= 0) items.getOrNull(currentIndex + 1) else items.firstOrNull {
                            val itemSeason = it.seasonNumber ?: 0
                            val currentSeason = current.seasonNumber ?: 0
                            itemSeason > currentSeason || (itemSeason == currentSeason && (it.episodeNumber ?: 0) > (current.episodeNumber ?: 0))
                        }
                    }
                "movie_part" -> movies.filter { it.contentType == "movie_part" && it.parentContentId == current.parentContentId && it.isAvailable }
                    .sortedBy { it.partNumber ?: 0 }
                    .let { items ->
                        val currentIndex = items.indexOfFirst { it.id == current.id }
                        if (currentIndex >= 0) items.getOrNull(currentIndex + 1) else items.firstOrNull { (it.partNumber ?: 0) > (current.partNumber ?: 0) }
                    }
                "series" -> movies.filter { it.contentType == "episode" && it.parentContentId == current.id && it.isAvailable }.sortedWith(compareBy<Movie> { it.seasonNumber ?: 0 }.thenBy { it.episodeNumber ?: 0 }).firstOrNull()
                else -> null
            } }
            // Never reuse the finished or pre-seeked player of an earlier viewing session.
            val canPrepareSelected = isPlayerOpen && selected?.let { MovieDetailPolicy.canPrepare(it, playingTrailer, offlineUris[it.id] != null) } == true
            val player = remember(selected?.id, playingTrailer, canPrepareSelected) {
                if (!canPrepareSelected) null else {
                    val selector = DefaultTrackSelector(this@MainActivity)
                    val maxBitrate = when (playbackQuality) {
                        "Data Saver" -> 1_000_000
                        "Standard" -> 2_500_000
                        "High" -> 8_000_000
                        else -> Int.MAX_VALUE
                    }
                    selector.setParameters(selector.buildUponParameters().setMaxVideoBitrate(maxBitrate))
                    val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
                        .setBufferDurationsMs(15_000, 60_000, 1_500, 5_000)
                        .build()
                    ExoPlayer.Builder(this@MainActivity)
                        .setTrackSelector(selector)
                        .setLoadControl(loadControl)
                        .setUseLazyPreparation(false)
                        .setAudioAttributes(
                            androidx.media3.common.AudioAttributes.Builder()
                                .setAllowedCapturePolicy(androidx.media3.common.C.ALLOW_CAPTURE_BY_NONE)
                                .build(), false
                        )
                        .setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
                        .build()
                }
            }
            LaunchedEffect(selected?.id, playingTrailer, isPlayerOpen, playerQuality, subtitleSelection, audioSelection, offlineUris[selected?.id], playbackRetry) {
                val movie = selected ?: return@LaunchedEffect
                if (!isPlayerOpen) return@LaunchedEffect
                val trailerMode = playingTrailer
                playbackPreparing = true
                playbackFailureRetryable = false
                resolvedPlaybackKey = null
                resolvedPlaybackUrl = null
                resolvedOpenings = ViewerOpeningUrls()
                resolvedSubtitleUrl = null
                subtitlePlaybackMessage = ""
                playbackPreparationMessage = ""
                // A series parent is artwork and metadata, not a playable main video.
                // Upcoming/unavailable titles and missing sources are not network errors.
                if (!MovieDetailPolicy.canPrepare(movie, trailerMode, offlineUris[movie.id] != null)) {
                    playbackPreparing = false
                    isPlayerOpen = false
                    return@LaunchedEffect
                }
                val qualityPreference = playerQuality
                val maxHeight = when (qualityPreference) {
                    "Data Saver" -> 360
                    "Standard" -> 480
                    "High" -> 1080
                    else -> {
                        val connectivity = getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
                        if (capabilities?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true) 1080 else 720
                    }
                }
                val rendition = movie.playbackSources
                    .filter { it.path.isNotBlank() && it.height > 0 && it.height <= maxHeight }
                    .maxByOrNull { it.height }
                    ?: movie.playbackSources.filter { it.path.isNotBlank() }.minByOrNull { it.height }
                val selectedAudioTrack = movie.audioTracks.firstOrNull { it.path == audioSelection }
                val featurePath = if (playingTrailer) movie.trailerPath else selectedAudioTrack?.path ?: rendition?.path ?: movie.videoPath
                val subtitleTrack = ViewerSubtitlePolicy.choose(movie.subtitles, subtitleSelection, java.util.Locale.getDefault().language, trailerMode)
                try {
                    val offlineReady = !trailerMode && offlineUris[movie.id] != null
                    val selectedOfflineAudio = if (offlineReady) selectedAudioTrack?.path?.let {
                        offlineManager.assetUri(movie.id, "audio:$it")?.toString()
                    } else null
                    val offlineFeature = selectedOfflineAudio ?: offlineUris[movie.id]?.toString()
                    val offlineOpenings = if (offlineReady) ViewerOpeningUrls(
                        brand = offlineManager.assetUri(movie.id, "brand")?.toString(),
                        recap = offlineManager.assetUri(movie.id, "recap")?.toString(),
                        intro = offlineManager.assetUri(movie.id, "intro")?.toString()
                    ) else null
                    val offlineSubtitle = if (offlineReady) subtitleTrack?.let {
                        offlineManager.assetUri(movie.id, "subtitle:${it.path}")?.toString()
                    } else null
                    val urls = withContext(Dispatchers.IO) {
                        api.preparePlaybackUrls(
                            movie, trailerMode, featurePath, offlineFeature, subtitleTrack?.path,
                            offlineOpenings, offlineSubtitle
                        )
                    }
                    if (selected?.id == movie.id && playingTrailer == trailerMode) {
                        resolvedPlaybackUrl = urls.feature
                        resolvedOpenings = urls.openings
                        resolvedSubtitleUrl = urls.subtitle
                        if (subtitleTrack != null) {
                            resolvedSubtitleLabel = subtitleTrack.label
                            resolvedSubtitleLanguage = ViewerSubtitlePolicy.languageCode(subtitleTrack.language)
                            resolvedSubtitleMime = ViewerSubtitlePolicy.mimeType(subtitleTrack.path)
                            if (urls.subtitle.isNullOrBlank()) subtitlePlaybackMessage = "Could not load subtitles. Select the language again to retry."
                        }
                        if (urls.feature.isNullOrBlank()) {
                            playbackPreparationMessage = "Could not prepare this video. Retry to continue."
                            playbackFailureRetryable = true
                        } else {
                            resolvedPlaybackKey = movie.id to trailerMode
                            resolvedPlaybackRevision += 1
                            playbackPreparationMessage = ""
                            playbackFailureRetryable = false
                        }
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    if (selected?.id == movie.id && playingTrailer == trailerMode) {
                        playbackPreparationMessage = "Could not load this video. Check your connection and retry to continue."
                        playbackFailureRetryable = e is java.io.IOException
                    }
                } finally {
                    if (selected?.id == movie.id && playingTrailer == trailerMode) playbackPreparing = false
                }
            }

            LaunchedEffect(player, playbackQuality) {
                val maxBitrate = when (playbackQuality) {
                    "Data Saver" -> 1_000_000
                    "Standard" -> 2_500_000
                    "High" -> 8_000_000
                    else -> Int.MAX_VALUE
                }
                player?.let { active ->
                    active.trackSelectionParameters = active.trackSelectionParameters.buildUpon()
                        .setMaxVideoBitrate(maxBitrate).build()
                }
            }
            WarmNextEpisode(api, player, nextPlayableContent, autoPlayNext && !nextCancelled && !playingTrailer && isPlayerOpen)
            val resumeHistoryReady = watchProgressLoaded || !resumeRequested || (selected?.id?.let { watchPositions.containsKey(it) } == true)
            LaunchedEffect(player, selected?.id, playingTrailer, resolvedPlaybackRevision, resumeHistoryReady) {
                val activePlayer = player ?: return@LaunchedEffect
                if (resolvedPlaybackKey != (selected?.id to playingTrailer)) return@LaunchedEffect
                if (!playingTrailer && !resumeHistoryReady) return@LaunchedEffect
                val featureUrl = resolvedPlaybackUrl
                if (featureUrl.isNullOrBlank()) return@LaunchedEffect
                val items = mutableListOf<MediaItem>()
                if (!playingTrailer) items.addAll(resolvedOpenings.mediaItems())
                val featureItem = MediaItem.Builder().setMediaId(if (playingTrailer) "oaflix-trailer" else "oaflix-feature").setUri(featureUrl).apply {
                    if (!playingTrailer && !resolvedSubtitleUrl.isNullOrBlank()) {
                        setSubtitleConfigurations(listOf(
                            MediaItem.SubtitleConfiguration.Builder(Uri.parse(resolvedSubtitleUrl))
                                .setMimeType(resolvedSubtitleMime)
                                .setLanguage(resolvedSubtitleLanguage)
                                .setLabel(resolvedSubtitleLabel)
                                .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
                                .build()
                        ))
                    }
                }.build()
                items += featureItem
                // Resume by media item, not by the intro's timeline. Retain the exact cursor
                // and play/pause intent on a retry or rendition/caption/audio change.
                val currentCursor = recoveryCursor ?: activePlayer.currentMediaItem?.let {
                    ViewerPlaybackPolicy.Cursor(it.mediaId, activePlayer.currentPosition.coerceAtLeast(0L))
                }
                val savedFeaturePosition = if (playingTrailer) 0L else (selected?.id?.let { watchPositions[it] } ?: 0L)
                val savedCursor = if (!playingTrailer && resumeRequested) selected?.id?.let { api.cachedPlaybackCursor(it) } else null
                val start = ViewerPlaybackPolicy.startSession(items.map { it.mediaId }, currentCursor, savedFeaturePosition, resumeRequested, savedCursor)
                val shouldPlay = isPlayerOpen && activePlayer.playWhenReady
                activePlayer.trackSelectionParameters = activePlayer.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, playingTrailer || subtitleSelection == "off")
                    .setPreferredTextLanguage(if (resolvedSubtitleUrl.isNullOrBlank()) null else resolvedSubtitleLanguage)
                    .build()
                recoveryCursor = null
                activePlayer.setMediaItems(items, start.index, start.positionMs)
                activePlayer.playWhenReady = shouldPlay
                activePlayer.prepare()
            }
            // Probe unknown durations without delaying the opening or loading full files into app memory.
            // Media3's measured duration wins when its timeline is available.
            LaunchedEffect(player, resolvedPlaybackRevision) {
                val active = player ?: return@LaunchedEffect
                if (resolvedPlaybackKey != (selected?.id to playingTrailer)) return@LaunchedEffect
                val sources = listOf(
                    (if (playingTrailer) ViewerPlaybackPolicy.TRAILER else ViewerPlaybackPolicy.FEATURE) to resolvedPlaybackUrl,
                    ViewerPlaybackPolicy.BRAND to resolvedOpenings.brand,
                    ViewerPlaybackPolicy.RECAP to resolvedOpenings.recap,
                    ViewerPlaybackPolicy.CREATOR to resolvedOpenings.intro
                )
                for ((mediaId, uri) in sources) {
                    if (uri.isNullOrBlank() || (probedDurations[mediaId] ?: 0L) > 0L) continue
                    val measured = measuredPlaylistDurations(active)[mediaId]
                    val result = measured ?: withContext(Dispatchers.IO) { probeVideoDuration(this@MainActivity, uri) }
                    if (result != null && result > 0L) probedDurations = probedDurations + (mediaId to result)
                }
            }

            // Save the actual clip and its precise timestamp, not a rounded or guessed
            // global time. Keep a local checkpoint even if the network is unavailable.
            fun savePlaybackSnapshot(movieId: String?, active: ExoPlayer?, syncRemote: Boolean = true) {
                val mediaId = (active ?: return).currentMediaItem?.mediaId ?: return
                if (movieId == null || !ViewerPlaybackPolicy.isResumeItem(mediaId)) return
                val duration = active.duration.coerceAtLeast(0L)
                val ended = mediaId == ViewerPlaybackPolicy.FEATURE && active.playbackState == androidx.media3.common.Player.STATE_ENDED
                val position = if (ended && duration > 0L) duration else active.currentPosition.coerceAtLeast(0L)
                if (position == 0L && duration == 0L && active.playbackState == androidx.media3.common.Player.STATE_IDLE) return
                val bookmark = ViewerPlaybackPolicy.Bookmark(
                    ViewerPlaybackPolicy.Cursor(mediaId, position), duration, System.currentTimeMillis(), ended)
                api.cachePlaybackBookmark(movieId, bookmark)
                watchPositions = if (bookmark.completed) watchPositions - movieId
                    else watchPositions + (movieId to bookmark.historyMarker)
                // Keep the existing, feature-relative server history compatible with older clients.
                // Opening-clip bookmarks remain exact on this device.
                if (!syncRemote || mediaId != ViewerPlaybackPolicy.FEATURE) return
                lifecycleScope.launch {
                    watchProgressWrites.withLock {
                        val saved = withContext(Dispatchers.IO) {
                            runCatching { api.saveWatchProgress(movieId, position, duration, bookmark.savedAtMs) }
                        }
                        saved.onSuccess {
                            if (featureMessage.startsWith("Viewing progress saved on this device")) featureMessage = ""
                        }.onFailure {
                            featureMessage = "Viewing progress saved on this device. MANIFEST will retry syncing while you watch."
                        }
                    }
                }
            }
            fun closePlayerAndSave() {
                if (!playingTrailer) savePlaybackSnapshot(selected?.id, player)
                player?.pause()
                isPlayerOpen = false
                isPlayerLocked = false
            }
            LaunchedEffect(firstRunStage) {
                if (previousFirstRunStage == 5 && firstRunStage == 6) {
                    if (isPlayerOpen) closePlayerAndSave()
                    selected = null; selectedTab = "Home"; screenBackStack.clear()
                }
                previousFirstRunStage = firstRunStage
            }
            LaunchedEffect(walkthroughStep, downloadsOpened) {
                when (walkthroughStep) {
                    "viewer.home-navigation", "viewer.featured", "viewer.continue-watching" -> {
                        if (isPlayerOpen) closePlayerAndSave()
                        selected = null; query = ""; discoverGenre = null; selectedTab = "Home"
                    }
                    "viewer.discover" -> {
                        selected = null; query = ""; discoverGenre = null; selectedTab = "Discover"
                    }
                    "viewer.details" -> selectedTab = "Discover"
                    "viewer.playback" -> if (selected == null) { selectedTab = "Discover" }
                    "viewer.downloads-reminders" -> {
                        if (isPlayerOpen) closePlayerAndSave()
                        selected = null
                        selectedTab = if (downloadsOpened) "Home" else "Profile"
                    }
                }
            }
            LaunchedEffect(walkthroughStep, selected?.id, selectedTab, isPlayerOpen) {
                if (walkthroughStep == "viewer.details" && selected != null && !isPlayerOpen)
                    walkthrough?.record("viewer.details","details-loaded")
                if (walkthroughStep == "viewer.featured" && selected != null && !isPlayerOpen)
                    walkthrough?.record("viewer.featured","featured-opened")
                if (walkthroughStep == "viewer.downloads-reminders" && selectedTab == "Downloads")
                    walkthrough?.record("viewer.downloads-reminders","downloads-opened")
            }
            BackHandler(enabled = isPlayerOpen || selected != null || selectedTab != "Home") {
                if (isPlayerOpen) { if (!isPlayerLocked) closePlayerAndSave() } else goBack()
            }

            LaunchedEffect(player, isPlayerOpen, selected?.id, playingTrailer) {
                val active = player ?: return@LaunchedEffect
                val id = selected?.id
                // Only an explicit open/close changes playback intent, never an intro transition,
                // a progress update, or a network buffer.
                active.playWhenReady = isPlayerOpen
                if (!isPlayerOpen || playingTrailer || id == null) return@LaunchedEffect
                var lastRemoteSync = android.os.SystemClock.elapsedRealtime()
                while (selected?.id == id && isPlayerOpen && !playingTrailer) {
                    delay(1_000L)
                    if (active.isPlaying && ViewerPlaybackPolicy.isResumeItem(active.currentMediaItem?.mediaId)) {
                        val now = android.os.SystemClock.elapsedRealtime()
                        val sync = now - lastRemoteSync >= 15_000L
                        savePlaybackSnapshot(id, active, sync)
                        if (sync) {
                            lastRemoteSync = now
                            if (!playbackPreparing && playbackPreparationMessage.isBlank()) recoveryAttempts = 0
                        }
                    }
                }
            }
            LaunchedEffect(player, playbackSpeed) { player?.setPlaybackSpeed(playbackSpeed) }
            DisposableEffect(player, selected?.id) {
                val activeId = selected?.id
                val activePlayer = player
                val saveSnapshot: () -> Unit = { savePlaybackSnapshot(activeId, activePlayer) }
                persistActivePlaybackProgress = saveSnapshot
                onDispose {
                    if (persistActivePlaybackProgress === saveSnapshot) persistActivePlaybackProgress = null
                    saveSnapshot()
                    activePlayer?.release()
                }
            }

            fun retryCurrentPlayback() {
                if (selected == null || !isPlayerOpen) return
                recoveryAttempts = 0
                playbackFailureRetryable = false
                player?.takeUnless { !playingTrailer && it.currentMediaItem?.mediaId == ViewerPlaybackPolicy.TRAILER }?.playWhenReady = true
                playbackRetry++
            }
            LaunchedEffect(player, selected?.id, playingTrailer, isPlayerOpen, playbackPreparationMessage, playbackPreparing, playbackFailureRetryable, recoveryAttempts) {
                if (!isPlayerOpen || playbackPreparing || !playbackFailureRetryable || playbackPreparationMessage.isBlank()) return@LaunchedEffect
                val id = selected?.id
                val trailerMode = playingTrailer
                val wait = ViewerPlaybackPolicy.retryDelayMs(recoveryAttempts) ?: return@LaunchedEffect
                delay(wait)
                if (selected?.id == id && playingTrailer == trailerMode && isPlayerOpen && !playbackPreparing && playbackFailureRetryable) {
                    recoveryAttempts++
                    playbackRetry++
                }
            }
            DisposableEffect(player, selected?.id, isPlayerOpen, autoPlayNext, nextCancelled, nextPlayableContent, playingTrailer) {
                val activePlayer = player
                val ownerId = selected?.id
                val trailerMode = playingTrailer
                fun isCurrentSession() = ownerId != null && selected?.id == ownerId && playingTrailer == trailerMode
                val listener = object : androidx.media3.common.Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        if (!isCurrentSession()) return
                        if (reason == androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && !trailerMode)
                            savePlaybackSnapshot(ownerId, activePlayer, false)
                    }
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        if (!playWhenReady && isCurrentSession() && !trailerMode) savePlaybackSnapshot(ownerId, activePlayer)
                    }
                    override fun onPositionDiscontinuity(oldPosition: androidx.media3.common.Player.PositionInfo, newPosition: androidx.media3.common.Player.PositionInfo, reason: Int) {
                        if (reason == androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK && isCurrentSession() && !trailerMode)
                            savePlaybackSnapshot(ownerId, activePlayer)
                    }
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (!isCurrentSession() || trailerMode || activePlayer == null) return
                        val ended = playbackState == androidx.media3.common.Player.STATE_ENDED
                        if (ended && activePlayer.currentMediaItem?.mediaId == ViewerPlaybackPolicy.FEATURE)
                            savePlaybackSnapshot(ownerId, activePlayer)
                        if (ViewerPlaybackPolicy.canAutoAdvance(
                                isCurrentSession(), isPlayerOpen, autoPlayNext && !nextCancelled, nextPlayableContent != null,
                                activePlayer.currentMediaItem?.mediaId, ended, activePlayer.playerError != null
                            )) {
                            resumeRequested = false
                            selected = nextPlayableContent
                            playingTrailer = false
                        }
                    }
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        if (!isCurrentSession()) return
                        recoveryCursor = activePlayer?.currentMediaItem?.let {
                            ViewerPlaybackPolicy.Cursor(it.mediaId, (activePlayer?.currentPosition ?: 0L).coerceAtLeast(0L))
                        } ?: recoveryCursor
                        savePlaybackSnapshot(ownerId, activePlayer)
                        playbackFailureRetryable = error.errorCode in listOf(
                            androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                            androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                            androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                            androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                        )
                        playbackPreparationMessage = "Playback interrupted. Retry to continue from the same position."
                        // Keep the same episode and fullscreen player, including its cursor.
                        // Media3 handles ordinary buffering; only terminal errors enter recovery.
                    }
                }
                activePlayer?.addListener(listener)
                onDispose { activePlayer?.removeListener(listener) }
            }
            DisposableEffect(isPlayerOpen, selected?.contentType) {
                isFullscreenPlaybackActive = isPlayerOpen
                if (isPlayerOpen) {
                    // Movies and episodes remain landscape; short clips stay in portrait.
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SECURE)
                    requestedOrientation = if (selected?.contentType == "short_clip")
                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    WindowInsetsControllerCompat(window, window.decorView).apply {
                        hide(WindowInsetsCompat.Type.systemBars())
                        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    }
                } else {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SECURE)
                    WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
                }
                onDispose {
                    isFullscreenPlaybackActive = false
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SECURE)
                    WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
                }
            }

            MaterialTheme(colorScheme = darkColorScheme(
                background = Ink, surface = Panel, surfaceVariant = PanelSoft,
                primary = Accent, secondary = Cyan,
                onBackground = White, onSurface = White
            )) {
                Surface(Modifier.fillMaxSize(), color = Ink) {
                    if (showLaunchIntro) {
                        LoginRevealScreen()
                    } else if (!signedIn && offlineEntries.none { it.status == "Ready" }) {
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
                                            else { api.signIn(email.trim(), password); "Welcome back to MANIFEST!" }
                                        }
                                        if (api.hasSession()) {
                                            restoredFirstRunSession = false
                                            guideAccountId = api.localOnboardingAccountId().orEmpty()
                                            showLoginReveal = true; signedIn = true
                                        } else notice = result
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
                    } else if (firstRunBlocksApp) {
                        Box(Modifier.fillMaxSize().background(Color.Black))
                    } else if (selected != null && isPlayerOpen) {
                        val currentMovie = selected!!
                        FullscreenPlayerScreen(
                            movie = currentMovie, player = player, probedDurations = probedDurations,
                            quality = playerQuality, onQuality = { value ->
                                playerQuality = value
                                getSharedPreferences("oaflix_viewer_settings", MODE_PRIVATE).edit().putString("video_quality", value).apply()
                            },
                            subtitles = if (playingTrailer) emptyList() else currentMovie.subtitles, subtitleSelection = subtitleSelection,
                            subtitleMessage = subtitlePlaybackMessage, onSubtitle = { value ->
                                if (subtitleSelection == value && subtitlePlaybackMessage.isNotBlank()) playbackRetry++
                                else subtitleSelection = value
                            },
                            audioTracks = currentMovie.audioTracks, audioSelection = audioSelection, onAudio = { value ->
                                audioSelection = value
                            },
                            playbackSpeed = playbackSpeed, onSpeed = { playbackSpeed = it },
                            hasNext = !playingTrailer && nextPlayableContent != null,
                            nextLabel = nextPlayableContent?.let {
                                if (it.contentType == "movie_part") "PART ${it.partNumber ?: 1}"
                                else "S${it.seasonNumber ?: 1} · EP${it.episodeNumber ?: 1}"
                            } ?: "",
                            autoPlayNext = autoPlayNext, nextCancelled = nextCancelled, onCancelNext = { nextCancelled = true },
                            onAutoPlayNext = {
                                autoPlayNext = it
                                if (it) nextCancelled = false
                                getSharedPreferences("oaflix_viewer_settings", MODE_PRIVATE).edit().putBoolean("auto_next", it).apply()
                            },
                            playbackMessage = playbackPreparationMessage,
                            preparingPlayback = playbackPreparationMessage.isBlank() && (playbackPreparing || resolvedPlaybackKey != (currentMovie.id to playingTrailer)),
                            onRetryPlayback = { retryCurrentPlayback() },
                            locked = isPlayerLocked, onLock = { isPlayerLocked = !isPlayerLocked },
                            brightness = playerBrightness, onBrightness = { value ->
                                playerBrightness = value.coerceIn(0.1f, 1f)
                                window.attributes = window.attributes.apply { screenBrightness = playerBrightness }
                            },
                            volume = playerVolume, onVolume = { value ->
                                val maxVolume = audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val targetVolume = (value.coerceIn(0f, 1f) * maxVolume).let { kotlin.math.round(it).toInt() }.coerceIn(0, maxVolume)
                                audioManager.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, targetVolume, 0)
                                playerVolume = targetVolume.toFloat() / maxVolume.toFloat()
                            },
                            onBack = { closePlayerAndSave() },
                            onNext = {
                                if (selected?.id == currentMovie.id && !playingTrailer)
                                    nextPlayableContent?.let { resumeRequested = false; selected = it; playingTrailer = false }
                            },
                            isShort = currentMovie.contentType == "short_clip",
                            hasNextShort = nextShortClip != null,
                            onNextShort = {
                                if (selected?.id == currentMovie.id && currentMovie.contentType == "short_clip")
                                    nextShortClip?.let { resumeRequested = false; selected = it; playingTrailer = false }
                            }
                        )
                    } else if (selected != null) {
                        val selectedMovie = selected!!
                        val relatedItems = when (selectedMovie.contentType) {
                            "episode" -> movies.filter { it.contentType == "episode" && it.parentContentId == selectedMovie.parentContentId && it.isAvailable }
                                .sortedWith(compareBy<Movie> { it.seasonNumber ?: 0 }.thenBy { it.episodeNumber ?: 0 })
                            "movie_part" -> movies.filter { it.contentType == "movie_part" && it.parentContentId == selectedMovie.parentContentId && it.isAvailable }
                                .sortedBy { it.partNumber ?: 0 }
                            "movie" -> movies.filter { it.contentType == "movie_part" && it.parentContentId == selectedMovie.id && it.isAvailable }
                                .sortedBy { it.partNumber ?: 0 }
                            else -> emptyList()
                        }
                        val seriesEpisodes = if (selectedMovie.contentType == "series") movies.filter { it.contentType == "episode" && it.parentContentId == selectedMovie.id && it.isAvailable }
                            .sortedWith(compareBy<Movie> { it.seasonNumber ?: 0 }.thenBy { it.episodeNumber ?: 0 }) else emptyList()
                        val movieParts = if (selectedMovie.contentType == "movie") relatedItems else emptyList()
                        MovieDetail(
                            movie = selectedMovie,
                            resumePosition = watchPositions[selectedMovie.id] ?: 0L,
                            isLiked = selectedMovie.id in likedIds,
                            downloadEntries = offlineEntries.associateBy { it.movie.id },
                            startingDownloads = startingDownloads,
                            message = featureMessage,
                            playbackMessage = playbackPreparationMessage,
                            hasOfflineVideo = offlineUris[selectedMovie.id] != null,
                            refreshingEpisodes = refreshingEpisodes,
                            episodeRefreshError = episodeRefreshError,
                            onRefreshEpisodes = { episodeRefreshAttempt++ },
                            relatedItems = relatedItems,
                            seriesEpisodes = seriesEpisodes,
                            movieParts = movieParts,
                            onOpenContent = {
                                resumeRequested = true
                                selected = it; playingTrailer = false
                                isPlayerOpen = MovieDetailPolicy.canPlayFeature(it, offlineUris[it.id] != null)
                            },
                            onPlay = {
                                if (MovieDetailPolicy.canPlayFeature(selectedMovie, offlineUris[selectedMovie.id] != null)) {
                                    resumeRequested = true
                                    playingTrailer = false
                                    isPlayerOpen = true
                                    featureMessage = ""
                                }
                            },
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
                            onPlayTrailer = {
                                if (MovieDetailPolicy.canPlayTrailer(selectedMovie)) {
                                    resumeRequested = false
                                    playingTrailer = true
                                    featureMessage = ""; playbackPreparationMessage = ""
                                    playbackRetry++; isPlayerOpen = true
                                }
                            },
                            onDownload = ::downloadTitle,
                            onBack = { selected = null; playingTrailer = false; isPlayerOpen = false }
                        )
                    } else {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val wide = maxWidth >= 700.dp
                            Row(Modifier.fillMaxSize()) {
                                if (wide) Sidebar(selectedTab, profileAvatar) {
                                    screenBackStack.clear()
                                    if (it == "Discover") discoverGenre = null
                                    selectedTab = it
                                    if (it != "Home") recordViewerGuide("viewer.home-navigation","section-opened")
                                }
                                Column(Modifier.weight(1f).fillMaxHeight()) {
                                    AppHeader(
                                        title = when (selectedTab) { "Profile" -> "My MANIFEST"; "Notification Inbox" -> "Notifications"; "Discover" -> discoverGenre ?: "Discover"; else -> selectedTab },
                                        onDownloads = { navigateTo("Downloads") },
                                        onNotifications = { navigateTo("Notification Inbox") },
                                        unreadNotifications = viewerNotifications.count { !it.read },
                                        refreshing = busy,
                                        onRefresh = { refreshViewerData() },
                                        onBack = if ((selectedTab == "Discover" && screenBackStack.isNotEmpty()) || selectedTab in listOf("Account", "History", "App Updates", "App Settings", "Help", "Notification Inbox", "Notification Preferences", "Edit Profile", "Viewer Feedback", "Become a Creator")) ({ goBack() }) else null
                                    )
                                    Box(Modifier.weight(1f).fillMaxWidth()) {
                                    when (selectedTab) {
                                        "Home" -> HomeScreen(
                                            movies, watchPositions.keys.mapNotNull { id -> movies.firstOrNull { it.id == id && it.isAvailable } }.filter { (watchPositions[it.id] ?: 0L) > 0L }, watchPositions,
                                            movies.filter { it.id in likedIds }, reminderIds, busy, error, { selected = it }, { movie ->
                                                resumeRequested = true; selected = movie; playingTrailer = false; isPlayerOpen = true; featureMessage = ""
                                            }, { movie ->
                                                val next = movie.id !in likedIds
                                                lifecycleScope.launch {
                                                    try {
                                                        withContext(Dispatchers.IO) { api.setMovieLiked(movie.id, next) }
                                                        likedIds = if (next) likedIds + movie.id else likedIds - movie.id
                                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not update My List." }
                                                }
                                            }, { movie ->
                                                val next = movie.id !in reminderIds
                                                lifecycleScope.launch {
                                                    try {
                                                        withContext(Dispatchers.IO) { api.setMovieReminder(movie.id, next) }
                                                        reminderIds = if (next) reminderIds + movie.id else reminderIds - movie.id
                                                        if (next) recordViewerGuide("viewer.downloads-reminders","reminder-saved")
                                                        featureMessage = if (next) "Release reminder saved." else "Release reminder cancelled."
                                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not update your reminder." }
                                                }
                                            }, { openDiscover() }, { selectedTab = "Shorts" }, { openGenre(it) }
                                        )
                                        "Shorts" -> ShortsScreen(movies.filter { it.contentType == "short_clip" && it.isAvailable }, busy, api) { movie ->
                                            resumeRequested = false; selected = movie; playingTrailer = false; isPlayerOpen = true; featureMessage = ""
                                        }
                                        "Discover" -> DiscoverScreen(movies, query, { query = it }, discoverGenre, { discoverGenre = it }, { selected = it }, {
                                             refreshViewerData()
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
                                                        resumeRequested = false
                                                        playingTrailer = false
                                                        selected = entry.movie
                                                        featureMessage = ""
                                                        isPlayerOpen = true
                                                    } else {
                                                        featureMessage = "This download is no longer available. Refresh Downloads and download the title again."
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
                                            accountEmail, profileName, profileAvatar,
                                            { navigateTo("Edit Profile") },
                                            { navigateTo("App Settings") },
                                            { navigateTo("History") },
                                            { navigateTo("Account") },
                                            { navigateTo("Help") },
                                            { navigateTo("App Updates") },
                                            { navigateTo("Viewer Feedback") },
                                            { navigateTo("Become a Creator") },
                                            { showSignOutDialog = true }
                                        )
                                        "Viewer Feedback" -> ViewerFeedbackScreen(
                                            busy = busy, message = featureMessage,
                                            onBack = { goBack() },
                                            onSubmit = { category, subject, message ->
                                                lifecycleScope.launch {
                                                    busy = true; featureMessage = ""
                                                    try {
                                                        withContext(Dispatchers.IO) { api.submitViewerFeedback(category, subject, message) }
                                                        featureMessage = "Thank you. Your feedback has been sent to the MANIFEST team."
                                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not send feedback. Please try again." }
                                                    busy = false
                                                }
                                            }
                                        )
                                        "Become a Creator" -> CreatorApplicationScreen(
                                            busy = busy, message = featureMessage, onBack = { goBack() },
                                            onSubmit = { name, whatsapp, phone, email, introduction, creatorType, portfolioUrl ->
                                                lifecycleScope.launch {
                                                    busy = true; featureMessage = ""
                                                    try {
                                                        withContext(Dispatchers.IO) { api.submitCreatorApplication(name, whatsapp, phone, email, introduction, creatorType, portfolioUrl) }
                                                        featureMessage = "Your Creator application has been submitted. The MANIFEST team will contact you."
                                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not submit your application. Please try again." }
                                                    busy = false
                                                }
                                            }
                                        )
                                        "Edit Profile" -> EditProfileScreen(
                                            profileName, profileAvatar, featureMessage, { goBack() },
                                            { uri ->
                                                lifecycleScope.launch {
                                                    busy = true
                                                    featureMessage = "Preparing your profile photo…"
                                                    try {
                                                        val url = withContext(Dispatchers.IO) {
                                                            api.uploadProfileAvatar(this@MainActivity, uri)
                                                        }
                                                        withContext(Dispatchers.IO) { api.saveProfile(profileName, url) }
                                                        val refreshed = withContext(Dispatchers.IO) { api.currentUserDetails() }
                                                        val savedAvatar = refreshed["avatar_url"].orEmpty()
                                                        if (savedAvatar.isBlank()) {
                                                            throw java.io.IOException("The photo uploaded, but your profile did not return the saved image. Please try again.")
                                                        }
                                                        profileName = refreshed["display_name"].orEmpty()
                                                        profileAvatar = "$savedAvatar?updated=${System.currentTimeMillis()}"
                                                        featureMessage = "Profile photo saved successfully."
                                                    } catch (e: Exception) {
                                                        featureMessage = e.message?.takeIf { it.isNotBlank() }
                                                            ?: "Could not upload your profile photo. Please try again."
                                                    } finally {
                                                        busy = false
                                                    }
                                                }
                                            },
                                            { name ->
                                                lifecycleScope.launch {
                                                    busy = true
                                                    try {
                                                        withContext(Dispatchers.IO) { api.saveProfile(name, null) }
                                                        profileName = name.trim()
                                                        goBack()
                                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not save profile." }
                                                    busy = false
                                                }
                                            }, busy
                                        )
                                        "Account" -> AccountScreen(accountEmail, accountCreatedAt, { goBack() },
                                            { current, next ->
                                                lifecycleScope.launch {
                                                    busy = true
                                                    try {
                                                        withContext(Dispatchers.IO) { api.changeEmail(current, next) }
                                                        featureMessage = "Confirmation email sent. Verify the new address, then sign in with it."
                                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not update email." }
                                                    busy = false
                                                }
                                            },
                                            { current, next ->
                                                lifecycleScope.launch {
                                                    busy = true
                                                    try {
                                                        withContext(Dispatchers.IO) { api.changePassword(current, next) }
                                                        featureMessage = "Password updated successfully."
                                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not update password." }
                                                    busy = false
                                                }
                                            }, busy, featureMessage,
                                            { current ->
                                                lifecycleScope.launch {
                                                    busy = true
                                                    try {
                                                        withContext(Dispatchers.IO) { api.deleteAccount(current) }
                                                        withContext(Dispatchers.IO) { offlineManager.clearAll() }
                                                        offlineEntries = emptyList()
                                                        offlineUris = emptyMap()
                                                        signedIn = false
                                                        selectedTab = "Home"
                                                        featureMessage = ""
                                                        notice = "Your MANIFEST account has been deleted."
                                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not delete account." }
                                                    busy = false
                                                }
                                            })
                                        "History" -> WatchHistoryScreen(
                                            viewedIds.mapNotNull { id -> movies.firstOrNull { it.id == id } },
                                            watchPositions, viewedDates,
                                            onMovie = { selected = it },
                                            onResume = { movie -> resumeRequested = true; selected = movie; playingTrailer = false; isPlayerOpen = true; featureMessage = "" },
                                            onRemove = { movie ->
                                                lifecycleScope.launch {
                                                    try {
                                                        withContext(Dispatchers.IO) { api.removeMovieViews(movie.id) }
                                                        viewedIds = viewedIds.filterNot { it == movie.id }
                                                        viewedDates = viewedDates - movie.id
                                                        watchPositions = watchPositions - movie.id
                                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not remove this title." }
                                                }
                                            },
                                            onClear = {
                                                lifecycleScope.launch {
                                                    try {
                                                        withContext(Dispatchers.IO) { api.clearMovieViews() }
                                                        viewedIds = emptyList()
                                                        viewedDates = emptyMap()
                                                        watchPositions = emptyMap()
                                                    } catch (e: Exception) { featureMessage = e.message ?: "Could not clear watch history." }
                                                }
                                            }
                                        )
                                        "Help" -> HelpSupportScreen { destination -> navigateTo(destination) }
                                        "App Settings" -> AppSettingsScreen { navigateTo("Notification Preferences") }
                                        "App Updates" -> UpdatesScreen(updateMessage, updateState, updateDownloadProgress, {
                                            when (updateState) {
                                                UpdateState.AVAILABLE, UpdateState.REQUIRED_AVAILABLE -> updater.downloadUpdate()
                                                UpdateState.READY_TO_INSTALL -> updater.installPendingUpdate()
                                                UpdateState.IDLE, UpdateState.CHECK_FAILED -> updater.checkForUpdates(forceRefresh = true)
                                                else -> Unit
                                            }
                                        })
                                        "Notification Inbox" -> NotificationInboxScreen(
                                            notifications = viewerNotifications,
                                            catalogue = movies,
                                            onRead = ::markViewerNotificationRead,
                                            onMarkAllRead = {
                                                lifecycleScope.launch {
                                                    try {
                                                        withContext(Dispatchers.IO) { api.markAllReleaseNotificationsRead() }
                                                        viewerNotifications.indices.forEach { index ->
                                                            viewerNotifications[index] = viewerNotifications[index].copy(read = true)
                                                        }
                                                        persistViewerNotifications()
                                                    } catch (e: Exception) {
                                                        featureMessage = e.message ?: "Could not mark notifications as read."
                                                    }
                                                }
                                            },
                                            onOpenUpdate = { id -> markViewerNotificationRead(id); navigateTo("App Updates") },
                                            onOpenMovie = { movieId ->
                                                val notificationId = viewerNotifications.firstOrNull { it.movieId == movieId }?.id
                                                if (!notificationId.isNullOrBlank()) markViewerNotificationRead(notificationId)
                                                val match = movies.firstOrNull { it.id == movieId }
                                                if (match != null) selected = match
                                                else lifecycleScope.launch {
                                                    runCatching { withContext(Dispatchers.IO) { api.movies() } }
                                                        .onSuccess { refreshed -> movies = refreshed; selected = refreshed.firstOrNull { it.id == movieId } }
                                                }
                                            }
                                        )
                                        "Notification Preferences" -> NotificationSettingsScreen { category, enabled ->
                                            lifecycleScope.launch(Dispatchers.IO) { runCatching { api.setPushPreference(category, enabled) } }
                                        }
                                        else -> HomeScreen(movies, watchPositions.keys.mapNotNull { id -> movies.firstOrNull { it.id == id && it.isAvailable } }.filter { (watchPositions[it.id] ?: 0L) > 0L }, watchPositions, movies.filter { it.id in likedIds }, reminderIds, busy, error, { selected = it }, { movie -> resumeRequested = true; selected = movie; playingTrailer = false; isPlayerOpen = true; featureMessage = "" }, { movie ->
                                            val next = movie.id !in likedIds
                                            lifecycleScope.launch {
                                                try {
                                                    withContext(Dispatchers.IO) { api.setMovieLiked(movie.id, next) }
                                                    likedIds = if (next) likedIds + movie.id else likedIds - movie.id
                                                } catch (e: Exception) { featureMessage = e.message ?: "Could not update My List." }
                                            }
                                        }, { movie ->
                                            val next = movie.id !in reminderIds
                                            lifecycleScope.launch {
                                                try {
                                                    withContext(Dispatchers.IO) { api.setMovieReminder(movie.id, next) }
                                                    reminderIds = if (next) reminderIds + movie.id else reminderIds - movie.id
                                                        if (next) recordViewerGuide("viewer.downloads-reminders","reminder-saved")
                                                    featureMessage = if (next) "Release reminder saved." else "Release reminder cancelled."
                                                } catch (e: Exception) { featureMessage = e.message ?: "Could not update your reminder." }
                                            }
                                        }, { openDiscover() }, { selectedTab = "Shorts" }, { openGenre(it) })
                                    }
                                    }
                                    if (!wide) {
                                        FloatingViewerNavigation(selectedTab, profileAvatar) {
                                            screenBackStack.clear()
                                            if (it == "Discover") discoverGenre = null
                                            selectedTab = it
                                            if (it != "Home") recordViewerGuide("viewer.home-navigation","section-opened")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (showSignOutDialog) {
                    AlertDialog(
                        onDismissRequest = { showSignOutDialog = false },
                        title = { Text("Sign out of MANIFEST?") },
                        text = { Text("You'll need to sign in again to access your account and downloads.") },
                        confirmButton = { TextButton(onClick = {
                            showSignOutDialog = false
                            api.signOut()
                            signedIn = false
                            guideAccountId = ""
                            screenBackStack.clear()
                        }) { Text("SIGN OUT", color = Accent) } },
                        dismissButton = { TextButton(onClick = { showSignOutDialog = false }) { Text("CANCEL") } }
                    )
                }
            }
            if (showOptionalUpdatePrompt && updateState == UpdateState.AVAILABLE) {
                AlertDialog(
                    onDismissRequest = { deferOptionalUpdate() },
                    title = { Text("MANIFEST update available", fontWeight = FontWeight.ExtraBold) },
                    text = { Text("MANIFEST $optionalUpdatePromptVersion is ready. Update now or choose NOT NOW. After three postponements, the next new release will be required.", color = Muted) },
                    confirmButton = {
                        TextButton(onClick = { showOptionalUpdatePrompt = false; if (signedIn) navigateTo("App Updates"); updater.downloadUpdate() }) {
                            Text("UPDATE NOW", color = Accent, fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { deferOptionalUpdate() }) { Text("NOT NOW") }
                    }
                )
            }
            if (updateState == UpdateState.REQUIRED_AVAILABLE) {
                AlertDialog(
                    onDismissRequest = { },
                    title = { Text("MANIFEST update required", fontWeight = FontWeight.ExtraBold) },
                    text = { Text(updateMessage + "\n\nThis release is required after repeated postponements or because it was marked mandatory. MANIFEST remains locked until the update is installed.", color = Muted) },
                    confirmButton = {
                        TextButton(onClick = { if (signedIn) navigateTo("App Updates"); updater.downloadUpdate() }) {
                            Text("DOWNLOAD REQUIRED UPDATE", color = Accent, fontWeight = FontWeight.Bold)
                        }
                    }
                )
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
    var passwordVisible by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF160407), Color(0xFF080808), Color.Black))
        )
    ) {
        Box(
            Modifier.fillMaxWidth().height(330.dp).align(Alignment.TopCenter)
                .background(Brush.radialGradient(listOf(Color(0x44E50914), Color.Transparent)))
        )
        Column(
            Modifier.fillMaxWidth().widthIn(max = 460.dp).align(Alignment.Center)
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            androidx.compose.foundation.Image(
                painterResource(R.drawable.manifest_wordmark),
                "MANIFEST",
                Modifier.height(48.dp).width(238.dp)
            )
            Text(
                "CINEMA, REIMAGINED",
                color = Color(0xFFE50914),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                modifier = Modifier.padding(top = 9.dp)
            )
            Spacer(Modifier.height(28.dp))
            Column(
                Modifier.fillMaxWidth()
                    .border(BorderStroke(1.dp, Color(0xFF3A2025)), RoundedCornerShape(24.dp))
                    .background(Color(0xF0121113), RoundedCornerShape(24.dp))
                    .padding(horizontal = 22.dp, vertical = 24.dp)
            ) {
                Text(
                    if (creatingAccount) "YOUR STORY STARTS HERE" else "WELCOME BACK",
                    color = Color(0xFFE85A68),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.2.sp
                )
                Text(
                    if (creatingAccount) "Join the experience." else "Enter the story.",
                    fontSize = 27.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = White,
                    modifier = Modifier.padding(top = 10.dp)
                )
                Text(
                    if (creatingAccount) "Create your free MANIFEST account and discover your next favourite." else "Sign in and continue watching what you love.",
                    color = Muted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 6.dp, bottom = 22.dp)
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = onEmail,
                    label = { Text("Email address") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(13.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = Color(0xFF484047),
                        focusedLabelColor = Accent,
                        cursorColor = Accent
                    )
                )
                Spacer(Modifier.height(13.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = onPassword,
                    label = { Text("Password") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    visualTransformation = if (passwordVisible) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { passwordVisible = !passwordVisible }) {
                            Text(if (passwordVisible) "HIDE" else "SHOW", color = Color(0xFFE85A68), fontSize = 10.sp)
                        }
                    },
                    shape = RoundedCornerShape(13.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = Color(0xFF484047),
                        focusedLabelColor = Accent,
                        cursorColor = Accent
                    )
                )
                if (error.isNotBlank()) Text(error, color = Color(0xFFFF8296), fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
                if (notice.isNotBlank()) Text(notice, color = Color(0xFF8BE0B2), fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onSubmit,
                    enabled = !busy && email.isNotBlank() && (if (creatingAccount) password.length >= 8 else password.isNotEmpty()),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent)
                ) {
                    Text(
                        if (busy) "PLEASE WAIT…" else if (creatingAccount) "CREATE ACCOUNT  →" else "SIGN IN  →",
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
                if (!creatingAccount) TextButton(onClick = onForgotPassword, enabled = !busy, modifier = Modifier.align(Alignment.End)) {
                    Text("Forgot password?", color = Muted, fontSize = 12.sp)
                }
                HorizontalDivider(color = Color(0xFF30282D), modifier = Modifier.padding(top = 7.dp, bottom = 8.dp))
                TextButton(onClick = onToggleMode, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(
                        if (creatingAccount) "Already have an account?  SIGN IN" else "NEW TO MANIFEST?  CREATE ACCOUNT",
                        color = White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = .6.sp
                    )
                }
            }
            Text(
                "A WORLD OF STORIES. ONE DESTINATION.",
                color = Color(0xFF777177),
                fontSize = 9.sp,
                letterSpacing = 1.5.sp,
                modifier = Modifier.padding(top = 20.dp)
            )
        }
    }
}

@Composable
private fun AppHeader(title: String, onDownloads: () -> Unit, onNotifications: () -> Unit, unreadNotifications: Int = 0, refreshing: Boolean = false, onRefresh: () -> Unit = {}, onBack: (() -> Unit)? = null) {
    val guide = currentViewerWalkthrough()
    Column(
        Modifier.fillMaxWidth().background(Ink).padding(start = 18.dp, end = 18.dp, top = 11.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = White) }
            } else {
                Image(
                    painter = painterResource(R.drawable.manifest_wordmark),
                    contentDescription = "MANIFEST",
                    modifier = Modifier.width(124.dp).height(26.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            if (title != "Notifications") {
                IconButton(onClick = onRefresh, enabled = !refreshing, modifier = Modifier.size(44.dp)) {
                    Text(if (refreshing) "…" else "↻", color = Accent, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onDownloads, modifier = Modifier.walkthroughSpotlight("viewer.downloads-reminders","Downloads","Open your offline downloads library.",Accent.toArgb(),guide?.session?.has("downloads-opened") == false)) { Icon(Icons.Filled.Download, contentDescription = "Downloads", tint = White) }
                IconButton(onClick = onNotifications) {
                    Box {
                        Icon(Icons.Filled.Notifications, contentDescription = "Notifications", tint = White)
                        if (unreadNotifications > 0) {
                            Box(Modifier.align(Alignment.TopEnd).size(10.dp).clip(RoundedCornerShape(50)).background(Accent))
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).walkthroughSpotlight("viewer.home-navigation","Navigation","You opened a different section.",Accent.toArgb(),guide?.session?.complete==true), maxLines = 1)
            if (guide?.session?.current != null) TextButton(onClick={guide.session.skip()}) { Text("Skip guide",fontSize=10.sp) }
        }
    }
}

@Composable
private fun FloatingViewerNavigation(selected: String, avatarUrl: String, onSelect: (String) -> Unit) {
    val guide = currentViewerWalkthrough()
    Row(
        Modifier.fillMaxWidth().background(Ink).padding(start = 15.dp, end = 15.dp, top = 5.dp, bottom = 10.dp)
            .clip(RoundedCornerShape(42.dp)).background(Color(0xFF292929)).padding(horizontal = 5.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        viewerTabs.forEach { tab ->
            val active = selected == tab
            Column(
                Modifier.weight(1f).walkthroughSpotlight("viewer.home-navigation","Navigation","Tap Discover to open another section.",Accent.toArgb(),tab=="Discover" && guide?.session?.complete==false).clip(RoundedCornerShape(32.dp))
                    .background(if (active) Color(0xFF3A3A3A) else Color.Transparent)
                    .clickable { onSelect(tab) }.padding(horizontal = 2.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (tab == "Profile" && avatarUrl.isNotBlank()) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = "Profile",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.size(24.dp).clip(CircleShape)
                    )
                } else {
                    Icon(when (tab) {
                        "Home" -> Icons.Filled.Home
                        "Shorts" -> Icons.Filled.PlayArrow
                        "Discover" -> Icons.Filled.Explore
                        "My List" -> Icons.Filled.Favorite
                        "Downloads" -> Icons.Filled.Download
                        else -> Icons.Filled.Person
                    }, contentDescription = tab, tint = if (active) White else Color(0xFFAAAAAA), modifier = Modifier.size(24.dp))
                }
                Text(tab, color = if (active) White else Color(0xFFB8B8B8),
                    fontSize = 9.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1)
            }
        }
    }
}

@Composable
private fun Sidebar(selected: String, avatarUrl: String, onSelect: (String) -> Unit) {
    val guide = currentViewerWalkthrough()
    Column(Modifier.width(224.dp).fillMaxHeight().background(Panel).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 14.dp)) {
            Image(painter = painterResource(R.drawable.ic_launcher_foreground), contentDescription = "MANIFEST M", contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(10.dp))
            Image(painter = painterResource(R.drawable.manifest_wordmark), contentDescription = "MANIFEST", contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.width(126.dp).height(26.dp))
        }
        Text("YOUR ENTERTAINMENT UNIVERSE", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 24.dp))
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            (viewerTabs + listOf("App Updates")).forEach { tab ->
                val active = selected == tab
                Row(Modifier.fillMaxWidth().walkthroughSpotlight("viewer.home-navigation","Navigation","Tap Discover to browse the catalogue.",Accent.toArgb(),tab=="Discover" && guide?.session?.complete==false).clip(RoundedCornerShape(10.dp))
                    .background(if (active) Color(0xFF303030) else Color.Transparent)
                    .clickable { onSelect(tab) }.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (tab == "Profile" && avatarUrl.isNotBlank()) {
                        AsyncImage(
                            model = avatarUrl,
                            contentDescription = "Profile",
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(22.dp).clip(CircleShape)
                        )
                    } else {
                        Icon(if (tab == "App Updates") Icons.Filled.SystemUpdate else when (tab) {
                            "Home" -> Icons.Filled.Home
                            "Shorts" -> Icons.Filled.PlayArrow
                            "Discover" -> Icons.Filled.Explore
                            "My List" -> Icons.Filled.Favorite
                            "Downloads" -> Icons.Filled.Download
                            else -> Icons.Filled.Person
                        }, contentDescription = tab, tint = if (active) White else Muted, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(tab, color = if (active) White else Muted,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
        Text("Developed by DEVLYON", color = Muted, fontSize = 10.sp,
            modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun HomeScreen(
    movies: List<Movie>, continueWatching: List<Movie>, positions: Map<String, Long>,
    likedMovies: List<Movie>, reminderIds: Set<String>, busy: Boolean, error: String, onMovie: (Movie) -> Unit,
    onResume: (Movie) -> Unit, onToggleLike: (Movie) -> Unit, onToggleReminder: (Movie) -> Unit, onDiscover: () -> Unit, onShorts: () -> Unit, onGenre: (String) -> Unit
) {
    val shortClips = movies.filter { it.contentType == "short_clip" && it.isAvailable }
    val allHomepageTitles = movies.filter { (it.contentType == "movie" || it.contentType == "series") && it.isAvailable }
    val availableGenres = ViewerGenres.unique(allHomepageTitles.flatMap { it.genres }).sortedBy { ViewerGenres.key(it) }
    val homepageTitles = allHomepageTitles
    val guide = currentViewerWalkthrough()
    val guideListState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Catalogue API filters out anything not published and admin-approved.
    val featuredTitles = movies.filter { (it.contentType == "movie" || it.contentType == "series") && it.featured }
    val featuredIds = featuredTitles.map { it.id }
    var activeFeaturedIndex by remember(featuredIds) { mutableIntStateOf(0) }
    LaunchedEffect(featuredIds) {
        if (featuredTitles.size > 1) {
            while (true) {
                delay(4000L)
                activeFeaturedIndex = (activeFeaturedIndex + 1) % featuredTitles.size
            }
        }
    }
    val hero = if (featuredTitles.isNotEmpty()) featuredTitles[activeFeaturedIndex.coerceIn(0, featuredTitles.lastIndex)]
        else homepageTitles.firstOrNull { it.contentType == "movie" }
            ?: homepageTitles.firstOrNull { it.contentType == "series" }
    val cinematicTransition = rememberInfiniteTransition(label = "hero-cinematic-zoom")
    val heroZoom by cinematicTransition.animateFloat(
        initialValue = 1.035f, targetValue = 1.17f,
        animationSpec = infiniteRepeatable(animation = tween(7200, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
        label = "heroZoom"
    )
    val upcomingForGuide = movies.filter { !it.isAvailable && (it.contentType == "movie" || it.contentType == "series") }
    LaunchedEffect(guide?.session?.current, guide?.revision, hero?.id, continueWatching.size, upcomingForGuide.size) {
        val before = (if (availableGenres.isNotEmpty()) 1 else 0) + (if (hero != null || busy || homepageTitles.isEmpty()) 1 else 0)
        when (guide?.session?.current) {
            "viewer.featured" -> if (hero != null) guideListState.scrollToItem(if (availableGenres.isNotEmpty()) 1 else 0)
            "viewer.continue-watching" -> if (continueWatching.isNotEmpty()) guideListState.scrollToItem(before + (if (upcomingForGuide.isNotEmpty()) 2 else 0) + 1)
            "viewer.downloads-reminders" -> if (guide.session.has("downloads-opened") && upcomingForGuide.isNotEmpty()) guideListState.scrollToItem(before + 1)
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = guideListState,
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (availableGenres.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 17.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    item {
                        GenrePill("For You", true) { /* Already on the For You page. */ }
                    }
                    items(availableGenres.take(14)) { genre ->
                        GenrePill(genre, false) { onGenre(genre) }
                    }
                }
            }
        }
        if (hero != null) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 5.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(460.dp)
                        .clip(RoundedCornerShape(17.dp)).background(Panel)
                        .pointerInput(featuredIds, activeFeaturedIndex) {
                            var dragDistance = 0f
                            detectHorizontalDragGestures(
                                onHorizontalDrag = { _, amount -> dragDistance += amount },
                                onDragEnd = {
                                    if (kotlin.math.abs(dragDistance) > 55f && featuredTitles.size > 1) {
                                        activeFeaturedIndex = if (dragDistance < 0f)
                                            (activeFeaturedIndex + 1) % featuredTitles.size
                                        else (activeFeaturedIndex - 1 + featuredTitles.size) % featuredTitles.size
                                    }
                                    dragDistance = 0f
                                }
                            )
                        }
                ) {
                    AsyncImage(
                        model = hero.backdrop?.takeIf { it.isNotBlank() },
                        contentDescription = hero.title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = heroZoom
                            scaleY = heroZoom
                        }
                    )
                    Image(painter = painterResource(R.drawable.ic_launcher_foreground), contentDescription = "MANIFEST M", contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.align(Alignment.TopStart).padding(14.dp).size(32.dp).alpha(0.96f))
                    Box(Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color(0x22000000),
                            0.42f to Color(0x11000000),
                            0.68f to Color(0x99000000),
                            1f to Ink
                        )
                    ))
                    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp)) {
                        Text(if (hero.featured) "FEATURED ON MANIFEST" else "NOW ON MANIFEST", color = White, fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp)
                        Text(hero.title.uppercase(), color = White, fontSize = 29.sp, lineHeight = 32.sp,
                            fontWeight = FontWeight.Black, maxLines = 2,
                            modifier = Modifier.padding(top = 5.dp))
                        Text(hero.synopsis?.takeIf { it.isNotBlank() } ?: "Discover ${hero.title} on MANIFEST.",
                            color = Color(0xFFE5E5E5), fontSize = 12.sp, lineHeight = 17.sp,
                            maxLines = 2, modifier = Modifier.padding(top = 6.dp))
                        val details = listOfNotNull(
                            hero.contentRating,
                            hero.genres.takeIf { it.isNotEmpty() }?.take(3)?.joinToString("  •  "),
                            hero.runtimeMinutes?.let { "$it min" }
                        )
                        if (details.isNotEmpty()) Text(details.joinToString("  •  "), color = Color(0xFFE1E1E1),
                            fontSize = 9.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                        if (hero.contentWarnings.isNotEmpty()) Text(
                            "CONTENT INFO  •  ${hero.contentWarnings.take(3).joinToString("  •  ")}",
                            color = Color(0xFFFFD18A), fontSize = 9.sp, maxLines = 1,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        if (!hero.isAvailable) {
                            val releaseLabel = hero.releaseDate?.substringBefore("T")?.takeIf { it.isNotBlank() }
                            Text(if (releaseLabel != null) "COMING SOON  •  $releaseLabel" else "COMING SOON",
                                color = Color(0xFFFFC857), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 10.dp))
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 11.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (hero.isAvailable) {
                                Button(
                                    onClick = { if (guide?.session?.current == "viewer.featured") onMovie(hero) else if (ViewerPlaybackPolicy.shouldResumeFromPlayButton(positions[hero.id] ?: 0L)) onResume(hero) else onMovie(hero) }, modifier = Modifier.weight(1f).height(44.dp).walkthroughSpotlight("viewer.featured","Featured title","Open the featured movie details.",Accent.toArgb()),
                                    shape = RoundedCornerShape(5.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = White, contentColor = Color.Black)
                                ) {
                                    Text(if ((positions[hero.id] ?: 0L) > 30_000L) "▶  Resume" else "▶  Play", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            } else {
                                if (guide?.session?.current == "viewer.featured") {
                                    Button(onClick = { onMovie(hero) }, modifier = Modifier.weight(1f).walkthroughSpotlight("viewer.featured","Featured title","Open details of this upcoming title.",Accent.toArgb())) { Text("Details") }
                                } else OutlinedButton(onClick = { onToggleReminder(hero) }, modifier = Modifier.weight(1f).height(49.dp),
                                    shape = RoundedCornerShape(5.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xB32C2C2C), contentColor = White), border = null) {
                                    Text(if (hero.id in reminderIds) "✓  Reminder Set" else "◷  Remind Me", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                            OutlinedButton(
                                onClick = { onToggleLike(hero) }, modifier = Modifier.weight(1f).height(49.dp),
                                shape = RoundedCornerShape(5.dp),
                                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xB32C2C2C), contentColor = White),
                                border = null
                            ) {
                                Text(if (hero.id in likedMovies.map { it.id }) "✓  My List" else "＋  My List", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }
                if (featuredTitles.size > 1) {
                    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp).height(14.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        featuredTitles.forEachIndexed { index, _ ->
                            Box(Modifier.padding(horizontal = 3.dp)
                                .width(if (index == activeFeaturedIndex) 19.dp else 6.dp).height(6.dp)
                                .clip(CircleShape)
                                .background(if (index == activeFeaturedIndex) Accent else Color(0xFF777777)))
                        }
                    }
                }
                }
            }
        } else if (!busy && homepageTitles.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp)
                    .clip(RoundedCornerShape(16.dp)).background(Panel).padding(22.dp)) {
                    Text("MANIFEST", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                    Text(if (error.isNotBlank()) "We couldn't load your library." else "A new world awaits.",
                        color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 9.dp))
                    Text(
                        if (error.isNotBlank()) error else "New films and series will appear here as soon as they are published. Your catalogue is ready for its first premiere.",
                        color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)
                    )
                    Text("EXPLORE DISCOVER  →", color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onDiscover).padding(top = 18.dp))
                }
            }
        } else if (busy) {
            item {
                Box(
                    Modifier.fillMaxWidth().height(330.dp).background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                modifier = Modifier.fillMaxSize(),
                                color = Accent,
                                trackColor = Color(0xFF292929),
                                strokeWidth = 7.dp
                            )
                            Text("O", color = Accent, fontSize = 31.sp, fontWeight = FontWeight.Black)
                        }
                        Text("PREPARING YOUR CINEMA", color = White, fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold, letterSpacing = 1.8.sp,
                            modifier = Modifier.padding(top = 20.dp))
                        Text("Loading films and your recommendations…", color = Muted,
                            fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
                    }
                }
            }
        }
        val comingSoonTitles = movies.filter { !it.isAvailable && (it.contentType == "movie" || it.contentType == "series") }
            .sortedBy { it.releaseDate ?: "9999" }
        if (comingSoonTitles.isNotEmpty()) {
            item { HomeSectionHeading("Coming Soon") }
            item { ComingSoonRail(comingSoonTitles, reminderIds, onToggleReminder, onMovie) }
        }
        if (continueWatching.isNotEmpty()) {
            item { HomeSectionHeading("Resume Watching") }
            item { ContinueWatchingRail(continueWatching, positions, onMovie, onResume) }
        }
        if (shortClips.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 19.dp, end = 19.dp, top = 22.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("MANIFEST SHORTS", color = White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = onShorts) { Text("VIEW ALL", color = Accent, fontWeight = FontWeight.Bold, fontSize = 10.sp) }
                }
            }
            item { MovieRail(shortClips.take(10), onMovie) }
        }
        val animationTitles = movies.filter { it.contentType == "animation" && it.isAvailable }
        if (animationTitles.isNotEmpty()) {
            item { HomeSectionHeading("MANIFEST Animation") }
            item { MovieRail(animationTitles, onMovie) }
        }
        val sermonTitles = movies.filter { it.contentType == "sermon" && it.isAvailable }
        if (sermonTitles.isNotEmpty()) {
            item { HomeSectionHeading("Sermons") }
            item { MovieRail(sermonTitles, onMovie) }
        }
        val courseTitles = movies.filter { it.contentType == "course" && it.isAvailable }
        if (courseTitles.isNotEmpty()) {
            item { HomeSectionHeading("Courses") }
            item { MovieRail(courseTitles, onMovie) }
        }
        val topTen = (featuredTitles + homepageTitles.filter { it.id !in featuredIds }).distinctBy { it.id }.take(10)
        if (topTen.isNotEmpty()) {
            item { HomeSectionHeading("Top 10 on MANIFEST") }
            item { TopTenRail(topTen, onMovie) }
        }
        val recentlyAdded = homepageTitles.filter { it.id !in featuredIds }.take(12)
        if (recentlyAdded.isNotEmpty()) {
            item { HomeSectionHeading("Recently Added") }
            item { MovieRail(recentlyAdded, onMovie, badgeLabel = "NEW ON MANIFEST") }
        }
        val tasteSeeds = (likedMovies + continueWatching).distinctBy { it.id }
        val tasteIds = tasteSeeds.map { it.id }.toSet()
        val tasteGenres = ViewerGenres.unique(tasteSeeds.flatMap { it.genres })
        val recommendations = movies.filter { candidate ->
            candidate.id !in tasteIds && tasteGenres.any { ViewerGenres.contains(candidate.genres, it) }
        }.take(12)
        if (recommendations.isNotEmpty()) {
            item { HomeSectionHeading("Recommended for You") }
            item { MovieRail(recommendations, onMovie) }
        }
        item {
            Text("DEVELOPED BY DEVLYON", color = Muted.copy(alpha = 0.65f), fontSize = 8.sp,
                letterSpacing = 1.sp, modifier = Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun ComingSoonRail(
    titles: List<Movie>, reminderIds: Set<String>,
    onToggleReminder: (Movie) -> Unit, onMovie: (Movie) -> Unit
) {
    val guide = currentViewerWalkthrough()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 17.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(titles, key = { it.id }) { movie ->
            Column(
                Modifier.width(158.dp).clip(RoundedCornerShape(12.dp))
                    .background(Panel).padding(9.dp)
            ) {
                Box(Modifier.fillMaxWidth().height(205.dp).clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF202020)).clickable { onMovie(movie) }) {
                    AsyncImage(
                        model = movie.poster,
                        contentDescription = movie.title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(Modifier.align(Alignment.TopStart).padding(7.dp)
                        .clip(RoundedCornerShape(4.dp)).background(Color(0xDD171717)).padding(horizontal = 7.dp, vertical = 4.dp)) {
                        Text("COMING SOON", color = Color(0xFFFFC857), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Text(movie.title, color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, modifier = Modifier.padding(top = 9.dp))
                val dateLabel = movie.releaseDate?.substringBefore("T")?.takeIf { it.isNotBlank() }
                Text(dateLabel?.let { "Releases $it" } ?: "Release date to be announced",
                    color = Muted, fontSize = 10.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                OutlinedButton(
                    onClick = { onToggleReminder(movie) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(38.dp).walkthroughSpotlight("viewer.downloads-reminders","Release reminder","Tap Remind Me to save a reminder for this title.",Accent.toArgb(),guide?.session?.has("downloads-opened")==true && movie.id == (titles.firstOrNull { it.id !in reminderIds } ?: titles.firstOrNull())?.id),
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = White),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Accent)
                ) {
                    Text(if (movie.id in reminderIds) "✓ Reminded" else "◷ Remind Me",
                        fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ShortsScreen(clips: List<Movie>, busy: Boolean, api: OaflixApi, onPlay: (Movie) -> Unit) {
    if (clips.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black).padding(28.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("MANIFEST SHORTS", color = White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(10.dp))
                Text(if (busy) "Loading short clips…" else "Short clips approved for release will appear here.", color = Muted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { clips.size })
    val activeClip = clips.getOrNull(pagerState.currentPage) ?: clips.first()
    val shortsPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            volume = 1f
        }
    }
    var playbackPositionMs by remember(activeClip.id) { mutableLongStateOf(0L) }
    var durationMs by remember(activeClip.id) { mutableLongStateOf(0L) }
    var trackerVisible by remember(activeClip.id) { mutableStateOf(false) }
    var trackerPulse by remember(activeClip.id) { mutableIntStateOf(0) }
    val screenTapLikes = remember(activeClip.id) { mutableIntStateOf(0) }
    var ownerTapLikesEnabled by remember { mutableStateOf(false) }
    var heartPulse by remember(activeClip.id) { mutableIntStateOf(0) }
    val heartScale = remember(activeClip.id) { Animatable(0f) }

    fun revealProgressTracker() {
        trackerVisible = true
        trackerPulse++
    }

    DisposableEffect(shortsPlayer) {
        onDispose {
            shortsPlayer.playWhenReady = false
            shortsPlayer.release()
        }
    }

    LaunchedEffect(api) {
        ownerTapLikesEnabled = withContext(Dispatchers.IO) {
            runCatching { api.currentUserEmail().equals("trademonarchofficial@gmail.com", ignoreCase = true) }.getOrDefault(false)
        }
    }

    LaunchedEffect(activeClip.id, activeClip.video) {
        val video = activeClip.video
        shortsPlayer.stop()
        shortsPlayer.clearMediaItems()
        playbackPositionMs = 0L
        durationMs = 0L
        if (!video.isNullOrBlank()) {
            shortsPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(video)))
            shortsPlayer.prepare()
            shortsPlayer.playWhenReady = true
        }
    }

    LaunchedEffect(activeClip.id, shortsPlayer) {
        while (true) {
            val duration = shortsPlayer.duration
            durationMs = duration.takeIf { it > 0L } ?: 0L
            playbackPositionMs = shortsPlayer.currentPosition.coerceAtLeast(0L)
            delay(180)
        }
    }

    LaunchedEffect(trackerPulse) {
        if (trackerPulse > 0) {
            trackerVisible = true
            delay(2300)
            trackerVisible = false
        }
    }

    LaunchedEffect(heartPulse) {
        if (heartPulse > 0) {
            heartScale.snapTo(0.35f)
            heartScale.animateTo(1.18f, tween(150))
            delay(90)
            heartScale.animateTo(0f, tween(190))
        }
    }

    VerticalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize().background(Color.Black),
        beyondViewportPageCount = 1,
        key = { index -> clips[index].id }
    ) { page ->
        val clip = clips[page]
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (page == pagerState.currentPage && !clip.video.isNullOrBlank()) {
                AndroidView(
                    factory = { viewContext ->
                        PlayerView(viewContext).apply {
                            useController = false
                            resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                            setKeepContentOnPlayerReset(true)
                            this.player = shortsPlayer
                        }
                    },
                    update = { view ->
                        if (view.player !== shortsPlayer) view.player = shortsPlayer
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AsyncImage(
                    model = clip.poster,
                    contentDescription = clip.title,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color(0x33000000),
                        0.42f to Color.Transparent,
                        1f to Color(0xDD000000)
                    )
                )
            )

            if (page == pagerState.currentPage) {
                Box(
                    Modifier.fillMaxSize().pointerInput(activeClip.id) {
                        detectTapGestures { offset ->
                            val trackerAndCaptionZone = 76.dp.toPx()
                            val actionRailZone = 82.dp.toPx()
                            if (offset.y < size.height - trackerAndCaptionZone &&
                                offset.x < size.width - actionRailZone) {
                                revealProgressTracker()
                                if (ownerTapLikesEnabled) {
                                    heartPulse++
                                    screenTapLikes.intValue++
                                    val tappedClipId = activeClip.id
                                    val tapState = screenTapLikes
                                    scope.launch {
                                        val result = withContext(Dispatchers.IO) {
                                            runCatching { api.recordShortTapLike(tappedClipId) }
                                        }
                                        if (result.isFailure) {
                                            tapState.intValue = (tapState.intValue - 1).coerceAtLeast(0)
                                            android.widget.Toast.makeText(
                                                context,
                                                result.exceptionOrNull()?.message ?: "Couldn't add this like. Try again.",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            }
                        }
                    }
                )
                if (heartScale.value > 0.01f) {
                    Text(
                        "♥",
                        color = Color.White,
                        fontSize = 82.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.align(Alignment.Center).graphicsLayer {
                            scaleX = heartScale.value
                            scaleY = heartScale.value
                            alpha = (heartScale.value / 0.8f).coerceIn(0f, 1f)
                        }
                    )
                }
            }

            Row(
                Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 15.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(painter = painterResource(R.drawable.ic_launcher_foreground), contentDescription = "MANIFEST M", contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.size(25.dp).alpha(0.96f))
                Text("SHORTS", color = White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.5.sp, modifier = Modifier.padding(start = 8.dp))
            }

            ShortEngagementControls(
                api = api,
                clip = clip,
                tapLikeCount = if (page == pagerState.currentPage) screenTapLikes.intValue else 0,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp)
            )

            Column(
                Modifier.align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 78.dp, bottom = 38.dp)
            ) {
                Text(clip.title, color = White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
                clip.synopsis?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = Color(0xFFE7E7E7), fontSize = 12.sp, lineHeight = 17.sp,
                        maxLines = 3, modifier = Modifier.padding(top = 6.dp))
                }
                Text("MANIFEST  •  SHORTS", color = Color(0xFFD4D4D4), fontSize = 9.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 9.dp))
            }

            if (page == pagerState.currentPage) {
                ShortVideoProgressTracker(
                    player = shortsPlayer,
                    positionMs = playbackPositionMs,
                    durationMs = durationMs,
                    visible = trackerVisible,
                    onInteraction = { revealProgressTracker() },
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 3.dp)
                )
            }

            if (page != pagerState.currentPage) {
                Box(Modifier.fillMaxSize().background(Color(0x22000000)))
            }
        }
    }
}

@Composable
private fun ShortVideoProgressTracker(
    player: ExoPlayer,
    positionMs: Long,
    durationMs: Long,
    visible: Boolean,
    onInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    var widthPx by remember { mutableFloatStateOf(0f) }
    val fraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val seekToPosition: (Float) -> Unit = { x ->
        if (widthPx > 0f && durationMs > 0L) {
            val ratio = (x / widthPx).coerceIn(0f, 1f)
            player.seekTo((durationMs.toDouble() * ratio).toLong())
        }
        onInteraction()
    }

    Box(
        modifier = modifier
            .height(24.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(durationMs, widthPx) {
                detectTapGestures { offset -> seekToPosition(offset.x) }
            }
            .pointerInput(durationMs, widthPx) {
                detectDragGestures(
                    onDragStart = { seekToPosition(it.x) },
                    onDrag = { change, _ ->
                        seekToPosition(change.position.x)
                        change.consume()
                    },
                    onDragEnd = { onInteraction() }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier.fillMaxWidth().height(2.dp)
                .background(Color.White.copy(alpha = 0.42f))
                .alpha(if (visible) 1f else 0f)
        )
        Box(
            Modifier.fillMaxWidth(fraction).height(2.dp)
                .background(Color.White)
                .alpha(if (visible) 1f else 0f)
        )
    }
}

private fun formatCompactCount(count: Long): String {
    val safeCount = count.coerceAtLeast(0L)
    if (safeCount < 1_000L) return safeCount.toString()
    val divisor = when { safeCount >= 999_950_000L -> 1_000_000_000.0; safeCount >= 999_950L -> 1_000_000.0; else -> 1_000.0 }
    val suffix = when { safeCount >= 999_950_000L -> "B"; safeCount >= 999_950L -> "M"; else -> "k" }
    val rounded = kotlin.math.round((safeCount.toDouble() / divisor) * 10.0) / 10.0
    val display = if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
    return "$display$suffix"
}
@Composable
private fun ShortEngagementControls(
    api: OaflixApi,
    clip: Movie,
    tapLikeCount: Int,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var likeCount by remember(clip.id) { mutableLongStateOf(0L) }
    var liked by remember(clip.id) { mutableStateOf(false) }
    var loading by remember(clip.id) { mutableStateOf(true) }
    var comments by remember(clip.id) { mutableStateOf<List<Map<String, String>>>(emptyList()) }
    var commentsOpen by remember(clip.id) { mutableStateOf(false) }
    var commentText by remember(clip.id) { mutableStateOf("") }
    var commentBusy by remember(clip.id) { mutableStateOf(false) }
    var message by remember(clip.id) { mutableStateOf("") }
    var currentUserId by remember(clip.id) { mutableStateOf("") }
    var shareBusy by remember(clip.id) { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(clip.id) {
        val engagement = withContext(Dispatchers.IO) { runCatching { api.shortEngagement(clip.id) } }
        engagement.onSuccess { likeCount = it.first; liked = it.second }.onFailure { message = it.message ?: "Couldn't load likes." }
        val loadedComments = withContext(Dispatchers.IO) { runCatching { api.shortComments(clip.id) } }
        loadedComments.onSuccess { comments = it }
        val user = withContext(Dispatchers.IO) { runCatching { api.currentUserDetails()["id"].orEmpty() } }
        user.onSuccess { currentUserId = it }
        loading = false
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(enabled = !loading) {
            val previousLiked = liked
            val previousCount = likeCount
            liked = !liked
            likeCount = (likeCount + if (liked) 1 else -1).coerceAtLeast(0)
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { api.setMovieLiked(clip.id, liked) } }
                if (result.isFailure) {
                    liked = previousLiked
                    likeCount = previousCount
                    message = result.exceptionOrNull()?.message ?: "Couldn't update your like."
                }
            }
        }.padding(5.dp)) {
            Text(if (liked) "♥" else "♡", color = if (liked) Accent else White, fontSize = 31.sp, fontWeight = FontWeight.Bold)
            Text(if (loading) "…" else formatCompactCount(likeCount + tapLikeCount), color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable {
            commentsOpen = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { api.shortComments(clip.id) } }
                result.onSuccess { comments = it }.onFailure { message = it.message ?: "Couldn't load comments." }
            }
        }.padding(5.dp)) {
            Text("●", color = White, fontSize = 24.sp)
            Text("Comments", color = White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(enabled = !shareBusy && !clip.video.isNullOrBlank()) {
            shareBusy = true
            scope.launch {
                try {
                    val source = Uri.parse(clip.video)
                    val output = ShortsWatermarkShare.export(context, source)
                    val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", output)
                    val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "video/mp4"
                        putExtra(android.content.Intent.EXTRA_STREAM, contentUri)
                        clipData = android.content.ClipData.newUri(context.contentResolver, "MANIFEST Short", contentUri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(android.content.Intent.createChooser(sendIntent, "Share MANIFEST Short"))
                } catch (error: Exception) {
                    message = error.message ?: "Could not prepare this Short for sharing."
                    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                } finally {
                    shareBusy = false
                }
            }
        }.padding(5.dp)) {
            Text("↗", color = White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
            Text(if (shareBusy) "Preparing…" else "Share", color = White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
        if (message.isNotBlank()) Text("!", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }

    if (commentsOpen) {
        AlertDialog(
            onDismissRequest = { commentsOpen = false },
            containerColor = Panel,
            title = { Text("Comments · ${comments.size}", color = White, fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    if (comments.isEmpty()) Text("Be the first to comment.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
                    else LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(comments, key = { it["id"].orEmpty() }) { item ->
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(item["author_name"].orEmpty().ifBlank { "Manifest Cinema" }, color = White, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    if (item["user_id"] == currentUserId) Text("Delete", color = Accent, fontSize = 11.sp, modifier = Modifier.clickable {
                                        val id = item["id"].orEmpty()
                                        scope.launch {
                                            val result = withContext(Dispatchers.IO) { runCatching { api.deleteShortComment(id) } }
                                            if (result.isSuccess) comments = comments.filterNot { it["id"] == id }
                                            else message = result.exceptionOrNull()?.message ?: "Couldn't delete comment."
                                        }
                                    }.padding(5.dp))
                                }
                                Text(item["body"].orEmpty(), color = Color(0xFFE0E0E0), fontSize = 13.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(value = commentText, onValueChange = { if (it.length <= 1000) commentText = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Add a comment…") }, maxLines = 3)
                    if (message.isNotBlank()) Text(message, color = Accent, fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(enabled = commentText.isNotBlank() && !commentBusy, onClick = {
                    val toPost = commentText.trim()
                    commentBusy = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { runCatching { api.postShortComment(clip.id, toPost) } }
                        if (result.isSuccess) {
                            commentText = ""
                            val refreshed = withContext(Dispatchers.IO) { runCatching { api.shortComments(clip.id) } }
                            refreshed.onSuccess { comments = it }
                            message = ""
                        } else message = result.exceptionOrNull()?.message ?: "Couldn't post comment."
                        commentBusy = false
                    }
                }) { Text(if (commentBusy) "Posting…" else "Post", color = Accent) }
            },
            dismissButton = { TextButton(onClick = { commentsOpen = false }) { Text("Close", color = White) } }
        )
    }
}

@Composable
private fun HomeSectionHeading(title: String) {
    Row(Modifier.fillMaxWidth().padding(start = 19.dp, end = 19.dp, top = 25.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(3.dp).height(21.dp).clip(RoundedCornerShape(3.dp)).background(Accent))
        Text(title, color = White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.35).sp, modifier = Modifier.padding(start = 9.dp))
    }
}

@Composable
private fun ContinueWatchingRail(movies: List<Movie>, positions: Map<String, Long>, onMovie: (Movie) -> Unit, onResume: (Movie) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(movies, key = { it.id }) { movie ->
            val duration = movie.runtimeMinutes?.toLong()?.times(60_000L) ?: 0L
            val watched = positions[movie.id] ?: 0L
            val progress = if (duration > 0L) (watched.toFloat() / duration).coerceIn(0f, 1f) else 0f
            val remaining = if (duration > watched && duration > 0L) ((duration - watched) / 60_000L).coerceAtLeast(1L) else null
            Column(Modifier.width(184.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF171717))) {
                Box(Modifier.fillMaxWidth().height(218.dp).walkthroughSpotlight("viewer.continue-watching","Resume Watching","Tap the movie to resume playback.",Accent.toArgb(),movie.id==movies.firstOrNull()?.id).clickable { onResume(movie) }
                    .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)).background(Panel)) {
                    AsyncImage(model = movie.poster, contentDescription = movie.title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x22000000), Color(0x55000000)))))
                    Box(Modifier.align(Alignment.Center).size(52.dp).clip(CircleShape)
                        .background(Color(0x99000000)).then(Modifier),
                        contentAlignment = Alignment.Center) {
                        Text("▶", color = White, fontSize = 24.sp)
                    }
                    Box(Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomStart).background(Color(0x88000000))) {
                        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Accent))
                    }
                }
                Text(movie.title, color = White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 8.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (remaining != null) Text("$remaining min left", color = Muted, fontSize = 9.sp, modifier = Modifier.weight(1f))
                    else Spacer(Modifier.weight(1f))
                    Text("ⓘ", color = White, fontSize = 22.sp, modifier = Modifier.clickable { onMovie(movie) }.padding(horizontal = 9.dp))
                    Text("▶", color = White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onResume(movie) }.padding(horizontal = 7.dp))
                }
            }
        }
    }
}

@Composable
private fun GenrePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(48.dp).clip(RoundedCornerShape(15.dp))
            .background(if (selected) Color(0xFF303030) else Color(0xFF1D1D1D))
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) White else Color(0xFFD0D0D0), fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun MovieRail(movies: List<Movie>, onMovie: (Movie) -> Unit, badgeLabel: String? = null) {
    LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        items(movies) { movie ->
            val posterMotion = rememberInfiniteTransition(label = "movie-poster-motion")
            val posterZoom by posterMotion.animateFloat(
                initialValue = 1f, targetValue = 1.085f,
                animationSpec = infiniteRepeatable(animation = tween(6800, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
                label = "movie-poster-zoom"
            )
            Column(Modifier.width(146.dp).clickable { onMovie(movie) }) {
                Box(Modifier.fillMaxWidth().height(205.dp).clip(RoundedCornerShape(15.dp)).background(Panel)) {
                    AsyncImage(model = movie.poster, contentDescription = movie.title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = posterZoom; scaleY = posterZoom })
                    Box(Modifier.fillMaxWidth().height(64.dp).align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Ink.copy(alpha = 0.85f)))))
                    Image(painter = painterResource(R.drawable.ic_launcher_foreground), contentDescription = "MANIFEST M", contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.align(Alignment.TopStart).padding(7.dp).size(23.dp).alpha(0.96f))
                    val cardBadge = when { badgeLabel != null -> badgeLabel; movie.featured -> "MANIFEST PICK"; else -> null }
                    if (cardBadge != null) Text(cardBadge, color = White, fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp,
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                            .clip(RoundedCornerShape(4.dp)).background(Accent.copy(alpha = 0.96f))
                            .padding(horizontal = 7.dp, vertical = 5.dp))
                }
                Text(movie.title, color = White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                    maxLines = 1, modifier = Modifier.padding(top = 8.dp))
                Text(movie.genres.take(2).joinToString("  •  ").ifBlank { "Discover on MANIFEST" },
                    color = Muted, fontSize = 9.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
                if (movie.contentWarnings.isNotEmpty()) Text(
                    "CONTENT INFO  •  ${movie.contentWarnings.take(2).joinToString(" • ")}",
                    color = Color(0xFFFFD18A), fontSize = 8.sp, maxLines = 1,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun MovieRow(movie: Movie, onMovie: (Movie) -> Unit, modifier:Modifier=Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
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
            Text(movie.synopsis ?: "Discover this title on MANIFEST.", color = Muted,
                maxLines = 2, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
            Text("EXPLORE TITLE  →", color = Accent, fontSize = 9.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 9.dp))
        }
    }
}

@Composable
private fun LoginRevealScreen() {
    val word = "MANIFEST"
    val cinema = "CINEMA"
    val mainLetters = remember { mutableStateListOf<Boolean>().apply { repeat(word.length) { add(false) } } }
    val cinemaLetters = remember { mutableStateListOf<Boolean>().apply { repeat(cinema.length) { add(false) } } }
    var curveVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Main wordmark is revealed from left to right, one red letter at a time.
        word.indices.forEach { index ->
            mainLetters[index] = true
            delay(105)
        }
        curveVisible = true
        delay(320)
        // CINEMA flips in from right to left, as individual letters — not as a card.
        for (index in cinema.indices.reversed()) {
            cinemaLetters[index] = true
            delay(95)
        }
        delay(500)
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                word.forEachIndexed { index, letter ->
                    val alpha by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (mainLetters[index]) 1f else 0f,
                        animationSpec = tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                        label = "manifest-main-letter-$index"
                    )
                    val lift by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (mainLetters[index]) 0f else 18f,
                        animationSpec = tween(300),
                        label = "manifest-main-lift-$index"
                    )
                    // Each glyph follows the curved lower silhouette: the middle
                    // sits slightly lower and the outer letters rise, like the
                    // custom curved Netflix wordmark baseline.
                    val curveOffset = when (index) {
                        0, 7 -> (-3).dp
                        1, 6 -> (-1).dp
                        2, 5 -> 1.dp
                        else -> 2.dp
                    }
                    Text(
                        text = letter.toString(),
                        color = Color(0xFFF00016),
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-1.5).sp,
                        modifier = Modifier.graphicsLayer {
                            this.alpha = alpha
                            translationY = lift + curveOffset.toPx()
                        }
                    )
                }
            }
            // The Netflix-like curve is part of the MANIFEST wordmark silhouette,
            // not a separate underline graphic. Keep CINEMA close beneath it.
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                cinema.forEachIndexed { index, letter ->
                    val shown = cinemaLetters[index]
                    val rotation by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (shown) 0f else 88f,
                        animationSpec = tween(360, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                        label = "manifest-cinema-flip-$index"
                    )
                    val alpha by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (shown) 1f else 0f,
                        animationSpec = tween(260),
                        label = "manifest-cinema-alpha-$index"
                    )
                    Text(
                        text = letter.toString(),
                        color = Color(0xFFF00016),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 7.sp,
                        modifier = Modifier.graphicsLayer {
                            rotationY = rotation
                            this.alpha = alpha
                            cameraDistance = 18f * density
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverScreen(movies: List<Movie>, query: String, onQuery: (String) -> Unit, genre: String?, onGenre: (String?) -> Unit, onMovie: (Movie) -> Unit, onRefresh: () -> Unit, refreshing: Boolean) {
    val guide = currentViewerWalkthrough()
    val genres = ViewerGenres.unique(movies.flatMap { it.genres }).sortedBy { ViewerGenres.key(it) }
    val filtered = ViewerGenres.filter(movies, genre).filter { movie ->
        (query.isBlank() || movie.title.contains(query, true) ||
            (movie.synopsis?.contains(query, true) == true) ||
            (movie.director?.contains(query, true) == true) ||
            movie.cast.any { it.contains(query, true) } || movie.genres.any { it.contains(query, true) })
    }
    LaunchedEffect(query, filtered.size, guide?.session?.current) { if (query.isNotBlank() && filtered.isNotEmpty()) guide?.session?.record("viewer.discover","search-returned") }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(genre ?: "Discover", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                Text(if (genre == null) "Find something extraordinary." else "${filtered.size} matching titles", color = Muted, modifier = Modifier.padding(top = 4.dp))
            }
            TextButton(onClick = onRefresh, enabled = !refreshing) {
                Text(if (refreshing) "SYNCING…" else "REFRESH", color = Cyan, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        GuidedFeature("discover-search", "Search the catalogue", "Find movies and series by title, cast, director or genre.", "Type a search term in the highlighted search box.", query.takeIf { it.isNotBlank() }) { guideModifier ->
            OutlinedTextField(query, onQuery, modifier = Modifier.fillMaxWidth().then(guideModifier).walkthroughSpotlight("viewer.discover","Discover","Type a movie title or genre until results are returned.",Accent.toArgb()), singleLine = true,
                placeholder = { Text("Search titles, cast, directors or genres") }, shape = RoundedCornerShape(14.dp))
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
            item { FilterChip(selected = genre == null, onClick = { onGenre(null) }, label = { Text("All") }) }
            items(genres) { item ->
                FilterChip(selected = genre?.let { ViewerGenres.key(it) == ViewerGenres.key(item) } == true, onClick = { onGenre(item) }, label = { Text(item) })
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered) { MovieRow(it, onMovie, Modifier.walkthroughSpotlight("viewer.details","Title details","Tap a result to view its synopsis and playback options.",Accent.toArgb(),it.id==filtered.firstOrNull()?.id).walkthroughSpotlight("viewer.playback","Choose a title","Open an available movie to practise playback.",Accent.toArgb(),it.id==filtered.firstOrNull { movie -> MovieDetailPolicy.canPlayFeature(movie) }?.id)) }
            if (filtered.isEmpty()) item {
                Text(if (movies.isEmpty()) "New discoveries will appear here as the library grows." else "No titles match this search yet.", color = Muted, modifier = Modifier.padding(16.dp))
            }
        }
    }
}@Composable
private fun MovieDetail(
    movie: Movie, resumePosition: Long, isLiked: Boolean,
    downloadEntries: Map<String, OfflineEntry>, startingDownloads: Set<String>, message: String,
    playbackMessage: String, hasOfflineVideo: Boolean,
    refreshingEpisodes: Boolean, episodeRefreshError: Boolean, onRefreshEpisodes: () -> Unit,
    relatedItems: List<Movie>, seriesEpisodes: List<Movie>, movieParts: List<Movie>, onOpenContent: (Movie) -> Unit,
    onToggleLike: () -> Unit, onPlayTrailer: () -> Unit, onPlay: () -> Unit, onDownload: (Movie) -> Unit, onBack: () -> Unit
) {
    val typeLabel = when (movie.contentType) {
        "series" -> "Series"; "episode" -> "Episode"; "documentary" -> "Documentary"
        "short_film" -> "Short film"; "short_clip" -> "Short clip"; "movie_part" -> "Movie part"
        "animation" -> "Animation"; "sermon" -> "Sermon"; "course" -> "Course"; else -> "Movie"
    }
    val isSeries = movie.contentType == "series"
    val canPlay = MovieDetailPolicy.canPlayFeature(movie, hasOfflineVideo)
    val canDownload = MovieDetailPolicy.canPlayFeature(movie)
    val canWatchTrailer = MovieDetailPolicy.canPlayTrailer(movie)
    val availableSeasons = seriesEpisodes.map { it.seasonNumber ?: 1 }.distinct().sorted()
    var selectedSeason by remember(movie.id) { mutableIntStateOf(availableSeasons.firstOrNull() ?: 1) }
    var seasonMenuExpanded by remember(movie.id) { mutableStateOf(false) }
    val activeSeason = selectedSeason.takeIf { it in availableSeasons } ?: availableSeasons.firstOrNull() ?: 1
    val visibleSeasonEpisodes = seriesEpisodes.filter { (it.seasonNumber ?: 1) == activeSeason }
    val metadata = listOfNotNull(
        typeLabel,
        if (movie.contentType == "episode") "S${movie.seasonNumber ?: 1} · E${movie.episodeNumber ?: 1}"
        else if (movie.contentType == "movie_part") "Part ${movie.partNumber ?: 1}" else null,
        movie.contentRating?.takeIf { it.isNotBlank() }, movie.runtimeMinutes?.let { "${it} min" }
    )
    val artwork = MovieDetailPolicy.artwork(movie)
    val releaseLabel = movie.releaseDate?.let { date ->
        runCatching {
            java.time.OffsetDateTime.parse(date).takeIf { it.isAfter(java.time.OffsetDateTime.now()) }
                ?.atZoneSameInstant(java.time.ZoneId.systemDefault())?.toLocalDate()
                ?.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy"))
        }.getOrNull()
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("←  BACK", color = Accent, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 18.dp, vertical = 12.dp))
        }
        if (!artwork.isNullOrBlank()) item {
            // Artwork has its own space; titles, description and controls must never be clipped inside it.
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                    .aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(Panel)
            ) {
                AsyncImage(
                    model = artwork,
                    contentDescription = "${movie.title} artwork",
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(movie.title, color = White, fontSize = 25.sp, lineHeight = 30.sp,
                    fontWeight = FontWeight.Black, modifier = Modifier.walkthroughSpotlight("viewer.featured","Featured title","You opened the featured title.",Accent.toArgb(),currentViewerWalkthrough()?.session?.complete==true).walkthroughSpotlight("viewer.details","Title details","The title details are loaded.",Accent.toArgb(),currentViewerWalkthrough()?.session?.complete==true))
                Text(metadata.joinToString("  •  "), color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                if (movie.genres.isNotEmpty()) Text(movie.genres.joinToString("  •  "), color = Muted,
                    fontSize = 12.sp, lineHeight = 18.sp)
                if (!movie.episodeTitle.isNullOrBlank() && movie.contentType in listOf("episode", "movie_part")) {
                    Text(movie.episodeTitle, color = White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                if (!movie.isAvailable) {
                    Text(if (releaseLabel != null) "COMING SOON  ·  $releaseLabel" else "COMING SOON",
                        color = Color(0xFFFFC857), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                GuidedFeature("detail-my-list", "Save a title", "My List lets you return to titles you want to watch. Tap again to remove a saved title.", "Tap the highlighted My List button to change its saved status, if you wish.", isLiked.toString()) { guideModifier ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canPlay) Button(onClick = onPlay, modifier = Modifier.weight(1f).heightIn(min = 46.dp).walkthroughSpotlight("viewer.playback","Play movie","Open the real video player.",Accent.toArgb()),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = White, contentColor = Color.Black)) {
                        Text(if (ViewerPlaybackPolicy.shouldResumeFromPlayButton(resumePosition)) "▶  RESUME" else "▶  PLAY", fontWeight = FontWeight.Black)
                    }
                    OutlinedButton(onClick = onToggleLike, modifier = Modifier.weight(1f).heightIn(min = 46.dp).then(guideModifier),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = White)) {
                        Text(if (isLiked) "♥  MY LIST" else "＋  MY LIST")
                    }
                }
                }
                if (canDownload || downloadEntries[movie.id] != null || movie.id in startingDownloads) {
                    DetailDownloadButton(movie, downloadEntries[movie.id], movie.id in startingDownloads) { onDownload(movie) }
                }
                if (canWatchTrailer) {
                    OutlinedButton(onClick = onPlayTrailer, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)) {
                        Text("▶  WATCH TRAILER", fontWeight = FontWeight.Bold)
                    }
                }
                if (!isSeries && movie.isAvailable && !canPlay) {
                    Text("Video is not available yet.", color = Muted, fontSize = 12.sp)
                }
                if (playbackMessage.isNotBlank()) Text(playbackMessage, color = Cyan, fontSize = 12.sp, lineHeight = 18.sp)
                if (message.isNotBlank()) Text(message, color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                movie.synopsis?.takeIf { it.isNotBlank() }?.let {
                    Text("Synopsis", color = White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(it, color = White, fontSize = 14.sp, lineHeight = 21.sp)
                }
                if (movie.contentWarnings.isNotEmpty()) {
                    Text("Content advisory", color = Color(0xFFFFD18A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(movie.contentWarnings.joinToString("  •  "), color = Color(0xFFFFD18A), fontSize = 12.sp, lineHeight = 18.sp)
                }
                if (!movie.director.isNullOrBlank()) Text("Director  ${movie.director}", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                if (!movie.producer.isNullOrBlank()) Text("Producer  ${movie.producer}", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                if (movie.cast.isNotEmpty()) Text("Starring  ${movie.cast.joinToString(", ")}", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
        if (movie.contentType == "movie" && movieParts.isNotEmpty()) {
            item {
                Text("PARTS", color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(horizontal = 18.dp))
            }
            items(movieParts, key = { "part-" + it.id }) { part ->
                DetailRelatedContentCard(part, downloadEntries[part.id], part.id in startingDownloads, onOpenContent, onDownload)
            }
        }
        if (isSeries) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("EPISODES", color = Cyan, fontSize = 13.sp, fontWeight = FontWeight.Black)
                        TextButton(onClick = onRefreshEpisodes, enabled = !refreshingEpisodes) {
                            Text(if (refreshingEpisodes) "Checking…" else "Refresh", color = Muted, fontSize = 12.sp)
                        }
                    }
                    if (episodeRefreshError) {
                        Text("Could not refresh episodes. Tap Refresh to try again.", color = Muted, fontSize = 12.sp)
                    }
                    if (seriesEpisodes.isEmpty()) {
                        Text(
                            if (refreshingEpisodes) "Checking for released episodes…"
                            else if (episodeRefreshError) "Released episodes will appear here when the connection is restored."
                            else if (!movie.isAvailable && releaseLabel != null) "Episodes will appear here once they are released. Series premiere: $releaseLabel."
                            else "Episodes will appear here as they are published.",
                            color = Muted, fontSize = 13.sp, lineHeight = 19.sp
                        )
                    } else Box {
                        OutlinedButton(onClick = { seasonMenuExpanded = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = White)) {
                            Text("SEASON $activeSeason  ▾", fontWeight = FontWeight.Bold)
                        }
                        DropdownMenu(expanded = seasonMenuExpanded, onDismissRequest = { seasonMenuExpanded = false }) {
                            availableSeasons.forEach { seasonNumber ->
                                DropdownMenuItem(text = { Text("Season $seasonNumber") }, onClick = {
                                    selectedSeason = seasonNumber
                                    seasonMenuExpanded = false
                                })
                            }
                        }
                    }
                }
            }
            items(visibleSeasonEpisodes, key = { "episode-" + it.id }) { episode ->
                DetailRelatedContentCard(episode, downloadEntries[episode.id], episode.id in startingDownloads, onOpenContent, onDownload)
            }
        }
        if (movie.contentType == "episode" || movie.contentType == "movie_part") {
            val index = relatedItems.indexOfFirst { it.id == movie.id }
            val previous = relatedItems.getOrNull(index - 1)
            val next = relatedItems.getOrNull(index + 1)
            if (previous != null || next != null) item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (previous != null) OutlinedButton(onClick = { onOpenContent(previous) }, modifier = Modifier.weight(1f)) {
                        Text(if (movie.contentType == "movie_part") "← PREVIOUS PART" else "← PREVIOUS EPISODE")
                    }
                    if (next != null) Button(onClick = { onOpenContent(next) }, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                        Text(if (movie.contentType == "movie_part") "NEXT PART →" else "NEXT EPISODE →")
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadActionGlyph(state: DownloadDisplayState, size: androidx.compose.ui.unit.Dp, tint: Color) {
    when (state.phase) {
        DownloadDisplayPhase.STARTING ->
            CircularProgressIndicator(modifier = Modifier.size(size), color = tint, strokeWidth = 2.dp)
        DownloadDisplayPhase.DOWNLOADING -> {
            if (state.percent != null) {
                Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxSize(),
                        color = tint, trackColor = White.copy(alpha = 0.12f), strokeWidth = 2.dp)
                }
            } else CircularProgressIndicator(modifier = Modifier.size(size), color = tint, strokeWidth = 2.dp)
        }
        DownloadDisplayPhase.READY -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = tint, modifier = Modifier.size(size))
        DownloadDisplayPhase.QUEUED, DownloadDisplayPhase.WAITING ->
            Icon(Icons.Filled.Schedule, contentDescription = null, tint = tint, modifier = Modifier.size(size))
        DownloadDisplayPhase.AVAILABLE ->
            Icon(Icons.Filled.Download, contentDescription = null, tint = tint, modifier = Modifier.size(size))
    }
}

@Composable
private fun DetailDownloadButton(movie: Movie, entry: OfflineEntry?, starting: Boolean, onClick: () -> Unit) {
    val state = ViewerDownloadActionPolicy.display(entry?.status, entry?.progress ?: 0, entry?.progressKnown == true, starting)
    val tint = if (state.phase == DownloadDisplayPhase.READY) White else Cyan
    val episode = if (movie.contentType == "episode") "S${movie.seasonNumber ?: 1} · E${movie.episodeNumber ?: 1}" else null
    val label = if (state.canStart && episode != null) "Download episode" else state.label
    val description = if (state.phase == DownloadDisplayPhase.READY && episode != null) "$episode · ${state.description}" else state.description
    val showPercent = state.percent != null && state.phase != DownloadDisplayPhase.READY
    Surface(
        onClick = onClick, enabled = state.canStart,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = PanelSoft, contentColor = White,
        border = BorderStroke(1.dp, if (state.canStart) White.copy(alpha = 0.10f) else Accent.copy(alpha = 0.34f))
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center) {
                    DownloadActionGlyph(state, 25.dp, tint)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(label, color = White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(description, color = Muted, fontSize = 11.sp, lineHeight = 15.sp)
                }
                if (showPercent) Text("${state.percent}%", color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            if (showPercent) LinearProgressIndicator(
                progress = { (state.percent ?: 0) / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = Accent, trackColor = White.copy(alpha = 0.08f)
            )
        }
    }
}

@Composable
private fun EpisodeDownloadAction(movie: Movie, entry: OfflineEntry?, starting: Boolean, onDownload: (Movie) -> Unit) {
    val state = ViewerDownloadActionPolicy.display(entry?.status, entry?.progress ?: 0, entry?.progressKnown == true, starting)
    val tint = if (state.phase == DownloadDisplayPhase.READY) White else Cyan
    val accessibleLabel = "${state.label}: ${movie.episodeTitle ?: movie.title}" +
        (state.percent?.takeIf { state.phase != DownloadDisplayPhase.READY }?.let { ", $it percent" } ?: "")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Surface(
            onClick = { onDownload(movie) }, enabled = state.canStart,
            modifier = Modifier.size(48.dp).semantics { contentDescription = accessibleLabel },
            shape = RoundedCornerShape(12.dp), color = PanelSoft,
            border = BorderStroke(1.dp, Accent.copy(alpha = if (state.canStart) 0.45f else 0.16f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                DownloadActionGlyph(state, 25.dp, tint)
            }
        }
        if (state.phase == DownloadDisplayPhase.DOWNLOADING && state.percent != null)
            Text("${state.percent}%", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        else if (state.phase == DownloadDisplayPhase.READY)
            Text("Saved", color = Muted, fontSize = 10.sp)
        else if (state.phase == DownloadDisplayPhase.WAITING)
            Text("Paused", color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun DetailRelatedContentCard(
    movie: Movie, entry: OfflineEntry?, starting: Boolean,
    onOpenContent: (Movie) -> Unit, onDownload: (Movie) -> Unit
) {
    val artwork = MovieDetailPolicy.artwork(movie)
    val episodeLabel = if (movie.contentType == "episode") "S${movie.seasonNumber ?: 1} · E${movie.episodeNumber ?: 1}" else "PART ${movie.partNumber ?: 1}"
    val title = movie.episodeTitle?.takeIf { it.isNotBlank() } ?: movie.title
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // The artwork/title opens playback; the separate trailing control starts a download.
                Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { onOpenContent(movie) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.weight(0.44f).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(PanelSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!artwork.isNullOrBlank()) AsyncImage(model = artwork,
                            contentDescription = "$title artwork",
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier.fillMaxSize())
                        Box(Modifier.size(30.dp).clip(CircleShape).background(Ink.copy(alpha = 0.75f)),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Play $title", tint = White, modifier = Modifier.size(21.dp))
                        }
                    }
                    Column(Modifier.weight(0.56f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(episodeLabel, color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(title, color = White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp,
                            maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        movie.runtimeMinutes?.let { Text("$it min", color = Muted, fontSize = 11.sp) }
                    }
                }
                if (MovieDetailPolicy.canPlayFeature(movie) || entry != null || starting)
                    EpisodeDownloadAction(movie, entry, starting, onDownload)
            }
            movie.synopsis?.takeIf { it.isNotBlank() }?.let { synopsis ->
                Text(synopsis, color = Muted, fontSize = 12.sp, lineHeight = 17.sp,
                    maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { onOpenContent(movie) })
            }
        }
    }
}

private fun toggleViewerPlayback(player: ExoPlayer) {
    if (player.playerError != null || player.currentMediaItem == null) return
    if (player.playbackState == androidx.media3.common.Player.STATE_ENDED) {
        player.seekTo(player.currentMediaItemIndex, 0L)
        player.play()
    } else if (player.playWhenReady) player.pause() else player.play()
}

private fun measuredPlaylistDurations(active: ExoPlayer): Map<String, Long> {
    val timeline = active.currentTimeline
    val window = androidx.media3.common.Timeline.Window()
    val measured = mutableMapOf<String, Long>()
    for (index in 0 until timeline.windowCount) {
        val current = timeline.getWindow(index, window)
        if (current.durationMs > 0L) measured[current.mediaItem.mediaId] = current.durationMs
    }
    active.currentMediaItem?.let { if (active.duration > 0L) measured[it.mediaId] = active.duration }
    return measured
}

/** Read metadata only, on the IO dispatcher; never decode video frames for the timeline. */
private fun probeVideoDuration(context: android.content.Context, source: String): Long? {
    val retriever = runCatching { android.media.MediaMetadataRetriever() }.getOrNull() ?: return null
    return try {
        val uri = Uri.parse(source)
        when (uri.scheme) {
            "https", "http" -> retriever.setDataSource(source, emptyMap<String, String>())
            "content", "file", "android.resource" -> retriever.setDataSource(context, uri)
            else -> retriever.setDataSource(source)
        }
        retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0L }
    } catch (_: Exception) { null }
    finally { runCatching { retriever.release() } }
}

@Composable
private fun WarmNextEpisode(api: OaflixApi, player: ExoPlayer?, next: Movie?, enabled: Boolean) {
    LaunchedEffect(player, next?.id, enabled) {
        val active = player ?: return@LaunchedEffect
        val upcoming = next ?: return@LaunchedEffect
        if (!enabled) return@LaunchedEffect
        while (ViewerPlaybackPolicy.nextHintSeconds(active.currentMediaItem?.mediaId, active.duration, active.currentPosition) == null) {
            delay(350)
        }
        withContext(Dispatchers.IO) { runCatching { api.warmNextPlayback(upcoming) } }
    }
}

@Composable
private fun OpeningSkipButton(label: String, light: Boolean, onClick: () -> Unit) {
    val foreground = if (light) Color(0xFF17171B) else Color.White
    Button(onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (light) Color(0xFFF8F8FA) else Color(0xE823232A),
            contentColor = foreground
        ),
        border = BorderStroke(1.dp, if (light) Color.White else Color.White.copy(alpha = 0.48f)),
        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 10.dp)
    ) {
        Text(label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Spacer(Modifier.width(8.dp))
        Text("››", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = foreground)
    }
}

@Composable
private fun FullscreenPlayerScreen(
    movie: Movie, player: ExoPlayer?, probedDurations: Map<String, Long>, quality: String, onQuality: (String) -> Unit,
    subtitles: List<ViewerSubtitle>, subtitleSelection: String, subtitleMessage: String, onSubtitle: (String) -> Unit,
    audioTracks: List<ViewerAudioTrack>, audioSelection: String?, onAudio: (String?) -> Unit,
    playbackSpeed: Float, onSpeed: (Float) -> Unit, hasNext: Boolean, nextLabel: String,
    autoPlayNext: Boolean, nextCancelled: Boolean, onCancelNext: () -> Unit, onAutoPlayNext: (Boolean) -> Unit,
    playbackMessage: String, preparingPlayback: Boolean, onRetryPlayback: () -> Unit,
    locked: Boolean, onLock: () -> Unit,
    brightness: Float, onBrightness: (Float) -> Unit, volume: Float, onVolume: (Float) -> Unit,
    onBack: () -> Unit, onNext: () -> Unit,
    isShort: Boolean, hasNextShort: Boolean, onNextShort: () -> Unit
) {
    val guide = currentViewerWalkthrough()
    var guideSeeking by remember(player) { mutableStateOf(false) }
    var qualityOpen by remember { mutableStateOf(false) }
    var subtitlesOpen by remember { mutableStateOf(false) }
    var audioOpen by remember { mutableStateOf(false) }
    var speedOpen by remember { mutableStateOf(false) }
    var position by remember(player, movie.id) { mutableStateOf<Long?>(null) }
    var duration by remember(player, movie.id) { mutableStateOf<Long?>(null) }
    var scrubFraction by remember(player, movie.id) { mutableStateOf<Float?>(null) }
    var showBrightness by remember { mutableStateOf(false) }
    var showVolume by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableStateOf("") }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember(player) { mutableStateOf(player?.isPlaying == true) }
    val latestProbedDurations by rememberUpdatedState(probedDurations)
    var measuredDurations by remember(player, movie.id) { mutableStateOf<Map<String, Long>>(emptyMap()) }
    fun playlistSegments(active: ExoPlayer?): List<ViewerPlaybackPolicy.Segment> {
        if (active == null) return emptyList()
        val measured = measuredPlaylistDurations(active)
        if (measured.isNotEmpty()) measuredDurations = measuredDurations + measured
        val known = latestProbedDurations + measuredDurations
        return (0 until active.mediaItemCount).map { index ->
            val mediaId = active.getMediaItemAt(index).mediaId
            ViewerPlaybackPolicy.Segment(mediaId, known[mediaId])
        }
    }
    fun playlistProgress(active: ExoPlayer?): ViewerPlaybackPolicy.Progress {
        val cursor = active?.currentMediaItem?.let {
            ViewerPlaybackPolicy.Cursor(it.mediaId, active.currentPosition.coerceAtLeast(0L))
        }
        return ViewerPlaybackPolicy.progress(playlistSegments(active), cursor)
    }
    fun seekPlaylistTo(active: ExoPlayer?, requestedPosition: Long): Boolean {
        if (active == null) return false
        val segments = playlistSegments(active)
        val target = ViewerPlaybackPolicy.target(segments, requestedPosition) ?: return false
        guideSeeking = true
        active.seekTo(target.index, target.positionMs)
        return true
    }
    fun seekRelative(active: ExoPlayer?, delta: Long): Boolean {
        val progress = playlistProgress(active)
        val current = progress.positionMs ?: return false
        return seekPlaylistTo(active, current + delta)
    }
    var nextCountdownSeconds by remember(player, movie.id) { mutableStateOf<Int?>(null) }
    var skipAction by remember(player, movie.id) { mutableStateOf<ViewerPlaybackPolicy.Skip?>(null) }
    fun currentSkip(): ViewerPlaybackPolicy.Skip? = player?.let {
        ViewerPlaybackPolicy.skip(it.currentMediaItem?.mediaId, it.currentPosition, it.duration,
            movie.introStartSeconds, movie.introEndSeconds, movie.recapStartSeconds, movie.recapEndSeconds)
    }
    fun skipOpening(expected: ViewerPlaybackPolicy.Opening) {
        val active = player ?: return
        val target = currentSkip()?.takeIf { it.opening == expected } ?: return
        if (target.endMs != null) active.seekTo(active.currentMediaItemIndex, target.endMs)
        else if (active.currentMediaItemIndex + 1 < active.mediaItemCount) active.seekTo(active.currentMediaItemIndex + 1, 0L)
        skipAction = null
    }
    var wantsToPlay by remember(player) { mutableStateOf(player?.playWhenReady == true) }
    // URL preparation and Media3 buffering use one indicator.
    var mediaLoading by remember(player) { mutableStateOf(true) }
    DisposableEffect(player) {
        fun updateLoading() {
            mediaLoading = player == null || player.currentMediaItem == null ||
                (player.playWhenReady && (player.playbackState == androidx.media3.common.Player.STATE_IDLE ||
                    player.playbackState == androidx.media3.common.Player.STATE_BUFFERING))
        }
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onEvents(player: androidx.media3.common.Player, events: androidx.media3.common.Player.Events) {
                updateLoading()
            }
            override fun onPositionDiscontinuity(oldPosition: androidx.media3.common.Player.PositionInfo,newPosition: androidx.media3.common.Player.PositionInfo,reason:Int) {
                if (guideSeeking && reason == androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK) {
                    guideSeeking=false
                    guide?.session?.record("viewer.playback","seek-completed")
                }
            }
        }
        player?.addListener(listener)
        updateLoading()
        onDispose { player?.removeListener(listener) }
    }
    val showLoadingSpinner = playbackMessage.isBlank() && (preparingPlayback || mediaLoading)
    val latestOnNext by rememberUpdatedState(onNext)
    val latestOnNextShort by rememberUpdatedState(onNextShort)
    val gestureContext = LocalContext.current
    val latestPlayer by rememberUpdatedState(player)
    val latestBrightness by rememberUpdatedState(brightness)
    val latestVolume by rememberUpdatedState(volume)
    val latestLocked by rememberUpdatedState(locked)
    val latestOnBrightness by rememberUpdatedState(onBrightness)
    val latestOnVolume by rememberUpdatedState(onVolume)
    var gestureViewWidth by remember { mutableIntStateOf(0) }
    var gestureViewHeight by remember { mutableIntStateOf(0) }
    val gestureDetector = remember(gestureContext, player, movie.id) {
        GestureDetector(gestureContext, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (!latestLocked) controlsVisible = !controlsVisible
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (latestLocked) return true
                controlsVisible = true
                val p = latestPlayer ?: return true
                if (e.x < gestureViewWidth / 2f) {
                    if (seekRelative(p, -5_000L)) seekFeedback = "−5 SECONDS"
                } else {
                    if (seekRelative(p, 5_000L)) seekFeedback = "+5 SECONDS"
                }
                return true
            }
            override fun onFling(first: MotionEvent?, current: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (isShort && !latestLocked && first != null &&
                    first.y - current.y > gestureViewHeight * 0.16f && velocityY < -450f) {
                    latestOnNextShort()
                    return true
                }
                return false
            }
            override fun onScroll(first: MotionEvent?, current: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (latestLocked || first == null || gestureViewHeight <= 0) return latestLocked
                if (first.x < gestureViewWidth / 2f) {
                    showBrightness = true
                    latestOnBrightness((latestBrightness + distanceY / gestureViewHeight.toFloat()).coerceIn(0.1f, 1f))
                } else {
                    showVolume = true
                    latestOnVolume((latestVolume + distanceY / gestureViewHeight.toFloat()).coerceIn(0f, 1f))
                }
                return true
            }
        })
    }
    LaunchedEffect(player) {
        while (true) {
            val progress = playlistProgress(player)
            // If metadata for a previous item is still loading, retain the last known
            // position instead of resetting to the current clip's local clock.
            progress.positionMs?.let { position = it }
            progress.durationMs?.let { duration = it }
            isPlaying = player?.isPlaying == true
            if (isPlaying && player?.currentMediaItem?.mediaId == "oaflix-feature") {
                guide?.session?.record("viewer.playback","playing")
                guide?.session?.record("viewer.continue-watching","resume-playing")
            }
            wantsToPlay = player?.let { it.playWhenReady && it.playbackState != androidx.media3.common.Player.STATE_ENDED && it.playerError == null } == true
            skipAction = currentSkip()
            nextCountdownSeconds = player?.let {
                ViewerPlaybackPolicy.nextHintSeconds(it.currentMediaItem?.mediaId, it.duration, it.currentPosition)
            }
            delay(250)
        }
    }
    LaunchedEffect(isPlaying, controlsVisible, scrubFraction != null) {
        if (isPlaying && controlsVisible && !locked && scrubFraction == null && guide?.session?.current !in listOf("viewer.playback","viewer.continue-watching")) {
            delay(4_000)
            controlsVisible = false
        }
    }
    LaunchedEffect(showBrightness, brightness) { if (showBrightness) { delay(1400); showBrightness = false } }
    LaunchedEffect(showVolume, volume) { if (showVolume) { delay(1400); showVolume = false } }
    LaunchedEffect(seekFeedback) { if (seekFeedback.isNotBlank()) { delay(850); seekFeedback = "" } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { context -> ViewerPlaybackView(context).apply {
            bindViewerPlayer(player); useController = false; controllerAutoShow = false
            resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER); setKeepContentOnPlayerReset(true)
            isFocusable = true; isFocusableInTouchMode = true
            setOnKeyListener { _, keyCode, event ->
                if (latestLocked) true else if (event.action != KeyEvent.ACTION_DOWN) false else when (keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> { latestPlayer?.let { toggleViewerPlayback(it) }; true }
                    KeyEvent.KEYCODE_DPAD_LEFT -> { seekRelative(latestPlayer, -10_000L); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { seekRelative(latestPlayer, 10_000L); true }
                    else -> false
                }
            }
            requestFocus()
            setOnTouchListener { _, event ->
                if (latestLocked) true else gestureDetector.onTouchEvent(event)
            }
        } }, modifier = Modifier.fillMaxSize(), onReset = null, onRelease = { view ->
            view.bindViewerPlayer(null)
        }, update = { view ->
            // Rebind both video and caption listener when the episode or stream changes.
            view.bindViewerPlayer(player)
            view.useController = false
            view.hideController()
            view.updateSubtitleLayout(controlsVisible && !locked)
            view.post { gestureViewWidth = view.width; gestureViewHeight = view.height }
            view.setOnTouchListener { _, event -> if (latestLocked) true else gestureDetector.onTouchEvent(event) }
        })
        if (isShort && !locked) {
            Text(
                if (hasNextShort) "SWIPE UP FOR NEXT SHORT" else "YOU'RE ALL CAUGHT UP",
                color = Color.White.copy(alpha = 0.88f), fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp)
                    .clip(RoundedCornerShape(20.dp)).background(Color(0x99000000))
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            )
        }
        if (player != null) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "MANIFEST M watermark",
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier.align(Alignment.TopStart)
                    .padding(top = 18.dp, start = 20.dp)
                    .size(38.dp)
                    .alpha(0.78f)
            )
        }
        if (!locked) {
            if (showBrightness) {
                Column(Modifier.align(Alignment.CenterStart).padding(start = 18.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xCC111111)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("☀", color = Color.White, fontSize = 20.sp)
                    Box(Modifier.width(5.dp).height(150.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF555555)), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight(((brightness - 0.1f) / 0.9f).coerceIn(0f,1f)).background(Accent))
                    }
                    Text("${(brightness * 100).toInt()}%", color = Color.White, fontSize = 10.sp)
                }
            }
            if (showVolume) {
                Column(Modifier.align(Alignment.CenterEnd).padding(end = 18.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xCC111111)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("VOL", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Box(Modifier.width(5.dp).height(150.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF555555)), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight(volume.coerceIn(0f,1f)).background(Accent))
                    }
                    Text("${(volume * 100).toInt()}%", color = Color.White, fontSize = 10.sp)
                }
            }
            if (seekFeedback.isNotBlank()) Text(seekFeedback, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(Color(0xAA000000)).padding(horizontal = 20.dp, vertical = 12.dp))
        } else {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) { val event = awaitPointerEvent(); event.changes.forEach { it.consume() } } }
            })
        }
        if (!locked && controlsVisible) {
            if (!showLoadingSpinner && playbackMessage.isBlank()) Box(
                Modifier.align(Alignment.Center)
                    .size(92.dp)
                    .walkthroughSpotlight("viewer.playback","Player controls","Let the movie play, then tap Pause.",Accent.toArgb(),guide?.session?.has("paused")!=true)
                    .walkthroughSpotlight("viewer.continue-watching","Resume playback","Playback resumed successfully.",Accent.toArgb(),guide?.session?.complete==true)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable {
                        player?.let { p ->
                            val wasPlaying=p.isPlaying
                            toggleViewerPlayback(p)
                            if (wasPlaying && !p.playWhenReady) guide?.session?.record("viewer.playback","paused")
                        }
                        controlsVisible = true
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(if (wantsToPlay) "Ⅱ" else "▶", color = Color.White,
                    fontSize = 38.sp, fontWeight = FontWeight.Black)
            }
            Row(Modifier.fillMaxWidth().align(Alignment.TopStart).background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("‹", color = Color.White, fontSize = 32.sp, modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 10.dp))
                Column(Modifier.weight(1f)) {
                    Text(movie.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    val subtitle = when (movie.contentType) {
                        "episode" -> "S${movie.seasonNumber ?: 1} • EP ${movie.episodeNumber ?: 1}"
                        "movie_part" -> "PART ${movie.partNumber ?: 1}"
                        else -> movie.contentType.replaceFirstChar { it.uppercase() }
                    }
                    Text(subtitle, color = Color(0xFFCCCCCC), fontSize = 9.sp)
                    if (movie.contentWarnings.isNotEmpty()) Text(
                        "CONTENT INFO  •  ${movie.contentWarnings.take(3).joinToString("  •  ")}",
                        color = Color(0xFFFFD18A), fontSize = 8.sp, lineHeight = 10.sp, maxLines = 2
                    )
                }
                Text("🔒 LOCK", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onLock).padding(10.dp))
            }
            Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))).padding(horizontal = 10.dp, vertical = 7.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(8.dp))
                    val total = duration
                    val elapsed = position
                    val preview = scrubFraction?.let { fraction -> total?.let { (fraction.toDouble() * it).toLong() } }
                    Slider(
                        value = scrubFraction ?: if (elapsed != null && total != null && total > 0L)
                            (elapsed.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f) else 0f,
                        enabled = elapsed != null && total != null && total > 0L,
                        onValueChange = { fraction ->
                            // Only seek once on release; while dragging the thumb follows the finger.
                            scrubFraction = fraction
                            controlsVisible = true
                        },
                        onValueChangeFinished = {
                            val target = scrubFraction?.let { fraction -> total?.let { (fraction.toDouble() * it).toLong() } }
                            if (target != null && seekPlaylistTo(player, target)) position = target
                            scrubFraction = null
                        },
                        modifier = Modifier.weight(1f).height(30.dp).walkthroughSpotlight("viewer.playback","Seek controls","Drag the position slider to seek in the movie.",Accent.toArgb(),guide?.session?.has("paused")==true),
                        colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Color.White.copy(alpha = 0.35f))
                    )
                    Text("${(preview ?: elapsed)?.let { formatPlayerTime(it) } ?: "—:—"} / ${total?.let { formatPlayerTime(it) } ?: "—:—"}", color = Color.White, fontSize = 9.sp,
                        modifier = Modifier.padding(start = 6.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box { Text("QUALITY", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { qualityOpen = true }.padding(6.dp)); DropdownMenu(expanded = qualityOpen, onDismissRequest = { qualityOpen = false }) { listOf("Auto", "Data Saver", "Standard", "High").forEach { item -> DropdownMenuItem(text = { Text(item) }, onClick = { onQuality(item); qualityOpen = false }) } } }
                    Box {
                        Text("SUBS", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { subtitlesOpen = true }.padding(6.dp))
                        DropdownMenu(expanded = subtitlesOpen, onDismissRequest = { subtitlesOpen = false }) {
                            if (subtitles.isEmpty()) {
                                DropdownMenuItem(text = { Text("No subtitle files available") }, enabled = false, onClick = {})
                            } else {
                                fun captionLabel(label: String, value: String) = if (subtitleSelection == value) "✓  $label" else label
                                DropdownMenuItem(text = { Text(captionLabel("Auto", "auto")) }, onClick = { onSubtitle("auto"); subtitlesOpen = false })
                                subtitles.forEach { track -> DropdownMenuItem(text = { Text(captionLabel(track.label, track.path)) }, onClick = { onSubtitle(track.path); subtitlesOpen = false }) }
                            }
                            DropdownMenuItem(text = { Text(if (subtitleSelection == "off") "✓  Off" else "Off") }, onClick = { onSubtitle("off"); subtitlesOpen = false })
                            if (subtitleMessage.isNotBlank()) DropdownMenuItem(text = { Text(subtitleMessage) }, enabled = false, onClick = {})
                        }
                    }
                    Box { Text("AUDIO", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { audioOpen = true }.padding(6.dp)); DropdownMenu(expanded = audioOpen, onDismissRequest = { audioOpen = false }) { DropdownMenuItem(text = { Text("Original") }, onClick = { onAudio(null); audioOpen = false }); audioTracks.forEach { track -> DropdownMenuItem(text = { Text(track.label) }, onClick = { onAudio(track.path); audioOpen = false }) } } }
                    Box { Text("${playbackSpeed}x", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { speedOpen = true }.padding(6.dp)); DropdownMenu(expanded = speedOpen, onDismissRequest = { speedOpen = false }) { listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { speed -> DropdownMenuItem(text = { Text("${speed}x") }, onClick = { onSpeed(speed); speedOpen = false }) } } }
                    Spacer(Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = autoPlayNext, onCheckedChange = onAutoPlayNext, colors = CheckboxDefaults.colors(checkedColor = Accent)); Text("AUTO NEXT", color = Color.White, fontSize = 9.sp) }
                    if (hasNext) Text(if (nextLabel.isBlank()) "NEXT ›" else "$nextLabel  ›", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black, modifier = Modifier.clickable(onClick = onNext).padding(6.dp))
                }
            }
        }
        // Skip controls stay visible during the designated segment even when the main controls auto-hide.
        if (!locked && !isShort && !preparingPlayback && playbackMessage.isBlank()) {
            androidx.compose.animation.AnimatedVisibility(
                visible = skipAction?.opening == ViewerPlaybackPolicy.Opening.RECAP,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = if (controlsVisible) 68.dp else 18.dp, end = 18.dp),
                enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()
            ) {
                OpeningSkipButton("Skip Recap", true) { skipOpening(ViewerPlaybackPolicy.Opening.RECAP) }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = skipAction?.opening == ViewerPlaybackPolicy.Opening.INTRO,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 18.dp, bottom = if (controlsVisible) 78.dp else 18.dp),
                enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()
            ) {
                OpeningSkipButton("Skip Intro", false) { skipOpening(ViewerPlaybackPolicy.Opening.INTRO) }
            }
        }
        val secondsLeft = nextCountdownSeconds
        if (!locked && hasNext && autoPlayNext && !nextCancelled && movie.contentType == "episode" && secondsLeft != null && playbackMessage.isBlank() && !showLoadingSpinner) {
            val countdownLength = ViewerPlaybackPolicy.NEXT_COUNTDOWN_SECONDS
            val progress = if (autoPlayNext) ((countdownLength - secondsLeft) / countdownLength.toFloat()).coerceIn(0f, 1f) else 0f
            Box(
                Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 112.dp)
                    .width(218.dp).clip(RoundedCornerShape(12.dp))
                    .background(Color(0xE6101115))
                    .padding(horizontal = 13.dp, vertical = 10.dp)
            ) {
                Box(Modifier.fillMaxWidth().height(3.dp).align(Alignment.BottomStart).background(Color.White.copy(alpha = 0.18f))) {
                    Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Accent))
                }
                Column {
                    Text(if (autoPlayNext) "UP NEXT  ·  ${secondsLeft}s" else "UP NEXT",
                        color = Accent, fontSize = 9.sp, fontWeight = FontWeight.Black)
                    Text(if (nextLabel.isBlank()) "Next episode" else nextLabel,
                        color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Play now", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Accent).clickable { latestOnNext() }.padding(horizontal = 9.dp, vertical = 9.dp))
                        Text("Cancel", color = Color.White.copy(alpha = 0.87f), fontSize = 12.sp,
                            modifier = Modifier.clickable { onCancelNext() }.padding(horizontal = 8.dp, vertical = 9.dp))
                    }
                }
            }
        }
        if (showLoadingSpinner) {
            CircularProgressIndicator(
                color = Accent, trackColor = Color.Transparent, strokeWidth = 3.dp,
                modifier = Modifier.align(Alignment.Center).size(44.dp)
            )
        } else if (playbackMessage.isNotBlank()) {
            Column(
                Modifier.align(Alignment.Center).widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(16.dp)).background(Color(0xE6101115)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(playbackMessage, color = Color.White, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (!locked) Button(onClick = onRetryPlayback, colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
                    Text("RETRY", fontWeight = FontWeight.Bold)
                }
            }
        }
        if (locked) Text("UNLOCK", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.TopStart).padding(14.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xCC000000)).clickable(onClick = onLock).padding(10.dp))
    }
}

private fun formatPlayerTime(milliseconds: Long): String {
    if (milliseconds <= 0L) return "00:00"
    val totalSeconds = milliseconds / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%02d:%02d".format(minutes, seconds)
}

@Composable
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
                Text("Saved privately on this device. Available without an internet connection.", color = Muted, fontSize = 11.sp)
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
                        Text(if (entry.status == "Ready") "READY • SAVED IN MANIFEST" else "${entry.status} • ${entry.progress}%", color = Cyan, fontSize = 10.sp, modifier = Modifier.padding(top = 5.dp))
                        if (entry.status != "Ready") {
                            if (entry.progress > 0) LinearProgressIndicator(progress = { entry.progress / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), color = Accent)
                            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), color = Accent)
                            if (entry.status.startsWith("Waiting for Wi-Fi")) Text("Connect to Wi-Fi or turn off Wi-Fi-only in App Settings.", color = Muted, fontSize = 9.sp, modifier = Modifier.padding(top = 4.dp))
                        } else TextButton(onClick = { onPlay(entry) }) { Text("PLAY OFFLINE") }
                    }
                    TextButton(onClick = { onRemove(entry.movie.id) }) { Text("REMOVE", color = Muted) }
                }
            }
        }
    }
}

@Composable
private fun ProfileScreen(email: String, displayName: String, avatarUrl: String, onEdit: () -> Unit, onSettings: () -> Unit, onHistory: () -> Unit, onAccount: () -> Unit, onHelp: () -> Unit, onAppUpdates: () -> Unit, onFeedback: () -> Unit, onCreatorApplication: () -> Unit, onSignOut: () -> Unit) {
    val context = LocalContext.current
    LazyColumn(
        Modifier.fillMaxSize().background(Ink),
        contentPadding = PaddingValues(start = 17.dp, end = 17.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 28.dp, bottomEnd = 28.dp))
                .background(Color(0xFF242424)).padding(horizontal = 18.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(112.dp).clip(RoundedCornerShape(25.dp)).background(Color(0xFF303030)),
                    contentAlignment = Alignment.Center) {
                    if (avatarUrl.isNotBlank()) AsyncImage(model = avatarUrl, contentDescription = "Profile photo", modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Text("☺", color = White, fontSize = 66.sp, fontWeight = FontWeight.Light)
                }
                Text(displayName.ifBlank { "Manifest Cinema" }, color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 12.dp))
                Text(email, color = Color(0xFFBDBDBD), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                TextButton(onClick = onEdit, modifier = Modifier.padding(top = 3.dp)) { Text("EDIT PROFILE", color = Accent) }
            }
        }
        item {
            Text("YOUR PROFILE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp, modifier = Modifier.padding(start = 3.dp, top = 9.dp))
            Row(Modifier.fillMaxWidth().padding(top = 9.dp).clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF242424)).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xFF303030)),
                    contentAlignment = Alignment.Center) {
                    if (avatarUrl.isNotBlank()) AsyncImage(model = avatarUrl, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Text("☺", color = White, fontSize = 30.sp)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(displayName.ifBlank { "Viewer profile" }, color = White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text("Personal account", color = Muted, fontSize = 11.sp)
                }
            }
        }
        item { Spacer(Modifier.height(5.dp)) }
        item { ProfileAction("App Settings", "Playback, downloads and notifications", "⚙", onSettings) }
        item { ProfileAction("Account & Security", "Manage your MANIFEST account", "◉", onAccount) }
        item { ProfileAction("Watch History", "Find titles you've recently opened", "◷", onHistory) }
        item { ProfileAction("Help & Support", "Email, WhatsApp and X support", "?", onHelp) }
        item {
            ProfileAction("Privacy Policy", "How MANIFEST handles your data", "◉") {
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://oaflix.pages.dev/privacy.html"))
                try {
                    context.startActivity(intent)
                } catch (_: android.content.ActivityNotFoundException) {
                    android.widget.Toast.makeText(context, "Open oaflix.pages.dev/privacy.html in your browser.", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
        item { ProfileAction("Send Feedback", "Share suggestions or report a problem", "✉", onFeedback) }
        item { ProfileAction("Become a Creator", "Apply to publish your films on MANIFEST", "✦", onCreatorApplication) }
        item { ProfileAction("App Updates", "Check for the latest MANIFEST version", "↑", onAppUpdates) }
        item { ProfileAction("Sign Out", "Sign out of this device", "↗", onSignOut) }
        item {
            Text("MANIFEST  •  VERSION ${BuildConfig.VERSION_NAME}\nDeveloped by DEVLYON",
                color = Muted, fontSize = 10.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 13.dp))
        }
    }
}

@Composable
private fun EditProfileScreen(
    displayName: String, avatarUrl: String, message: String, onBack: () -> Unit,
    onPickPhoto: (Uri) -> Unit, onSave: (String) -> Unit, busy: Boolean
) {
    var name by remember(displayName) { mutableStateOf(displayName) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(onPickPhoto)
    }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(Modifier.clickable(onClick = onBack).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = White); Text("BACK", color = White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 7.dp)) }
        Text("Edit Profile", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 16.dp))
        Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(116.dp).clip(RoundedCornerShape(26.dp)).background(PanelSoft), contentAlignment = Alignment.Center) {
                if (avatarUrl.isNotBlank()) AsyncImage(model = avatarUrl, contentDescription = "Profile photo", modifier = Modifier.fillMaxSize())
                else Text("☺", color = White, fontSize = 64.sp)
            }
        }
        OutlinedButton(
            onClick = { photoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "UPLOADING PHOTO…" else "CHOOSE PROFILE PHOTO") }
        Text("Choose a photo from your device. MANIFEST will resize it and save it to your account.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
        if (message.isNotBlank()) {
            Text(
                message,
                color = if (message.contains("successfully", ignoreCase = true)) Color(0xFF7BD88F) else if (busy) Muted else Accent,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp), color = Accent)
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 22.dp))
        Button(onClick = { onSave(name) }, enabled = !busy && name.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 18.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text(if (busy) "SAVING…" else "SAVE PROFILE") }
    }
}

@Composable
private fun ProfileAction(title: String, description: String, mark: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(Color(0xFF242424))
            .clickable(onClick = onClick).padding(horizontal = 15.dp, vertical = 17.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(when (title) {
            "App Settings" -> Icons.Filled.Settings
            "Account & Security" -> Icons.Filled.Person
            "Watch History" -> Icons.Filled.History
            "Help & Support", "Send Feedback" -> Icons.Filled.Help
            "Privacy Policy" -> Icons.Filled.PrivacyTip
            "Become a Creator" -> Icons.Filled.Person
            "App Updates" -> Icons.Filled.SystemUpdate
            else -> Icons.Filled.Logout
        }, contentDescription = title, tint = White, modifier = Modifier.size(24.dp).width(39.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(description, color = Color(0xFFBDBDBD), fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
        }
        Text("›", color = White, fontSize = 25.sp)
    }
}

@Composable
private fun WatchHistoryScreen(
    movies: List<Movie>, positions: Map<String, Long>, viewedDates: Map<String, String>, onMovie: (Movie) -> Unit,
    onResume: (Movie) -> Unit, onRemove: (Movie) -> Unit, onClear: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 17.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Watch History", fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                Text("${movies.size} recently opened titles", color = Muted, fontSize = 11.sp)
            }
            TextButton(onClick = { confirmClear = true }, enabled = movies.isNotEmpty()) { Text("CLEAR ALL", color = Accent) }
        }
        if (movies.isEmpty()) Text("Movies you open will appear here.", color = Muted, modifier = Modifier.padding(top = 20.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(movies, key = { it.id }) { movie ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel).clickable { onMovie(movie) }.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = movie.poster, contentDescription = movie.title, modifier = Modifier.size(62.dp, 88.dp).clip(RoundedCornerShape(7.dp)))
                    Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                        Text(movie.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        val p = positions[movie.id] ?: 0L
                        val watched = viewedDates[movie.id]?.let { raw ->
                            runCatching {
                                java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy")
                                    .withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.parse(raw))
                            }.getOrNull()
                        }
                        Text(watched?.let { "Last watched $it" } ?: "Recently opened", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                        if (p > 0L && movie.runtimeMinutes != null) {
                            val duration = movie.runtimeMinutes * 60_000L
                            LinearProgressIndicator(progress = { (p.toFloat() / duration).coerceIn(0f,1f) }, modifier = Modifier.fillMaxWidth().padding(top = 7.dp), color = Accent)
                        }
                        Text("RESUME  →", color = Accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp).clickable { onResume(movie) })
                    }
                    TextButton(onClick = { onRemove(movie) }) { Text("REMOVE", color = Muted, fontSize = 9.sp) }
                }
            }
        }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false },
        title = { Text("Clear watch history?") },
        text = { Text("This removes your viewing history and saved progress from your MANIFEST account. This cannot be undone.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; onClear() }) { Text("CLEAR HISTORY", color = Accent) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("CANCEL") } })
}

@Composable
private fun AppSettingsScreen(onNotifications: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("oaflix_viewer_settings", android.content.Context.MODE_PRIVATE) }
    var videoQuality by remember { mutableStateOf(prefs.getString("video_quality", "Auto") ?: "Auto") }
    var wifiOnly by remember { mutableStateOf(prefs.getBoolean("wifi_only", true)) }
    val volumes = remember { context.getExternalFilesDirs(android.os.Environment.DIRECTORY_MOVIES).filterNotNull().filter { android.os.Environment.getExternalStorageState(it) == android.os.Environment.MEDIA_MOUNTED } }
    val hasSdCard = volumes.any { android.os.Environment.isExternalStorageRemovable(it) }
    val storageOptions = if (hasSdCard) listOf("Phone Storage", "SD Card") else listOf("Phone Storage")
    var storageLocation by remember { mutableStateOf(prefs.getString("download_storage", "Phone Storage") ?: "Phone Storage") }
    if (storageLocation == "SD Card" && !hasSdCard) storageLocation = "Phone Storage"
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Text("App Settings", fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        Text("Your viewing and download preferences", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp))
        Text("PLAYBACK", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        SettingChoice("Video quality", videoQuality, listOf("Auto", "Data Saver", "Standard", "High")) { videoQuality = it; prefs.edit().putString("video_quality", it).apply() }
        Text("Autoplay is available when episodic titles are supported in the MANIFEST catalogue.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 10.dp))
        Text("DOWNLOADS", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 22.dp))
        SettingChoice("Save downloads to", storageLocation, storageOptions) { storageLocation = it; prefs.edit().putString("download_storage", it).apply() }
        Text(if (hasSdCard) "Choose phone memory or your removable SD card. Existing downloads stay where they are." else "No removable SD card is currently available. Downloads will use phone storage.", color = Muted, fontSize = 11.sp)
        SettingToggle("Wi-Fi only", "Prevent downloads over mobile data.", wifiOnly) { wifiOnly = it; prefs.edit().putBoolean("wifi_only", it).apply() }
        Text("Download quality follows the video source supplied for each title.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 7.dp))
        Text("NOTIFICATIONS", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 22.dp))
        Text("Choose notification preferences and manage Android permission and sound settings.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp, bottom = 8.dp))
        OutlinedButton(onClick = onNotifications, modifier = Modifier.fillMaxWidth()) { Text("NOTIFICATION PREFERENCES") }
        Text("STORAGE", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 22.dp))
        Text("Manage individual offline titles from Downloads. Downloads expire seven days after completion.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun NotificationInboxScreen(notifications: List<ViewerNotification>, catalogue: List<Movie>, onRead: (String) -> Unit, onOpenUpdate: (String) -> Unit, onOpenMovie: (String) -> Unit, onMarkAllRead: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Ink).padding(horizontal = 18.dp)) {
        if (notifications.isEmpty()) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Filled.Notifications, contentDescription = null, tint = Accent, modifier = Modifier.size(58.dp))
                Text("You're all caught up", color = White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 18.dp))
                Text("New MANIFEST announcements and account notifications will appear here when they're available.", color = Muted, fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 8.dp))
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(top = 18.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                items(notifications, key = { it.id }) { item ->
                    val relatedMovie = item.movieId?.let { id -> catalogue.firstOrNull { it.id == id } }
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            when {
                                item.id.startsWith("app-update-") -> onOpenUpdate(item.id)
                                !item.movieId.isNullOrBlank() -> onOpenMovie(item.movieId)
                                else -> onRead(item.id)
                            }
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!item.read) {
                            Box(Modifier.padding(end = 9.dp).size(7.dp).clip(CircleShape).background(Accent))
                        } else {
                            Spacer(Modifier.width(16.dp))
                        }
                        Box(Modifier.width(112.dp).height(70.dp).clip(RoundedCornerShape(7.dp)).background(Panel)) {
                            if (!relatedMovie?.poster.isNullOrBlank()) {
                                AsyncImage(model = relatedMovie?.poster, contentDescription = relatedMovie?.title,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            } else {
                                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF252525), Color(0xFF101010)))), contentAlignment = Alignment.Center) {
                                    Text("MANIFEST", color = Accent, fontSize = 19.sp, fontWeight = FontWeight.Black, letterSpacing = 1.2.sp)
                                }
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 13.dp)) {
                            Text(item.title, color = White, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 19.sp, maxLines = 2)
                            Text(item.message, color = Color(0xFFB8B8B8), fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, modifier = Modifier.padding(top = 5.dp))
                            Text(java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(java.util.Date(item.createdAt)),
                                color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopTenRail(movies: List<Movie>, onMovie: (Movie) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 15.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        items(movies.take(10).size) { index ->
            val movie = movies[index]
            Box(Modifier.width(190.dp).height(184.dp).clickable { onMovie(movie) }) {
                Text("${index + 1}", color = White.copy(alpha = 0.82f), fontSize = 150.sp, fontWeight = FontWeight.Black, lineHeight = 150.sp,
                    style = androidx.compose.ui.text.TextStyle(drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.1f)),
                    modifier = Modifier.align(Alignment.BottomStart))
                AsyncImage(model = movie.poster, contentDescription = movie.title, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(start = 39.dp).width(132.dp).height(176.dp).clip(RoundedCornerShape(9.dp)).background(Panel))
                Box(Modifier.align(Alignment.BottomEnd).padding(start = 45.dp).width(132.dp).height(52.dp)
                    .clip(RoundedCornerShape(bottomStart = 9.dp, bottomEnd = 9.dp))
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))))
                Text(movie.title, color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(start = 47.dp, end = 7.dp, bottom = 8.dp))
            }
        }
    }
}

@Composable
private fun NotificationSettingsScreen(onPreferenceChanged: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("oaflix_viewer_settings", android.content.Context.MODE_PRIVATE) }
    var releases by remember { mutableStateOf(prefs.getBoolean("notify_releases", true)) }
    var account by remember { mutableStateOf(prefs.getBoolean("notify_account", true)) }
    var downloadAlerts by remember { mutableStateOf(prefs.getBoolean("notify_downloads", true)) }
    var allowed by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled() && (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> allowed = granted && NotificationManagerCompat.from(context).areNotificationsEnabled() }
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Notifications", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("Choose what MANIFEST is allowed to notify you about.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp, bottom = 18.dp))
        SettingToggle("New releases", "Updates when new titles are announced.", releases) { releases = it; prefs.edit().putBoolean("notify_releases", it).apply(); onPreferenceChanged("new_releases", it) }
        SettingToggle("Account & app updates", "Important account and app information.", account) { account = it; prefs.edit().putBoolean("notify_account", it).apply(); onPreferenceChanged("account", it) }
        SettingToggle("Download alerts", "When an offline download finishes or fails.", downloadAlerts) { downloadAlerts = it; prefs.edit().putBoolean("notify_downloads", it).apply(); onPreferenceChanged("downloads", it) }
        Text(if (allowed) "Android notifications are allowed." else "Android notifications are blocked or not yet allowed.", color = if (allowed) Color(0xFF7BD88F) else Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 18.dp))
        Button(onClick = {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            else context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
        }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
            Text(if (allowed) "MANAGE ANDROID NOTIFICATIONS" else "ALLOW NOTIFICATIONS")
        }
        Text("Notification sound is controlled by Android's MANIFEST notification channel. Use Android settings above to enable, mute or change the sound. Sound has no separate runtime permission.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp))
        Text("Your preferences are synced to your MANIFEST account and apply to push alerts on all your registered Viewer devices.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 14.dp))
    }
}

@Composable
private fun SettingChoice(title: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable { expanded = true }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = White, modifier = Modifier.weight(1f))
            Text("$selected  ▾", color = Muted, fontSize = 12.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { onSelect(option); expanded = false }) }
        }
    }
    HorizontalDivider(color = PanelSoft)
}

@Composable
private fun SettingToggle(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(description, color = Muted, fontSize = 10.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ViewerFeedbackScreen(
    busy: Boolean, message: String, onBack: () -> Unit,
    onSubmit: (String, String, String) -> Unit
) {
    var category by remember { mutableStateOf("general") }
    var subject by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Ink).padding(18.dp).verticalScroll(rememberScrollState())) {
        TextButton(onClick = onBack) { Text("‹  BACK TO PROFILE", color = Accent) }
        Text("We value your voice.", color = White, fontSize = 27.sp, fontWeight = FontWeight.Black)
        Text("Tell us what you love, what needs work, or what you'd like to see next.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 7.dp, bottom = 18.dp))
        Text("FEEDBACK TYPE", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(category.replace('_',' ').uppercase(), color = White)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                listOf("general", "suggestion", "problem", "playback", "account").forEach { option ->
                    DropdownMenuItem(text = { Text(option.replace('_',' ').uppercase()) }, onClick = { category = option; expanded = false })
                }
            }
        }
        OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("Your feedback") }, minLines = 5, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
        if (message.isNotBlank()) Text(message, color = if (message.startsWith("Thank")) Color(0xFF79D99A) else Accent, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
        Button(onClick = { onSubmit(category, subject, details) }, enabled = !busy && subject.isNotBlank() && details.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
            Text(if (busy) "SENDING…" else "SEND FEEDBACK")
        }
    }
}

@Composable
private fun CreatorApplicationScreen(
    busy: Boolean, message: String, onBack: () -> Unit,
    onSubmit: (String, String, String, String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var whatsapp by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var introduction by remember { mutableStateOf("") }
    var creatorType by remember { mutableStateOf("both") }
    var portfolioUrl by remember { mutableStateOf("") }
    val hasContact = whatsapp.isNotBlank() || phone.isNotBlank() || email.isNotBlank()
    Column(Modifier.fillMaxSize().background(Ink).padding(18.dp).verticalScroll(rememberScrollState())) {
        TextButton(onClick = onBack) { Text("‹  BACK TO PROFILE", color = Accent) }
        Text("Your story belongs here.", color = White, fontSize = 27.sp, fontWeight = FontWeight.Black)
        Text("Interested in publishing films or series on MANIFEST? Send us your details and our team will review your request.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 7.dp, bottom = 15.dp))
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("ADD AT LEAST ONE WAY TO CONTACT YOU", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 17.dp, bottom = 7.dp))
        OutlinedTextField(value = whatsapp, onValueChange = { whatsapp = it }, label = { Text("WhatsApp number (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Call number (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email address (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Text("WHAT DO YOU CREATE?", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 17.dp, bottom = 7.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("movies", "videos", "both").forEach { choice ->
                Button(onClick = { creatorType = choice }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (creatorType == choice) Accent else Panel)) {
                    Text(choice.replaceFirstChar { it.uppercase() }, fontSize = 11.sp)
                }
            }
        }
        OutlinedTextField(value = portfolioUrl, onValueChange = { portfolioUrl = it }, label = { Text("Portfolio / sample-work URL (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedTextField(value = introduction, onValueChange = { introduction = it }, label = { Text("Tell us about your work (optional)") }, minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Text("You can provide WhatsApp, call, email, or all three. One contact method is required.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        if (message.isNotBlank()) Text(message, color = if (message.startsWith("Your Creator")) Color(0xFF79D99A) else Accent, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
        Button(onClick = { onSubmit(name, whatsapp, phone, email, introduction, creatorType, portfolioUrl) }, enabled = !busy && name.isNotBlank() && hasContact,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) {
            Text(if (busy) "SUBMITTING…" else "SUBMIT CREATOR REQUEST")
        }
    }
}

@Composable
private fun HelpSupportScreen(onOpenFeature: (String) -> Unit) {
    val context = LocalContext.current
    val guide = currentViewerWalkthrough()
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 18.dp),
        contentPadding = PaddingValues(top = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF351014), Color(0xFF191919), Panel)))
                .padding(20.dp)) {
                Text("MANIFEST CARE", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                Text("We're here for you.", color = White, fontSize = 27.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 9.dp))
                Text("Need a hand with your account, playback or downloads? Reach our support team using any channel below.",
                    color = Muted, fontSize = 12.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 7.dp))
            }
        }
        item {
            if (guide != null) OutlinedButton(onClick = {guide.session.replay()},modifier=Modifier.fillMaxWidth()) { Text("Replay interactive walkthrough") }
            GuidanceTopics(listOf(
                Triple("Discover", "Search by title, cast, director or genre. Open Discover and tap the local help link by the search box to practise.", "Discover"),
                Triple("My List", "Open any title and tap My List to save or remove it from your collection.", "My List"),
                Triple("Playback & downloads", "Play or resume released titles. Use Download when available; manage saved copies in Downloads.", "Downloads"),
                Triple("Watch history", "Continue where you left off and manage your viewing activity.", "History"),
                Triple("Notifications", "Set reminders on upcoming releases and manage your Android notification preferences.", "Notification Preferences")
            ), onOpenFeature)
        }
        item { Text("GET IN TOUCH", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 8.dp)) }
        item {
            SupportAction("✉", "Email support", "oaflixofficial@gmail.com", "SEND EMAIL") {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, Uri.parse("mailto:oaflixofficial@gmail.com")))
            }
        }
        item {
            SupportAction("◉", "WhatsApp support", "+234 913 542 4851", "CHAT NOW") {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://wa.me/2349135424851")))
            }
        }
        item {
            SupportAction("𝕏", "Follow MANIFEST", "@watchMANIFEST", "OPEN X") {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://x.com/watchMANIFEST")))
            }
        }
        item { Text("QUICK HELP", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)) }
        items(listOf(
            "SIGNING IN" to "Use Forgot password on the sign-in screen if you can't access your account.",
            "VIDEO PLAYBACK" to "Check your internet connection, then close and reopen the title.",
            "OFFLINE DOWNLOADS" to "Check available device storage and your Wi-Fi-only setting.",
            "ACCOUNT QUESTIONS" to "Contact our support team through email or WhatsApp above."
        )) { entry ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Panel).padding(15.dp)) {
                Text(entry.first, color = White, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                Text(entry.second, color = Muted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 5.dp))
            }
        }
        item { Text("MANIFEST SUPPORT  •  DEVELOPED BY DEVLYON", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) }
    }
}

@Composable
private fun SupportAction(icon: String, title: String, detail: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .height(86.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFB51224), Color(0xFF74101B), Color(0xFF351014))))
            .clickable(onClick = onClick)
            .padding(horizontal = 17.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(15.dp))
                .background(Color.White.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Text(icon, color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, color = White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(detail, color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp,
                modifier = Modifier.padding(top = 4.dp))
        }
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Text(action, color = White, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
        }
    }
}

@Composable
private fun SupportAction(title: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).background(Panel).clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, color = White, fontWeight = FontWeight.Bold); Text(detail, color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp)) }
        Text("OPEN  →", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun AccountScreen(
    email: String, createdAt: String, onBack: () -> Unit,
    onChangeEmail: (String, String) -> Unit, onChangePassword: (String, String) -> Unit,
    busy: Boolean, message: String, onDelete: (String) -> Unit
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deletePassword by remember { mutableStateOf("") }
    var currentPassword by remember { mutableStateOf("") }
    var newEmail by remember(email) { mutableStateOf(email) }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    val createdLabel = remember(createdAt) {
        runCatching {
            java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy")
                .withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.parse(createdAt))
        }.getOrDefault("Unavailable")
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = PaddingValues(bottom = 30.dp)) {
        item {
            Row(Modifier.fillMaxWidth().clickable(onClick = onBack).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = White, modifier = Modifier.size(18.dp))
                Text("PROFILE", color = White, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.2.sp, modifier = Modifier.padding(start = 8.dp))
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF3A1116), Color(0xFF211719), Panel)))
                .padding(20.dp)) {
                Text("ACCOUNT CENTRE", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)
                Text("Account & Security", color = White, fontSize = 26.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 8.dp))
                Text("Your sign-in details, protected in one place.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 5.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 14.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF63D995)))
                    Text("ACCOUNT SETTINGS", color = Color(0xFFB9C5BC), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(start = 7.dp))
                }
            }
            Text("YOUR ACCOUNT", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.padding(top = 22.dp, bottom = 9.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(Panel).padding(18.dp)) {
                Text("CURRENT EMAIL", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text(email.ifBlank { "Account email unavailable" }, color = White, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                Text("MEMBER SINCE", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 17.dp))
                Text(createdLabel, color = White, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                Text("MANIFEST ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 14.dp))
            }
            Text("SIGN-IN DETAILS", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.padding(top = 25.dp, bottom = 5.dp))
            Text("CHANGE EMAIL", color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            OutlinedTextField(value = newEmail, onValueChange = { newEmail = it }, label = { Text("New email address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("CHANGE PASSWORD", color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 25.dp, bottom = 5.dp))
            OutlinedTextField(value = newPassword, onValueChange = { newPassword = it }, label = { Text("New password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = confirmPassword, onValueChange = { confirmPassword = it }, label = { Text("Confirm new password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 9.dp))
            Text("Confirm your current password before either change. Email updates require verification.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 14.dp))
            OutlinedTextField(value = currentPassword, onValueChange = { currentPassword = it }, label = { Text("Current password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 9.dp))
            Button(onClick = { onChangeEmail(currentPassword, newEmail) }, enabled = !busy && currentPassword.isNotBlank() && newEmail.contains("@") && newEmail.trim() != email, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("UPDATE EMAIL") }
            Button(onClick = { onChangePassword(currentPassword, newPassword) }, enabled = !busy && currentPassword.isNotBlank() && newPassword.length >= 8 && newPassword == confirmPassword, modifier = Modifier.fillMaxWidth().padding(top = 9.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text("UPDATE PASSWORD") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp), color = Accent)
            if (message.isNotBlank()) Text(message, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
            Column(Modifier.fillMaxWidth().padding(top = 27.dp).clip(RoundedCornerShape(17.dp))
                .background(Color(0xFF291316)).padding(17.dp)) {
                Text("DANGER ZONE", color = Color(0xFFFF6872), fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                Text("Permanently delete your viewer account and associated profile, watch history and saved data. Admin and publisher accounts must contact support.",
                    color = Color(0xFFD0AEB1), fontSize = 11.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp))
                OutlinedButton(onClick = { showDeleteConfirm = true }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().padding(top = 13.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF6872)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF8E3038))) {
                    Text("DELETE MY ACCOUNT", fontWeight = FontWeight.Bold)
                }
            }
            Text("Support  •  oaflixofficial@gmail.com", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
    if (showDeleteConfirm) AlertDialog(
        onDismissRequest = { showDeleteConfirm = false; deletePassword = "" },
        title = { Text("Permanently delete account?") },
        text = {
            Column {
                Text("This action cannot be undone. Your profile, watch history, My List and account will be removed. Downloads saved on this device must be removed separately.")
                OutlinedTextField(value = deletePassword, onValueChange = { deletePassword = it }, label = { Text("Confirm your current password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
            }
        },
        confirmButton = { TextButton(onClick = { val pass = deletePassword; showDeleteConfirm = false; deletePassword = ""; onDelete(pass) }, enabled = deletePassword.isNotBlank() && !busy) { Text("DELETE PERMANENTLY", color = Accent) } },
        dismissButton = { TextButton(onClick = { showDeleteConfirm = false; deletePassword = "" }) { Text("CANCEL") } }
    )
}

@Composable
private fun UpdatesScreen(message: String, state: UpdateState, progress: UpdateDownloadProgress?, onCheck: () -> Unit) {
    val busy = state == UpdateState.CHECKING || state == UpdateState.DOWNLOADING || state == UpdateState.INSTALLING
    val buttonLabel = when (state) {
        UpdateState.CHECKING -> "CHECKING MANIFEST…"
        UpdateState.AVAILABLE -> "UPDATE"
        UpdateState.REQUIRED_AVAILABLE -> "DOWNLOAD REQUIRED UPDATE"
        UpdateState.DOWNLOADING -> progress?.percent?.let { "DOWNLOADING $it%" } ?: "DOWNLOADING…"
        UpdateState.READY_TO_INSTALL -> "INSTALL UPDATE"
        UpdateState.INSTALLING -> "INSTALLING…"
        UpdateState.IDLE, UpdateState.CHECK_FAILED -> "CHECK FOR UPDATES"
    }
    Column(Modifier.fillMaxSize().padding(22.dp)) {
        Text("App Updates", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("Stay up to date with the latest MANIFEST experience.", color = Muted, modifier = Modifier.padding(top = 5.dp, bottom = 24.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel).padding(20.dp)) {
            Text("MANIFEST", fontSize = 25.sp, fontWeight = FontWeight.Black)
            Text("INSTALLED VERSION  ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp, modifier = Modifier.padding(top = 5.dp))
            Spacer(Modifier.height(20.dp))
            Text("One tap. That's all.", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("We'll check the official release, download an available update and open Android's secure installer.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(20.dp))
            Button(onClick = onCheck, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Accent)) { Text(buttonLabel, fontWeight = FontWeight.Bold) }
            val fraction = progress?.fraction
            if (fraction != null) {
                LinearProgressIndicator(progress = { fraction.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), color = Accent)
            } else if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp), color = Accent)
            }
            if (progress != null && progress.downloadedBytes >= 0L) {
                fun mb(bytes: Long) = String.format(java.util.Locale.ROOT, "%.2f MB", bytes / 1_000_000.0)
                val byteText = if (progress.totalBytes > 0L) "${mb(progress.downloadedBytes)} / ${mb(progress.totalBytes)}"
                    else if (progress.completed) "${mb(progress.downloadedBytes)} downloaded"
                    else "${mb(progress.downloadedBytes)} downloaded • total size unavailable"
                Text(byteText, color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Text(message, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp))
        }
        Text("Updates are downloaded from the official MANIFEST Android release channel and must pass Android signature verification before installation.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 18.dp))
    }
}



// Optional feature practice now uses a decor-level spotlight around the actual control.
@Composable
private fun GuidedFeature(id: String, title: String, detail: String, instruction: String, token: String?, control: @Composable (Modifier) -> Unit) {
    if(currentViewerWalkthrough()?.session?.current!=null){control(Modifier);return}
    val context = LocalContext.current
    val root = androidx.compose.ui.platform.LocalView.current.rootView as? android.view.ViewGroup
    val prefs = remember(context) { context.getSharedPreferences("oaflix_feature_hints_v1", android.content.Context.MODE_PRIVATE) }
    var expanded by remember(id) { mutableStateOf(!prefs.getBoolean(id, false)) }
    var practising by remember(id) { mutableStateOf(false) }
    var done by remember(id) { mutableStateOf(false) }
    var baseline by remember(id) { mutableStateOf<String?>(null) }
    var target by remember(id) { mutableStateOf<android.graphics.RectF?>(null) }
    var spotlight by remember(id) { mutableStateOf<FeatureSpotlight?>(null) }
    LaunchedEffect(id) { if (!prefs.getBoolean(id, false)) prefs.edit().putBoolean(id, true).apply() }
    DisposableEffect(practising, root, title, instruction) {
        if (practising && root != null) {
            val overlay = FeatureSpotlight(root, { target }, title, instruction, Accent.toArgb()) {
                practising = false
            }
            overlay.install()
            spotlight = overlay
            onDispose { overlay.remove(); spotlight = null }
        } else onDispose {}
    }
    LaunchedEffect(token, practising) {
        if (practising && token != null && token != baseline) {
            done = true
            spotlight?.finishAction()
        }
    }
    LaunchedEffect(spotlight, done) { if (done) spotlight?.finishAction() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            TextButton(onClick = { expanded = !expanded; if (!expanded) practising = false }) { Text(if (expanded) "Hide help" else "Help", color = Accent, fontSize = 12.sp) }
        }
        if (expanded) {
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(detail, color = White, fontSize = 12.sp)
                if (done) Text("Action completed.", color = Accent, fontSize = 12.sp)
                TextButton(onClick = { baseline = token; done = false; practising = true }, enabled = root != null && target != null) { Text("Try it", color = Accent) }
            }
        }
        control(Modifier.onGloballyPositioned { coordinates ->
            val rect = coordinates.boundsInWindow()
            target = android.graphics.RectF(rect.left, rect.top, rect.right, rect.bottom)
        })
    }
}

@Composable
private fun GuidanceTopics(topics: List<Triple<String, String, String>>, open: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Help Centre", color = White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("Find feature explanations and open the feature when you need it.", color = Muted, fontSize = 12.sp)
        OutlinedButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) { Text(if (expanded) "Hide help topics" else "Browse help topics") }
        if (expanded) topics.forEach { (title, detail, destination) ->
            Text(title, color = Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(detail, color = White, fontSize = 12.sp)
            TextButton(onClick = { open(destination) }) { Text("Open feature", color = Accent) }
        }
    }
}
