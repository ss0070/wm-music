package cn.ss0070;

import android.app.Presentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;

import com.wm.msdcomsdk.ICSAidlInterface;
import com.wm.msdcomsdk.ICSCallbackAidlInterface;
import com.wm.msdcomsdk.constant.CSMessage;

import java.util.UUID;

final class ClusterController {
    interface ControlListener {
        void onPrevious();

        void onPlayPause();

        void onNext();
    }

    private static final String TAG = "BtAutoSwitch";
    private static final String CID = "cn.ss0070.cluster";
    private static final long PRIORITY = 189L;
    private static final String SERVICE_PACKAGE = "com.wm.multidisplay";
    private static final String SERVICE_CLASS = "com.wm.multidisplay.server.MultiDisplayService";
    private static final String PREFS_NAME = "cluster_prefs";
    private static final String PREF_CLUSTER_ID = "cluster_id";
    private static final int WINDOW_TYPE = 2036;
    private static final int WINDOW_X = 1390;
    private static final int WINDOW_Y = 180;
    private static final int WINDOW_WIDTH = 400;
    private static final int WINDOW_HEIGHT = 480;
    private static final int WINDOW_FLAGS = 32;

    private final Context context;
    private final Handler mainHandler;
    private final ControlListener controlListener;
    private final ICSCallbackAidlInterface callback;

    private final Runnable registerTask = new Runnable() {
        @Override
        public void run() {
            if (!destroyed && service != null && !registered) {
                sendClusterReg();
            }
        }
    };

    private final Runnable rebindTask = new Runnable() {
        @Override
        public void run() {
            if (!destroyed && !bound && !boundRequested && service == null) {
                bindServiceNow();
            }
        }
    };

