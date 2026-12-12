package com.mashhad.studio;

import android.Manifest;
import android.app.Activity;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.speech.tts.UtteranceProgressListener;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Locale;

public class MainActivity extends Activity {

    private WebView web;
    private AssetServer server;
    private ValueCallback<Uri[]> filePathCallback;
    private PermissionRequest pendingAudioRequest;
    private static final int REQ_FILE = 1001;
    private static final int REQ_MIC = 2002;

    private TextToSpeech tts;
    private volatile boolean ttsReady = false;
    private final HashMap<String, File> ttsFiles = new HashMap<String, File>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportZoom(false);
        s.setLoadWithOverviewMode(false);
        s.setUseWideViewPort(true);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);

        FrameLayout root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        web.addJavascriptInterface(new Bridge(), "AndroidApp");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                Uri u = req.getUrl();
                String scheme = u.getScheme() == null ? "" : u.getScheme();
                String host = u.getHost() == null ? "" : u.getHost();
                boolean local = host.equals("127.0.0.1") || host.equals("localhost") || scheme.equals("file");
                if (!local) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                    return true;
                }
                return false;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(Intent.createChooser(i, "اختر ملفًا"), REQ_FILE);
                } catch (Exception e) {
                    filePathCallback = null;
                    toast("تعذّر فتح مستكشف الملفات");
                    return false;
                }
                return true;
            }

            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        boolean wantsAudio = false;
                        for (String r : request.getResources()) {
                            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) wantsAudio = true;
                        }
                        if (!wantsAudio) { request.deny(); return; }
                        boolean granted = Build.VERSION.SDK_INT < 23
                                || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
                        if (granted) {
                            request.grant(new String[]{ PermissionRequest.RESOURCE_AUDIO_CAPTURE });
                        } else {
                            pendingAudioRequest = request;
                            requestPermissions(new String[]{ Manifest.permission.RECORD_AUDIO }, REQ_MIC);
                        }
                    }
                });
            }

            @Override
            public boolean onJsAlert(WebView v, String url, String message, final android.webkit.JsResult result) {
                toast(message);
                result.confirm();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView v, String url, String message, final android.webkit.JsResult result) {
                new android.app.AlertDialog.Builder(MainActivity.this)
                        .setMessage(message)
                        .setPositiveButton("نعم", new android.content.DialogInterface.OnClickListener() {
                            public void onClick(android.content.DialogInterface d, int w) { result.confirm(); }
                        })
                        .setNegativeButton("إلغاء", new android.content.DialogInterface.OnClickListener() {
                            public void onClick(android.content.DialogInterface d, int w) { result.cancel(); }
                        })
                        .setCancelable(false)
                        .show();
                return true;
            }
        });

        initTts();

        String startUrl = "file:///android_asset/index.html";
        server = new AssetServer(getAssets());
        if (server.start()) startUrl = "http://127.0.0.1:" + server.port + "/index.html";
        web.loadUrl(startUrl);
    }

    /* ---------------- محرّك النطق داخل الجهاز ---------------- */

    private void initTts() {
        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                if (status != TextToSpeech.SUCCESS) return;
                ttsReady = true;
                try { tts.setLanguage(new Locale("ar")); } catch (Exception ignored) { }
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) { }

                    @Override
                    public void onDone(String utteranceId) { deliverTts(utteranceId); }

                    @Override
                    public void onError(String utteranceId) { deliverTtsError(utteranceId); }

                    @Override
                    public void onError(String utteranceId, int errorCode) { deliverTtsError(utteranceId); }
                });
            }
        });
    }

    private void applyVoice(String voiceName, float pitch, float rate) {
        if (tts == null) return;
        try {
            tts.setPitch(pitch <= 0f ? 1f : pitch);
            tts.setSpeechRate(rate <= 0f ? 1f : rate);
        } catch (Exception ignored) { }
        if (voiceName == null || voiceName.length() == 0) return;
        try {
            for (Voice v : tts.getVoices()) {
                if (v.getName().equals(voiceName)) { tts.setVoice(v); break; }
            }
        } catch (Exception ignored) { }
    }

    private void deliverTts(String id) {
        final File f = ttsFiles.remove(id);
        if (f == null || !f.exists()) { deliverTtsError(id); return; }
        try {
            byte[] data = readAll(f);
            f.delete();
            final String b64 = Base64.encodeToString(data, Base64.NO_WRAP);
            final String js = "window.__ttsResult && window.__ttsResult(" + JSONObject.quote(id) + "," + JSONObject.quote(b64) + ");";
            runOnUiThread(new Runnable() {
                public void run() { web.evaluateJavascript(js, null); }
            });
        } catch (Exception e) {
            deliverTtsError(id);
        }
    }

    private void deliverTtsError(final String id) {
        ttsFiles.remove(id);
        final String js = "window.__ttsResult && window.__ttsResult(" + JSONObject.quote(id) + ",\"\");";
        runOnUiThread(new Runnable() {
            public void run() { web.evaluateJavascript(js, null); }
        });
    }

    private String clampText(String text) {
        try {
            int max = TextToSpeech.getMaxSpeechInputLength();
            if (text != null && text.length() > max) return text.substring(0, max);
        } catch (Exception ignored) { }
        return text;
    }

    private static byte[] readAll(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toByteArray();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            Uri[] out = null;
            if (res == RESULT_OK && data != null && data.getData() != null) {
                out = new Uri[]{ data.getData() };
            }
            if (filePathCallback != null) {
                filePathCallback.onReceiveValue(out);
                filePathCallback = null;
            }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        if (req == REQ_MIC && pendingAudioRequest != null) {
            boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) pendingAudioRequest.grant(new String[]{ PermissionRequest.RESOURCE_AUDIO_CAPTURE });
            else { pendingAudioRequest.deny(); toast("لم يُسمح باستخدام الميكروفون"); }
            pendingAudioRequest = null;
            return;
        }
        super.onRequestPermissionsResult(req, perms, results);
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { } }
        if (server != null) server.stop();
        if (web != null) web.destroy();
        super.onDestroy();
    }

    private void toast(final String m) {
        runOnUiThread(new Runnable() {
            public void run() { Toast.makeText(MainActivity.this, m, Toast.LENGTH_SHORT).show(); }
        });
    }

    private String mimeOf(String name) {
        String n = name.toLowerCase();
        if (n.endsWith(".webm")) return "video/webm";
        if (n.endsWith(".json")) return "application/json";
        if (n.endsWith(".srt")) return "application/x-subrip";
        if (n.endsWith(".vtt")) return "text/vtt";
        if (n.endsWith(".txt")) return "text/plain";
        if (n.endsWith(".wav")) return "audio/wav";
        return "application/octet-stream";
    }

    /** الجسر بين الصفحة وأندرويد: النطق، توليد ملفات WAV، وحفظ الملفات. */
    private class Bridge {

        @JavascriptInterface
        public String ttsVoices() {
            JSONArray arr = new JSONArray();
            if (tts != null) {
                try {
                    for (Voice v : tts.getVoices()) {
                        JSONObject o = new JSONObject();
                        o.put("name", v.getName());
                        o.put("locale", v.getLocale() == null ? "" : v.getLocale().toString());
                        arr.put(o);
                    }
                } catch (Exception ignored) { }
            }
            return arr.toString();
        }

        @JavascriptInterface
        public boolean ttsReady() {
            return ttsReady;
        }

        @JavascriptInterface
        public void ttsSpeak(String text, String voiceName, float pitch, float rate) {
            if (tts == null) return;
            text = clampText(text);
            applyVoice(voiceName, pitch, rate);
            try {
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "spk_" + System.currentTimeMillis());
            } catch (Exception e) {
                toast("تعذّر النطق: " + e.getMessage());
            }
        }

        @JavascriptInterface
        public void ttsStop() {
            if (tts != null) { try { tts.stop(); } catch (Exception ignored) { } }
        }

        @JavascriptInterface
        public void ttsSynthesize(String id, String text, String voiceName, float pitch, float rate) {
            if (tts == null) { deliverTtsError(id); return; }
            text = clampText(text);
            try {
                File f = new File(getCacheDir(), "tts_" + id.replaceAll("[^A-Za-z0-9_]", "_") + ".wav");
                ttsFiles.put(id, f);
                applyVoice(voiceName, pitch, rate);
                int r = tts.synthesizeToFile(text, new Bundle(), f, id);
                if (r != TextToSpeech.SUCCESS) deliverTtsError(id);
            } catch (Exception e) {
                deliverTtsError(id);
            }
        }

        @JavascriptInterface
        public String saveFile(String name, String base64) {
            String safe = name == null || name.length() == 0 ? "mashhad-file" : name.replaceAll("[\\\\/:*?\"<>|]", "_");
            try {
                byte[] data = Base64.decode(base64, Base64.DEFAULT);
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues cv = new ContentValues();
                    cv.put(MediaStore.MediaColumns.DISPLAY_NAME, safe);
                    cv.put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(safe));
                    cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                    Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                    if (uri != null) {
                        OutputStream os = getContentResolver().openOutputStream(uri);
                        os.write(data);
                        os.close();
                        toast("تم الحفظ في التنزيلات: " + safe);
                        return "ok";
                    }
                }
                File dir = new File(getExternalFilesDir(null), "downloads");
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, safe);
                FileOutputStream fos = new FileOutputStream(f);
                fos.write(data);
                fos.close();
                toast("تم الحفظ: " + f.getAbsolutePath());
                return "ok";
            } catch (Exception e) {
                toast("تعذّر الحفظ: " + e.getMessage());
                return "error: " + e.getMessage();
            }
        }
    }
}
