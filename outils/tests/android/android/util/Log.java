package android.util;

/** Pour les essais hors d'Android : le vrai journal a besoin du système. */
public final class Log {
    public static int i(String t, String m) { return 0; }
    public static int w(String t, String m) { return 0; }
    public static int w(String t, String m, Throwable e) { return 0; }
    public static int w(String t, Throwable e) { return 0; }
    public static int d(String t, String m) { return 0; }
    public static int d(String t, String m, Throwable e) { return 0; }
    public static int e(String t, String m) { return 0; }
    public static int e(String t, String m, Throwable e) { return 0; }
    public static int v(String t, String m) { return 0; }
    public static int wtf(String t, String m) { return 0; }
    public static int wtf(String t, String m, Throwable e) { return 0; }
    public static int wtf(String t, Throwable e) { return 0; }
    public static boolean isLoggable(String t, int n) { return false; }
}
