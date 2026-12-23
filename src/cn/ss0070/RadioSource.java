package cn.ss0070;

public final class RadioSource implements MediaSource {
    private static final String PLACEHOLDER_MESSAGE = "广播功能待接入";

    private Listener listener;
    private boolean active;

    @Override
    public SourceType type() {
        return SourceType.RADIO;
    }

    @Override
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    public void activate() {
        active = true;
        emitPlaceholder();
    }

    @Override
    public void deactivate() {
        active = false;
    }

    @Override
    public void play() {
        emitPlaceholder();
    }

    @Override
    public void pause() {
        emitPlaceholder();
    }

    @Override
    public void stop() {
        emitPlaceholder();
    }

    @Override
    public void next() {
        emitPlaceholder();
    }

    @Override
    public void previous() {
        emitPlaceholder();
    }

    @Override
    public void seek(long positionMs) {
    }

    @Override
    public void destroy() {
        listener = null;
        active = false;
    }

    private void emitPlaceholder() {
        if (!active || listener == null) {
            return;
        }
        NowPlaying state = new NowPlaying(SourceType.RADIO);
        state.message = PLACEHOLDER_MESSAGE;
        listener.onNowPlaying(this, state);
    }
}
