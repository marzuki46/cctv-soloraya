package id.cctv.jateng;

/** Satu titik kamera, diseragamkan untuk tiga sumber. */
public class Camera {

    public String source;       // sukoharjo | solo | wonogiri
    public String id = "";
    public String name = "";
    public String slug = "";
    public String ket = "";

    /** Status efektif. null = belum diketahui. */
    public Boolean online;
    /** Status menurut sumber resmi (bila ada). */
    public Boolean onlineResmi;

    public String snapUrl;      // hanya informasi; pengambilan lewat Repo
    public String referer;
    public String liveType;     // mjpeg | flv | iframe
    public String liveUrl;
    public String pageUrl;

    public Long pingMs;
    public String pingError;

    /** Koordinat publik sumber (Sukoharjo punya lat/lng; Solo/Wonogiri belum). */
    public double lat = Double.NaN;
    public double lng = Double.NaN;
    /** Embed YouTube/Twitch resmi Dishub bila tersedia (tab sumber di web). */
    public String youtubeUrl = "";
    public String twitchUrl = "";

    public boolean hasCoords() {
        return !Double.isNaN(lat) && !Double.isNaN(lng) && lat != 0.0 && lng != 0.0;
    }

    public int imgState;        // 0 belum, 1 memuat, 2 siap, 3 gagal

    /** Diubah pengguna lewat Pengaturan (disimpan di SQLite). Default tampil. */
    public boolean enabled = true;
    /** Cerminan kolom favorite di SQLite. */
    public boolean favorite = false;

    public String key() {
        return source + ":" + id;
    }
}