    private final Runnable showRetryTask = new Runnable() {
        @Override
        public void run() {
            if (!destroyed && wantShow && clusterShown && !showingWindow) {
                showWindow();
            }
        }
    };

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            handleConnected(name, binder);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            Log.w(TAG, "cluster service disconnected name=" + name);
            handleServiceLost();
        }
    };

    private ICSAidlInterface service;
    private Presentation presentation;
    private ClusterCardView cardView;
    private NowPlaying currentState;
    private String clusterId = "";
    private int msgId;
    private int subDispMode = -1;
    private boolean started;
    private boolean destroyed;
    private boolean bound;
    private boolean boundRequested;
    private boolean registered;
    private boolean wantShow;
    private boolean applyStateShow;
    private boolean clusterShown;
    private boolean showingWindow;
    private long lastShowRequestAt;
    private long lastWindowAttemptAt;

    ClusterController(Context context, Handler mainHandler, ControlListener controlListener) {
        this.context = context.getApplicationContext();
        this.mainHandler = mainHandler;
        this.controlListener = controlListener;
        this.callback = new ICSCallbackAidlInterface.Stub() {
            @Override
            public void replyMsg(final boolean isok) {
                Log.d(TAG, "cluster callback replyMsg isok=" + isok);
            }

            @Override
            public void replyJsonMsg(final String id, final String data) {
                Log.d(TAG, "cluster callback replyJson id=" + id + " data=" + data);
            }

            @Override
            public void replyParcelMsg(final CSMessage msg) {
                if (msg == null) {
                    Log.w(TAG, "cluster callback null msg");
                    return;
                }
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        handleCallback(msg);
                    }
                });
            }
        };
    }

    void start() {
        if (started || destroyed) {
            return;
        }
        started = true;
        clusterId = loadClusterId();
        Log.d(TAG, "cluster controller start cid=" + CID + " clusterId=" + clusterId);
        bindServiceNow();
    }

    void update(final NowPlaying state) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    update(state);
                }
            });
            return;
        }
        if (destroyed) {
            return;
        }
        currentState = state;
        boolean shouldShow = state != null
                && state.title != null && state.title.trim().length() > 0
                && state.playing
                && subDispMode != 1;
        if (cardView != null && state != null) {
            cardView.setState(state);
        }
        if (shouldShow) {
            wantShow = true;
            if (registered && !applyStateShow) {
                requestShow(false);
            }
            if (clusterShown && !showingWindow && wantShow) {
                long now = SystemClock.elapsedRealtime();
                if (now - lastWindowAttemptAt >= 1500) {
                    showWindow();
                }
            }
        } else {
            wantShow = false;
            if (showingWindow) {
                hideWindow("state inactive");
            }
            if (registered && applyStateShow) {
                applyStateShow = false;
                sendApply("hide");
            }
        }
    }

    void destroy() {
        if (destroyed) {
            return;
        }
        destroyed = true;
        mainHandler.removeCallbacks(registerTask);
        mainHandler.removeCallbacks(rebindTask);
        mainHandler.removeCallbacks(showRetryTask);
        if (service != null) {
            if (registered) {
                try {
                    sendApplyInternal("destroy");
                } catch (Throwable t) {
                    logError("cluster send destroy failed", t);
                }
            }
            try {
                service.unRegisterClientCallback(CID, callback);
            } catch (Throwable t) {
                logError("cluster unregister failed", t);
            }
        }
        hideWindow("controller destroy");
        if (bound || boundRequested) {
            try {
                context.unbindService(connection);
            } catch (Throwable t) {
                logError("cluster unbind failed", t);
            }
        }
        service = null;
        bound = false;
        boundRequested = false;
        registered = false;
        wantShow = false;
        applyStateShow = false;
        clusterShown = false;
        currentState = null;
        Log.d(TAG, "cluster controller destroyed");
    }

    private void bindServiceNow() {
        if (destroyed || bound || boundRequested || service != null) {
            return;
        }
        try {
            Intent intent = new Intent();
            intent.setComponent(new ComponentName(SERVICE_PACKAGE, SERVICE_CLASS));
            boundRequested = true;
            boolean ok = context.bindService(intent, connection, Context.BIND_AUTO_CREATE);
            Log.d(TAG, "cluster bindService ok=" + ok);
            if (!ok) {
                boundRequested = false;
                scheduleRebind(2500);
            }
        } catch (Throwable t) {
            boundRequested = false;
            logError("cluster bindService failed", t);
            scheduleRebind(2500);
        }
    }

    private void scheduleRebind(long delayMs) {
        mainHandler.removeCallbacks(rebindTask);
        mainHandler.postDelayed(rebindTask, delayMs);
    }

    private void handleConnected(ComponentName name, IBinder binder) {
        bound = true;
        boundRequested = false;
        if (destroyed) {
            handleServiceLost();
            return;
        }
        try {
            String descriptor = binder != null ? binder.getInterfaceDescriptor() : null;
            Log.d(TAG, "cluster service connected name=" + name + " descriptor=" + descriptor);
            service = ICSAidlInterface.Stub.asInterface(binder);
            if (service == null) {
                Log.w(TAG, "cluster service interface null");
                handleServiceLost();
                return;
            }
            try {
                subDispMode = service.getSubDispMode();
            } catch (Throwable t) {
                subDispMode = -1;
                logError("cluster getSubDispMode failed", t);
            }
            Log.d(TAG, "cluster subDispMode=" + subDispMode);
            service.registerClientCallback(CID, callback);
            Log.d(TAG, "cluster registerClientCallback ok cid=" + CID);
            sendInitConn();
            mainHandler.removeCallbacks(registerTask);
            mainHandler.postDelayed(registerTask, 500L);
        } catch (Throwable t) {
            logError("cluster connect setup failed", t);
            handleServiceLost();
        }
    }

    private void handleServiceLost() {
        mainHandler.removeCallbacks(registerTask);
        mainHandler.removeCallbacks(showRetryTask);
        Log.w(TAG, "cluster service lost");
        boolean hadBinding = bound || boundRequested;
        service = null;
        registered = false;
        clusterShown = false;
        applyStateShow = false;
        hideWindow("service lost");
        if (hadBinding) {
            try {
                context.unbindService(connection);
            } catch (Throwable ignored) {
            }
        }
        bound = false;
        boundRequested = false;
        if (!destroyed) {
            scheduleRebind(2000);
        }
    }

    private void handleCallback(CSMessage msg) {
        if (destroyed) {
            return;
        }
        String order = msg.getTypeOrder() == null ? "" : msg.getTypeOrder();
        String cid = msg.getCID() == null ? "" : msg.getCID();
        String cmd = msg.getCmd() == null ? "" : msg.getCmd();
        Log.d(TAG, "cluster callback order=" + order + " cid=" + cid
                + " clusterId=" + msg.getClusterID() + " cmd=" + cmd
                + " msgId=" + msg.getMsgId());
        if ("cluster_reg_successful".equals(order)) {
            registered = true;
            if (wantShow && !applyStateShow) {
                requestShow(true);
            }
        } else if ("cluster_reg_exist".equals(order)) {
            Log.w(TAG, "cluster already registered clusterId=" + clusterId);
            registered = true;
            if (wantShow && !applyStateShow) {
                requestShow(true);
            }
        } else if ("authorization".equals(order)) {
            handleAuthorization(cmd);
        } else if ("operation".equals(order)) {
            handleOperation(cid, cmd);
        }
    }

    private void handleAuthorization(String cmd) {
        if ("show".equals(cmd)) {
            Log.d(TAG, "cluster authorization show");
            if (wantShow) {
                clusterShown = true;
                applyStateShow = true;
                showWindow();
            } else {
                clusterShown = false;
                applyStateShow = false;
                sendApply("hide");
            }
        } else if (cmd.startsWith("reject")) {
            Log.w(TAG, "cluster apply rejected cmd=" + cmd);
            clusterShown = false;
            hideWindow("apply rejected " + cmd);
            if (cmd.endsWith("show")) {
                applyStateShow = true;
                if (wantShow) {
                    mainHandler.removeCallbacks(showRetryTask);
                    mainHandler.postDelayed(showRetryTask, 1500L);
                }
            } else {
                applyStateShow = false;
            }
        } else if ("hide".equals(cmd)) {
            Log.d(TAG, "cluster authorization hide");
            clusterShown = false;
            if (!wantShow) {
                hideWindow("authorization hide");
            }
        } else if ("destroy".equals(cmd)) {
            Log.d(TAG, "cluster authorization destroy");
            clusterShown = false;
            applyStateShow = false;
            hideWindow("authorization destroy");
        }
    }

    private void handleOperation(String cid, String cmd) {
        if (!CID.equals(cid)) {
            return;
        }
        if ("hide".equals(cmd)) {
            Log.d(TAG, "cluster operation hide");
            clusterShown = false;
            hideWindow("operation hide");
        } else if ("show".equals(cmd)) {
            Log.d(TAG, "cluster operation show wantShow=" + wantShow);
            clusterShown = true;
            if (wantShow) {
                showWindow();
            } else {
                applyStateShow = false;
                sendApply("hide");
            }
        } else if ("destroy".equals(cmd)) {
            Log.w(TAG, "cluster operation destroy");
            clusterShown = false;
            registered = false;
            applyStateShow = false;
            hideWindow("operation destroy");
            if (!destroyed) {
                mainHandler.removeCallbacks(registerTask);
                mainHandler.postDelayed(registerTask, 500L);
            }
        }
    }

    private void requestShow(boolean force) {
        long now = SystemClock.elapsedRealtime();
        if (!force && lastShowRequestAt != 0 && now - lastShowRequestAt < 1500) {
            return;
        }
        lastShowRequestAt = now;
        applyStateShow = true;
        sendApply("show");
    }

    private void sendInitConn() {
        if (service == null) {
            return;
        }
        try {
            CSMessage msg = new CSMessage();
            msg.setMsgId(++msgId);
            msg.setCID(CID);
            msg.setTypeOrder("init_conn");
            msg.setType(1);
            msg.setDisplay(1);
            boolean ok = service.sendParcelMsg(0, CID, msg);
            Log.d(TAG, "cluster sendInitConn ok=" + ok);
        } catch (Throwable t) {
            logError("cluster sendInitConn failed", t);
            handleServiceLost();
        }
    }

    private void sendClusterReg() {
        if (service == null) {
            return;
        }
        try {
            CSMessage msg = new CSMessage();
            msg.setMsgId(++msgId);
            msg.setCID(CID);
            msg.setClusterID(clusterId);
            msg.setCmd("");
            msg.setTypeOrder("cluster_reg");
            msg.setType(1);
            msg.setDisplay(1);
            msg.setPriority(PRIORITY);
            boolean ok = service.sendParcelMsg(0, CID, msg);
            Log.d(TAG, "cluster sendClusterReg ok=" + ok + " clusterId=" + clusterId);
        } catch (Throwable t) {
            logError("cluster sendClusterReg failed", t);
            handleServiceLost();
        }
    }

    private void sendApply(String cmd) {
        try {
            sendApplyInternal(cmd);
        } catch (Throwable t) {
            logError("cluster sendApply failed cmd=" + cmd, t);
            handleServiceLost();
        }
    }

    private boolean sendApplyInternal(String cmd) throws RemoteException {
        ICSAidlInterface svc = service;
        if (svc == null) {
            Log.w(TAG, "cluster sendApply skipped no service cmd=" + cmd);
            return false;
        }
        CSMessage msg = new CSMessage();
        msg.setMsgId(++msgId);
        msg.setCID(CID);
        msg.setClusterID(clusterId);
        msg.setCmd(cmd);
        msg.setTypeOrder("apply");
        msg.setType(1);
        msg.setDisplay(1);
        msg.setPriority(PRIORITY);
        boolean ok = svc.sendParcelMsg(0, CID, msg);
        Log.d(TAG, "cluster sendApply cmd=" + cmd + " ok=" + ok);
        return ok;
    }

    private void showWindow() {
        if (destroyed || !wantShow || showingWindow) {
            return;
        }
        if (subDispMode == 1) {
            Log.d(TAG, "cluster projection mode active, skip meter window");
            return;
        }
        Display display = findMeterDisplay();
        lastWindowAttemptAt = SystemClock.elapsedRealtime();
        if (display == null) {
            Log.w(TAG, "cluster meter display 1 not found");
            scheduleShowRetry(1500);
            return;
        }
        Presentation p = null;
        try {
            final Presentation created = new Presentation(context, display);
            p = created;
            final ClusterCardView view = new ClusterCardView(context, new ClusterCardView.Listener() {
                @Override
                public void onPrevious() {
                    if (controlListener != null) {
                        controlListener.onPrevious();
                    }
                }

                @Override
                public void onPlayPause() {
                    if (controlListener != null) {
                        controlListener.onPlayPause();
                    }
                }

                @Override
                public void onNext() {
                    if (controlListener != null) {
                        controlListener.onNext();
                    }
                }
            });
            if (currentState != null) {
                view.setState(currentState);
            }
            created.setContentView(view);
            Window window = created.getWindow();
            if (window != null) {
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
                lp.gravity = Gravity.TOP | Gravity.START;
                lp.x = WINDOW_X;
                lp.y = WINDOW_Y;
                lp.width = WINDOW_WIDTH;
                lp.height = WINDOW_HEIGHT;
                lp.type = WINDOW_TYPE;
                lp.flags = WINDOW_FLAGS;
                window.setAttributes(lp);
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            }
            created.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override
                public void onDismiss(DialogInterface dialog) {
                    Log.d(TAG, "cluster presentation dismissed");
                    if (presentation == created) {
                        presentation = null;
                        cardView = null;
                        showingWindow = false;
                    }
                }
            });
            created.show();
            presentation = created;
            cardView = view;
            showingWindow = true;
            Log.d(TAG, "cluster window shown type=" + WINDOW_TYPE);
        } catch (Throwable t) {
            logError("cluster window show failed", t);
            if (p != null) {
                try {
                    p.dismiss();
                } catch (Throwable ignored) {
                }
            }
            scheduleShowRetry(1500);
        }
    }

    private void scheduleShowRetry(long delayMs) {
        if (destroyed || !wantShow) {
            return;
        }
        mainHandler.removeCallbacks(showRetryTask);
        mainHandler.postDelayed(showRetryTask, delayMs);
    }

    private void hideWindow(String reason) {
        mainHandler.removeCallbacks(showRetryTask);
        Presentation p = presentation;
        presentation = null;
        cardView = null;
        showingWindow = false;
        if (p != null) {
            try {
                p.dismiss();
                Log.d(TAG, "cluster window hidden reason=" + reason);
            } catch (Throwable t) {
                logError("cluster window hide failed", t);
            }
        }
    }

    private Display findMeterDisplay() {
        try {
            DisplayManager dm = (DisplayManager) context.getSystemService(Context.DISPLAY_SERVICE);
            if (dm == null) {
                return null;
            }
            Display[] displays = dm.getDisplays();
            if (displays == null) {
                return null;
            }
            for (Display d : displays) {
                if (d != null && d.getDisplayId() == 1) {
                    return d;
                }
            }
        } catch (Throwable t) {
            logError("cluster enumerate displays failed", t);
        }
        return null;
    }

    private String loadClusterId() {
        String id = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(PREF_CLUSTER_ID, "");
        if (id == null || id.length() == 0) {
            id = "a" + UUID.randomUUID().toString().replace("-", "");
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(PREF_CLUSTER_ID, id)
                    .apply();
        }
        return id;
    }

    private void logError(String message, Throwable t) {
        Log.e(TAG, message, t);
    }
}
