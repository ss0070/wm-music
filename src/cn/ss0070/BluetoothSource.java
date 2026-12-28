package cn.ss0070;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothProfile;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemClock;
import android.util.Log;

public final class BluetoothSource implements MediaSource {
    private static final String TAG = "BtAutoSwitch";

    private static final String MAIN_SERVICE_PACKAGE = "com.ivi.musicplayer";
    private static final String MAIN_SERVICE_CLASS = "com.ivi.musicplayer.service.MainService";
    private static final String MAIN_SERVICE_DESCRIPTOR = "com.ivi.musicplayer.service.IMainService";

    private static final long POLL_INTERVAL_MS = 500;
    private static final long SWITCH_TIMEOUT_MS = 8000;

    private static final int CONTROL_PLAY = 1;
    private static final int CONTROL_PAUSE = 2;
    private static final int CONTROL_STOP = 3;
    private static final int CONTROL_NEXT = 4;
    private static final int CONTROL_PREVIOUS = 5;

    private final Context context;
    private final Handler mainHandler;
    private final Handler workerHandler;
    private final OemPlayerClient oem;

    private Listener listener;
    private ConnectionListener connectionListener;
    private volatile boolean active;
    private volatile int pollGeneration;
    private boolean released;
    private boolean connectionKnown;
    private boolean lastAudioConnected;

    interface ConnectionListener {
        void onBluetoothAudioDisconnected();
    }

    private boolean switchInProgress;
    private final Object progressLock = new Object();
    private long progressPositionMs;
    private long progressTotalMs;
    private long progressElapsed;
    private boolean progressSeen;

