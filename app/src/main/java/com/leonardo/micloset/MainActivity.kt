package com.leonardo.micloset

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var callback: ValueCallback<Array<Uri>>? = null
    private var fotoUri: Uri? = null

    // Cámara: guarda la foto en la caché y la entrega al <input type="file">
    private val camara = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = fotoUri
        callback?.onReceiveValue(if (ok && u != null) arrayOf(u) else null)
        callback = null
    }

    // Galería (permite varias fotos)
    private val galeria = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        callback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data)
            ?: r.data?.clipData?.let { c -> Array(c.itemCount) { c.getItemAt(it).uri } })
        callback = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, url: String): Boolean {
                if (url.startsWith("file:")) return false
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))); return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                callback?.onReceiveValue(null)
                callback = cb
                return try {
                    if (p.isCaptureEnabled) abrirCamara() else {
                        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE)
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                        }
                        galeria.launch(Intent.createChooser(i, "Elige fotos"))
                    }
                    true
                } catch (e: Exception) { callback = null; false }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else finish() }
        })
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("file:///android_asset/index.html")
    }

    private fun abrirCamara() {
        val dir = File(cacheDir, "fotos").apply { mkdirs() }
        val f = File(dir, "prenda_${System.currentTimeMillis()}.jpg")
        fotoUri = FileProvider.getUriForFile(this, "$packageName.fotos", f)
        camara.launch(fotoUri!!)
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); web.saveState(out) }
}
