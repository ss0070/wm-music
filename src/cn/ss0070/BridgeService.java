package cn.ss0070;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import java.util.List;

public class BridgeService extends Service {
    private static final String TAG = "BtAutoSwitch";

    public static final String ACTION_ENABLE = "cn.ss0070.action.ENABLE";
    public static final String ACTION_SWITCH_BLUETOOTH = "cn.ss0070.action.SWITCH_BLUETOOTH";
    private static final String ACTION_CMD_PLAY = "cn.ss0070.action.PLAY";
    private static final String ACTION_CMD_PAUSE = "cn.ss0070.action.PAUSE";
    private static final String ACTION_CMD_NEXT = "cn.ss0070.action.NEXT";
    private static final String ACTION_CMD_PREVIOUS = "cn.ss0070.action.PREVIOUS";

    private static final String PREFS_NAME = "bridge_prefs";
    private static final String PREF_ACTIVE_SOURCE = "active_source";

    private static final int NOTIFICATION_ID = 1001;
    private static final long BLUETOOTH_RESTORE_POLL_MS = 1000L;

    private static final long SESSION_ACTIONS =
            PlaybackState.ACTION_PLAY
                    | PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_PLAY_PAUSE
                    | PlaybackState.ACTION_STOP
                    | PlaybackState.ACTION_SKIP_TO_NEXT
                    | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                    | PlaybackState.ACTION_SEEK_TO;

    public interface UiListener {
        void onNowPlaying(NowPlaying state);

        void onSourceChanged(SourceType source);

        void onLocalLibraryChanged(List<LocalSource.Track> tracks, String status);

        void onRadioState(RadioState state);
    }

    public final class LocalBinder extends Binder {
        public BridgeService getService() {
            return BridgeService.this;
        }
    }

    private final LocalBinder binder = new LocalBinder();

    private Handler mainHandler;
    private HandlerThread workerThread;
    private Handler workerHandler;
    private SourceManager sourceManager;
    private H2MediaNotifier h2Notifier;
    private ClusterController clusterController;
    private SteeringWheelKeys steeringWheelKeys;

    private MediaSession session;
    private UiListener uiListener;
    private NowPlaying currentState;
    private boolean foregroundStarted;
    private boolean sourceInitialized;

    private String currentTitle = "";
    private String currentArtist = "";
    private String currentAlbum = "";
    private long currentDurationMs;
    private int currentPlaybackState = PlaybackState.STATE_STOPPED;
    private boolean metadataPublished;

    private String lastMetadataTitle = "";
    private String lastMetadataArtist = "";
    private String lastMetadataAlbum = "";
    private long lastMetadataDuration = -1;
    private int lastSessionState = -1;
    private long lastReportedPosition = -1;

    private String lastNotifTitle = "";
    private String lastNotifText = "";
    private boolean lastNotifPlaying;
    private boolean bluetoothReceiverRegistered;

    private final Runnable bluetoothRestoreTask = new Runnable() {
        @Override
        public void run() {
            if (!shouldRestoreBluetoothSource()) {
                return;
            }
            if (BluetoothSource.isBluetoothAudioConnected()) {
                restoreBluetoothSource();
            } else if (mainHandler != null) {
                mainHandler.postDelayed(this, BLUETOOTH_RESTORE_POLL_MS);
            }
        }
    };