    private String currentTitle = "";
    private String currentArtist = "";
    private String currentAlbum = "";
    private String currentArtworkUrl = "";
    private String currentMediaId = "";
    private String lastWaitingMessage = "";
    private long currentDurationMs;
    private boolean currentPlaying;
    private boolean hasTrack;

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            final int generation = pollGeneration;
            if (!active || released || generation != pollGeneration) {
                return;
            }
            final boolean audioConnected = isBluetoothAudioConnected();
            final OemPlayerClient.Snapshot snapshot = audioConnected ? oem.poll() : null;
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (!active || released || generation != pollGeneration) {
                        return;
                    }
                    boolean lost = connectionKnown && lastAudioConnected && !audioConnected;
                    connectionKnown = true;
                    lastAudioConnected = audioConnected;
                    if (lost) {
                        Log.d(TAG, "Bluetooth audio disconnected while active");
                        if (connectionListener != null) {
                            connectionListener.onBluetoothAudioDisconnected();
                        }
                        if (!active || released || generation != pollGeneration) {
                            return;
                        }
                    }
                    applySnapshot(snapshot, audioConnected);
                }
            });
            if (active && !released && generation == pollGeneration) {
                workerHandler.postDelayed(this, POLL_INTERVAL_MS);
            }
        }
    };

    private final Runnable switchTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            Log.w(TAG, "MainService switch timed out");
            finishSwitch();
        }
    };

    private final ServiceConnection mainServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, final IBinder service) {
            Log.d(TAG, "MainService connected");
            workerHandler.post(new Runnable() {
                @Override
                public void run() {
                    final boolean ok = callPlayBluetoothSheet(service);
                    Log.d(TAG, "playSongSheet(bluetooth_song_sheet) ok=" + ok);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            finishSwitch();
                        }
                    });
                }
            });
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            Log.w(TAG, "MainService disconnected");
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    finishSwitch();
                }
            });
        }
    };

    BluetoothSource(Context context, Handler mainHandler, Handler workerHandler) {
        this.context = context.getApplicationContext();
        this.mainHandler = mainHandler;
        this.workerHandler = workerHandler;
        this.oem = new OemPlayerClient(this.context, new OemPlayerClient.Listener() {
            @Override
            public void onProgress(float percentage, int currentPosition, int total) {
                handleOemProgress(currentPosition, total);
            }
        });
    }

    @Override
    public SourceType type() {
        return SourceType.BLUETOOTH;
    }

    @Override
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    void setConnectionListener(ConnectionListener listener) {
        this.connectionListener = listener;
    }

    static boolean isBluetoothAudioConnected() {
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null || !adapter.isEnabled()) {
                return false;
            }
            if (adapter.getProfileConnectionState(BluetoothProfile.A2DP)
                    == BluetoothProfile.STATE_CONNECTED) {
                return true;
            }
            int a2dpSink = 11;
            try {
                Class<?> profileClass = BluetoothProfile.class;
                a2dpSink = profileClass.getField("A2DP_SINK").getInt(null);
            } catch (Throwable ignored) {
            }
            return adapter.getProfileConnectionState(a2dpSink)
                    == BluetoothProfile.STATE_CONNECTED;
        } catch (Throwable t) {
            Log.w(TAG, "Bluetooth A2DP state check failed", t);
            return false;
        }
    }

    @Override
    public void activate() {
        if (released || active) {
            return;
        }
        active = true;
        lastWaitingMessage = "";
        connectionKnown = false;
        lastAudioConnected = false;
        pollGeneration++;
        workerHandler.removeCallbacks(pollTask);
        workerHandler.post(pollTask);
    }

    @Override
    public void deactivate() {
        if (!active) {
            return;
        }
        active = false;
        pollGeneration++;
        connectionKnown = false;
        lastAudioConnected = false;
        workerHandler.removeCallbacks(pollTask);
        if (currentPlaying) {
            currentPlaying = false;
            runOemControl(CONTROL_PAUSE);
        }
        hasTrack = false;
        currentTitle = "";
        currentArtist = "";
        currentAlbum = "";
        currentArtworkUrl = "";
        currentMediaId = "";
        currentDurationMs = 0;
        synchronized (progressLock) {
            progressSeen = false;
            progressPositionMs = 0;
            progressTotalMs = 0;
        }
    }

    void requestOemSwitch() {
        if (released || switchInProgress) {
            return;
        }
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(MAIN_SERVICE_PACKAGE, MAIN_SERVICE_CLASS));
        try {
            switchInProgress = true;
            boolean bound = context.bindService(intent, mainServiceConnection, Context.BIND_AUTO_CREATE);
            Log.d(TAG, "bind MainService=" + bound);
            if (!bound) {
                switchInProgress = false;
                return;
            }
            mainHandler.postDelayed(switchTimeoutRunnable, SWITCH_TIMEOUT_MS);
        } catch (Throwable t) {
            Log.w(TAG, "MainService bind failed", t);
            switchInProgress = false;
        }
    }

    private void finishSwitch() {
        if (!switchInProgress) {
            return;
        }
        switchInProgress = false;
        mainHandler.removeCallbacks(switchTimeoutRunnable);
        try {
            context.unbindService(mainServiceConnection);
        } catch (Throwable ignored) {
        }
    }

    private boolean callPlayBluetoothSheet(IBinder service) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(MAIN_SERVICE_DESCRIPTOR);
            data.writeString("bluetooth_song_sheet");
            data.writeString("");
            data.writeInt(0);
            data.writeInt(0);
            if (!service.transact(1, data, reply, 0)) {
                return false;
            }
            reply.readException();
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "playSongSheet transaction failed", t);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    @Override
    public void play() {
        runOemControl(CONTROL_PLAY);
    }

    @Override
    public void pause() {
        runOemControl(CONTROL_PAUSE);
    }

    @Override
    public void stop() {
        runOemControl(CONTROL_STOP);
    }

    @Override
    public void next() {
        runOemControl(CONTROL_NEXT);
    }

    @Override
    public void previous() {
        runOemControl(CONTROL_PREVIOUS);
    }

    @Override
    public void seek(final long positionMs) {
        workerHandler.post(new Runnable() {
            @Override
            public void run() {
                if (released) {
                    return;
                }
                if (!oem.isConnected()) {
                    oem.poll();
                }
                final int position = (int) Math.max(0, Math.min(Integer.MAX_VALUE, positionMs));
                int result = oem.seek(position);
                if (result < 0) {
                    return;
                }
                synchronized (progressLock) {
                    progressPositionMs = position;
                    progressElapsed = SystemClock.elapsedRealtime();
                    progressSeen = true;
                }
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (active && hasTrack) {
                            emit(buildNowPlaying(computePositionMs(currentPlaying, position)));
                        }
                    }
                });
            }
        });
    }

    @Override
    public void destroy() {
        released = true;
        active = false;
        pollGeneration++;
        connectionKnown = false;
        lastAudioConnected = false;
        workerHandler.removeCallbacks(pollTask);
        if (switchInProgress) {
            finishSwitch();
        }
        oem.close();
        listener = null;
        connectionListener = null;
    }

    private void runOemControl(final int control) {
        workerHandler.post(new Runnable() {
            @Override
            public void run() {
                if (released) {
                    return;
                }
                if (!oem.isConnected()) {
                    oem.poll();
                }
                switch (control) {
                    case CONTROL_PLAY:
                        oem.play();
                        break;
                    case CONTROL_PAUSE:
                        oem.pause();
                        break;
                    case CONTROL_STOP:
                        oem.stop();
                        break;
                    case CONTROL_NEXT:
                        oem.next();
                        break;
                    case CONTROL_PREVIOUS:
                        oem.previous();
                        break;
                    default:
                        break;
                }
            }
        });
    }

    private void handleOemProgress(int currentPosition, int total) {
        synchronized (progressLock) {
            progressPositionMs = Math.max(0, currentPosition);
            if (total > 0) {
                progressTotalMs = total;
            }
            progressElapsed = SystemClock.elapsedRealtime();
            progressSeen = true;
        }
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                refreshFromProgress();
            }
        });
    }

    private void refreshFromProgress() {
        if (!active || !hasTrack) {
            return;
        }
        long durationMs = currentDurationMs;
        long lockPosition;
        synchronized (progressLock) {
            if (!progressSeen) {
                return;
            }
            if (durationMs <= 0 && progressTotalMs > 0) {
                durationMs = progressTotalMs;
            }
            lockPosition = progressPositionMs;
        }
        if (durationMs != currentDurationMs) {
            currentDurationMs = durationMs;
        }
        long positionMs = computePositionMs(currentPlaying,
                (int) Math.min(Integer.MAX_VALUE, lockPosition));
        emit(buildNowPlaying(positionMs));
    }

    private void applySnapshot(OemPlayerClient.Snapshot snapshot, boolean audioConnected) {
        if (!active) {
            return;
        }
        if (!audioConnected) {
            clearTrack();
            emitWaiting("蓝牙未连接，请连接手机蓝牙音乐");
            return;
        }
        if (snapshot == null || !snapshot.connected) {
            clearTrack();
            emitWaiting("正在连接原车蓝牙…");
            return;
        }
        if (!snapshot.btMode) {
            clearTrack();
            emitWaiting("等待切换到蓝牙音源…");
            return;
        }
        String title = clean(snapshot.title);
        if (title.length() == 0) {
            clearTrack();
            emitWaiting("等待蓝牙音乐信息…");
            return;
        }
        String artist = clean(snapshot.artist);
        String album = clean(snapshot.album);
        String artworkUrl = clean(snapshot.artworkUrl);
        String mediaId = clean(snapshot.mediaId);

        long durationMs = snapshot.durationMs > 0 ? snapshot.durationMs : 0;
        if (durationMs <= 0 && snapshot.stateDurationMs > 0) {
            durationMs = snapshot.stateDurationMs;
        }
        synchronized (progressLock) {
            if (durationMs <= 0 && progressSeen && progressTotalMs > 0) {
                durationMs = progressTotalMs;
            }
        }
        long newDurationMs = Math.max(0, durationMs);
        // Some phone players (NetEase Cloud Music) send each lyric line as the title;
        // only identity/duration changes mean a real track change so progress survives lyrics.
        boolean sameTrack = hasTrack
                && artist.equals(currentArtist)
                && album.equals(currentAlbum)
                && (newDurationMs <= 0 || currentDurationMs <= 0
                        || Math.abs(newDurationMs - currentDurationMs) <= 1500);
        boolean trackChanged = !sameTrack;
        if (trackChanged) {
            synchronized (progressLock) {
                progressPositionMs = 0;
                progressTotalMs = 0;
                progressSeen = false;
            }
        }

        currentTitle = title;
        currentArtist = artist;
        currentAlbum = album;
        currentArtworkUrl = artworkUrl;
        currentMediaId = mediaId;
        currentDurationMs = newDurationMs;

        String playState = snapshot.playState == null ? "" : snapshot.playState;
        currentPlaying = "playing".equals(playState);
        hasTrack = true;
        lastWaitingMessage = "";

        long positionMs = computePositionMs(currentPlaying, snapshot.statePositionMs);
        emit(buildNowPlaying(positionMs));
    }

    private long computePositionMs(boolean playing, int statePositionMs) {
        long position;
        synchronized (progressLock) {
            if (progressSeen) {
                position = progressPositionMs;
                if (playing) {
                    position += Math.max(0, SystemClock.elapsedRealtime() - progressElapsed);
                }
            } else {
                position = Math.max(0, statePositionMs);
            }
        }
        if (currentDurationMs > 0 && position > currentDurationMs) {
            position = currentDurationMs;
        }
        return Math.max(0, position);
    }

    private NowPlaying buildNowPlaying(long positionMs) {
        NowPlaying state = new NowPlaying(SourceType.BLUETOOTH);
        state.title = currentTitle;
        state.artist = currentArtist;
        state.album = currentAlbum;
        state.mediaId = currentMediaId;
        state.artworkUrl = currentArtworkUrl;
        state.durationMs = currentDurationMs;
        state.positionMs = Math.max(0, positionMs);
        state.playing = currentPlaying;
        return state;
    }

    private void clearTrack() {
        hasTrack = false;
        currentTitle = "";
        currentArtist = "";
        currentAlbum = "";
        currentArtworkUrl = "";
        currentMediaId = "";
        currentDurationMs = 0;
        currentPlaying = false;
        synchronized (progressLock) {
            progressSeen = false;
            progressPositionMs = 0;
            progressTotalMs = 0;
        }
    }

    private void emitWaiting(String message) {
        if (message.equals(lastWaitingMessage)) {
            return;
        }
        lastWaitingMessage = message;
        NowPlaying state = new NowPlaying(SourceType.BLUETOOTH);
        state.message = message;
        emit(state);
    }

    private void emit(NowPlaying state) {
        if (listener != null) {
            listener.onNowPlaying(this, state);
        }
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
