package com.leonardo.micloset

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var callback: ValueCallback<Array<Uri>>? = null
    private var fotoUri: Uri? = null
    private val resultados = ConcurrentHashMap<String, String>()

    private val segmentador by lazy {
        SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
        )
    }

    private val camara = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = fotoUri
        callback?.onReceiveValue(if (ok && u != null) arrayOf(u) else null)
        callback = null
    }

    private val galeria = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        var uris: Array<Uri>? = null
        if (r.resultCode == RESULT_OK && data != null) {
            val clip = data.clipData
            uris = if (clip != null && clip.itemCount > 0) Array(clip.itemCount) { clip.getItemAt(it).uri }
            else data.data?.let { arrayOf(it) }
        }
        callback?.onReceiveValue(uris)
        callback = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.addJavascriptInterface(Puente(), "Android")
        web.webViewClient = object : WebViewClient() {
            @Deprecated("compat")
            override fun shouldOverrideUrlLoading(v: WebView, url: String): Boolean {
                if (url.startsWith("file:")) return false
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                callback?.onReceiveValue(null)
                callback = cb
                return try {
                    if (p.isCaptureEnabled) abrirCamara() else {
                        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                        }
                        galeria.launch(Intent.createChooser(i, "Elige fotos"))
                    }
                    true
                } catch (e: Exception) {
                    callback = null
                    false
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })
        web.loadUrl("file:///android_asset/index.html")
    }

    private fun abrirCamara() {
        val dir = File(cacheDir, "fotos").apply { mkdirs() }
        val f = File(dir, "prenda_${System.currentTimeMillis()}.jpg")
        val u = FileProvider.getUriForFile(this, "$packageName.fotos", f)
        fotoUri = u
        camara.launch(u)
    }

    private fun avisar(id: String, ok: Boolean) {
        web.post { web.evaluateJavascript("window.__fondo&&window.__fondo('$id',$ok)", null) }
    }

    /** Recorta los bordes transparentes dejando un pequeño margen. */
    private fun recortar(b: Bitmap): Bitmap? {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        var l = w; var t = h; var r = -1; var bo = -1
        for (y in 0 until h) {
            val fila = y * w
            for (x in 0 until w) {
                if ((px[fila + x] ushr 24) > 24) {
                    if (x < l) l = x
                    if (x > r) r = x
                    if (y < t) t = y
                    if (y > bo) bo = y
                }
            }
        }
        if (r < 0 || (r - l) < 10 || (bo - t) < 10) return null
        val m = (maxOf(r - l, bo - t) * 0.03).toInt()
        l = maxOf(0, l - m); t = maxOf(0, t - m)
        r = minOf(w - 1, r + m); bo = minOf(h - 1, bo + m)
        return Bitmap.createBitmap(b, l, t, r - l + 1, bo - t + 1)
    }

    private fun compartirBytes(bytes: ByteArray, nombre: String) {
        val dir = File(cacheDir, "compartir").apply { mkdirs() }
        val f = File(dir, "$nombre.jpg")
        f.writeBytes(bytes)
        val u = FileProvider.getUriForFile(this, "$packageName.fotos", f)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, u)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runOnUiThread { startActivity(Intent.createChooser(i, "Compartir conjunto")) }
    }

    inner class Puente {
        @JavascriptInterface
        fun quitarFondo(id: String, b64: String) {
            try {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp == null) {
                    resultados[id] = "No se pudo leer la foto"; avisar(id, false); return
                }
                segmentador.process(InputImage.fromBitmap(bmp, 0))
                    .addOnSuccessListener { res ->
                        Thread {
                            try {
                                val fg = res.foregroundBitmap
                                val rec = if (fg != null) recortar(fg) else null
                                if (rec == null) {
                                    resultados[id] = "No encontré la prenda en la foto. Prueba con un fondo liso."
                                    avisar(id, false)
                                } else {
                                    val out = ByteArrayOutputStream()
                                    rec.compress(Bitmap.CompressFormat.PNG, 100, out)
                                    resultados[id] = "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                                    avisar(id, true)
                                }
                            } catch (e: Exception) {
                                resultados[id] = "Error al recortar: ${e.message}"; avisar(id, false)
                            }
                        }.start()
                    }
                    .addOnFailureListener { e ->
                        resultados[id] = "No se pudo quitar el fondo (${e.message}). Si es la primera vez, espera un minuto a que se descargue el modelo e intenta de nuevo."
                        avisar(id, false)
                    }
            } catch (e: Exception) {
                resultados[id] = "Error: ${e.message}"; avisar(id, false)
            }
        }

        @JavascriptInterface
        fun tomarResultado(id: String): String = resultados.remove(id) ?: ""

        @JavascriptInterface
        fun guardarImagen(b64: String, nombre: String): String {
            return try {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                if (Build.VERSION.SDK_INT < 29) {
                    compartirBytes(bytes, nombre); return "compartir"
                }
                val v = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "${nombre}_${System.currentTimeMillis()}.jpg")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/MiCloset")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return "error"
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return "error"
                "ok"
            } catch (e: Exception) {
                "error"
            }
        }

        @JavascriptInterface
        fun compartir(b64: String, nombre: String) {
            try {
                compartirBytes(Base64.decode(b64, Base64.DEFAULT), nombre)
            } catch (_: Exception) { }
        }
    }
}
