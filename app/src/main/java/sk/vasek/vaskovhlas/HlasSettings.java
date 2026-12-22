package sk.vasek.vaskovhlas;

import android.content.Context;
import android.content.SharedPreferences;

/** Persisted user settings for the voice character. */
public final class HlasSettings {
    private static final String PREFS = "vaskov_hlas";

    public static final String VOICE_FEMALE = "zensky";
    public static final String VOICE_MALE = "muzsky";
    public String voiceId = VOICE_FEMALE;
    public String presetId = VoicePreset.VASKOV.id;

    public boolean isMale() { return VOICE_MALE.equals(voiceId); }
    public String voiceLabelSk() { return isMale() ? "Mužský hlas" : "Ženský hlas"; }
    /** Male voice: same Slovak neural voice deepened to a natural male pitch. */
    public double voicePitchFactor() { return isMale() ? 0.74 : 1.0; }
    public float userPitch = 1.0f;      // 0.7 .. 1.3 multiplier
    public float userRate = 1.0f;       // 0.5 .. 2.0 multiplier
    public float warmOffsetDb = 0f;     // -4 .. +6
    public float clarityOffsetDb = 0f;  // -4 .. +6

    public VoicePreset preset() { return VoicePreset.byId(presetId); }

    public static HlasSettings load(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        HlasSettings s = new HlasSettings();
        s.voiceId = p.getString("voice", VOICE_FEMALE);
        s.presetId = p.getString("preset", VoicePreset.VASKOV.id);
        s.userPitch = p.getFloat("pitch", 1.0f);
        s.userRate = p.getFloat("rate", 1.0f);
        s.warmOffsetDb = p.getFloat("warm", 0f);
        s.clarityOffsetDb = p.getFloat("clarity", 0f);
        return s;
    }

    public void save(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("voice", voiceId)
                .putString("preset", presetId)
                .putFloat("pitch", userPitch)
                .putFloat("rate", userRate)
                .putFloat("warm", warmOffsetDb)
                .putFloat("clarity", clarityOffsetDb)
                .apply();
    }
}
