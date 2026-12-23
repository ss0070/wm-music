package cn.ss0070;

public interface MediaSource {
    SourceType type();

    void setListener(Listener listener);

    void activate();

    void deactivate();

    void play();

    void pause();

    void stop();

    void next();

    void previous();

    void seek(long positionMs);

    void destroy();

    interface Listener {
        void onNowPlaying(MediaSource source, NowPlaying state);
    }
}
