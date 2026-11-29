package pl.firestar.portfel;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Formatowanie tekstu:
 *  &a &l ...            - kolory/style
 *  &#RRGGBB             - kolor hex
 *  {sc}tekst{/sc}       - MALE LITERY (ᴛᴀᴋɪᴇ)
 *  {g:RRGGBB:RRGGBB}tekst{/g}      - gradient
 *  {g:RRGGBB:RRGGBB:l}tekst{/g}    - gradient + pogrubienie (l,n,m,o,k)
 * Zasada: {sc} zawsze na zewnatrz {g}:  {sc}{g:FF0000:FFAA00:l}Tekst{/g}{/sc}
 */
public final class Text {
    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    private static final Pattern STRIP_CODES = Pattern.compile("(?i)&(#[0-9a-f]{6}|[0-9a-fk-or])");
    private static final Pattern STRIP_TAGS = Pattern.compile(
            "(?i)\\{/?sc\\}|\\{g:[0-9a-f]{6}:[0-9a-f]{6}(?::[a-z]+)?\\}|\\{/g\\}");
    private static final Pattern SC = Pattern.compile("\\{sc\\}(.*?)\\{/sc\\}", Pattern.DOTALL);
    private static final Pattern GRAD = Pattern.compile(
            "\\{g:([0-9A-Fa-f]{6}):([0-9A-Fa-f]{6})(?::([a-z]+))?\\}(.*?)\\{/g\\}", Pattern.DOTALL);

    private static final String NORMAL = "abcdefghijklmnopqrstuvwxyz";
    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";

    private Text() {}

    public static Component c(String s) {
        return LEGACY.deserialize(preprocess(s == null ? "" : s))
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String preprocess(String s) {
        if (s.indexOf('{') < 0) return s;
        return smallCaps(gradients(s));
    }

    public static String strip(String s) {
        String r = STRIP_TAGS.matcher(s == null ? "" : s).replaceAll("");
        return STRIP_CODES.matcher(r).replaceAll("");
    }

    private static String gradients(String s) {
        Matcher m = GRAD.matcher(s);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String text = m.group(4);
            String mods = m.group(3) == null ? "" : m.group(3);
            int c1 = Integer.parseInt(m.group(1), 16);
            int c2 = Integer.parseInt(m.group(2), 16);
            int n = text.length();
            StringBuilder g = new StringBuilder();
            for (int i = 0; i < n; i++) {
                char ch = text.charAt(i);
                if (ch == ' ') {
                    g.append(ch);
                    continue;
                }
                float t = n > 1 ? (float) i / (n - 1) : 0f;
                int r = lerp((c1 >> 16) & 255, (c2 >> 16) & 255, t);
                int gr = lerp((c1 >> 8) & 255, (c2 >> 8) & 255, t);
                int b = lerp(c1 & 255, c2 & 255, t);
                g.append("&#").append(String.format("%02X%02X%02X", r, gr, b));
                for (char mc : mods.toCharArray()) {
                    if ("lnmok".indexOf(mc) >= 0) g.append('&').append(mc);
                }
                g.append(ch);
            }
            m.appendReplacement(out, Matcher.quoteReplacement(g.toString()));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static int lerp(int a, int b, float t) {
        return Math.round(a + (b - a) * t);
    }

    private static String smallCaps(String s) {
        Matcher m = SC.matcher(s);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement(convert(m.group(1))));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String convert(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '&' && i + 1 < s.length()) {
                if (s.charAt(i + 1) == '#' && i + 8 <= s.length()) {
                    sb.append(s, i, i + 8);
                    i += 7;
                } else {
                    sb.append(ch).append(s.charAt(i + 1));
                    i++;
                }
                continue;
            }
            int idx = NORMAL.indexOf(Character.toLowerCase(ch));
            sb.append(idx >= 0 ? SMALL.charAt(idx) : ch);
        }
        return sb.toString();
    }

    public static String duration(long ms) {
        long sec = Math.max(0, ms / 1000);
        long h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        if (h > 0) return h + "h " + m + "m " + s + "s";
        if (m > 0) return m + "m " + s + "s";
        return s + "s";
    }
}
