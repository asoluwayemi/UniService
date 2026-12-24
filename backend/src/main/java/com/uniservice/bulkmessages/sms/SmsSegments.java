package com.uniservice.bulkmessages.sms;

/**
 * How many SMS segments a text needs. Plain text (the GSM 7-bit alphabet) fits 160 characters in one message and 153
 * in each part once split; a few symbols ({@code ^ { } [ ] ~ \ | €}) count as two. Any other character (most emoji and
 * non-Latin letters) switches the whole message to Unicode: 70 characters, or 67 per part.
 */
public record SmsSegments(int characters, int segments, boolean unicode, int perSegment) {

    private static final String GSM_BASIC = "@£$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?"
            + "¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà";
    private static final String GSM_EXTENDED = "^{}\\[~]|€\f";

    public static SmsSegments of(String text) {
        String t = text == null ? "" : text;
        int units = 0;
        boolean unicode = false;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (cp < 0x10000 && GSM_BASIC.indexOf(cp) >= 0) units += 1;
            else if (cp < 0x10000 && GSM_EXTENDED.indexOf(cp) >= 0) units += 2;
            else { unicode = true; break; }
        }
        if (unicode) {
            return build(t.length(), true, 70, 67); // counted in UTF-16 units
        }
        return build(units, false, 160, 153);
    }

    private static SmsSegments build(int units, boolean unicode, int single, int multi) {
        int segments = units == 0 ? 0 : units <= single ? 1 : (units + multi - 1) / multi;
        return new SmsSegments(units, segments, unicode, segments <= 1 ? single : multi);
    }
}
