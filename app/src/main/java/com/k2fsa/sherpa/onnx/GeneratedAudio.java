package com.k2fsa.sherpa.onnx;

// Java equivalent of sherpa-onnx kotlin-api/Tts.kt (v1.13.8), Apache-2.0.
// Field names/types must match exactly: native JNI code reads them by name.

public class GeneratedAudio {
    public final float[] samples;
    public final int sampleRate;

    public GeneratedAudio(float[] samples, int sampleRate) {
        this.samples = samples;
        this.sampleRate = sampleRate;
    }

    public boolean save(String filename) {
        return saveImpl(filename, samples, sampleRate);
    }

    private native boolean saveImpl(String filename, float[] samples, int sampleRate);
}
