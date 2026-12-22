package com.k2fsa.sherpa.onnx;

// Java equivalent of sherpa-onnx kotlin-api/Tts.kt (v1.13.8), Apache-2.0.
// Field names/types must match exactly: native JNI code reads them by name.

public class OfflineTtsVitsModelConfig {
    public String model = "";
    public String lexicon = "";
    public String tokens = "";
    public String dataDir = "";
    public String dictDir = "";
    public float noiseScale = 0.667f;
    public float noiseScaleW = 0.8f;
    public float lengthScale = 1.0f;
}
