package com.abdilrhnanmostafa.rafiqai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var pendingWebPermission: PermissionRequest? = null
    private var speech: SpeechRecognizer? = null
    private val micRequest = 4102

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.settings.allowFileAccess = false
        web.addJavascriptInterface(AndroidSpeechBridge(), "RafiqAndroidSpeech")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                return if (uri.host == "abdilrhnanmostafa.github.io") false else {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    true
                }
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                installSpeechAdapter()
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                val trusted = request.origin.host == "abdilrhnanmostafa.github.io"
                if (trusted && request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                    if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) {
                        request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                    } else {
                        pendingWebPermission = request
                        ActivityCompat.requestPermissions(this@MainActivity,
                            arrayOf(Manifest.permission.RECORD_AUDIO), micRequest)
                    }
                } else request.deny()
            }
        }
        web.loadUrl("https://abdilrhnanmostafa.github.io/-tv/")
    }

    private fun installSpeechAdapter() {
        val js = """
          (function(){
            if (!window.RafiqAndroidSpeech || window.__rafiqSpeechInstalled) return;
            window.__rafiqSpeechInstalled = true;
            window.SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition || function(){
              this.lang='ar-EG'; this.continuous=false; this.interimResults=false;
              this.onresult=null; this.onerror=null; this.onend=null;
              this.start=()=>window.RafiqAndroidSpeech.start(this.lang);
              this.stop=()=>window.RafiqAndroidSpeech.stop();
              this.abort=()=>window.RafiqAndroidSpeech.stop();
              window.__rafiqRecognition=this;
            };
            window.webkitSpeechRecognition = window.SpeechRecognition;
            window.__rafiqSpeechResult = function(text){
              var r=window.__rafiqRecognition; if(!r) return;
              if(r.onresult) r.onresult({results:[[{transcript:text,confidence:0.95}]],resultIndex:0});
              if(r.onend) r.onend();
            };
            window.__rafiqSpeechError = function(code){
              var r=window.__rafiqRecognition; if(r && r.onerror) r.onerror({error:code});
              if(r && r.onend) r.onend();
            };
          })();
        """
        web.evaluateJavascript(js, null)
    }

    inner class AndroidSpeechBridge {
        @JavascriptInterface fun start(language: String?) {
            runOnUiThread {
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this@MainActivity,
                        arrayOf(Manifest.permission.RECORD_AUDIO), micRequest)
                    return@runOnUiThread
                }
                if (!SpeechRecognizer.isRecognitionAvailable(this@MainActivity)) {
                    web.evaluateJavascript("window.__rafiqSpeechError && window.__rafiqSpeechError('not-available')", null)
                    return@runOnUiThread
                }
                speech?.destroy()
                speech = SpeechRecognizer.createSpeechRecognizer(this@MainActivity)
                speech?.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) {
                        web.evaluateJavascript("window.__rafiqSpeechError && window.__rafiqSpeechError('no-speech')", null)
                    }
                    override fun onResults(results: Bundle?) {
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                        val safe = org.json.JSONObject.quote(spoken)
                        web.evaluateJavascript("window.__rafiqSpeechResult && window.__rafiqSpeechResult($safe)", null)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language ?: "ar-EG")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language ?: "ar-EG")
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                speech?.startListening(intent)
            }
        }
        @JavascriptInterface fun stop() { runOnUiThread { speech?.stopListening() } }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == micRequest) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            pendingWebPermission?.let {
                if (granted) it.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) else it.deny()
            }
            pendingWebPermission = null
        }
    }
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }
    override fun onDestroy() {
        speech?.destroy()
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }
}
