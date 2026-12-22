package com.k2fsa.sherpa.onnx;

// Java equivalent of sherpa-onnx kotlin-api/Tts.kt (v1.13.8), Apache-2.0.
// Field names/types must match exactly: native JNI code reads them by name.

public class OfflineTtsMatchaModelConfig {
    public String acousticModel = "";
    public String vocoder = "";
    public String lexicon = "";
    public String tokens = "";
    public String dataDir = "";
    public String dictDir = "";
    public float noiseScale = 1.0f;
    public float lengthScale = 1.0f;
}
