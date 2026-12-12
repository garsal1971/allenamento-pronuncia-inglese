package com.salvatore.pronunciainglese;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Allenamento Pronuncia Inglese — native Android wrapper.
 *
 * Loads the self-contained web app from assets/index.html in a WebView and
 * bridges the two Web Speech APIs, which Android's System WebView does not
 * provide on its own (Chromium disables speech synthesis in WebView, and
 * speech recognition needs the host app to grant the microphone):
 *
 *  - window.speechSynthesis / SpeechSynthesisUtterance are replaced by a
 *    polyfill (injected into index.html) backed by Android TextToSpeech.
 *  - window.SpeechRecognition / webkitSpeechRecognition are replaced by a
 *    polyfill backed by Android SpeechRecognizer.
 *  - The microphone permission is requested at runtime and granted to the
 *    WebView through WebChromeClient.onPermissionRequest.
 *
 * The polyfill only activates when window.AndroidSpeech exists, so opening
 * the same index.html in a desktop/mobile browser keeps the original
 * Web Speech behaviour untouched.
 */
public class MainActivity extends Activity {

    private static final int REQ_RECORD_AUDIO = 1001;

    private WebView webView;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private String pendingTtsText;
    private String pendingTtsLang;
    private float pendingTtsRate = 1f;
    private int pendingTtsId = -1;

    private SpeechRecognizer recognizer;
    private int currentRecId = -1;
    private boolean recFinalDelivered = false;

    private PermissionRequest pendingPermissionRequest;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        setContentView(webView);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);

        webView.addJavascriptInterface(new SpeechBridge(), "AndroidSpeech");

        webView.setWebViewClient(new WebViewClient());

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                String[] resources = request.getResources();
                boolean wantsMic = false;
                for (String r : resources) {
                    if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) {
                        wantsMic = true;
                    }
                }
                if (!wantsMic) {
                    request.deny();
                    return;
                }
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) {
                    request.grant(resources);
                } else {
                    pendingPermissionRequest = request;
                    requestPermissions(
                            new String[]{Manifest.permission.RECORD_AUDIO},
                            REQ_RECORD_AUDIO);
                }
            }
        });

        initTts();

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    REQ_RECORD_AUDIO);
        }

        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            boolean granted = grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (!granted) {
                Toast.makeText(this,
                        "Senza il permesso del microfono non posso ascoltare la tua pronuncia.",
                        Toast.LENGTH_LONG).show();
            }
            if (pendingPermissionRequest != null) {
                if (granted) {
                    pendingPermissionRequest.grant(
                            pendingPermissionRequest.getResources());
                } else {
                    pendingPermissionRequest.deny();
                }
                pendingPermissionRequest = null;
            }
        }
    }

    // ------------------------------------------------------------------ TTS

    private void initTts() {
        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) {
                ttsReady = false;
                return;
            }
            ttsReady = true;
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override
                public void onStart(String utteranceId) {
                }

                @Override
                public void onDone(String utteranceId) {
                    runJs("window.__ttsDone(" + utteranceId + ")");
                }

                @Override
                public void onError(String utteranceId) {
                    runJs("window.__ttsError(" + utteranceId + ")");
                }
            });
            if (pendingTtsId >= 0) {
                String text = pendingTtsText;
                String lang = pendingTtsLang;
                float rate = pendingTtsRate;
                int id = pendingTtsId;
                pendingTtsId = -1;
                speakNow(text, lang, rate, id);
            }
        });
    }

    private void speakNow(String text, String lang, float rate, int id) {
        if (tts == null || !ttsReady) {
            pendingTtsText = text;
            pendingTtsLang = lang;
            pendingTtsRate = rate;
            pendingTtsId = id;
            return;
        }
        Locale locale = Locale.US;
        if (lang != null && !lang.isEmpty()) {
            try {
                locale = Locale.forLanguageTag(lang.replace('_', '-'));
            } catch (Exception ignored) {
            }
        }
        int res = tts.setLanguage(locale);
        if (res == TextToSpeech.LANG_MISSING_DATA
                || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.US);
        }
        tts.setSpeechRate(rate > 0 ? rate : 1f);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, String.valueOf(id));
    }

    // ------------------------------------------------------- Speech recognition

    private SpeechRecognizer getRecognizer() {
        if (recognizer == null) {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                return null;
            }
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float rmsdB) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                    if (!recFinalDelivered) {
                        runJs("window.__recEnd(" + currentRecId + ")");
                    }
                }

                @Override
                public void onError(int error) {
                    String err;
                    switch (error) {
                        case SpeechRecognizer.ERROR_NO_MATCH:
                            err = "no-speech";
                            break;
                        case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                            err = "not-allowed";
                            break;
                        case SpeechRecognizer.ERROR_NETWORK:
                        case SpeechRecognizer.ERROR_SERVER:
                            err = "service-not-allowed";
                            break;
                        case SpeechRecognizer.ERROR_CLIENT:
                            err = "aborted";
                            break;
                        case SpeechRecognizer.ERROR_AUDIO:
                            err = "audio-capture";
                            break;
                        case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                            err = "busy";
                            break;
                        default:
                            err = "unknown";
                            break;
                    }
                    runJs("window.__recError(" + currentRecId
                            + ", " + quote(err) + ")");
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> list = results.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION);
                    recFinalDelivered = true;
                    runJs("window.__recFinal(" + currentRecId
                            + ", " + toJsonArray(list) + ")");
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    ArrayList<String> list = partialResults.getStringArrayList(
                            SpeechRecognizer.RESULTS_RECOGNITION);
                    runJs("window.__recPartial(" + currentRecId
                            + ", " + toJsonArray(list) + ")");
                }

                @Override
                public void onEvent(int eventType, Bundle params) {
                }
            });
        }
        return recognizer;
    }

    private static String toJsonArray(ArrayList<String> list) {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (String s : list) {
                arr.put(s);
            }
        }
        return arr.toString();
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private void runJs(final String script) {
        runOnUiThread(() -> {
            if (webView != null) {
                webView.evaluateJavascript(script, null);
            }
        });
    }

    // ------------------------------------------------------------- JS bridge

    private class SpeechBridge {

        @JavascriptInterface
        public void ttsSpeak(String text, String lang, float rate, int id) {
            runOnUiThread(() -> speakNow(text, lang, rate, id));
        }

        @JavascriptInterface
        public void ttsStop() {
            runOnUiThread(() -> {
                if (tts != null) {
                    tts.stop();
                }
            });
        }

        @JavascriptInterface
        public void recStart(String lang, int id) {
            runOnUiThread(() -> {
                SpeechRecognizer r = getRecognizer();
                if (r == null) {
                    runJs("window.__recError(" + id + ", \"service-not-allowed\")");
                    return;
                }
                currentRecId = id;
                recFinalDelivered = false;
                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,
                        (lang == null || lang.isEmpty()) ? "en-US" : lang);
                intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
                r.startListening(intent);
            });
        }

        @JavascriptInterface
        public void recStop() {
            runOnUiThread(() -> {
                if (recognizer != null) {
                    recognizer.stopListening();
                }
            });
        }

        @JavascriptInterface
        public void recAbort() {
            runOnUiThread(() -> {
                if (recognizer != null) {
                    recognizer.cancel();
                }
            });
        }
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (recognizer != null) {
            recognizer.destroy();
        }
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }
}
