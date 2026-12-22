package sk.vasek.vaskovhlas;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import kotlin.jvm.functions.Function1;

/**
 * Offline neural Slovak AI voice (Piper "lili" medium, CC0 dataset) running
 * entirely inside the app via sherpa-onnx. No Google TTS, no internet,
 * no account, always free.
 *
 * The model (~61 MB) and espeak-ng phonemizer data are bundled in assets
 * and extracted once to internal storage. Synthesis is chunked by sentence
 * and streamed to the caller; short repeated TalkBack phrases are cached
 * in memory only (never stored).
 */
public final class AiVoiceSynthesizer {
    private static final String TAG = "AiVoiceSynthesizer";
    public static final int SAMPLE_RATE = 22050;
    private static final String MODEL_ASSET_DIR = "model";
    private static final String MODEL_FILE = "sk_SK-lili-medium.onnx";
    private static final int MODEL_VERSION = 2;

    /** Receives PCM16 chunks. Return false to stop synthesis. */
    public interface AudioSink {
        boolean onAudio(short[] pcm);
    }

    private final Context context;
    private OfflineTts tts;
    private volatile boolean ready;
    private volatile boolean failed;
    private volatile String errorSk = "";
    private volatile boolean stopRequested;

    // In-memory phrase cache (bounded, never persisted).
    private final Map<String, short[]> cache =
            new LinkedHashMap<String, short[]>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, short[]> e) {
                    return size() > 300;
                }
            };

    private static AiVoiceSynthesizer instance;

    /** Shared instance so service + settings screen load the model once. */
    public static synchronized AiVoiceSynthesizer getInstance(Context context) {
        if (instance == null) instance = new AiVoiceSynthesizer(context);
        return instance;
    }

    public AiVoiceSynthesizer(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean isReady() { return ready; }
    public boolean isFailed() { return failed; }
    public String errorSk() { return errorSk; }

    /** Loads the model in the background (warm-up) if not loaded yet. */
    public synchronized void warmUpAsync() {
        if (ready) return;
        failed = false; // stiahnutie modelu sa smie skúsiť znova
        new Thread(new Runnable() {
            @Override public void run() { ensureLoaded(); }
        }, "vaskov-hlas-warmup").start();
    }

    public void stop() { stopRequested = true; }

    public synchronized void shutdown() {
        if (tts != null) {
            try { tts.free(); } catch (Throwable ignored) {}
            tts = null;
        }
        ready = false;
        synchronized (cache) { cache.clear(); }
    }

    private synchronized boolean ensureLoaded() {
        if (ready) return true;
        if (failed) return false;
        try {
            File dir = extractModel();
            OfflineTtsConfig config = new OfflineTtsConfig();
            config.model.vits.model = new File(dir, MODEL_FILE).getAbsolutePath();
            config.model.vits.tokens = new File(dir, "tokens.txt").getAbsolutePath();
            config.model.vits.dataDir =
                    new File(dir, "espeak-ng-data").getAbsolutePath();
            config.model.vits.noiseScale = 0.667f;
            config.model.vits.noiseScaleW = 0.8f;
            config.model.vits.lengthScale = 1.0f;
            int cores = Runtime.getRuntime().availableProcessors();
            config.model.numThreads = Math.max(2, Math.min(4, cores));
            config.model.debug = false;
            config.model.provider = "cpu";
            config.maxNumSentences = 1;
            config.silenceScale = 0.1f;
            tts = new OfflineTts(null, config);
            int sr = tts.sampleRate();
            Log.i(TAG, "AI voice loaded, sampleRate=" + sr
                    + " speakers=" + tts.numSpeakers()
                    + " threads=" + config.model.numThreads);
            ready = true;
            return true;
        } catch (Throwable e) {
            Log.e(TAG, "Failed to load AI voice", e);
            failed = true;
            errorSk = "AI hlas sa nepodarilo načítať. "
                    + "Skús aplikáciu preinštalovať.";
            return false;
        }
    }

    /** True when the voice model is already downloaded on this phone. */
    public boolean isModelDownloaded() {
        File model = new File(new File(context.getFilesDir(),
                "ai-hlas-v" + MODEL_VERSION), MODEL_FILE);
        return model.exists() && model.length() > 50_000_000L;
    }

    // Model (~63 MB) nie je v APK, aby bola appka malá na stiahnutie.
    // Stiahne sa raz pri prvom použití Vaškovho hlasu (Piper lili, CC0).
    private static final String[] MODEL_URLS = {
        "https://huggingface.co/csukuangfj/vits-piper-sk_SK-lili-medium"
                + "/resolve/main/sk_SK-lili-medium.onnx",
        "https://huggingface.co/rhasspy/piper-voices/resolve/main"
                + "/sk/sk_SK/lili/medium/sk_SK-lili-medium.onnx"
    };

    private void downloadModel(File model) throws Exception {
        File part = new File(model.getParentFile(), MODEL_FILE + ".part");
        Exception last = null;
        for (String url : MODEL_URLS) {
            try {
                String current = url;
                for (int hop = 0; hop < 6; hop++) {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                            new java.net.URL(current).openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(60000);
                    c.setRequestProperty("User-Agent", "VaskovaCitacka/4.0");
                    int code = c.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String loc = c.getHeaderField("Location");
                        c.disconnect();
                        if (loc == null) throw new java.io.IOException("redirect");
                        current = new java.net.URL(new java.net.URL(current), loc)
                                .toString();
                        continue;
                    }
                    if (code != 200) {
                        c.disconnect();
                        throw new java.io.IOException("HTTP " + code);
                    }
                    try (InputStream in = c.getInputStream();
                         OutputStream out = new FileOutputStream(part)) {
                        byte[] buf = new byte[1 << 16];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    c.disconnect();
                    if (part.length() < 50_000_000L) {
                        throw new java.io.IOException("model too small");
                    }
                    if (model.exists()) model.delete();
                    if (!part.renameTo(model)) {
                        throw new java.io.IOException("rename failed");
                    }
                    Log.i(TAG, "AI voice model downloaded: " + model.length());
                    return;
                }
                throw new java.io.IOException("too many redirects");
            } catch (Exception e) {
                last = e;
                Log.w(TAG, "Model download failed from " + url, e);
                if (part.exists()) part.delete();
            }
        }
        throw last != null ? last : new java.io.IOException("download failed");
    }

    /** Extracts small bundled assets; downloads the model once if needed. */
    private File extractModel() throws Exception {
        File base = new File(context.getFilesDir(), "ai-hlas-v" + MODEL_VERSION);
        File marker = new File(base, ".hotovo");
        File model = new File(base, MODEL_FILE);
        if (marker.exists() && model.exists() && model.length() > 50_000_000L) {
            return base;
        }
        base.mkdirs();
        AssetManager assets = context.getAssets();
        copyAssetTree(assets, MODEL_ASSET_DIR, base);
        if (!model.exists() || model.length() < 50_000_000L) {
            downloadModel(model);
        }
        if (!model.exists() || model.length() < 50_000_000L) {
            throw new IllegalStateException("Model file missing after download");
        }
        try (OutputStream os = new FileOutputStream(marker)) {
            os.write(MODEL_VERSION);
        }
        return base;
    }

    private void copyAssetTree(AssetManager assets, String assetPath, File outDir)
            throws Exception {
        String[] children = assets.list(assetPath);
        if (children == null || children.length == 0) {
            // file
            File parent = outDir.getParentFile();
            if (parent != null) parent.mkdirs();
            try (InputStream in = assets.open(assetPath);
                 OutputStream out = new FileOutputStream(outDir)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            return;
        }
        outDir.mkdirs();
        for (String child : children) {
            copyAssetTree(assets, assetPath + "/" + child, new File(outDir, child));
        }
    }

    /**
     * Synthesizes text and streams PCM16 chunks to the sink.
     *
     * @param text     raw text (emoji stripped, symbols expanded here)
     * @param rate     speech rate multiplier (1.0 = normal)
     * @param pitch    pitch multiplier from TalkBack (1.0 = normal)
     * @param settings user voice settings
     * @return true if audio was produced
     */
    public boolean synthesize(String text, float rate, float pitch,
                              HlasSettings settings, AudioSink sink) {
        stopRequested = false;
        String prepared = TextCleaner.prepare(text);
        if (prepared.isEmpty()) return true;
        if (!ensureLoaded()) return false;

        float speed = clamp(rate, 0.4f, 3.0f);
        VoicePreset preset = settings.preset();
        double pitchFactor = preset.pitchFactor * settings.voicePitchFactor()
                * settings.userPitch * pitch;
        boolean naturalPitch = Math.abs(pitchFactor - 1.0) <= 0.01;

        String cacheKey = null;
        if (prepared.length() <= 90) {
            cacheKey = TextCleaner.cacheKey(prepared, speed, pitch,
                    preset.id + "-" + settings.voiceId, settings.userPitch,
                    settings.warmOffsetDb, settings.clarityOffsetDb);
            short[] cached;
            synchronized (cache) { cached = cache.get(cacheKey); }
            if (cached != null && cached.length > 0) {
                return sink.onAudio(cached.clone());
            }
        }

        List<String> chunks = TextCleaner.splitSentences(prepared);
        final java.io.ByteArrayOutputStream collected =
                cacheKey != null ? new java.io.ByteArrayOutputStream() : null;
        boolean produced = false;

        for (String chunk : chunks) {
            if (stopRequested) break;
            if (naturalPitch) {
                produced |= synthesizeChunkStreaming(chunk, speed, settings,
                        sink, collected);
            } else {
                produced |= synthesizeChunkTransformed(chunk, speed, pitch,
                        settings, sink, collected);
            }
            if (stopRequested) break;
        }

        if (cacheKey != null && collected != null && collected.size() > 0
                && !stopRequested) {
            byte[] bytes = collected.toByteArray();
            short[] pcm = new short[bytes.length / 2];
            for (int i = 0; i < pcm.length; i++) {
                pcm[i] = (short) ((bytes[i * 2] & 0xFF)
                        | ((bytes[i * 2 + 1] & 0xFF) << 8));
            }
            synchronized (cache) { cache.put(cacheKey, pcm); }
        }
        return produced;
    }

    private boolean synthesizeChunkStreaming(
            String chunk, float speed, HlasSettings settings,
            final AudioSink sink,
            final java.io.ByteArrayOutputStream collected) {
        final AudioTransform.Streaming streaming = new AudioTransform.Streaming(
                SAMPLE_RATE, settings.preset(),
                settings.warmOffsetDb, settings.clarityOffsetDb);
        final boolean[] produced = {false};
        final boolean[] sinkOk = {true};
        Function1 callback = new Function1() {
            // JNI looks up invoke([F)Ljava/lang/Integer; on this class.
            public Integer invoke(float[] samples) {
                if (stopRequested || !sinkOk[0]) return 0;
                if (samples != null && samples.length > 0) {
                    short[] pcm = streaming.process(samples);
                    if (pcm.length > 0) {
                        produced[0] = true;
                        collect(collected, pcm);
                        sinkOk[0] = sink.onAudio(pcm);
                    }
                }
                return sinkOk[0] && !stopRequested ? 1 : 0;
            }

            @Override
            public Object invoke(Object arg) {
                return invoke((float[]) arg);
            }
        };
        try {
            GeneratedAudio audio;
            synchronized (this) {
                audio = tts.generateWithCallback(chunk, 0, speed, callback);
            }
            // If callback delivered nothing (older behaviour), use full audio.
            if (!produced[0] && audio != null && audio.samples != null
                    && audio.samples.length > 0 && !stopRequested) {
                short[] pcm = streaming.process(audio.samples);
                if (pcm.length > 0) {
                    produced[0] = true;
                    collect(collected, pcm);
                    sink.onAudio(pcm);
                }
            }
        } catch (Throwable e) {
            Log.w(TAG, "Streaming synthesis failed", e);
        }
        return produced[0];
    }

    private boolean synthesizeChunkTransformed(
            String chunk, float speed, float pitch, HlasSettings settings,
            AudioSink sink, java.io.ByteArrayOutputStream collected) {
        try {
            // Callback form so onStop() interrupts synthesis immediately,
            // even for the male (pitch-transformed) voice.
            final java.util.List<float[]> parts =
                    new java.util.ArrayList<>();
            Function1 abortCb = new Function1() {
                public Integer invoke(float[] samples) {
                    if (stopRequested) return 0;
                    if (samples != null && samples.length > 0) {
                        parts.add(samples.clone());
                    }
                    return stopRequested ? 0 : 1;
                }
                @Override public Object invoke(Object arg) {
                    return invoke((float[]) arg);
                }
            };
            GeneratedAudio audio;
            synchronized (this) {
                audio = tts.generateWithCallback(chunk, 0, speed, abortCb);
            }
            if (stopRequested) return false;
            if (!parts.isEmpty()) {
                int total = 0;
                for (float[] p : parts) total += p.length;
                float[] all = new float[total];
                int pos = 0;
                for (float[] p : parts) {
                    System.arraycopy(p, 0, all, pos, p.length);
                    pos += p.length;
                }
                audio = new GeneratedAudio(all, SAMPLE_RATE);
            }
            if (audio == null || audio.samples == null
                    || audio.samples.length == 0 || stopRequested) {
                return false;
            }
            short[] pcm = AudioTransform.processFloat(audio.samples,
                    SAMPLE_RATE, settings.preset(),
                    settings.voicePitchFactor() * settings.userPitch * pitch,
                    settings.warmOffsetDb, settings.clarityOffsetDb);
            if (pcm.length == 0) return false;
            collect(collected, pcm);
            sink.onAudio(pcm);
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "Synthesis failed", e);
            return false;
        }
    }

    private static void collect(java.io.ByteArrayOutputStream collected,
                                short[] pcm) {
        if (collected == null) return;
        for (short s : pcm) {
            collected.write(s & 0xFF);
            collected.write((s >> 8) & 0xFF);
        }
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
