package org.zebra;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

/** Адрес в строке ввода: «/tags/школа» вместо «/tags/%D1%88%D0%BA%D0%BE%D0%BB%D0%B0». */
public final class Address {
    private Address() {}

    /** Текст для правки: готовый (edit) или, если его нет, показанный (shown). */
    public static String edit(CharSequence shown, String edit) {
        String text = edit != null ? edit : shown != null ? shown.toString() : null;
        String readable = readable(text);
        return text == null || readable.equals(text) ? edit : readable;
    }

    /** Раскрывает только буквы и цифры не из ASCII: %2F, %3F, %20 и невидимые знаки меняли бы смысл адреса. */
    public static String readable(String text) {
        if (text == null || text.indexOf('%') < 0) return text;
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            int first = octet(text, i);
            int size = first >= 0xF0 ? 4 : first >= 0xE0 ? 3 : first >= 0xC2 ? 2 : 0;
            String letter = size == 0 ? null : letter(text, i, size);
            if (letter == null) {
                out.append(text.charAt(i++));
            } else {
                out.append(letter);
                i += size * 3;
            }
        }
        return out.toString();
    }

    private static String letter(String text, int from, int size) {
        byte[] bytes = new byte[size];
        for (int n = 0; n < size; n++) {
            int value = octet(text, from + n * 3);
            if (value < 0) return null;
            bytes[n] = (byte) value;
        }
        try {
            String letter = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            int code = letter.codePointAt(0);
            int type = Character.getType(code);
            // Заполнители хангыля считаются буквами, но на экране не видны.
            if (code == 0x115F || code == 0x1160 || code == 0x3164 || code == 0xFFA0) return null;
            return Character.isLetterOrDigit(code) || type == Character.NON_SPACING_MARK
                    || type == Character.COMBINING_SPACING_MARK ? letter : null;
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private static int octet(String text, int at) {
        if (at + 2 >= text.length() || text.charAt(at) != '%') return -1;
        int high = Character.digit(text.charAt(at + 1), 16);
        int low = Character.digit(text.charAt(at + 2), 16);
        return high < 0 || low < 0 ? -1 : high * 16 + low;
    }
}
