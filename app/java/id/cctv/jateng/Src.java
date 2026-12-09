package id.cctv.jateng;

public final class Src {

    public static final String SUKOHARJO = "sukoharjo";
    public static final String SOLO = "solo";
    public static final String WONOGIRI = "wonogiri";
    public static final String KARANGANYAR = "karanganyar";
    public static final String SRAGEN = "sragen";
    public static final String BOYOLALI = "boyolali";
    public static final String KLATEN = "klaten";

    public static final String[] ALL = {
            SUKOHARJO, SOLO, WONOGIRI, KARANGANYAR, SRAGEN, BOYOLALI, KLATEN
    };

    private Src() {}

    public static String label(String s) {
        if (SUKOHARJO.equals(s)) return "Sukoharjo";
        if (SOLO.equals(s)) return "Solo";
        if (WONOGIRI.equals(s)) return "Wonogiri";
        if (KARANGANYAR.equals(s)) return "Karanganyar";
        if (SRAGEN.equals(s)) return "Sragen";
        if (BOYOLALI.equals(s)) return "Boyolali";
        if (KLATEN.equals(s)) return "Klaten";
        return s;
    }

    public static String singkat(String s) {
        if (SUKOHARJO.equals(s)) return "Dishub Sukoharjo";
        if (SOLO.equals(s)) return "ATCS Solo";
        if (WONOGIRI.equals(s)) return "Smart City Wonogiri";
        if (KARANGANYAR.equals(s)) return "Diskominfo Karanganyar";
        if (SRAGEN.equals(s)) return "Dishub Sragen";
        if (BOYOLALI.equals(s)) return "Dishub Boyolali";
        if (KLATEN.equals(s)) return "Pemkab Klaten";
        return s;
    }

    /** Titik tengah kota untuk cuaca kota (bukan koordinat kamera). lat,lng. */
    public static double[] centroid(String s) {
        if (SUKOHARJO.equals(s)) return new double[]{-7.6820, 110.8398};
        if (SOLO.equals(s)) return new double[]{-7.5755, 110.8240};
        if (WONOGIRI.equals(s)) return new double[]{-7.8068, 110.9320};
        if (KARANGANYAR.equals(s)) return new double[]{-7.5950, 110.9415};
        if (SRAGEN.equals(s)) return new double[]{-7.4250, 111.0199};
        if (BOYOLALI.equals(s)) return new double[]{-7.5316, 110.5971};
        if (KLATEN.equals(s)) return new double[]{-7.7020, 110.6050};
        return null;
    }
}
