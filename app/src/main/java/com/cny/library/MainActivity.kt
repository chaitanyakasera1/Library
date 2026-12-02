package com.cny.library

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import com.cny.library.navigation.LibraryNavHost
import com.cny.library.ui.theme.LibraryTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    /** PDFs handed to us by another app (share / open with) that haven't been imported yet. */
    private val incomingPdfs = MutableStateFlow<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // On recreation the intent is the same one we already handled, so don't import twice.
        if (savedInstanceState == null) incomingPdfs.value = intent.pdfUris()
        val container = (application as LibraryApp).container
        setContent {
            LibraryTheme {
                LibraryNavHost(
                    container = container,
                    incomingPdfs = incomingPdfs,
                    onIncomingPdfsHandled = { incomingPdfs.value = emptyList() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val uris = intent.pdfUris()
        if (uris.isNotEmpty()) incomingPdfs.value = uris
    }
}

/** The PDF content URIs carried by a VIEW / SEND / SEND_MULTIPLE intent, if any. */
private fun Intent.pdfUris(): List<Uri> {
    val uris = when (action) {
        Intent.ACTION_VIEW -> listOfNotNull(data)
        Intent.ACTION_SEND ->
            listOfNotNull(IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(this, Intent.EXTRA_STREAM, Uri::class.java)
                .orEmpty()
        else -> return emptyList()
    }.ifEmpty {
        // Some senders only put the URIs in ClipData.
        val clip = clipData ?: return@ifEmpty emptyList()
        (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
    }
    return uris.filter { it.scheme == "content" }.distinct()
}
