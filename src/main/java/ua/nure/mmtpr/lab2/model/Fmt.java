package ua.nure.mmtpr.lab2.model;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public final class Fmt {
    private static final DecimalFormatSymbols SYMBOLS = DecimalFormatSymbols.getInstance(Locale.US);
    private static final String SUBSCRIPT = "₀₁₂₃₄₅₆₇₈₉";

    private Fmt() {
    }

    public static String num(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9) {
            return Long.toString(Math.round(v));
        }
        return new DecimalFormat("0.####", SYMBOLS).format(v);
    }

    public static String fixed(double v, int digits) {
        return String.format(Locale.US, "%." + digits + "f", v);
    }

    public static String seconds(double sec) {
        return String.format(Locale.US, "%.3E", sec);
    }

    public static String sub(int value) {
        StringBuilder sb = new StringBuilder();
        for (char ch : Integer.toString(value).toCharArray()) {
            sb.append(SUBSCRIPT.charAt(ch - '0'));
        }
        return sb.toString();
    }

    public static String var(int i, int j) {
        String sep = (i + 1 > 9 || j + 1 > 9) ? "," : "";
        return "x" + (i + 1) + sep + (j + 1);
    }

    public static String varAscii(int i, int j) {
        String sep = (i + 1 > 9 || j + 1 > 9) ? "_" : "";
        return "x" + (i + 1) + sep + (j + 1);
    }
}
