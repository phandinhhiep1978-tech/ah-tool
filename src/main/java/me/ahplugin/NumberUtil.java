package me.ahplugin;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class NumberUtil {
    private static final Pattern NUMBER = Pattern.compile("^(\\d+(?:\\.\\d+)?)([kmbt]?)$", Pattern.CASE_INSENSITIVE);
    private static final String UNITS = "KMBT";

    private NumberUtil() {}

    /** "1500", "1.5k", "5m", "5.1M", "1.5b", "2t" -> number (any case). Returns -1 when invalid. */
    public static double parse(String text) {
        if (text == null) return -1;
        Matcher m = NUMBER.matcher(text.trim().replace(",", "").replace("_", ""));
        if (!m.matches()) return -1;
        double v = Double.parseDouble(m.group(1));
        if (!m.group(2).isEmpty()) {
            v *= Math.pow(1000, UNITS.indexOf(m.group(2).toUpperCase(Locale.ROOT)) + 1);
        }
        return Double.isFinite(v) ? Math.round(v * 100d) / 100d : -1;
    }

    /**
     * 5000.90 -> "5K", 5100 -> "5.1K", 5200000 -> "5.2M", 25e9 -> "25B". Cut (not rounded) to one decimal,
     * so the shown number is never higher than the real one. Under 1000 the cents stay: 0.29 -> "0.29".
     */
    public static String format(double v) {
        if (v < 1000) {
            return BigDecimal.valueOf(Math.round(v * 100d) / 100d).stripTrailingZeros().toPlainString();
        }
        long n = (long) Math.floor(v);
        int i = 0;
        long u = 1000;
        while (i < UNITS.length() - 1 && n >= u * 1000) { u *= 1000; i++; }
        long tenth = (n % u) / (u / 10);
        return (n / u) + (tenth > 0 ? "." + tenth : "") + UNITS.charAt(i);
    }

    /** Milliseconds -> "47h 12m". */
    public static String timeLeft(long ms) {
        if (ms <= 0) return "Hết hạn";
        long minutes = Math.max(1, ms / 60_000L);
        return (minutes / 60) + "h " + (minutes % 60) + "m";
    }
}
