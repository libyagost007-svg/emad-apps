package ly.emad.midad.tools;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Small expression evaluator: + − × ÷ ^ % ( ), Eastern Arabic digits, unary minus. */
final class Calc {
    private final String s; private int i;
    private Calc(String s) { this.s = s; }

    static String normalize(String in) {
        StringBuilder b = new StringBuilder();
        for (char ch : in.toCharArray()) {
            if (ch >= '٠' && ch <= '٩') ch = (char) ('0' + ch - '٠');
            else if (ch >= '۰' && ch <= '۹') ch = (char) ('0' + ch - '۰');
            else if (ch == '×' || ch == 'x' || ch == 'X') ch = '*';
            else if (ch == '÷') ch = '/';
            else if (ch == '−' || ch == '–') ch = '-';
            else if (ch == '٫' || ch == ',') ch = '.';
            if (ch != ' ' && ch != '٬') b.append(ch);
        }
        return b.toString();
    }

    /** Value or NaN when the expression is incomplete/invalid. */
    static double eval(String expr) {
        String n = normalize(expr);
        if (n.isEmpty()) return Double.NaN;
        try {
            Calc c = new Calc(n);
            double v = c.sum();
            if (c.i != n.length()) return Double.NaN;
            return v;
        } catch (RuntimeException e) { return Double.NaN; }
    }

    static String format(double v) {
        if (Double.isNaN(v)) return "";
        if (Double.isInfinite(v)) return "∞";
        BigDecimal b = new BigDecimal(v).round(new MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros();
        String s = b.abs().compareTo(new BigDecimal("1e15")) >= 0 ? b.toString() : b.toPlainString();
        return s.equals("-0") ? "0" : s;
    }

    private double sum() {
        double v = prod();
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (ch == '+') { i++; v += prod(); } else if (ch == '-') { i++; v -= prod(); } else break;
        }
        return v;
    }

    private double prod() {
        double v = pow();
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (ch == '*') { i++; v *= pow(); } else if (ch == '/') { i++; v /= pow(); } else if (ch == '(') v *= pow(); else break;
        }
        return v;
    }

    private double pow() {
        double b = unary();
        if (i < s.length() && s.charAt(i) == '^') { i++; return Math.pow(b, pow()); }
        return b;
    }

    private double unary() {
        if (i < s.length() && s.charAt(i) == '-') { i++; return -unary(); }
        if (i < s.length() && s.charAt(i) == '+') { i++; return unary(); }
        return postfix();
    }

    private double postfix() {
        double v = atom();
        while (i < s.length() && s.charAt(i) == '%') { i++; v /= 100.0; }
        return v;
    }

    private double atom() {
        if (i >= s.length()) throw new IllegalStateException();
        char ch = s.charAt(i);
        if (ch == '(') {
            i++;
            double v = sum();
            if (i < s.length() && s.charAt(i) == ')') i++;
            return v;
        }
        int st = i;
        while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
        if (st == i) throw new IllegalStateException();
        return Double.parseDouble(s.substring(st, i));
    }
}
