package com.k2fsa.sherpa.onnx;

// Java equivalent of sherpa-onnx kotlin-api/Tts.kt (v1.13.8), Apache-2.0.
// Field names/types must match exactly: native JNI code reads them by name.

public class OfflineTtsSupertonicModelConfig {
    public String durationPredictor = "";
    public String textEncoder = "";
    public String vectorEstimator = "";
    public String vocoder = "";
    public String ttsJson = "";
    public String unicodeIndexer = "";
    public String voiceStyle = "";
}
