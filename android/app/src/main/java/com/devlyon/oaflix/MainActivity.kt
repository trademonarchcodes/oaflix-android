package com.devlyon.oaflix

import android.os.Bundle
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
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF080A12)
private val Panel = Color(0xFF141827)
private val PanelSoft = Color(0xFF1B2233)
private val Accent = Color(0xFF9A42FF)
private val Cyan = Color(0xFF19D9F2)
private val Muted = Color(0xFF9CA7BB)
private val White = Color(0xFFF8F9FC)

data class Movie(val id: String, val title: String, val synopsis: String?, val poster: String?, val video: String?)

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
            var creatingAccount by remember { mutableStateOf(false) }
            var busy by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf("") }
            var notice by remember { mutableStateOf("") }
            var movies by remember { mutableStateOf<List<Movie>>(emptyList()) }
            var selected by remember { mutableStateOf<Movie?>(null) }
            var query by remember { mutableStateOf("") }
            var selectedTab by remember { mutableStateOf("Home") }
            var role by remember { mutableStateOf("viewer") }
            var updateMessage by remember { mutableStateOf("Check for the latest official OAFLIX release.") }
            var checkingUpdate by remember { mutableStateOf(false) }
            val updater = remember { UpdateManager(this@MainActivity) {
                updateMessage = it
                checkingUpdate = false
            } }
            DisposableEffect(Unit) { updater.register(); onDispose { updater.unregister() } }

            LaunchedEffect(signedIn) {
                if (signedIn) {
                    busy = true
                    try {
                        role = withContext(Dispatchers.IO) { runCatching { api.currentRole() }.getOrDefault("viewer") }
                        movies = withContext(Dispatchers.IO) { api.movies() }
                        error = ""
                    } catch (e: Exception) {
                        error = e.message ?: "Could not load your OAFLIX account."
                        if (!api.hasSession()) signedIn = false
                    }
                    busy = false
                } else {
                    role = "viewer"
                    selectedTab = "Home"
                }
            }

            val videoUrl = selected?.video
            val player = remember(videoUrl) {
                if (videoUrl.isNullOrBlank()) null else ExoPlayer.Builder(this@MainActivity).build().apply {
                    setMediaItem(MediaItem.fromUri(videoUrl))
                    prepare()
                    playWhenReady = true
                }
            }
            DisposableEffect(player) { onDispose { player?.release() } }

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
                                        if (api.hasSession()) signedIn = true else notice = result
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
                    } else if (selected != null) {
                        MovieDetail(movie = selected!!, player = player, onBack = { selected = null })
                    } else {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val wide = maxWidth >= 700.dp
                            Row(Modifier.fillMaxSize()) {
                                if (wide) Sidebar(selectedTab, role) { selectedTab = it }
                                Column(Modifier.weight(1f).fillMaxHeight()) {
                                    AppHeader(
                                        onUpdates = { selectedTab = "App Updates" },
                                        onSignOut = { api.signOut(); signedIn = false; selected = null }
                                    )
                                    when (selectedTab) {
                                        "Home" -> HomeScreen(movies, busy, error, { selected = it }, { selectedTab = "Discover" })
                                        "Discover" -> DiscoverScreen(movies, query, { query = it }, { selected = it })
                                        "My List" -> EmptyFeatureScreen("Your list starts here", "Save movies and series to keep your next watch close.", "♡")
                                        "Downloads" -> EmptyFeatureScreen("Watch anywhere", "Your offline downloads will live here. Downloads will expire after seven days.", "↓")
                                        "Profile" -> ProfileScreen(role, { selectedTab = "App Updates" }, { selectedTab = "Admin" }, { api.signOut(); signedIn = false })
                                        "App Updates" -> UpdatesScreen(updateMessage, checkingUpdate, {
                                            checkingUpdate = true
                                            updateMessage = "Checking the official OAFLIX release…"
                                            updater.checkAndDownload()
                                        })
                                        "Admin" -> AdminFoundationScreen()
                                        else -> HomeScreen(movies, busy, error, { selected = it }, { selectedTab = "Discover" })
                                    }
                                    if (!wide) {
                                        NavigationBar(containerColor = Panel, contentColor = White) {
                                            viewerTabs.forEach { tab ->
                                                NavigationBarItem(
                                                    selected = selectedTab == tab,
                                                    onClick = { selectedTab = tab },
                                                    icon = { Text(tabMarks[tab] ?: "•", fontSize = 21.sp) },
                                                    label = { Text(tab, fontSize = 10.sp) },
                                                    colors = NavigationBarItemDefaults.colors(
                                                        selectedIconColor = Accent, selectedTextColor = White,
                                                        indicatorColor = Accent.copy(alpha = 0.16f),
                                                        unselectedIconColor = Muted, unselectedTextColor = Muted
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
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF10192B), Ink)))) {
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
private fun Sidebar(selected: String, role: String, onSelect: (String) -> Unit) {
    Column(Modifier.width(224.dp).fillMaxHeight().background(Panel).padding(16.dp)) {
        Text("OAFLIX", fontSize = 25.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(vertical = 18.dp))
        Text("YOUR ENTERTAINMENT UNIVERSE", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp, modifier = Modifier.padding(bottom = 24.dp))
        val tabs = viewerTabs + (if (role == "admin") listOf("Admin") else emptyList()) + listOf("App Updates")
        tabs.forEach { tab ->
            val active = selected == tab
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (active) Accent.copy(alpha = 0.15f) else Color.Transparent).clickable { onSelect(tab) }.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tabMarks[tab] ?: if (tab == "Admin") "▦" else "↻", color = if (active) Accent else Muted, fontSize = 19.sp)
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
private fun HomeScreen(movies: List<Movie>, busy: Boolean, error: String, onMovie: (Movie) -> Unit, onDiscover: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 230.dp).clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(Color(0xFF25395D), Color(0xFF111827), Color(0xFF43162D))))) {
                Column(Modifier.align(Alignment.BottomStart).padding(22.dp)) {
                    Text("OAFLIX SPOTLIGHT", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Text("A NEW WORLD\nAWAITS.", fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Black, color = White)
                    Text("Find your next universe.", color = Color(0xFFD5DCEC), modifier = Modifier.padding(top = 6.dp))
                    Text("EXPLORE NOW  →", color = White, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(top = 18.dp).clip(RoundedCornerShape(10.dp)).background(Accent).clickable(onClick = onDiscover).padding(horizontal = 16.dp, vertical = 11.dp))
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Your next universe", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text("Stories worth staying in for.", color = Muted, fontSize = 12.sp)
                }
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Accent, strokeWidth = 2.dp)
            }
        }
        if (movies.isNotEmpty()) {
            item { Text("FEATURED ON OAFLIX", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.padding(start = 20.dp, bottom = 10.dp)) }
            item { MovieRail(movies, onMovie) }
            item { Text("EXPLORE THE LIBRARY", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 10.dp)) }
            items(movies) { movie -> MovieRow(movie, onMovie) }
        } else if (!busy) {
            item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (error.isNotBlank()) "Your library is taking a moment." else "Your next obsession is on its way.", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(if (error.isNotBlank()) error else "New films and series will appear here when they are published.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun MovieRail(movies: List<Movie>, onMovie: (Movie) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(movies) { movie ->
            Column(Modifier.width(124.dp).clickable { onMovie(movie) }) {
                AsyncImage(model = movie.poster, contentDescription = movie.title, modifier = Modifier.fillMaxWidth().height(174.dp).clip(RoundedCornerShape(14.dp)).background(Panel))
                Text(movie.title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 7.dp))
            }
        }
    }
}

