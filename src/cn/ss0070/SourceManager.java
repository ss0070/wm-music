package cn.ss0070;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.util.Log;

import java.util.List;

public final class SourceManager implements MediaSource.Listener {
    private static final String TAG = "BtAutoSwitch";

    interface Listener {
        void onActiveSourceChanged(SourceType source, boolean persist);

        void onNowPlaying(NowPlaying state);

        void onLocalLibraryChanged(List<LocalSource.Track> tracks, String status);

        void onRadioState(RadioState state);
    }

    private final Context context;
    private final Handler mainHandler;
    private final Handler workerHandler;
    private final AudioManager audioManager;
    private final BluetoothSource bluetooth;
    private final LocalSource local;
    private final RadioSource radio;

    private Listener listener;
    private MediaSource active;
    private SourceType activeType;
    private boolean audioFocusHeld;

    private final AudioManager.OnAudioFocusChangeListener focusChangeListener =
            new AudioManager.OnAudioFocusChangeListener() {
                @Override
                public void onAudioFocusChange(int focusChange) {
                    Log.d(TAG, "focusChange=" + focusChange + " active=" + activeType
                            + " held=" + audioFocusHeld);
                    if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                            || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        audioFocusHeld = false;
                    }
                    if (activeType == SourceType.LOCAL) {
                        local.onAudioFocusChanged(focusChange);
                    }
                }
            };

    SourceManager(Context context, Handler mainHandler, Handler workerHandler) {
        this.context = context.getApplicationContext();
        this.mainHandler = mainHandler;
        this.workerHandler = workerHandler;
        this.audioManager = (AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE);
        this.bluetooth = new BluetoothSource(this.context, mainHandler, workerHandler);
        this.local = new LocalSource(this.context, mainHandler, workerHandler);
        this.radio = new RadioSource(this.context, mainHandler, workerHandler);
        bluetooth.setListener(this);
        bluetooth.setConnectionListener(new BluetoothSource.ConnectionListener() {
            @Override
            public void onBluetoothAudioDisconnected() {
                if (activeType == SourceType.BLUETOOTH) {
                    Log.d(TAG, "Bluetooth audio disconnected, falling back to local");
                    setActiveSource(SourceType.LOCAL, false, false);
                }
            }
        });
        local.setListener(this);
        radio.setListener(this);
        radio.setStateListener(new RadioSource.StateListener() {
            @Override
            public void onRadioState(RadioState state) {
                if (listener != null) {
                    listener.onRadioState(state);
                }
            }
        });
        local.setLibraryListener(new LocalSource.LibraryListener() {
            @Override
            public void onLibraryChanged(List<LocalSource.Track> tracks, String status) {
                if (listener != null) {
                    listener.onLocalLibraryChanged(tracks, status);
                }
            }
        });
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    SourceType getActiveSource() {
        return activeType != null ? activeType : SourceType.BLUETOOTH;
    }

    boolean isBluetoothConnected() {
        return BluetoothSource.isBluetoothAudioConnected();
    }

    void setActiveSource(SourceType type, boolean switchOem) {
        setActiveSource(type, switchOem, true);
    }

    void setActiveSource(SourceType type, boolean switchOem, boolean persist) {
        if (type == null) {
            type = SourceType.BLUETOOTH;
        }
        if (activeType == type) {
            if (type == SourceType.BLUETOOTH && switchOem) {
                bluetooth.requestOemSwitch();
            }
            return;
        }
        Log.d(TAG, "setActiveSource " + activeType + " -> " + type
                + " switchOem=" + switchOem + " persist=" + persist);
        if (active != null) {
            active.deactivate();
            if (activeType == SourceType.LOCAL || activeType == SourceType.RADIO) {
                abandonAudioFocus();
            }
        }
        activeType = type;
        active = sourceFor(type);
        if (listener != null) {
            listener.onActiveSourceChanged(type, persist);
        }
        active.activate();
        if (type == SourceType.BLUETOOTH && switchOem) {
            bluetooth.requestOemSwitch();
        }
    }

    boolean playLocalTrack(int index) {
        if (activeType != SourceType.LOCAL) {
            return false;
        }
        if (!requestAudioFocus()) {
            Log.w(TAG, "Audio focus denied for local playback");
            return false;
        }
        local.playTrack(index);
        return true;
    }

    boolean playLocalQueue(List<String> paths, String startPath) {
        if (activeType != SourceType.LOCAL) {
            return false;
        }
        if (!requestAudioFocus()) {
            Log.w(TAG, "Audio focus denied for local playback");
            return false;
        }
        boolean started = local.playQueue(paths, startPath);
        if (!started) {
            abandonAudioFocus();
        }
        return started;
    }

    void play() {
        if (active == null) {
            return;
        }
        Log.d(TAG, "source play type=" + activeType);
        if (activeType == SourceType.LOCAL) {
            if (!requestAudioFocus()) {
                Log.w(TAG, "Audio focus denied for local playback");
                return;
            }
            active.play();
            if (!local.hasCurrentTrack()) {
                abandonAudioFocus();
            }
            return;
        }
        active.play();
    }

    void pause() {
        Log.d(TAG, "source pause type=" + activeType);
        if (active != null) {
            active.pause();
        }
        if (activeType == SourceType.LOCAL || activeType == SourceType.RADIO) {
            abandonAudioFocus();
        }
    }

    void stop() {
        Log.d(TAG, "source stop type=" + activeType);
        if (active != null) {
            active.stop();
        }
        if (activeType == SourceType.LOCAL || activeType == SourceType.RADIO) {
            abandonAudioFocus();
        }
    }

    void next() {
        if (active == null) {
            return;
        }
        if (activeType == SourceType.LOCAL) {
            if (!requestAudioFocus()) {
                return;
            }
            active.next();
            if (!local.hasCurrentTrack()) {
                abandonAudioFocus();
            }
            return;
        }
        active.next();
    }

    void previous() {
        if (active == null) {
            return;
        }
        if (activeType == SourceType.LOCAL) {
            if (!requestAudioFocus()) {
                return;
            }
            active.previous();
            if (!local.hasCurrentTrack()) {
                abandonAudioFocus();
            }
            return;
        }
        active.previous();
    }

    void seek(long positionMs) {
        if (active != null) {
            active.seek(positionMs);
        }
    }

    void rescanLocal() {
        local.rescan();
    }

    RadioState getRadioState() {
        return radio.getState();
    }

    void tuneRadio(int freq) {
        if (activeType == SourceType.RADIO) {
            radio.tune(freq);
        }
    }

    void setRadioBand(int band) {
        if (activeType == SourceType.RADIO) {
            radio.setBand(band);
        }
    }

    void toggleRadioScan() {
        if (activeType == SourceType.RADIO) {
            radio.toggleScan();
        }
    }

    void radioStep(int direction) {
        if (activeType == SourceType.RADIO) {
            radio.step(direction);
        }
    }

    List<LocalSource.Track> getLocalTracks() {
        return local.getTracks();
    }

    String getLocalLibraryStatus() {
        return local.getStatus();
    }

    void destroy() {
        abandonAudioFocus();
        if (active != null) {
            active.deactivate();
        }
        bluetooth.destroy();
        local.destroy();
        radio.destroy();
        active = null;
        listener = null;
    }

    @Override
    public void onNowPlaying(MediaSource source, NowPlaying state) {
        if (source != active || listener == null) {
            return;
        }
        listener.onNowPlaying(state);
    }

    private MediaSource sourceFor(SourceType type) {
        switch (type) {
            case LOCAL:
                return local;
            case RADIO:
                return radio;
            case BLUETOOTH:
            default:
                return bluetooth;
        }
    }

    private boolean requestAudioFocus() {
        if (audioFocusHeld) {
            return true;
        }
        int result = audioManager.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN);
        audioFocusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        Log.d(TAG, "requestAudioFocus result=" + result + " active=" + activeType);
        return audioFocusHeld;
    }

    private void abandonAudioFocus() {
        if (!audioFocusHeld) {
            return;
        }
        audioFocusHeld = false;
        audioManager.abandonAudioFocus(focusChangeListener);
        Log.d(TAG, "abandonAudioFocus active=" + activeType);
    }
}