    private final BroadcastReceiver bluetoothConnectionReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent != null ? intent.getAction() : null;
            Log.d(TAG, "Bluetooth broadcast " + action);
            if (shouldRestoreBluetoothSource() && BluetoothSource.isBluetoothAudioConnected()) {
                restoreBluetoothSource();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        mainHandler = new Handler(Looper.getMainLooper());
        workerThread = new HandlerThread("BtBridgeWorker");
        workerThread.start();
        workerHandler = new Handler(workerThread.getLooper());
        h2Notifier = new H2MediaNotifier(this);
        sourceManager = new SourceManager(this, mainHandler, workerHandler);
        sourceManager.setListener(new SourceManager.Listener() {
            @Override
            public void onActiveSourceChanged(SourceType source, boolean persist) {
                if (persist) {
                    saveActiveSource(source);
                }
                h2Notifier.reset();
                resetSessionForSourceSwitch();
                currentState = new NowPlaying(source);
                if (clusterController != null) {
                    clusterController.update(currentState);
                }
                if (uiListener != null) {
                    uiListener.onSourceChanged(source);
                    uiListener.onNowPlaying(currentState);
                }
                Log.d(TAG, "Active source=" + source.key);
                scheduleBluetoothSourceRestore();
            }

            @Override
            public void onNowPlaying(NowPlaying state) {
                handleNowPlaying(state);
            }

            @Override
            public void onLocalLibraryChanged(List<LocalSource.Track> tracks, String status) {
                if (uiListener != null) {
                    uiListener.onLocalLibraryChanged(tracks, status);
                }
            }

            @Override
            public void onRadioState(RadioState state) {
                if (uiListener != null) {
                    uiListener.onRadioState(state);
                }
            }
        });
        IntentFilter bluetoothFilter = new IntentFilter();
        bluetoothFilter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        bluetoothFilter.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
        bluetoothFilter.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        bluetoothFilter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        bluetoothFilter.addAction("android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED");
        registerReceiver(bluetoothConnectionReceiver, bluetoothFilter);
        bluetoothReceiverRegistered = true;
        createMediaSession();
        clusterController = new ClusterController(this, mainHandler, new ClusterController.ControlListener() {
            @Override
            public void onPrevious() {
                previous();
            }

            @Override
            public void onPlayPause() {
                togglePlayPause();
            }

            @Override
            public void onNext() {
                next();
            }
        });
        clusterController.start();
        steeringWheelKeys = new SteeringWheelKeys(mainHandler, new SteeringWheelKeys.Listener() {
            @Override
            public void onPrevious() {
                if (canHandleSteeringKey("previous") && sourceManager != null) {
                    sourceManager.previous();
                }
            }

            @Override
            public void onPlayPause() {
                if (canHandleSteeringKey("playPause")) {
                    togglePlayPause();
                }
            }

            @Override
            public void onNext() {
                if (canHandleSteeringKey("next") && sourceManager != null) {
                    sourceManager.next();
                }
            }

            @Override
            public void onPlay() {
                if (canHandleSteeringKey("play") && sourceManager != null) {
                    sourceManager.play();
                }
            }

            @Override
            public void onPause() {
                if (canHandleSteeringKey("pause") && sourceManager != null) {
                    sourceManager.pause();
                }
            }
        });
        steeringWheelKeys.start();
    }

    private boolean canHandleSteeringKey(String action) {
        SourceType source = sourceManager != null ? sourceManager.getActiveSource() : null;
        if (source == SourceType.LOCAL) {
            return true;
        }
        // OEM music and radio services subscribe to Service.Input and handle their own keys.
        Log.d(TAG, "Steering " + action + " ignored for source=" + source);
        return false;
    }

    private void createMediaSession() {
        session = new MediaSession(this, "BtAutoSwitchBridge");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                Log.d(TAG, "MediaSession.onPlay");
                if (sourceManager != null) {
                    sourceManager.play();
                }
            }

            @Override
            public void onPause() {
                Log.d(TAG, "MediaSession.onPause");
                if (sourceManager != null) {
                    sourceManager.pause();
                }
            }

            @Override
            public void onStop() {
                Log.d(TAG, "MediaSession.onStop");
                if (sourceManager != null) {
                    sourceManager.stop();
                }
            }

            @Override
            public void onSkipToNext() {
                Log.d(TAG, "MediaSession.onSkipToNext");
                if (sourceManager != null) {
                    sourceManager.next();
                }
            }

            @Override
            public void onSkipToPrevious() {
                Log.d(TAG, "MediaSession.onSkipToPrevious");
                if (sourceManager != null) {
                    sourceManager.previous();
                }
            }

