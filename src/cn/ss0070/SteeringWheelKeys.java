package cn.ss0070;

import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class SteeringWheelKeys {
    interface Listener {
        void onPrevious();

        void onPlayPause();

        void onNext();

        void onPlay();

        void onPause();
    }

    private static final String TAG = "BtAutoSwitch";
    private static final String SERVICE = "Service.Input";
    private static final String DESCRIPTOR = "com.yftech.inputmanager.IInputManager";
    private static final String CALLBACK = "com.yftech.inputmanager.IInputListener";
    private static final int TX_REQUEST = 1;
    private static final int TX_REMOVE = 2;
    private static final int CALLBACK_TRANSACT = 1;
    private static final long DUPLICATE_WINDOW_MS = 200L;
    private static final long RETRY_MS = 10000L;

    private final Handler mainHandler;
    private final Listener listener;
    private final Map<EventKey, Long> recentEvents = new LinkedHashMap<>();

    private HandlerThread thread;
    private Handler worker;
    private Session session;
    private boolean started;
    private boolean stopped;

    SteeringWheelKeys(Handler mainHandler, Listener listener) {
        this.mainHandler = mainHandler;
        this.listener = listener;
    }

    void start() {
        if (started || stopped) {
            return;
        }
        started = true;
        thread = new HandlerThread("WmSteeringKeys");
        thread.start();
        worker = new Handler(thread.getLooper());
        final Session created = new Session();
        session = created;
        worker.post(new Runnable() {
            @Override
            public void run() {
                created.connect();
            }
        });
    }

    void stop() {
        if (stopped) {
            return;
        }
        stopped = true;
        started = false;
        final Session old = session;
        session = null;
        if (old != null) {
            old.active = false;
        }
        if (worker != null) {
            worker.removeCallbacksAndMessages(null);
            worker.post(new Runnable() {
                @Override
                public void run() {
                    if (old != null) {
                        old.detach();
                    }
                    if (thread != null) {
                        thread.quitSafely();
                    }
                }
            });
        } else if (thread != null) {
            thread.quitSafely();
        }
    }

    private final class Session {
        volatile boolean active = true;
        IBinder remote;
        final Set<Integer> subscriptions = new HashSet<>();

        final Runnable reconnectTask = new Runnable() {
            @Override
            public void run() {
                if (active && session == Session.this) {
                    connect();
                }
            }
        };

        final IBinder.DeathRecipient deathRecipient = new IBinder.DeathRecipient() {
            @Override
            public void binderDied() {
                if (worker == null) {
                    return;
                }
                worker.post(new Runnable() {
                    @Override
                    public void run() {
                        detach();
                        if (active && session == Session.this) {
                            scheduleReconnect(1000L);
                        }
                    }
                });
            }
        };

        final Binder listenerBinder = new Binder() {
            {
                attachInterface(null, CALLBACK);
            }

            @Override
            protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                    throws RemoteException {
                if (code == IBinder.INTERFACE_TRANSACTION) {
                    if (reply != null) {
                        reply.writeString(CALLBACK);
                    }
                    return true;
                }
                if (code != CALLBACK_TRANSACT) {
                    return super.onTransact(code, data, reply, flags);
                }
                data.enforceInterface(CALLBACK);
                KeyEvent event = null;
                try {
                    if (data.readInt() != 0) {
                        event = KeyEvent.CREATOR.createFromParcel(data);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Steering key parcel parse failed", t);
                }
                if (reply != null) {
                    reply.writeNoException();
                }
                if (event != null && isHandledKey(event.getKeyCode())) {
                    final KeyEvent delivered = event;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (active && session == Session.this && !stopped) {
                                handleEvent(delivered);
                            }
                        }
                    });
                }
                return true;
            }
        };

        void connect() {
            if (!active || stopped || session != Session.this) {
                return;
            }
            detach();
            try {
                IBinder binder = findInputService();
                if (binder == null) {
                    Log.w(TAG, "Steering wheel input service unavailable");
                    scheduleReconnect(RETRY_MS);
                    return;
                }
                String descriptor = binder.getInterfaceDescriptor();
                if (!DESCRIPTOR.equals(descriptor)) {
                    Log.w(TAG, "Unexpected steering input descriptor=" + descriptor);
                    scheduleReconnect(RETRY_MS);
                    return;
                }
                remote = binder;
                binder.linkToDeath(deathRecipient, 0);
                int[] required = new int[]{
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                        KeyEvent.KEYCODE_MEDIA_NEXT
                };
                for (int key : required) {
                    if (!subscription(TX_REQUEST, key)) {
                        Log.w(TAG, "Steering input subscription rejected key=" + key);
                        detach();
                        scheduleReconnect(RETRY_MS);
                        return;
                    }
                    subscriptions.add(key);
                }
                int[] optional = new int[]{
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                        KeyEvent.KEYCODE_MEDIA_PLAY,
                        KeyEvent.KEYCODE_MEDIA_PAUSE
                };
                for (int key : optional) {
                    if (subscription(TX_REQUEST, key)) {
                        subscriptions.add(key);
                    }
                }
                Log.i(TAG, "Steering wheel input listener connected keys=" + subscriptions);
            } catch (Throwable t) {
                Log.w(TAG, "Steering wheel input unavailable: " + t.getClass().getSimpleName());
                detach();
                scheduleReconnect(RETRY_MS);
            }
        }

        void detach() {
            Set<Integer> keys = new HashSet<>(subscriptions);
            for (int key : keys) {
                try {
                    subscription(TX_REMOVE, key);
                } catch (Throwable ignored) {
                }
            }
            subscriptions.clear();
            if (remote != null) {
                try {
                    remote.unlinkToDeath(deathRecipient, 0);
                } catch (Throwable ignored) {
                }
            }
            remote = null;
        }

        void scheduleReconnect(long delayMs) {
            if (!active || stopped || session != Session.this || worker == null) {
                return;
            }
            worker.removeCallbacks(reconnectTask);
            worker.postDelayed(reconnectTask, delayMs);
        }

        boolean subscription(int transaction, int key) {
            IBinder binder = remote;
            if (binder == null) {
                return false;
            }
            Parcel data = Parcel.obtain();
            Parcel reply = Parcel.obtain();
            try {
                data.writeInterfaceToken(DESCRIPTOR);
                data.writeStrongBinder(listenerBinder);
                data.writeInt(key);
                if (!binder.transact(transaction, data, reply, 0)) {
                    return false;
                }
                reply.readException();
                return reply.readInt() != 0;
            } catch (Throwable t) {
                return false;
            } finally {
                data.recycle();
                reply.recycle();
            }
        }
    }

    private void handleEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        if (event.getAction() != KeyEvent.ACTION_UP
                || event.isCanceled()
                || !event.hasNoModifiers()) {
            return;
        }
        if (isDuplicate(event)) {
            Log.d(TAG, "Steering key duplicate ignored code=" + keyCode);
            return;
        }
        Log.d(TAG, "Steering key code=" + keyCode);
        if (listener == null) {
            return;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                listener.onPrevious();
                break;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                listener.onNext();
                break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                listener.onPlayPause();
                break;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                listener.onPlay();
                break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                listener.onPause();
                break;
            default:
                break;
        }
    }

    private boolean isDuplicate(KeyEvent event) {
        long now = SystemClock.uptimeMillis();
        Iterator<Map.Entry<EventKey, Long>> iterator = recentEvents.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<EventKey, Long> entry = iterator.next();
            long age = now - entry.getValue();
            if (age < 0 || age >= DUPLICATE_WINDOW_MS) {
                iterator.remove();
            }
        }
        EventKey key = new EventKey(event);
        if (recentEvents.containsKey(key)) {
            return true;
        }
        recentEvents.put(key, now);
        while (recentEvents.size() > 32) {
            Iterator<EventKey> keys = recentEvents.keySet().iterator();
            if (!keys.hasNext()) {
                break;
            }
            keys.next();
            keys.remove();
        }
        return false;
    }

    private static boolean isHandledKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS
                || keyCode == KeyEvent.KEYCODE_MEDIA_NEXT
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY
                || keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE;
    }

    private static IBinder findInputService() {
        try {
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            Method getService = serviceManager.getMethod("getService", String.class);
            Object result = getService.invoke(null, SERVICE);
            return result instanceof IBinder ? (IBinder) result : null;
        } catch (Throwable t) {
            Log.w(TAG, "find Service.Input failed: " + t.getClass().getSimpleName());
            return null;
        }
    }

    private static final class EventKey {
        final int keyCode;
        final int deviceId;
        final int scanCode;
        final int action;
        final long downTime;
        final long eventTime;

        EventKey(KeyEvent event) {
            keyCode = event.getKeyCode();
            deviceId = event.getDeviceId();
            scanCode = event.getScanCode();
            action = event.getAction();
            downTime = event.getDownTime();
            eventTime = event.getEventTime();
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof EventKey)) {
                return false;
            }
            EventKey key = (EventKey) other;
            return keyCode == key.keyCode
                    && deviceId == key.deviceId
                    && scanCode == key.scanCode
                    && action == key.action
                    && downTime == key.downTime
                    && eventTime == key.eventTime;
        }

        @Override
        public int hashCode() {
            int result = keyCode;
            result = 31 * result + deviceId;
            result = 31 * result + scanCode;
            result = 31 * result + action;
            result = 31 * result + (int) (downTime ^ (downTime >>> 32));
            result = 31 * result + (int) (eventTime ^ (eventTime >>> 32));
            return result;
        }
    }
}
