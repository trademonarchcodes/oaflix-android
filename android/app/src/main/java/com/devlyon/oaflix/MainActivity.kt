package com.devlyon.oaflix

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF09090D)
private val Panel = Color(0xFF17171F)
private val Accent = Color(0xFFE5093B)
private val Muted = Color(0xFF9B9BA8)

data class Movie(val id:String, val title:String, val synopsis:String?, val poster:String?, val video:String?)

class MainActivity : ComponentActivity() {
    private val api by lazy { OaflixApi(this) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var email by remember { mutableStateOf("") }
            var password by remember { mutableStateOf("") }
            var signedIn by remember { mutableStateOf(api.hasSession()) }
            var busy by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf("") }
            var movies by remember { mutableStateOf<List<Movie>>(emptyList()) }
            var selected by remember { mutableStateOf<Movie?>(null) }
            var query by remember { mutableStateOf("") }
            var updateMessage by remember { mutableStateOf("") }
            val updater = remember { UpdateManager(this@MainActivity) { updateMessage = it } }
            DisposableEffect(Unit) { updater.register(); onDispose { updater.unregister() } }

            LaunchedEffect(signedIn) {
                if (signedIn) {
                    busy = true
                    try { movies = withContext(Dispatchers.IO) { api.movies() } }
                    catch (e: Exception) { error = e.message ?: "Could not load the catalogue." }
                    busy = false
                }
            }

            MaterialTheme(colorScheme = darkColorScheme(
                background = Ink, surface = Panel, primary = Accent,
                onBackground = Color.White, onSurface = Color.White
            )) {
                Surface(Modifier.fillMaxSize(), color = Ink) {
                    if (!signedIn) {
                        Column(
                            Modifier.fillMaxSize().padding(horizontal = 28.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("OAFLIX", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.Black)
                            Text("YOUR NEXT OBSESSION STARTS HERE", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(42.dp))
                            Text("Welcome back.", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            Text("Sign in to enter a new world.", color = Muted)
                            Spacer(Modifier.height(24.dp))
                            OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(password, { password = it }, label = { Text("Password") }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation())
                            if (error.isNotBlank()) Text(error, color = Color(0xFFFF758C), modifier = Modifier.padding(top=12.dp))
                            Spacer(Modifier.height(20.dp))
                            Button(onClick = {
                                busy = true; error = ""
                                lifecycleScope.launch {
                                    try { withContext(Dispatchers.IO) { api.signIn(email.trim(), password) }; signedIn = true }
                                    catch (e: Exception) { error = e.message ?: "Sign in failed." }
                                    busy = false
                                }
                            }, enabled = !busy && email.isNotBlank() && password.isNotBlank(), modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor=Accent)) {
                                Text(if (busy) "PLEASE WAIT…" else "SIGN IN")
                            }
                            Text("Free to watch. No subscriptions.", color = Muted, modifier = Modifier.padding(top=20.dp))
                        }
                    } else if (selected != null) {
                        Column(Modifier.fillMaxSize().padding(20.dp)) {
                            Text("← BACK", color=Accent, modifier=Modifier.clickable { selected=null }.padding(vertical=12.dp))
                            Text(selected!!.title, fontSize=28.sp, fontWeight=FontWeight.Bold)
                            Text(selected!!.synopsis ?: "Discover this title on OAFLIX.", color=Muted, modifier=Modifier.padding(vertical=14.dp))
                            Button(onClick = {
                                selected!!.video?.let { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }
                                    ?: run { error = "This title is not available to stream yet." }
                            }, colors=ButtonDefaults.buttonColors(containerColor=Accent)) { Text("PLAY NOW") }
                            if (error.isNotBlank()) Text(error, color=Color(0xFFFF758C))
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            Row(Modifier.fillMaxWidth().padding(horizontal=20.dp, vertical=18.dp), verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("OAFLIX", fontSize=28.sp, fontWeight=FontWeight.Black)
                                    Text("A NEW WORLD AWAITS", color=Accent, fontSize=10.sp, fontWeight=FontWeight.Bold)
                                }
                                Column(horizontalAlignment=Alignment.End) {
                                    Text("CHECK FOR UPDATES", color=Accent, fontSize=10.sp, fontWeight=FontWeight.Bold, modifier=Modifier.clickable { updater.checkAndDownload() }.padding(6.dp))
                                    Text("SIGN OUT", color=Muted, modifier=Modifier.clickable { api.signOut(); signedIn=false }.padding(6.dp))
                                }
                            }
                            Text("Find your next universe.", fontSize=25.sp, fontWeight=FontWeight.Bold, modifier=Modifier.padding(horizontal=20.dp))
                            if (updateMessage.isNotBlank()) Text(updateMessage, color=Muted, fontSize=11.sp, modifier=Modifier.padding(horizontal=20.dp, vertical=4.dp))
                            OutlinedTextField(query, { query=it }, placeholder={Text("Search movies")}, modifier=Modifier.fillMaxWidth().padding(16.dp), singleLine=true)
                            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color=Accent)
                            LazyColumn(contentPadding=PaddingValues(start=16.dp,end=16.dp,bottom=28.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                items(movies.filter { it.title.contains(query, true) }) { movie ->
                                    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).clickable { selected=movie }.padding(10.dp), verticalAlignment=Alignment.CenterVertically) {
                                        AsyncImage(model=movie.poster, contentDescription=movie.title, modifier=Modifier.size(width=88.dp,height=124.dp))
                                        Spacer(Modifier.width(14.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(movie.title, fontWeight=FontWeight.Bold, fontSize=17.sp)
                                            Text(movie.synopsis ?: "An OAFLIX original experience.", color=Muted, maxLines=3, fontSize=12.sp, modifier=Modifier.padding(top=6.dp))
                                            Text("EXPLORE  →", color=Accent, fontSize=11.sp, fontWeight=FontWeight.Bold, modifier=Modifier.padding(top=10.dp))
                                        }
                                    }
                                }
                                if (!busy && movies.isEmpty()) item { Text(error.ifBlank { "Your next obsession is on its way." }, color=Muted) }
                            }
                        }
                    }
                }
            }
        }
    }
}
