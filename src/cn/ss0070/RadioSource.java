package cn.ss0070;

import android.content.Context;
import android.os.Handler;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class RadioSource implements MediaSource {
    private static final String TAG = "BtAutoSwitch";

    private static final String SOURCE_SERVICE = "yf.sourceswitch";
    private static final String SOURCE_DESCRIPTOR = "com.yftech.mainmanager.ISourceManager";
    private static final int SOURCE_ID_RADIO = 3;
    private static final int SOURCE_SEAT_FRONT = 0;
    private static final int TRANSACTION_REQUEST_SOURCE = 2;
    private static final int TRANSACTION_RELEASE_SOURCE = 3;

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
    private static final String MSG_AM_UNSUPPORTED = "当前系统仅支持 FM，AM 暂不可用";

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
    private boolean radioSourceHeld;
    private int stationsBand = -1;
    private boolean pendingStationsRefresh;
    private boolean resumeAfterScan;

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

    private boolean requestRadioSource() {
        IBinder service = resolveSourceService();
        if (service == null) {
            Log.w(TAG, "radio source service unavailable");
            radioSourceHeld = false;
            return false;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SOURCE_DESCRIPTOR);
            data.writeInt(SOURCE_ID_RADIO);
            data.writeInt(SOURCE_SEAT_FRONT);
            data.writeInt(0);
            data.writeStrongBinder(null);
            if (!service.transact(TRANSACTION_REQUEST_SOURCE, data, reply, 0)) {
                Log.w(TAG, "radio requestSource not handled");
                radioSourceHeld = false;
                return false;
            }
            reply.readException();
            boolean ok = reply.readInt() != 0;
            radioSourceHeld = ok;
            Log.d(TAG, "radio requestSource ok=" + ok);
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "radio requestSource failed", t);
            radioSourceHeld = false;
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private void releaseRadioSource() {
        if (!radioSourceHeld) {
            return;
        }
        radioSourceHeld = false;
        IBinder service = resolveSourceService();
        if (service == null) {
            Log.w(TAG, "radio releaseSource service unavailable");
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(SOURCE_DESCRIPTOR);
            data.writeInt(SOURCE_ID_RADIO);
            data.writeInt(SOURCE_SEAT_FRONT);
            data.writeInt(0);
            if (!service.transact(TRANSACTION_RELEASE_SOURCE, data, reply, 0)) {
                Log.w(TAG, "radio releaseSource not handled");
                return;
            }
            reply.readException();
            boolean ok = reply.readInt() != 0;
            Log.d(TAG, "radio releaseSource ok=" + ok);
        } catch (Throwable t) {
            Log.w(TAG, "radio releaseSource failed", t);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static IBinder resolveSourceService() {
        try {
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            Method getService = serviceManager.getMethod("getService", String.class);
            Object result = getService.invoke(null, SOURCE_SERVICE);
            if (result instanceof IBinder) {
                return (IBinder) result;
            }
        } catch (Throwable t) {
            Log.w(TAG, "source service lookup failed", t);
        }
        return null;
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
            requestRadioSource();
            client.setState(STATE_ENABLE, 1);
            radioEnabled = true;
            working.message = "";
            boolean unmuteOk = client.setState(STATE_MUTE, 0);
            radioEngaged = true;
            if (unmuteOk) {
                working.muted = false;
            } else {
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
        releaseRadioSource();
        radioEnabled = false;
        radioEngaged = false;
        resumeAfterScan = false;
        working.connected = false;
        working.enabled = false;
        working.muted = true;
        working.action = ACTION_NORMAL;
        working.message = "";
        Log.d(TAG, "radio stopRadio");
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
        releaseRadioSource();
        listenerRegistered = false;
        radioEnabled = false;
        radioEngaged = false;
        resumeAfterScan = false;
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
        releaseRadioSource();
        listenerRegistered = false;
        bindRequested = false;
        radioEnabled = false;
        radioEngaged = false;
        resumeAfterScan = false;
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
        requestRadioSource();
        boolean ok = client.setState(STATE_MUTE, 0);
        radioEngaged = true;
        working.message = ok ? "" : MSG_UNMUTE_BLOCKED;
        if (ok) {
            working.muted = false;
            if (working.action == ACTION_AUTO_SCAN) {
                resumeAfterScan = true;
            }
        }
        Log.d(TAG, "radio doPlay ok=" + ok + " action=" + working.action);
        if (refreshState(false)) {
            if (ok) {
                working.muted = false;
            }
            emit();
            scheduleRefresh(320, false);
        }
    }

    private void doPause() {
        if (!ensureConnected()) {
            emit();
            return;
        }
        resumeAfterScan = false;
        stopAction(client.getAction());
        client.setState(STATE_MUTE, 1);
        working.muted = true;
        working.message = "";
        Log.d(TAG, "radio doPause");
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
        resumeAfterScan = false;
        stopAction(client.getAction());
        client.setState(STATE_MUTE, 1);
        releaseRadioSource();
        working.muted = true;
        working.message = "";
        Log.d(TAG, "radio doStop");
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
        resumeAfterScan = false;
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
        Log.d(TAG, "radio doSeek forward=" + forward);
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
        resumeAfterScan = false;
        stopAction(client.getAction());
        client.setState(STATE_FREQ, freq);
        working.message = "";
        if (working.muted) {
            requestRadioSource();
            boolean ok = client.setState(STATE_MUTE, 0);
            if (!ok) {
                working.message = MSG_UNMUTE_BLOCKED;
            } else {
                working.muted = false;
            }
        }
        working.freq = freq;
        working.stationName = findStationName(working.band, freq, working.stations);
        Log.d(TAG, "radio doTune freq=" + freq + " muted=" + working.muted);
        emit();
        scheduleRefresh(300, false);
    }

    private void doSetBand(int band) {
        if (band != 0) {
            if (band == 1) {
                working.message = MSG_AM_UNSUPPORTED;
                emit();
                Log.d(TAG, "radio AM unsupported");
            }
            return;
        }
        if (!ensureConnected()) {
            emit();
            return;
        }
        resumeAfterScan = false;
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
            Log.d(TAG, "radio scan stop requested resume=" + resumeAfterScan);
        } else {
            resumeAfterScan = false;
            if (action == ACTION_PREVIEW_SCAN) {
                client.setAction(ACTION_PREVIEW_SCAN);
            } else if (action == ACTION_SEEK_UP || action == ACTION_SEEK_DOWN) {
                client.setAction(ACTION_SEEK_STOP);
            }
            boolean blocked = false;
            if (working.muted) {
                requestRadioSource();
                boolean ok = client.setState(STATE_MUTE, 0);
                if (!ok) {
                    blocked = true;
                    working.message = MSG_UNMUTE_BLOCKED;
                } else {
                    working.muted = false;
                }
            }
            if (!blocked) {
                working.message = "";
                resumeAfterScan = true;
            }
            client.setAction(ACTION_AUTO_SCAN);
            Log.d(TAG, "radio scan start blocked=" + blocked + " resume=" + resumeAfterScan);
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
        resumeAfterScan = false;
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
        Log.d(TAG, "radio doStep dir=" + direction);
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
        int oldAction = working.action;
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
        if (working.message.startsWith("正在连接") || working.message.startsWith("广播服务")) {
            working.message = "";
        }
        boolean finishedBusy = action == ACTION_NORMAL && isBusyAction(oldAction);
        if (finishedBusy && resumeAfterScan) {
            resumeAfterScanIfNeeded();
        }
        if (fetchStations || stationsBand != band || (finishedBusy
                && (oldAction == ACTION_AUTO_SCAN || oldAction == ACTION_PREVIEW_SCAN))) {
            fetchStationsForBand(band);
        }
        String name = findStationName(band, freq, working.stations);
        if (name.length() == 0 && cur != null) {
            name = cur.name != null ? cur.name.trim() : "";
        }
        working.stationName = name;
        return true;
    }

    private static boolean isBusyAction(int action) {
        return action == ACTION_AUTO_SCAN || action == ACTION_PREVIEW_SCAN
                || action == ACTION_SEEK_UP || action == ACTION_SEEK_DOWN;
    }

    private void resumeAfterScanIfNeeded() {
        if (!resumeAfterScan) {
            return;
        }
        resumeAfterScan = false;
        requestRadioSource();
        boolean ok = client.setState(STATE_MUTE, 0);
        if (ok) {
            working.muted = false;
            if (working.message.startsWith("暂时无法")
                    || working.message.startsWith("信号太弱")
                    || working.message.startsWith("当前系统")) {
                working.message = "";
            }
        } else {
            working.message = MSG_UNMUTE_BLOCKED;
        }
        Log.d(TAG, "radio scan finished resume unmute ok=" + ok);
    }

    private void fetchStationsForBand(int band) {
        List<RadioClient.Station> list = client.getValidStation(band);
        if (list == null) {
            list = Collections.emptyList();
        } else {
            list = RadioDirectory.get(context).applyNames(band, new ArrayList<>(list));
            list = Collections.unmodifiableList(list);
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
        boolean wasActive = isBusyAction(oldAction);
        if (action == ACTION_NORMAL && wasActive) {
            if (resumeAfterScan) {
                resumeAfterScanIfNeeded();
            }
            emit();
            boolean fetchStations = oldAction == ACTION_AUTO_SCAN || oldAction == ACTION_PREVIEW_SCAN;
            scheduleRefresh(260, fetchStations);
            return;
        }
        emit();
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
        if (state.isScanning()) {
            nowPlaying.title = "正在搜索电台…";
            nowPlaying.artist = "本地广播";
            nowPlaying.mediaId = "radio:scan";
            nowPlaying.playing = false;
            nowPlaying.durationMs = 0;
            nowPlaying.positionMs = 0;
            if (state.message.length() > 0) {
                nowPlaying.message = state.message;
            }
            return nowPlaying;
        }
        if (state.isSeeking()) {
            nowPlaying.title = "正在寻找电台…";
            nowPlaying.artist = "本地广播";
            nowPlaying.mediaId = "radio:seek";
            nowPlaying.playing = false;
            nowPlaying.durationMs = 0;
            nowPlaying.positionMs = 0;
            if (state.message.length() > 0) {
                nowPlaying.message = state.message;
            }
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
