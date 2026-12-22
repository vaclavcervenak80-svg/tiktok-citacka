package com.k2fsa.sherpa.onnx;

// Java equivalent of sherpa-onnx kotlin-api/Tts.kt (v1.13.8), Apache-2.0.
// Field names/types must match exactly: native JNI code reads them by name.

import android.content.res.AssetManager;

import kotlin.jvm.functions.Function1;

public class OfflineTts {
    private long ptr;
    public OfflineTtsConfig config;

    static {
        System.loadLibrary("sherpa-onnx-jni");
    }

    public OfflineTts(AssetManager assetManager, OfflineTtsConfig config) {
        this.config = config;
        ptr = assetManager != null ? newFromAsset(assetManager, config)
                                   : newFromFile(config);
        if (ptr == 0) {
            throw new IllegalArgumentException(
                    "Invalid OfflineTtsConfig: failed to create native OfflineTts");
        }
    }

    public int sampleRate() { return getSampleRate(ptr); }
    public int numSpeakers() { return getNumSpeakers(ptr); }

    public GeneratedAudio generate(String text, int sid, float speed) {
        return generateImpl(ptr, text, sid, speed);
    }

    public GeneratedAudio generateWithCallback(String text, int sid, float speed,
                                               Function1 callback) {
        return generateWithCallbackImpl(ptr, text, sid, speed, callback);
    }

    public GeneratedAudio generateWithConfig(String text, GenerationConfig config) {
        return generateWithConfigImpl(ptr, text, config, null);
    }

    public GeneratedAudio generateWithConfigAndCallback(
            String text, GenerationConfig config, Function1 callback) {
        return generateWithConfigImpl(ptr, text, config, callback);
    }

    public void free() {
        if (ptr != 0) {
            delete(ptr);
            ptr = 0;
        }
    }

    private native long newFromAsset(AssetManager assetManager, OfflineTtsConfig config);
    private native long newFromFile(OfflineTtsConfig config);
    private native void delete(long ptr);
    private native int getSampleRate(long ptr);
    private native int getNumSpeakers(long ptr);
    private native GeneratedAudio generateImpl(long ptr, String text, int sid, float speed);
    private native GeneratedAudio generateWithCallbackImpl(
            long ptr, String text, int sid, float speed, Function1 callback);
    private native GeneratedAudio generateWithConfigImpl(
            long ptr, String text, GenerationConfig config, Function1 callback);
}
