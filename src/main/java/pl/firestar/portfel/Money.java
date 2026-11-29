package pl.firestar.portfel;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Kwoty trzymane w groszach (long): 12.50 vPLN = 1250. */
public final class Money {
    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private Money() {}

    public static String fmt(long cents) {
        boolean neg = cents < 0;
        long a = Math.abs(cents);
        return (neg ? "-" : "") + (a / 100) + "." + String.format(Locale.US, "%02d", a % 100);
    }

    public static String commas(long cents) {
        boolean neg = cents < 0;
        long a = Math.abs(cents);
        return (neg ? "-" : "") + String.format(Locale.US, "%,d", a / 100) + "." + String.format(Locale.US, "%02d", a % 100);
    }

    /** Zwraca grosze albo null przy blednej kwocie. */
    public static Long parse(String in) {
        if (in == null) return null;
        try {
            BigDecimal bd = new BigDecimal(in.trim().replace(',', '.'));
            if (bd.signum() < 0) return null;
            bd = bd.setScale(2, RoundingMode.HALF_UP);
            if (bd.compareTo(MAX) > 0) return null;
            return bd.movePointRight(2).longValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            return null;
        }
    }
}
