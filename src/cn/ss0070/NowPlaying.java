package cn.ss0070;

public final class NowPlaying {
    public SourceType source;
    public String title = "";
    public String artist = "";
    public String album = "";
    public String mediaId = "";
    public String artworkUrl = "";
    public String lyricsBase64 = "";
    public String message = "";
    public long durationMs;
    public long positionMs;
    public boolean playing;

    public NowPlaying(SourceType source) {
        this.source = source;
    }
}
