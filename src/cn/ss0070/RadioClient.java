package cn.ss0070;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class RadioClient {
    private static final String TAG = "BtAutoSwitch";
    private static final String SERVICE_NAME = "com.yftech.RadioService";
    private static final String SERVICE_PACKAGE = "com.yftech.radioservice";
    private static final String SERVICE_CLASS = "com.yftech.radioservice.RadioService";
    private static final String DESCRIPTOR = "com.yftech.radiomanager.ILocalRadio";
    private static final String LISTENER_DESCRIPTOR = "com.yftech.radiomanager.ILocalRadioListener";

    private static final int TRANSACTION_REQUEST_LISTENER = 1;
    private static final int TRANSACTION_REMOVE_LISTENER = 2;
    private static final int TRANSACTION_SET_STATE = 3;
    private static final int TRANSACTION_GET_STATE = 4;
    private static final int TRANSACTION_SET_ACTION = 5;
    private static final int TRANSACTION_GET_ACTION = 7;
    private static final int TRANSACTION_GET_CUR_STATION = 10;
    private static final int TRANSACTION_GET_VALID_STATION = 11;

    interface Listener {
        void onStateChanged(int type, int value);

        void onActionChanged(int action);
    }

    interface BindCallback {
        void onConnected();

        void onDisconnected();
    }

    static final class Station {
        final int band;
        final int freq;
        final int favorState;
        final int hasDetail;
        final String city;
        final String name;

        Station(int band, int freq, int favorState, int hasDetail, String city, String name) {
            this.band = band;
            this.freq = freq;
            this.favorState = favorState;
            this.hasDetail = hasDetail;
            this.city = city != null ? city : "";
            this.name = name != null ? name : "";
        }
    }

    private volatile IBinder remote;
    private final RadioListenerBinder listenerBinder = new RadioListenerBinder();
    private volatile Listener listener;

    private Context bindContext;
    private boolean binding;
    private boolean bound;
    private boolean connectionRegistered;
    private BindCallback bindCallback;

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            if (bindContext == null) {
                return;
            }
            Log.d(TAG, "RadioService bound");
            remote = service;
            binding = false;
            bound = true;
            BindCallback callback = bindCallback;
            if (callback != null) {
                callback.onConnected();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            if (bindContext == null) {
                return;
            }
            Log.w(TAG, "RadioService disconnected");
            remote = null;
            bound = false;
            BindCallback callback = bindCallback;
            if (callback != null) {
                callback.onDisconnected();
            }
        }
    };

    boolean connect() {
        if (remote != null && remote.isBinderAlive()) {
            return true;
        }
        remote = resolveFromServiceManager();
        return remote != null;
    }

    boolean isConnected() {
        if (remote == null) {
            return false;
        }
        if (!remote.isBinderAlive()) {
            remote = null;
            return false;
        }
        return true;
    }

    void clearRemote() {
        remote = null;
    }

    boolean bind(Context context, BindCallback callback) {
        if (bound && remote != null && remote.isBinderAlive()) {
            bindCallback = callback;
            callback.onConnected();
            return true;
        }
        if (binding) {
            bindCallback = callback;
            return true;
        }
        if (bound || connectionRegistered) {
            unbind();
        }
        bindContext = context.getApplicationContext();
        bindCallback = callback;
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(SERVICE_PACKAGE, SERVICE_CLASS));
        try {
            boolean ok = bindContext.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE);
            if (!ok) {
                bindContext = null;
                bindCallback = null;
                return false;
            }
            connectionRegistered = true;
            binding = true;
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "RadioService bind failed", t);
            bindContext = null;
            bindCallback = null;
            return false;
        }
    }

    void unbind() {
        if (bindContext != null && connectionRegistered) {
            try {
                bindContext.unbindService(serviceConnection);
            } catch (Throwable t) {
                Log.w(TAG, "RadioService unbind failed", t);
            }
        }
        binding = false;
        bound = false;
        connectionRegistered = false;
        bindContext = null;
        bindCallback = null;
        remote = null;
    }

    boolean requestListener(Listener listener) {
        this.listener = listener;
        IBinder service = remote;
        if (service == null) {
            return false;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeStrongBinder(listenerBinder);
            data.writeInt(1);
            if (!service.transact(TRANSACTION_REQUEST_LISTENER, data, reply, 0)) {
                return false;
            }
            reply.readException();
            return reply.readInt() != 0;
        } catch (Throwable t) {
            Log.w(TAG, "Radio requestListener failed", t);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    void removeListener() {
        IBinder service = remote;
        if (service != null) {
            Parcel data = Parcel.obtain();
            Parcel reply = Parcel.obtain();
            try {
                data.writeInterfaceToken(DESCRIPTOR);
                data.writeStrongBinder(listenerBinder);
                data.writeInt(-1);
                if (service.transact(TRANSACTION_REMOVE_LISTENER, data, reply, 0)) {
                    reply.readException();
                }
            } catch (Throwable t) {
                Log.w(TAG, "Radio removeListener failed", t);
            } finally {
                reply.recycle();
                data.recycle();
            }
        }
        listener = null;
    }

    boolean setState(int type, int value) {
        IBinder service = remote;
        if (service == null) {
            return false;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(type);
            data.writeInt(value);
            if (!service.transact(TRANSACTION_SET_STATE, data, reply, 0)) {
                return false;
            }
            reply.readException();
            return reply.readInt() != 0;
        } catch (Throwable t) {
            Log.w(TAG, "Radio setState(" + type + ") failed", t);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    int getState(int type) {
        IBinder service = remote;
        if (service == null) {
            return 0;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(type);
            if (!service.transact(TRANSACTION_GET_STATE, data, reply, 0)) {
                return 0;
            }
            reply.readException();
            return reply.readInt();
        } catch (Throwable t) {
            Log.w(TAG, "Radio getState(" + type + ") failed", t);
            return 0;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    boolean setAction(int action) {
        IBinder service = remote;
        if (service == null) {
            return false;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(action);
            if (!service.transact(TRANSACTION_SET_ACTION, data, reply, 0)) {
                return false;
            }
            reply.readException();
            return reply.readInt() != 0;
        } catch (Throwable t) {
            Log.w(TAG, "Radio setAction(" + action + ") failed", t);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    int getAction() {
        IBinder service = remote;
        if (service == null) {
            return 0;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            if (!service.transact(TRANSACTION_GET_ACTION, data, reply, 0)) {
                return 0;
            }
            reply.readException();
            return reply.readInt();
        } catch (Throwable t) {
            Log.w(TAG, "Radio getAction failed", t);
            return 0;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    Station getCurStation() {
        IBinder service = remote;
        if (service == null) {
            return null;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            if (!service.transact(TRANSACTION_GET_CUR_STATION, data, reply, 0)) {
                return null;
            }
            reply.readException();
            if (reply.readInt() == 0) {
                return null;
            }
            return readStation(reply);
        } catch (Throwable t) {
            Log.w(TAG, "Radio getCurStation failed", t);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    List<Station> getValidStation(int band) {
        IBinder service = remote;
        if (service == null) {
            return null;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(band);
            if (!service.transact(TRANSACTION_GET_VALID_STATION, data, reply, 0)) {
                return null;
            }
            reply.readException();
            int count = reply.readInt();
            if (count < 0) {
                return Collections.emptyList();
            }
            List<Station> result = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                if (reply.readInt() == 0) {
                    continue;
                }
                Station station = readStation(reply);
                if (station.freq > 0) {
                    result.add(station);
                }
            }
            return result;
        } catch (Throwable t) {
            Log.w(TAG, "Radio getValidStation failed", t);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static Station readStation(Parcel parcel) {
        int band = parcel.readInt();
        int freq = parcel.readInt();
        int favorState = parcel.readInt();
        int hasDetail = parcel.readInt();
        String city = parcel.readString();
        String name = "";
        if (hasDetail == 1) {
            String value = parcel.readString();
            if (value != null) {
                name = value;
            }
        }
        return new Station(band, freq, favorState, hasDetail, city, name);
    }

    private static IBinder resolveFromServiceManager() {
        try {
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            Method getService = serviceManager.getMethod("getService", String.class);
            Object result = getService.invoke(null, SERVICE_NAME);
            if (result instanceof IBinder) {
                return (IBinder) result;
            }
        } catch (Throwable t) {
            Log.w(TAG, "ServiceManager lookup failed", t);
        }
        return null;
    }

    private final class RadioListenerBinder extends Binder {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            switch (code) {
                case 1: {
                    data.enforceInterface(LISTENER_DESCRIPTOR);
                    int type = data.readInt();
                    int value = data.readInt();
                    Listener current = listener;
                    if (current != null) {
                        current.onStateChanged(type, value);
                    }
                    if (reply != null) {
                        reply.writeNoException();
                    }
                    return true;
                }
                case 2: {
                    data.enforceInterface(LISTENER_DESCRIPTOR);
                    int action = data.readInt();
                    Listener current = listener;
                    if (current != null) {
                        current.onActionChanged(action);
                    }
                    if (reply != null) {
                        reply.writeNoException();
                    }
                    return true;
                }
                case IBinder.INTERFACE_TRANSACTION:
                    if (reply != null) {
                        reply.writeString(LISTENER_DESCRIPTOR);
                    }
                    return true;
                default:
                    return super.onTransact(code, data, reply, flags);
            }
        }
    }
}