@Composable
private fun MovieRow(movie: Movie, onMovie: (Movie) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(15.dp)).background(Panel).clickable { onMovie(movie) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(model = movie.poster, contentDescription = movie.title, modifier = Modifier.size(72.dp, 100.dp).clip(RoundedCornerShape(9.dp)).background(PanelSoft))
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(movie.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(movie.synopsis ?: "Discover this title on OAFLIX.", color = Muted, maxLines = 2, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
            Text("VIEW DETAILS  →", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun DiscoverScreen(movies: List<Movie>, query: String, onQuery: (String) -> Unit, onMovie: (Movie) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("Discover", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 14.dp))
        Text("Find something extraordinary.", color = Muted, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
        OutlinedTextField(query, onQuery, modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search movies and series") }, shape = RoundedCornerShape(14.dp))
        LazyColumn(contentPadding = PaddingValues(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(movies.filter { it.title.contains(query, true) || (it.synopsis?.contains(query, true) == true) }) { MovieRow(it, onMovie) }
            if (movies.isEmpty()) item { Text("New discoveries will appear here as the library grows.", color = Muted, modifier = Modifier.padding(16.dp)) }
        }
    }
}

@Composable
private fun MovieDetail(movie: Movie, player: ExoPlayer?, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("←  BACK", color = Accent, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 12.dp))
        Text(movie.title, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        Text(movie.synopsis ?: "Discover this title on OAFLIX.", color = Muted, modifier = Modifier.padding(vertical = 14.dp))
        if (player != null) AndroidView(factory = { context -> PlayerView(context).apply { this.player = player; useController = true } }, modifier = Modifier.fillMaxWidth().weight(1f))
        else Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)).background(Panel), contentAlignment = Alignment.Center) { Text("This title is not available to stream yet.", color = Muted) }
    }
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
private fun ProfileScreen(role: String, onUpdates: () -> Unit, onAdmin: () -> Unit, onSignOut: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Your account", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("Manage your OAFLIX experience.", color = Muted, modifier = Modifier.padding(top = 5.dp, bottom = 20.dp))
        ProfileAction("App Updates", "Check for the latest OAFLIX version", "↻", onUpdates)
        if (role == "admin") ProfileAction("Admin Control Centre", "Manage the OAFLIX platform", "▦", onAdmin)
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

@Composable
private fun AdminFoundationScreen() {
    Column(Modifier.fillMaxSize().padding(22.dp)) {
        Text("Control Centre", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("OAFLIX platform management", color = Muted, modifier = Modifier.padding(top = 5.dp, bottom = 20.dp))
        listOf("Platform overview", "Movie management", "Categories & collections", "User management", "Review moderation", "Announcements", "Analytics", "Creator submissions", "Platform settings").forEachIndexed { index, label ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Panel).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("%02d".format(index + 1), color = Accent, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(14.dp))
                Text(label, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
