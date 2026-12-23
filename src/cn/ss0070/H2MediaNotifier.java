package cn.ss0070;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

final class H2MediaNotifier {
    private static final String TAG = "BtAutoSwitch";

    private static final String H2_PACKAGE = "com.mcar.auto";
    private static final String ACTION_MEDIA_CONTROL_NOTIFY = "MediaControlNotify";
    private static final String FLAG_CHANGE_MUSIC = "changemusic";
    private static final String FLAG_CHANGE_POSITION = "changemusicposition";

    private static final long POSITION_INTERVAL_MS = 1000;

    private final Context context;
    private final boolean available;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable reassertLrc = new Runnable() {
        @Override
        public void run() {
            if (lastArtwork.length() > 0 && lastLyrics.length() > 0) {
                sendMusicLrc(lastArtwork, lastLyrics);
                Log.d(TAG, "H2 musiclrc reassert title=" + lastTitle);
            }
        }
    };

    private boolean hasState;
    private String lastTitle = "";
    private String lastArtist = "";
    private String lastMediaId = "";
    private String lastLyrics = "";
    private String lastArtwork = "";
    private boolean lastPlaying;
    private long lastDurationMs;
    private long lastPositionMs;
    private long lastPositionSentAt;

    H2MediaNotifier(Context context) {
        this.context = context.getApplicationContext();
        this.available = isH2Installed();
        if (!available) {
            Log.d(TAG, "H2 package not installed, MediaControlNotify disabled");
        }
    }

    void reset() {
        handler.removeCallbacks(reassertLrc);
        hasState = false;
        lastTitle = "";
        lastArtist = "";
        lastMediaId = "";
        lastLyrics = "";
        lastArtwork = "";
        lastPlaying = false;
        lastDurationMs = 0;
        lastPositionMs = 0;
        lastPositionSentAt = 0;
    }

    void update(NowPlaying state) {
        if (!available || state == null) {
            return;
        }
        String title = clean(state.title);
        if (title.length() == 0) {
            return;
        }
        String artist = clean(state.artist);
        String mediaId = clean(state.mediaId);
        String artworkUrl = clean(state.artworkUrl);
        String lyrics = clean(state.lyricsBase64);
        if (mediaId.length() == 0) {
            mediaId = "bt:" + title + "|" + artist;
        }
        long durationMs = Math.max(0, state.durationMs);
        long positionMs = Math.max(0, state.positionMs);
        if (durationMs > 0 && positionMs > durationMs) {
            positionMs = durationMs;
        }
        boolean playing = state.playing;

        long now = SystemClock.elapsedRealtime();
        boolean newTrack = !hasState
                || !title.equals(lastTitle)
                || !artist.equals(lastArtist)
                || !mediaId.equals(lastMediaId)
                || !lyrics.equals(lastLyrics)
                || !artworkUrl.equals(lastArtwork);
        if (newTrack) {
            sendChangeMusic(title, artist, mediaId, artworkUrl, lyrics,
                    durationMs, positionMs, playing);
            hasState = true;
            lastTitle = title;
            lastArtist = artist;
            lastMediaId = mediaId;
            lastLyrics = lyrics;
            lastArtwork = artworkUrl;
            lastPlaying = playing;
            lastDurationMs = durationMs;
            lastPositionMs = positionMs;
            lastPositionSentAt = now;
            Log.d(TAG, "H2 changemusic title=" + title + " artist=" + artist
                    + " playing=" + playing + " duration=" + durationMs
                    + " hasLyrics=" + (lyrics.length() > 0)
                    + " lrcLen=" + lyrics.length()
                    + " artwork=" + artworkUrl);
            return;
        }

        boolean playingChanged = playing != lastPlaying;
        boolean durationChanged = durationMs != lastDurationMs;
        boolean seek = positionMs < lastPositionMs;
        boolean pausedPositionChanged = !playing && positionMs != lastPositionMs;
        long elapsed = now - lastPositionSentAt;
        boolean periodicDue = playing && elapsed >= POSITION_INTERVAL_MS;

        if (playingChanged || durationChanged || seek || pausedPositionChanged || periodicDue) {
            sendChangePosition(title, artist, mediaId, durationMs, positionMs, playing);
            lastPlaying = playing;
            lastDurationMs = durationMs;
            lastPositionMs = positionMs;
            lastPositionSentAt = now;
            if (playingChanged) {
                Log.d(TAG, "H2 playback state=" + playing + " title=" + title);
            }
        }
    }

    private void sendChangeMusic(String title, String artist, String mediaId,
                                 String artworkUrl, String lyrics, long durationMs,
                                 long positionMs, boolean playing) {
        Intent intent = baseIntent(FLAG_CHANGE_MUSIC, title, artist, mediaId,
                durationMs, positionMs, playing);
        if (artworkUrl.length() > 0) {
            intent.putExtra("img", artworkUrl);
        }
        if (lyrics.length() > 0) {
            intent.putExtra("lrc", lyrics);
        }
        send(intent);
        if (artworkUrl.length() > 0 && lyrics.length() > 0) {
            sendMusicLrc(artworkUrl, lyrics);
            handler.removeCallbacks(reassertLrc);
            handler.postDelayed(reassertLrc, 700);
            handler.postDelayed(reassertLrc, 1800);
        }
    }

    private void sendMusicLrc(String artworkUrl, String lyrics) {
        Intent intent = new Intent(ACTION_MEDIA_CONTROL_NOTIFY);
        intent.setPackage(H2_PACKAGE);
        intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        intent.putExtra("flag", "musiclrc");
        intent.putExtra("img", artworkUrl);
        intent.putExtra("lrc", lyrics);
        send(intent);
    }

    private void sendChangePosition(String title, String artist, String mediaId,
                                    long durationMs, long positionMs, boolean playing) {
        Intent intent = baseIntent(FLAG_CHANGE_POSITION, title, artist, mediaId,
                durationMs, positionMs, playing);
        send(intent);
    }

    private Intent baseIntent(String flag, String title, String artist, String mediaId,
                              long durationMs, long positionMs, boolean playing) {
        Intent intent = new Intent(ACTION_MEDIA_CONTROL_NOTIFY);
        intent.setPackage(H2_PACKAGE);
        intent.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        intent.putExtra("flag", flag);
        intent.putExtra("iserror", false);
        intent.putExtra("mediaid", mediaId);
        intent.putExtra("trackname", title);
        intent.putExtra("name", title);
        intent.putExtra("singer", artist);
        intent.putExtra("state", playing);
        intent.putExtra("showtitlelrc", false);
        intent.putExtra("duration", durationMs);
        intent.putExtra("position", positionMs);
        return intent;
    }

    private void send(Intent intent) {
        try {
            context.sendBroadcast(intent);
        } catch (Throwable t) {
            Log.w(TAG, "H2 MediaControlNotify broadcast failed", t);
        }
    }

    private boolean isH2Installed() {
        try {
            context.getPackageManager().getPackageInfo(H2_PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
