package cn.ss0070;

import android.content.Context;
import android.os.Handler;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class RadioSource implements MediaSource {
    private static final String TAG = "BtAutoSwitch";

    private static final int STATE_BAND = 3;
    private static final int STATE_MIN_FREQ = 5;
    private static final int STATE_MAX_FREQ = 6;
    private static final int STATE_MANUAL_STEP = 7;
    private static final int STATE_FREQ = 16;
    private static final int STATE_SIGNAL = 17;
    private static final int STATE_STEREO = 18;
    private static final int STATE_MUTE = 23;
    private static final int STATE_ENABLE = 24;

    private static final int ACTION_NORMAL = 0;
    private static final int ACTION_AUTO_SCAN = 1;
    private static final int ACTION_PREVIEW_SCAN = 3;
    private static final int ACTION_SEEK_UP = 4;
    private static final int ACTION_SEEK_DOWN = 5;
    private static final int ACTION_STEP_UP = 6;
    private static final int ACTION_STEP_DOWN = 7;
    private static final int ACTION_SEEK_STOP = 12;

    private static final String MSG_CONNECTING = "正在连接广播服务…";
    private static final String MSG_UNAVAILABLE = "广播服务不可用";
    private static final String MSG_DISCONNECTED = "广播服务连接已断开";
    private static final String MSG_UNMUTE_BLOCKED = "暂时无法播放广播（可能被通话或语音占用）";
    private static final String MSG_WEAK_SIGNAL = "信号太弱，已自动静音";

    private static final long RECONNECT_DELAY_MS = 1800;

    interface StateListener {
        void onRadioState(RadioState state);
    }

    private final Context context;
    private final Handler mainHandler;
    private final Handler workerHandler;
    private final RadioClient client;

    private volatile Listener listener;
    private volatile StateListener stateListener;
    private volatile boolean active;
    private volatile boolean destroyed;
    private volatile RadioState snapshot = new RadioState();

    private final RadioState working = new RadioState();
    private boolean listenerRegistered;
    private boolean bindRequested;
    private boolean radioEnabled;
    private boolean radioEngaged;
    private int stationsBand = -1;
    private boolean pendingStationsRefresh;

    private final RadioClient.Listener remoteListener = new RadioClient.Listener() {
        @Override
        public void onStateChanged(final int type, final int value) {
            workerHandler.post(new Runnable() {
                @Override
                public void run() {
                    handleRemoteState(type, value);
                }
            });
        }

        @Override
        public void onActionChanged(final int action) {
            workerHandler.post(new Runnable() {
                @Override
                public void run() {
                    handleRemoteAction(action);
                }
            });
        }
    };

    private final Runnable refreshTask = new Runnable() {
        @Override
        public void run() {
            if (destroyed) {
                return;
            }
            if (!client.connect()) {
                if (working.connected) {
                    handleServiceLost();
                }
                return;
            }
            boolean fetchStations = pendingStationsRefresh;
            pendingStationsRefresh = false;
            if (refreshState(fetchStations)) {
                emit();
            }
        }
    };

    private final Runnable reconnectTask = new Runnable() {
        @Override
        public void run() {
            if (destroyed || !active) {
                return;
            }
            if (client.connect()) {
                onServiceAvailable();
            } else {
                ensureConnected();
                if (!client.isConnected()) {
                    scheduleReconnect();
                }
            }
        }
    };

    RadioSource(Context context, Handler mainHandler, Handler workerHandler) {
        this.context = context.getApplicationContext();
        this.mainHandler = mainHandler;
        this.workerHandler = workerHandler;
        this.client = new RadioClient();
        working.connected = false;
        working.message = MSG_CONNECTING;
        snapshot = working.copy();
    }

    @Override
    public SourceType type() {
        return SourceType.RADIO;
    }

    @Override
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    void setStateListener(StateListener listener) {
        this.stateListener = listener;
    }

    RadioState getState() {
        return snapshot;
    }

    @Override
    public void activate() {
        if (destroyed) {
            return;
        }
        active = true;
        workerHandler.post(new Runnable() {
            @Override
            public void run() {
                if (destroyed || !active) {
                    return;
                }
                startRadio();
            }
        });
    }

    @Override
    public void deactivate() {
        active = false;
        workerHandler.post(new Runnable() {
            @Override
            public void run() {
                stopRadio();
            }
        });
    }

    @Override
    public void play() {
        postIfActive(new Runnable() {
            @Override
            public void run() {
                doPlay();
            }
        });
    }

    @Override
    public void pause() {
        postIfActive(new Runnable() {
            @Override
            public void run() {
                doPause();
            }
        });
    }

    @Override
    public void stop() {
        postIfActive(new Runnable() {
            @Override
            public void run() {
                doStop();
            }
        });
    }

    @Override
    public void next() {
        postIfActive(new Runnable() {
            @Override
            public void run() {
                doSeek(true);
            }
        });
    }

    @Override
    public void previous() {
        postIfActive(new Runnable() {
            @Override
            public void run() {
                doSeek(false);
            }
        });
    }

    @Override
    public void seek(long positionMs) {
    }

    void tune(int freq) {
        final int target = freq;
        postIfActive(new Runnable() {
            @Override
            public void run() {
                doTune(target);
            }
        });
    }

    void setBand(int band) {
        final int target = band;
        postIfActive(new Runnable() {
            @Override
            public void run() {
                doSetBand(target);
            }
        });
    }

    void toggleScan() {
        postIfActive(new Runnable() {
            @Override
            public void run() {
                doToggleScan();
            }
        });
    }

    void step(int direction) {
        final int dir = direction;
        postIfActive(new Runnable() {
            @Override
            public void run() {
                doStep(dir);
            }
        });
    }

    @Override
    public void destroy() {
        destroyed = true;
        active = false;
        listener = null;
        stateListener = null;
        workerHandler.post(new Runnable() {
            @Override
            public void run() {
                destroyInternal();
            }
        });
    }

    private void postIfActive(Runnable task) {
        if (destroyed) {
            return;
        }
        workerHandler.post(new Runnable() {
            @Override
            public void run() {
                if (destroyed || !active) {
                    return;
                }
                task.run();
            }
        });
    }

    private void startRadio() {
        if (destroyed || !active) {
            return;
        }
        if (!ensureConnected()) {
            working.connected = false;
            working.message = MSG_CONNECTING;
            emit();
            return;
        }
        onServiceAvailable();
    }

    private void onServiceAvailable() {
        if (destroyed || !active || !client.isConnected()) {
            return;
        }
        workerHandler.removeCallbacks(reconnectTask);
        if (!listenerRegistered) {
            listenerRegistered = client.requestListener(remoteListener);
        }
        boolean freshEngage = !radioEngaged || !radioEnabled;
        if (freshEngage) {
            int band = client.getState(STATE_BAND);
            int freq = client.getState(STATE_FREQ);
            if (!client.isConnected()) {
                handleServiceLost();
                return;
            }
            if (freq <= 0) {
                int minFreq = client.getState(STATE_MIN_FREQ);
                if (minFreq > 0) {
                    client.setState(STATE_BAND, band);
                    client.setState(STATE_FREQ, minFreq);
                }
            }
            client.setState(STATE_ENABLE, 1);
            radioEnabled = true;
            working.message = "";
            boolean unmuteOk = client.setState(STATE_MUTE, 0);
            radioEngaged = true;
            if (!unmuteOk) {
                working.message = MSG_UNMUTE_BLOCKED;
            }
        }
        if (refreshState(true)) {
            emit();
            scheduleRefresh(320, false);
            scheduleRefresh(950, false);
        }
    }

    private void stopRadio() {
        workerHandler.removeCallbacks(refreshTask);
        workerHandler.removeCallbacks(reconnectTask);
        pendingStationsRefresh = false;
        if (client.isConnected()) {
            if (radioEngaged) {
                stopAction(client.getAction());
                client.setState(STATE_MUTE, 1);
                client.setState(STATE_ENABLE, 0);
            }
            if (listenerRegistered) {
                client.removeListener();
                listenerRegistered = false;
            }
        }
        radioEnabled = false;
        radioEngaged = false;
        working.connected = false;
        working.enabled = false;
        working.muted = true;
        working.action = ACTION_NORMAL;
        working.message = "";
        emit();
    }

    private void destroyInternal() {
        workerHandler.removeCallbacks(refreshTask);
        workerHandler.removeCallbacks(reconnectTask);
        pendingStationsRefresh = false;
        if (client.isConnected()) {
            if (radioEngaged) {
                stopAction(client.getAction());
                client.setState(STATE_MUTE, 1);
                client.setState(STATE_ENABLE, 0);
            }
            if (listenerRegistered) {
                client.removeListener();
                listenerRegistered = false;
            }
        }
        listenerRegistered = false;
        radioEnabled = false;
        radioEngaged = false;
        bindRequested = false;
        client.unbind();
        client.clearRemote();
    }

    private boolean ensureConnected() {
        if (client.connect()) {
            return true;
        }
        if (!bindRequested) {
            bindRequested = true;
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (destroyed) {
                        bindRequested = false;
                        return;
                    }
                    boolean started = client.bind(context, new RadioClient.BindCallback() {
                        @Override
                        public void onConnected() {
                            workerHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    bindRequested = false;
                                    if (destroyed) {
                                        client.unbind();
                                        return;
                                    }
                                    onServiceAvailable();
                                }
                            });
                        }

                        @Override
                        public void onDisconnected() {
                            workerHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    bindRequested = false;
                                    handleServiceLost();
                                }
                            });
                        }
                    });
                    if (!started) {
                        workerHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                bindRequested = false;
                                if (destroyed) {
                                    return;
                                }
                                working.connected = false;
                                working.message = MSG_UNAVAILABLE;
                                emit();
                                if (active) {
                                    scheduleReconnect();
                                }
                            }
                        });
                    }
                }
            });
        }
        return false;
    }

    private void handleServiceLost() {
        if (destroyed) {
            return;
        }
        client.clearRemote();
        listenerRegistered = false;
        bindRequested = false;
        radioEnabled = false;
        radioEngaged = false;
        working.connected = false;
        working.enabled = false;
        working.muted = true;
        working.action = ACTION_NORMAL;
        working.message = MSG_DISCONNECTED;
        emit();
        if (active && !destroyed) {
            scheduleReconnect();
        }
    }

    private void scheduleReconnect() {
        if (destroyed || !active) {
            return;
        }
        workerHandler.removeCallbacks(reconnectTask);
        workerHandler.postDelayed(reconnectTask, RECONNECT_DELAY_MS);
    }

    private void stopAction(int action) {
        if (action == ACTION_SEEK_UP || action == ACTION_SEEK_DOWN) {
            client.setAction(ACTION_SEEK_STOP);
        } else if (action == ACTION_AUTO_SCAN) {
            client.setAction(ACTION_NORMAL);
        } else if (action == ACTION_PREVIEW_SCAN) {
            client.setAction(ACTION_PREVIEW_SCAN);
        }
    }

    private void doPlay() {
        if (!ensureConnected()) {
            emit();
            return;
        }
        boolean ok = client.setState(STATE_MUTE, 0);
        radioEngaged = true;
        working.message = ok ? "" : MSG_UNMUTE_BLOCKED;
        if (refreshState(false)) {
            emit();
            scheduleRefresh(320, false);
        }
    }

    private void doPause() {
        if (!ensureConnected()) {
            emit();
            return;
        }
        stopAction(client.getAction());
        client.setState(STATE_MUTE, 1);
        working.message = "";
        if (refreshState(false)) {
            emit();
            scheduleRefresh(320, false);
        }
    }

    private void doStop() {
        if (!ensureConnected()) {
            emit();
            return;
        }
        stopAction(client.getAction());
        client.setState(STATE_MUTE, 1);
        working.message = "";
        if (refreshState(false)) {
            emit();
            scheduleRefresh(320, false);
        }
    }

    private void doSeek(boolean forward) {
        if (!ensureConnected()) {
            emit();
            return;
        }
        int action = client.getAction();
        boolean wasActive = action == ACTION_AUTO_SCAN || action == ACTION_PREVIEW_SCAN
                || action == ACTION_SEEK_UP || action == ACTION_SEEK_DOWN;
        if (action == ACTION_AUTO_SCAN) {
            client.setAction(ACTION_NORMAL);
        } else if (action == ACTION_PREVIEW_SCAN) {
            client.setAction(ACTION_PREVIEW_SCAN);
        } else if (action == ACTION_SEEK_UP || action == ACTION_SEEK_DOWN) {
            client.setAction(ACTION_SEEK_STOP);
        }
        if (!wasActive) {
            client.setAction(forward ? ACTION_SEEK_UP : ACTION_SEEK_DOWN);
        }
        working.message = "";
        if (refreshState(false)) {
            emit();
            scheduleRefresh(350, false);
        }
    }

    private void doTune(int freq) {
        if (freq <= 0) {
            return;
        }
        if (!ensureConnected()) {
            emit();
            return;
        }
        stopAction(client.getAction());
        client.setState(STATE_FREQ, freq);
        working.message = "";
        if (working.muted) {
            boolean ok = client.setState(STATE_MUTE, 0);
            if (!ok) {
                working.message = MSG_UNMUTE_BLOCKED;
            }
        }
        working.freq = freq;
        working.stationName = findStationName(working.band, freq, working.stations);
        emit();
        scheduleRefresh(300, false);
    }

    private void doSetBand(int band) {
        if (band != 0 && band != 1) {
            return;
        }
        if (!ensureConnected()) {
            emit();
            return;
        }
        stopAction(client.getAction());
        client.setState(STATE_BAND, band);
        working.band = band;
        working.freq = 0;
        working.stationName = "";
        working.message = "";
        stationsBand = -1;
        fetchStationsForBand(band);
        emit();
        scheduleRefresh(350, true);
    }

    private void doToggleScan() {
        if (!ensureConnected()) {
            emit();
            return;
        }
        int action = client.getAction();
        if (action == ACTION_AUTO_SCAN) {
            client.setAction(ACTION_NORMAL);
            working.message = "";
        } else {
            if (action == ACTION_PREVIEW_SCAN) {
                client.setAction(ACTION_PREVIEW_SCAN);
            } else if (action == ACTION_SEEK_UP || action == ACTION_SEEK_DOWN) {
                client.setAction(ACTION_SEEK_STOP);
            }
            boolean blocked = false;
            if (working.muted) {
                boolean ok = client.setState(STATE_MUTE, 0);
                if (!ok) {
                    blocked = true;
                    working.message = MSG_UNMUTE_BLOCKED;
                }
            }
            if (!blocked) {
                working.message = "";
            }
            client.setAction(ACTION_AUTO_SCAN);
        }
        if (refreshState(false)) {
            emit();
            scheduleRefresh(350, false);
        }
    }

    private void doStep(int direction) {
        if (!ensureConnected()) {
            emit();
            return;
        }
        int action = client.getAction();
        if (action == ACTION_AUTO_SCAN) {
            client.setAction(ACTION_NORMAL);
        } else if (action == ACTION_PREVIEW_SCAN) {
            client.setAction(ACTION_PREVIEW_SCAN);
        } else if (action == ACTION_SEEK_UP || action == ACTION_SEEK_DOWN) {
            client.setAction(ACTION_SEEK_STOP);
        }
        client.setAction(direction > 0 ? ACTION_STEP_UP : ACTION_STEP_DOWN);
        working.message = "";
        if (refreshState(false)) {
            emit();
            scheduleRefresh(300, false);
        }
    }

    private boolean refreshState(boolean fetchStations) {
        if (!client.isConnected()) {
            handleServiceLost();
            return false;
        }
        int band = client.getState(STATE_BAND);
        int freq = client.getState(STATE_FREQ);
        int minFreq = client.getState(STATE_MIN_FREQ);
        int maxFreq = client.getState(STATE_MAX_FREQ);
        int step = client.getState(STATE_MANUAL_STEP);
        int signal = client.getState(STATE_SIGNAL);
        int stereo = client.getState(STATE_STEREO);
        int mute = client.getState(STATE_MUTE);
        int action = client.getAction();
        RadioClient.Station cur = client.getCurStation();
        if (!client.isConnected()) {
            handleServiceLost();
            return false;
        }
        working.connected = true;
        working.band = band;
        working.freq = freq;
        working.minFreq = minFreq;
        working.maxFreq = maxFreq;
        if (step > 0) {
            working.step = step;
        }
        working.signal = signal;
        working.stereo = stereo != 0;
        working.muted = mute != 0;
        working.action = action;
        working.enabled = radioEnabled;
        if (fetchStations || stationsBand != band) {
            fetchStationsForBand(band);
        }
        String name = cur != null ? cur.name.trim() : "";
        if (name.length() > 0) {
            working.stationName = name;
        } else {
            working.stationName = findStationName(band, freq, working.stations);
        }
        if (working.message.startsWith("正在连接") || working.message.startsWith("广播服务")) {
            working.message = "";
        }
        return true;
    }

    private void fetchStationsForBand(int band) {
        List<RadioClient.Station> list = client.getValidStation(band);
        if (list == null) {
            list = Collections.emptyList();
        } else {
            list = Collections.unmodifiableList(new ArrayList<>(list));
        }
        working.stations = list;
        stationsBand = band;
    }

    private void handleRemoteState(int type, int value) {
        if (destroyed || !active) {
            return;
        }
        switch (type) {
            case 2:
            case 3:
            case 16: {
                if (!client.isConnected()) {
                    handleServiceLost();
                    return;
                }
                int oldBand = working.band;
                if (refreshState(false)) {
                    if (oldBand != working.band) {
                        fetchStationsForBand(working.band);
                    }
                    if (working.message.startsWith("信号太弱")) {
                        working.message = "";
                    }
                    emit();
                }
                break;
            }
            case 17:
                working.signal = value;
                emit();
                break;
            case 18:
                working.stereo = value != 0;
                emit();
                break;
            case 19:
                if (!client.isConnected()) {
                    handleServiceLost();
                    return;
                }
                fetchStationsForBand(working.band);
                working.stationName = findStationName(working.band, working.freq, working.stations);
                emit();
                break;
            case 21:
                if (!client.isConnected()) {
                    handleServiceLost();
                    return;
                }
                if (refreshState(false)) {
                    emit();
                }
                break;
            case 23:
                working.muted = value != 0;
                if (!working.muted
                        && (working.message.startsWith("暂时无法") || working.message.startsWith("信号太弱"))) {
                    working.message = "";
                }
                emit();
                break;
            case 24:
                radioEnabled = value != 0;
                working.enabled = radioEnabled;
                emit();
                break;
            case 45:
                if (value != 0) {
                    working.message = MSG_WEAK_SIGNAL;
                } else if (MSG_WEAK_SIGNAL.equals(working.message)) {
                    working.message = "";
                }
                emit();
                break;
            default:
                break;
        }
    }

    private void handleRemoteAction(int action) {
        if (destroyed || !active) {
            return;
        }
        int oldAction = working.action;
        working.action = action;
        emit();
        boolean wasActive = oldAction == ACTION_AUTO_SCAN || oldAction == ACTION_PREVIEW_SCAN
                || oldAction == ACTION_SEEK_UP || oldAction == ACTION_SEEK_DOWN;
        if (action == ACTION_NORMAL && wasActive) {
            boolean fetchStations = oldAction == ACTION_AUTO_SCAN || oldAction == ACTION_PREVIEW_SCAN;
            scheduleRefresh(260, fetchStations);
        }
    }

    private void scheduleRefresh(long delayMs, boolean fetchStations) {
        if (destroyed) {
            return;
        }
        if (fetchStations) {
            pendingStationsRefresh = true;
        }
        workerHandler.removeCallbacks(refreshTask);
        workerHandler.postDelayed(refreshTask, delayMs);
    }

    private static String findStationName(int band, int freq, List<RadioClient.Station> stations) {
        if (freq <= 0 || stations == null) {
            return "";
        }
        for (RadioClient.Station station : stations) {
            if (station.freq == freq) {
                String name = station.name != null ? station.name.trim() : "";
                if (name.length() > 0) {
                    return name;
                }
            }
        }
        return "";
    }

    private void emit() {
        working.enabled = radioEnabled;
        final RadioState state = working.copy();
        snapshot = state;
        final StateListener currentStateListener = stateListener;
        if (currentStateListener != null) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    StateListener listenerNow = stateListener;
                    if (listenerNow == currentStateListener) {
                        listenerNow.onRadioState(state);
                    }
                }
            });
        }
        if (active) {
            final Listener currentListener = listener;
            if (currentListener != null) {
                final NowPlaying nowPlaying = buildNowPlaying(state);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        Listener listenerNow = listener;
                        if (active && listenerNow == currentListener) {
                            listenerNow.onNowPlaying(RadioSource.this, nowPlaying);
                        }
                    }
                });
            }
        }
    }

    private static NowPlaying buildNowPlaying(RadioState state) {
        NowPlaying nowPlaying = new NowPlaying(SourceType.RADIO);
        if (!state.connected) {
            nowPlaying.message = state.message.length() > 0 ? state.message : MSG_CONNECTING;
            nowPlaying.playing = false;
            return nowPlaying;
        }
        if (state.freq <= 0) {
            nowPlaying.message = "正在调谐广播…";
            nowPlaying.playing = false;
            return nowPlaying;
        }
        String name = state.stationName != null ? state.stationName.trim() : "";
        String band = state.bandLabel();
        String frequency = state.frequencyText();
        if (name.length() > 0) {
            nowPlaying.title = name;
            nowPlaying.artist = "本地广播 · " + band + " " + frequency;
        } else {
            nowPlaying.title = band + " " + frequency;
            nowPlaying.artist = "本地广播";
        }
        nowPlaying.mediaId = "radio:" + state.band + ":" + state.freq;
        nowPlaying.playing = state.isPlaying();
        nowPlaying.durationMs = 0;
        nowPlaying.positionMs = 0;
        if (state.message.length() > 0) {
            nowPlaying.message = state.message;
        }
        return nowPlaying;
    }
}
