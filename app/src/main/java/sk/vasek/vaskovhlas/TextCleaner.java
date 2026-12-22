package sk.vasek.vaskovhlas;

/**
 * Removes emoji and pictographs before synthesis, keeps letters, digits
 * and punctuation (TalkBack users rely on punctuation pauses).
 * Pure Java, unit-testable.
 */
public final class TextCleaner {
    private TextCleaner() {}

    public static String stripEmoji(String text) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (isEmoji(cp)) continue;
            sb.appendCodePoint(cp);
        }
        // collapse whitespace created by removed emoji
        return sb.toString().replaceAll("[ \\t]{2,}", " ").trim();
    }

    static boolean isEmoji(int cp) {
        if (cp == 0x200D || cp == 0xFE0F || cp == 0xFE0E) return true; // ZWJ, variation selectors
        if (cp >= 0x1F000 && cp <= 0x1FAFF) return true;  // emoticons, pictographs, symbols, flags parts
        if (cp >= 0x2600 && cp <= 0x27BF) return true;    // misc symbols & dingbats (sun, heart, check...)
        if (cp >= 0x2B00 && cp <= 0x2BFF) return true;    // stars, arrows
        if (cp >= 0x1F1E6 && cp <= 0x1F1FF) return true;  // regional indicators (flags)
        if (cp == 0x20E3) return true;                    // keycap combiner
        if (cp >= 0xE0020 && cp <= 0xE007F) return true;  // tag characters
        return false;
    }

    /**
     * Expands symbols TalkBack often sends into Slovak words, so the AI
     * voice pronounces them naturally instead of skipping them.
     */
    public static String expandSymbols(String text) {
        if (text == null) return "";
        String s = text;
        s = s.replace("%", " percent ");
        s = s.replace("€", " eur ");
        s = s.replace("$", " dolárov ");
        s = s.replace("@", " zavináč ");
        s = s.replace("&", " a ");
        s = s.replace("+", " plus ");
        s = s.replace("=", " rovná sa ");
        s = s.replace("#", " hashtag ");
        s = s.replace("*", " hviezdička ");
        s = s.replace("_", " ");
        s = s.replaceAll("[ \\t]{2,}", " ");
        return s.trim();
    }

    /** Full preparation for synthesis: strip emoji, expand symbols. */
    public static String prepare(String text) {
        return expandSymbols(stripEmoji(text));
    }

    /**
     * Splits text into sentence-sized chunks (max ~180 chars) so synthesis
     * of the first chunk starts quickly and long texts stream chunk by chunk.
     */
    public static java.util.List<String> splitSentences(String text) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (text == null) return out;
        String t = text.trim();
        if (t.isEmpty()) return out;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            cur.append(c);
            boolean boundary = c == '.' || c == '!' || c == '?' || c == ';'
                    || c == '\n';
            int cap = out.isEmpty() ? 70 : 180; // short first chunk = fast start
            if ((boundary && cur.length() >= 12) || cur.length() >= cap) {
                // for hard length cap, prefer to break at last space
                if (cur.length() >= cap && !boundary) {
                    int sp = cur.lastIndexOf(" ");
                    if (sp > 30) {
                        String head = cur.substring(0, sp).trim();
                        String tail = cur.substring(sp + 1);
                        if (!head.isEmpty()) out.add(head);
                        cur = new StringBuilder(tail);
                        continue;
                    }
                }
                String chunk = cur.toString().trim();
                if (!chunk.isEmpty()) out.add(chunk);
                cur = new StringBuilder();
            }
        }
        String last = cur.toString().trim();
        if (!last.isEmpty()) out.add(last);
        if (out.isEmpty()) out.add(t);
        return out;
    }

    /** Cache key for repeated short TalkBack phrases. */
    public static String cacheKey(String text, float rate, float pitch,
                                  String presetId, float userPitch,
                                  float warmOffset, float clarityOffset) {
        return presetId + "|" + Math.round(rate * 100) + "|" + Math.round(pitch * 100)
                + "|" + Math.round(userPitch * 100)
                + "|" + Math.round(warmOffset * 10)
                + "|" + Math.round(clarityOffset * 10)
                + "|" + text;
    }
}
