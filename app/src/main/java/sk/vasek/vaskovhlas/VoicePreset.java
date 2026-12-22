package sk.vasek.vaskovhlas;

/** Character of the unique voice. Pure Java, unit-testable. */
public final class VoicePreset {
    public final String id;
    public final String labelSk;
    public final double pitchFactor;   // <1 deeper, >1 higher
    public final double warmDb;        // low shelf gain
    public final double presenceDb;    // peaking ~3 kHz
    public final double clarityDb;     // high shelf gain
    public final double saturation;    // 0..1 gentle harmonic warmth

    private VoicePreset(String id, String label, double pitch, double warm,
                        double presence, double clarity, double sat) {
        this.id = id; this.labelSk = label; this.pitchFactor = pitch;
        this.warmDb = warm; this.presenceDb = presence;
        this.clarityDb = clarity; this.saturation = sat;
    }

    // Default: the pure, natural AI voice, only very gently polished.
    public static final VoicePreset VASKOV = new VoicePreset(
            "vaskov", "Vaškov AI hlas", 1.0, 1.0, 1.0, 0.5, 0.05);
    public static final VoicePreset HLBOKY = new VoicePreset(
            "hlboky", "Hlboký", 0.88, 3.0, 1.0, 0.0, 0.12);
    public static final VoicePreset JASNY = new VoicePreset(
            "jasny", "Jasný", 1.02, 0.5, 2.5, 2.5, 0.04);
    public static final VoicePreset JEMNY = new VoicePreset(
            "jemny", "Jemný", 1.06, 1.5, 0.5, -1.5, 0.06);

    public static final VoicePreset[] ALL = {VASKOV, HLBOKY, JASNY, JEMNY};

    public static VoicePreset byId(String id) {
        if (id != null) {
            for (VoicePreset p : ALL) if (p.id.equals(id)) return p;
        }
        return VASKOV;
    }
}
