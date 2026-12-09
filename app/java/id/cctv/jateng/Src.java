package id.cctv.jateng;

public final class Src {

    public static final String SUKOHARJO = "sukoharjo";
    public static final String SOLO = "solo";
    public static final String WONOGIRI = "wonogiri";

    public static final String[] ALL = {SUKOHARJO, SOLO, WONOGIRI};

    private Src() {}

    public static String label(String s) {
        if (SUKOHARJO.equals(s)) return "Sukoharjo";
        if (SOLO.equals(s)) return "Solo";
        if (WONOGIRI.equals(s)) return "Wonogiri";
        return s;
    }

    public static String singkat(String s) {
        if (SUKOHARJO.equals(s)) return "Dishub Sukoharjo";
        if (SOLO.equals(s)) return "ATCS Solo";
        if (WONOGIRI.equals(s)) return "Smart City Wonogiri";
        return s;
    }
}
