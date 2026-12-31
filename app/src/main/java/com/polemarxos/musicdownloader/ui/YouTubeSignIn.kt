package com.polemarxos.musicdownloader.ui

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.polemarxos.musicdownloader.engine.YouTubeAccount

/** Settings rows: sign in to YouTube (or import a cookies file), or sign out. */
@Composable
fun YouTubeAccountRows(row: @Composable (icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) -> Unit) {
    val context = LocalContext.current
    var signedIn by remember { mutableStateOf(YouTubeAccount.isSignedIn(context)) }
    var signingIn by remember { mutableStateOf(false) }
    var confirmOut by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val ok = runCatching { YouTubeAccount.import(context, uri) }.getOrDefault(false)
            signedIn = YouTubeAccount.isSignedIn(context)
            message = if (ok) "Signed in with the cookies file." else
                "That file has no YouTube sign-in. Export cookies.txt from a browser where you are signed in to YouTube."
        }
    }
    if (signedIn) {
        row(Icons.Rounded.AccountCircle, "YouTube account: signed in",
            "Used only when YouTube asks to confirm you're not a bot") { }
        row(Icons.Rounded.Logout, "Sign out", "Removes the sign-in from this app") { confirmOut = true }
    } else {
        row(Icons.Rounded.AccountCircle, "Sign in to YouTube",
            "Only if downloads fail with \"confirm you're not a bot\". A spare Google account is best") { signingIn = true }
        row(Icons.Rounded.FileOpen, "Or import a cookies file",
            "cookies.txt exported from a browser signed in to YouTube") { pick.launch(arrayOf("text/plain", "*/*")) }
    }
    if (signingIn) SignInScreen(
        onDone = { ok ->
            signingIn = false
            signedIn = YouTubeAccount.isSignedIn(context)
            if (ok) message = "Signed in. Downloads use it only when YouTube asks to confirm you're not a bot."
        },
        onFailed = { signingIn = false; message = it },
    )
    if (confirmOut) AlertDialog(
        onDismissRequest = { confirmOut = false },
        title = { Text("Sign out of YouTube?") },
        text = { Text("The app forgets the sign-in. If YouTube asks to confirm you're not a bot again, downloads will fail until you sign in again.") },
        confirmButton = { TextButton(onClick = { YouTubeAccount.signOut(context); signedIn = false; confirmOut = false }) { Text("Sign out") } },
        dismissButton = { TextButton(onClick = { confirmOut = false }) { Text("Cancel") } },
    )
    message?.let { m ->
        AlertDialog(
            onDismissRequest = { message = null },
            text = { Text(m) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } },
        )
    }
}

/** Google's normal sign-in page; when YouTube shows you signed in, the sign-in is kept for the engine. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SignInScreen(onDone: (Boolean) -> Unit, onFailed: (String) -> Unit) {
    val context = LocalContext.current
    Dialog(onDismissRequest = { onDone(false) }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onDone(false) }) { Icon(Icons.Rounded.Close, "Close") }
                Column(Modifier.weight(1f)) {
                    Text("Sign in to YouTube", style = MaterialTheme.typography.titleMedium)
                    Text("Use a spare Google account if you can", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            android.webkit.CookieManager.getInstance().setAcceptCookie(true)
                            android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView, url: String) {
                                    val host = android.net.Uri.parse(url).host.orEmpty()
                                    if ((host == "youtube.com" || host.endsWith(".youtube.com")) && YouTubeAccount.webViewSignedIn()) {
                                        if (YouTubeAccount.saveFromWebView(context)) onDone(true)
                                        else onFailed("Couldn't keep the sign-in. Try \"Or import a cookies file\" instead.")
                                    }
                                }
                            }
                            loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=" +
                                android.net.Uri.encode("https://www.youtube.com/"))
                        }
                    },
                )
            }
        }
    }
}