            @Override
            public void onSeekTo(long pos) {
                Log.d(TAG, "MediaSession.onSeekTo " + pos);
                if (sourceManager != null) {
                    sourceManager.seek(pos);
                }
            }
        }, mainHandler);
        session.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        ensureForeground();
        String action = intent != null ? intent.getAction() : null;
        Log.d(TAG, "onStartCommand action=" + action);
        if (!sourceInitialized) {
            sourceInitialized = true;
            if (ACTION_SWITCH_BLUETOOTH.equals(action)) {
                sourceManager.setActiveSource(SourceType.BLUETOOTH, true);
            } else {
                SourceType saved = loadActiveSource();
                if (saved == SourceType.BLUETOOTH && !sourceManager.isBluetoothConnected()) {
                    Log.d(TAG, "Bluetooth not connected, defaulting to local source");
                    sourceManager.setActiveSource(SourceType.LOCAL, false, false);
                } else {
                    boolean switchOem = ACTION_ENABLE.equals(action) && saved == SourceType.BLUETOOTH;
                    sourceManager.setActiveSource(saved, switchOem);
                }
            }
        } else if (ACTION_SWITCH_BLUETOOTH.equals(action)) {
            sourceManager.setActiveSource(SourceType.BLUETOOTH, true);
        }
        if (ACTION_ENABLE.equals(action)) {
            Log.d(TAG, "bridge enable requested");
        } else if (ACTION_SWITCH_BLUETOOTH.equals(action)) {
            Log.d(TAG, "bluetooth switch requested");
        } else if (ACTION_CMD_PLAY.equals(action)) {
            sourceManager.play();
        } else if (ACTION_CMD_PAUSE.equals(action)) {
            sourceManager.pause();
        } else if (ACTION_CMD_NEXT.equals(action)) {
            sourceManager.next();
        } else if (ACTION_CMD_PREVIOUS.equals(action)) {
            sourceManager.previous();
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        if (mainHandler != null) {
            mainHandler.removeCallbacks(bluetoothRestoreTask);
        }
        if (bluetoothReceiverRegistered) {
            try {
                unregisterReceiver(bluetoothConnectionReceiver);
            } catch (Throwable ignored) {
            }
            bluetoothReceiverRegistered = false;
        }
        if (steeringWheelKeys != null) {
            steeringWheelKeys.stop();
            steeringWheelKeys = null;
        }
        if (clusterController != null) {
            clusterController.destroy();
            clusterController = null;
        }
        if (sourceManager != null) {
            sourceManager.destroy();
        }
        if (mainHandler != null) {
            mainHandler.removeCallbacksAndMessages(null);
        }
        if (session != null) {
            session.setCallback(null);
            session.setActive(false);
            session.release();
            session = null;
        }
        if (workerThread != null) {
            workerThread.quitSafely();
        }
        uiListener = null;
        stopForeground(true);
        super.onDestroy();
    }

    public void setUiListener(UiListener listener) {
        uiListener = listener;
    }

    public SourceType getActiveSource() {
        return sourceManager != null ? sourceManager.getActiveSource() : SourceType.BLUETOOTH;
    }

    public NowPlaying getNowPlaying() {
        return currentState;
    }

    public List<LocalSource.Track> getLocalTracks() {
        return sourceManager != null ? sourceManager.getLocalTracks() : null;
    }

    public String getLocalLibraryStatus() {
        return sourceManager != null ? sourceManager.getLocalLibraryStatus() : "";
    }

    public RadioState getRadioState() {
        return sourceManager != null ? sourceManager.getRadioState() : new RadioState();
    }

    public void setActiveSource(SourceType type, boolean switchOem) {
        if (sourceManager == null) {
            return;
        }
        if (type == null) {
            type = SourceType.BLUETOOTH;
        }
        if (sourceManager.getActiveSource() == type) {
            saveActiveSource(type);
        }
        sourceManager.setActiveSource(type, switchOem);
        scheduleBluetoothSourceRestore();
    }

    private boolean shouldRestoreBluetoothSource() {
        return sourceManager != null
                && sourceManager.getActiveSource() == SourceType.LOCAL
                && loadActiveSource() == SourceType.BLUETOOTH;
    }

    private void restoreBluetoothSource() {
        if (!shouldRestoreBluetoothSource()) {
            return;
        }
        Log.d(TAG, "Bluetooth audio connected, restoring bluetooth source");
        if (mainHandler != null) {
            mainHandler.removeCallbacks(bluetoothRestoreTask);
        }
        sourceManager.setActiveSource(SourceType.BLUETOOTH, true);
    }

    private void scheduleBluetoothSourceRestore() {
        if (mainHandler == null) {
            return;
        }
        mainHandler.removeCallbacks(bluetoothRestoreTask);
        if (shouldRestoreBluetoothSource() && !BluetoothSource.isBluetoothAudioConnected()) {
            mainHandler.postDelayed(bluetoothRestoreTask, BLUETOOTH_RESTORE_POLL_MS);
        }
    }

    public void play() {
        if (sourceManager != null) {
            sourceManager.play();
        }
    }

    public void pause() {
        if (sourceManager != null) {
            sourceManager.pause();
        }
    }

    public void next() {
        if (sourceManager != null) {
            sourceManager.next();
        }
    }

    public void previous() {
        if (sourceManager != null) {
            sourceManager.previous();
        }
    }

    public void seek(long positionMs) {
        if (sourceManager != null) {
            sourceManager.seek(positionMs);
        }
    }

    private void togglePlayPause() {
        if (sourceManager == null) {
            return;
        }
        boolean playing = currentState != null && currentState.playing;
        Log.d(TAG, "togglePlayPause playing=" + playing);
        if (playing) {
            sourceManager.pause();
        } else {
            sourceManager.play();
        }
    }

    public boolean playLocalTrack(int index) {
        return sourceManager != null && sourceManager.playLocalTrack(index);
    }

    public boolean playLocalQueue(List<String> paths, String startPath) {
        return sourceManager != null && sourceManager.playLocalQueue(paths, startPath);
    }

    public void rescanLocal() {
        if (sourceManager != null) {
            sourceManager.rescanLocal();
        }
    }

    public void setRadioBand(int band) {
        if (sourceManager != null) {
            sourceManager.setRadioBand(band);
        }
    }

    public void toggleRadioScan() {
        if (sourceManager != null) {
            sourceManager.toggleRadioScan();
        }
    }

    public void tuneRadio(int freq) {
        if (sourceManager != null) {
            sourceManager.tuneRadio(freq);
        }
    }

    public void radioStep(int direction) {
        if (sourceManager != null) {
            sourceManager.radioStep(direction);
        }
    }

    private void handleNowPlaying(NowPlaying state) {
        if (state == null) {
            return;
        }
        currentState = state;
        if (clusterController != null) {
            clusterController.update(state);
        }
        if (uiListener != null) {
            uiListener.onNowPlaying(state);
        }
        String title = clean(state.title);
        if (title.length() == 0) {
            String message = clean(state.message);
            showWaiting(state.source, message.length() > 0 ? message : "等待播放");
            return;
        }
        String artist = clean(state.artist);
        String album = clean(state.album);
        long durationMs = Math.max(0, state.durationMs);
        boolean playing = state.playing;

        if (!metadataPublished
                || !title.equals(lastMetadataTitle)
                || !artist.equals(lastMetadataArtist)
                || !album.equals(lastMetadataAlbum)
                || durationMs != lastMetadataDuration) {
            publishMetadata(title, artist, album, durationMs);
        }

        currentTitle = title;
        currentArtist = artist;
        currentAlbum = album;
        currentDurationMs = durationMs;

        int stateCode = playing
                ? PlaybackState.STATE_PLAYING
                : PlaybackState.STATE_PAUSED;
        currentPlaybackState = stateCode;
        long positionMs = Math.max(0, state.positionMs);
        boolean stateNeeded = stateCode != lastSessionState
                || playing
                || Math.abs(positionMs - lastReportedPosition) >= 500;
        if (stateNeeded) {
            publishPlaybackState(stateCode, playing, positionMs);
        }

        if (h2Notifier != null) {
            h2Notifier.update(state);
        }

        updatePlaybackNotification(title, artist, album, playing);
    }

    private void resetSessionForSourceSwitch() {
        currentTitle = "";
        currentArtist = "";
        currentAlbum = "";
        currentDurationMs = 0;
        currentPlaybackState = PlaybackState.STATE_STOPPED;
        metadataPublished = false;
        lastMetadataTitle = "";
        lastMetadataArtist = "";
        lastMetadataAlbum = "";
        lastMetadataDuration = -1;
        lastSessionState = -1;
        lastReportedPosition = -1;
        if (session != null) {
            session.setMetadata(new MediaMetadata.Builder().build());
            publishPlaybackState(PlaybackState.STATE_STOPPED, false, 0);
        }
        publishNotification("车载音乐", "正在切换音源…", false);
    }

    private void showWaiting(SourceType source, String text) {
        if (metadataPublished || currentTitle.length() > 0) {
            currentTitle = "";
            currentArtist = "";
            currentAlbum = "";
            currentDurationMs = 0;
            currentPlaybackState = PlaybackState.STATE_STOPPED;
            metadataPublished = false;
            lastMetadataTitle = "";
            lastMetadataArtist = "";
            lastMetadataAlbum = "";
            lastMetadataDuration = -1;
            lastSessionState = -1;
            lastReportedPosition = -1;
            if (session != null) {
                session.setMetadata(new MediaMetadata.Builder().build());
                publishPlaybackState(PlaybackState.STATE_STOPPED, false, 0);
            }
            if (h2Notifier != null) {
                h2Notifier.reset();
            }
        }
        publishNotification("车载音乐", text, false);
    }

    private void publishMetadata(String title, String artist, String album, long durationMs) {
        if (session == null) {
            return;
        }
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, Math.max(0, durationMs))
                .build();
        session.setMetadata(metadata);
        metadataPublished = true;
        lastMetadataTitle = title;
        lastMetadataArtist = artist;
        lastMetadataAlbum = album;
        lastMetadataDuration = durationMs;
    }

    private void publishPlaybackState(int stateCode, boolean playing, long positionMs) {
        if (session == null) {
            return;
        }
        PlaybackState state = new PlaybackState.Builder()
                .setActions(SESSION_ACTIONS)
                .setState(stateCode, Math.max(0, positionMs), playing ? 1.0f : 0.0f)
                .build();
        session.setPlaybackState(state);
        lastSessionState = stateCode;
        lastReportedPosition = positionMs;
    }

    private void updatePlaybackNotification(String title, String artist, String album, boolean playing) {
        String text;
        if (artist.length() > 0 && album.length() > 0) {
            text = artist + " - " + album;
        } else if (artist.length() > 0) {
            text = artist;
        } else if (album.length() > 0) {
            text = album;
        } else {
            text = "音乐播放中";
        }
        publishNotification(title, text, playing);
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private void ensureForeground() {
        if (foregroundStarted) {
            return;
        }
        Notification notification = buildNotification("车载音乐", "正在启动…", false);
        startForeground(NOTIFICATION_ID, notification);
        foregroundStarted = true;
        lastNotifTitle = "车载音乐";
        lastNotifText = "正在启动…";
        lastNotifPlaying = false;
    }

    private void publishNotification(String title, String text, boolean playing) {
        if (!foregroundStarted) {
            return;
        }
        if (TextUtils.equals(title, lastNotifTitle)
                && TextUtils.equals(text, lastNotifText)
                && playing == lastNotifPlaying) {
            return;
        }
        lastNotifTitle = title;
        lastNotifText = text;
        lastNotifPlaying = playing;
        startForeground(NOTIFICATION_ID, buildNotification(title, text, playing));
    }

    private int smallIcon() {
        int icon = getApplicationInfo().icon;
        return icon != 0 ? icon : android.R.drawable.ic_media_play;
    }

    private Notification buildNotification(String title, String text, boolean playing) {
        Notification.Action previous = action(
                android.R.drawable.ic_media_previous, "上一曲", 101, ACTION_CMD_PREVIOUS);
        Notification.Action playPause = playing
                ? action(android.R.drawable.ic_media_pause, "暂停", 102, ACTION_CMD_PAUSE)
                : action(android.R.drawable.ic_media_play, "播放", 103, ACTION_CMD_PLAY);
        Notification.Action next = action(
                android.R.drawable.ic_media_next, "下一曲", 104, ACTION_CMD_NEXT);

        PendingIntent contentIntent = PendingIntent.getActivity(
                this, 0,
                new Intent(this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder builder = new Notification.Builder(this)
                .setSmallIcon(smallIcon())
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setContentIntent(contentIntent)
                .addAction(previous)
                .addAction(playPause)
                .addAction(next);
        if (session != null) {
            builder.setStyle(new Notification.MediaStyle()
                    .setMediaSession(session.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2));
        }
        return builder.build();
    }

    private Notification.Action action(int icon, String title, int requestCode, String actionName) {
        PendingIntent pi = PendingIntent.getService(
                this, requestCode,
                new Intent(this, BridgeService.class).setAction(actionName),
                PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(icon, title, pi).build();
    }

    private SourceType loadActiveSource() {
        String key = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(PREF_ACTIVE_SOURCE, SourceType.BLUETOOTH.key);
        return SourceType.fromKey(key);
    }

    private void saveActiveSource(SourceType source) {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putString(PREF_ACTIVE_SOURCE, source.key)
                .apply();
    }
}
