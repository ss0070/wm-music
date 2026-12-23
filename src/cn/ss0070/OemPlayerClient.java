package cn.ss0070;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import com.ivi.musicplayer.MusicListItem;
import com.ivi.musicplayer.playback.PlayingState;

import java.util.ArrayList;
import java.util.List;

final class OemPlayerClient {
    private static final String TAG = "BtAutoSwitch";

    private static final String PROVIDER_URI = "content://com.ivi.musicplayer.services";
    private static final String METHOD_GET_SERVICE = "GET_SERVICE";
    private static final String SERVICE_KEY = "service";
    private static final String PLAYBACK_SERVICE = "PLAYBACK";

    private static final String ISERVICE_DESCRIPTOR = "com.ivi.service.IServiceManager";
    private static final String PLAYER_DESCRIPTOR = "com.ivi.musicplayer.playback.IPlayerService";
    private static final String PROGRESS_DESCRIPTOR =
            "com.ivi.musicplayer.playback.IOnPlayingProgressChangedListener";

    private static final int TX_GET_SERVICE = 1;
    private static final int TX_GET_PLAYER_MODE = 2;
    private static final int TX_GET_PLAYLIST = 5;
    private static final int TX_GET_PLAYING_STATE = 11;
    private static final int TX_PLAY = 12;
    private static final int TX_STOP = 13;
    private static final int TX_PAUSE = 14;
    private static final int TX_NEXT = 15;
    private static final int TX_PREVIOUS = 16;
    private static final int TX_SEEK = 17;
    private static final int TX_ADD_PROGRESS_LISTENER = 24;
    private static final int TX_REMOVE_PROGRESS_LISTENER = 26;

    interface Listener {
        void onProgress(float percentage, int currentPosition, int total);
    }

    static final class Snapshot {
        boolean connected;
        boolean btMode;
        String playState;
        String title;
        String artist;
        String album;
        String artworkUrl;
        String mediaId;
        long durationMs;
        int statePositionMs;
        int stateDurationMs;
    }

    private final ContentResolver resolver;
    private final Listener listener;
    private final ProgressListenerBinder progressBinder = new ProgressListenerBinder();

    private IBinder player;
    private boolean progressListenerRegistered;
    private boolean closed;

    OemPlayerClient(Context context, Listener listener) {
        this.resolver = context.getApplicationContext().getContentResolver();
        this.listener = listener;
        this.progressBinder.attach(listener);
    }

    synchronized void close() {
        closed = true;
        if (player != null) {
            try {
                player.unlinkToDeath(deathRecipient, 0);
            } catch (Throwable ignored) {
            }
        }
        player = null;
        progressListenerRegistered = false;
    }

    synchronized boolean isConnected() {
        return player != null && player.isBinderAlive();
    }

    synchronized Snapshot poll() {
        Snapshot snapshot = new Snapshot();
        if (closed) {
            return snapshot;
        }
        try {
            if (!ensureConnected()) {
                return snapshot;
            }
            snapshot.connected = true;
            snapshot.playState = transactString(TX_GET_PLAYER_MODE);
            if (!"bt".equals(snapshot.playState)) {
                return snapshot;
            }
            snapshot.btMode = true;
            PlayingState state = transactPlayingState();
            List<MusicListItem> playlist = transactPlayList();
            fill(snapshot, state, playlist);
            return snapshot;
        } catch (Throwable t) {
            Log.w(TAG, "OEM poll failed", t);
            dropConnection();
            return snapshot;
        }
    }

    synchronized int play() {
        return transactControl(TX_PLAY);
    }

    synchronized int pause() {
        return transactControl(TX_PAUSE);
    }

    synchronized int stop() {
        return transactControl(TX_STOP);
    }

    synchronized int next() {
        return transactControl(TX_NEXT);
    }

    synchronized int previous() {
        return transactControl(TX_PREVIOUS);
    }

    synchronized int seek(int positionMs) {
        if (player == null) {
            return -1;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PLAYER_DESCRIPTOR);
            data.writeInt(positionMs);
            if (!player.transact(TX_SEEK, data, reply, 0)) {
                return -1;
            }
            reply.readException();
            return reply.readInt();
        } catch (Throwable t) {
            Log.w(TAG, "OEM seek failed", t);
            dropConnection();
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private void fill(Snapshot s, PlayingState state, List<MusicListItem> playlist) {
        if (state != null) {
            s.playState = state.playingState;
            s.statePositionMs = state.position;
            s.stateDurationMs = state.duration;
            if (state.track != null && state.track.media != null) {
                s.title = state.track.media.name;
                s.mediaId = state.track.media.id;
                if (state.track.media.totalLength > 0) {
                    s.durationMs = state.track.media.totalLength;
                }
            }
        }
        if (playlist != null && !playlist.isEmpty()) {
            MusicListItem item = playlist.get(0);
            if (item.media != null) {
                if (!isEmpty(item.media.name)) {
                    s.title = item.media.name;
                }
                if (!isEmpty(item.media.id)) {
                    s.mediaId = item.media.id;
                }
                if (item.media.totalLength > 0) {
                    s.durationMs = item.media.totalLength;
                }
            }
            if (item.artist != null) {
                s.artist = item.artist.name;
            }
            if (item.album != null) {
                s.album = item.album.name;
                if (!isEmpty(item.album.cover)) {
                    s.artworkUrl = item.album.cover;
                }
            }
        }
    }

    private static boolean isEmpty(String value) {
        return value == null || value.length() == 0;
    }

    private boolean ensureConnected() {
        if (player != null && player.isBinderAlive()) {
            return true;
        }
        dropConnection();
        Bundle bundle = resolver.call(Uri.parse(PROVIDER_URI), METHOD_GET_SERVICE, null, null);
        IBinder serviceManager = bundle != null ? bundle.getBinder(SERVICE_KEY) : null;
        if (serviceManager == null) {
            return false;
        }
        IBinder playback = transactGetService(serviceManager, PLAYBACK_SERVICE);
        if (playback == null) {
            return false;
        }
        player = playback;
        try {
            player.linkToDeath(deathRecipient, 0);
        } catch (RemoteException e) {
            player = null;
            return false;
        }
        registerProgressListener();
        return true;
    }

    private IBinder transactGetService(IBinder serviceManager, String name) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(ISERVICE_DESCRIPTOR);
            data.writeString(name);
            if (!serviceManager.transact(TX_GET_SERVICE, data, reply, 0)) {
                return null;
            }
            reply.readException();
            return reply.readStrongBinder();
        } catch (Throwable t) {
            Log.w(TAG, "IServiceManager.getService(" + name + ") failed", t);
            return null;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private void registerProgressListener() {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PLAYER_DESCRIPTOR);
            data.writeStrongBinder(progressBinder);
            if (!player.transact(TX_ADD_PROGRESS_LISTENER, data, reply, 0)) {
                return;
            }
            reply.readException();
            progressListenerRegistered = true;
            Log.d(TAG, "OEM progress listener registered");
        } catch (Throwable t) {
            Log.w(TAG, "Register OEM progress listener failed", t);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private void unregisterProgressListener() {
        if (!progressListenerRegistered || player == null) {
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PLAYER_DESCRIPTOR);
            data.writeStrongBinder(progressBinder);
            player.transact(TX_REMOVE_PROGRESS_LISTENER, data, reply, 0);
            reply.readException();
        } catch (Throwable ignored) {
        } finally {
            progressListenerRegistered = false;
            reply.recycle();
            data.recycle();
        }
    }

    private void dropConnection() {
        unregisterProgressListener();
        if (player != null) {
            try {
                player.unlinkToDeath(deathRecipient, 0);
            } catch (Throwable ignored) {
            }
        }
        player = null;
        progressListenerRegistered = false;
    }

    private final IBinder.DeathRecipient deathRecipient = new IBinder.DeathRecipient() {
        @Override
        public void binderDied() {
            synchronized (OemPlayerClient.this) {
                player = null;
                progressListenerRegistered = false;
            }
            Log.w(TAG, "OEM playback binder died");
        }
    };

    private String transactString(int tx) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PLAYER_DESCRIPTOR);
            if (!player.transact(tx, data, reply, 0)) {
                throw new RemoteException("transaction " + tx + " rejected");
            }
            reply.readException();
            return reply.readString();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private PlayingState transactPlayingState() throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PLAYER_DESCRIPTOR);
            if (!player.transact(TX_GET_PLAYING_STATE, data, reply, 0)) {
                throw new RemoteException("getCurrentPlayingState rejected");
            }
            reply.readException();
            if (reply.readInt() == 0) {
                return null;
            }
            return PlayingState.CREATOR.createFromParcel(reply);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private List<MusicListItem> transactPlayList() throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PLAYER_DESCRIPTOR);
            if (!player.transact(TX_GET_PLAYLIST, data, reply, 0)) {
                throw new RemoteException("getPlayList rejected");
            }
            reply.readException();
            if (reply.readInt() == 0) {
                return null;
            }
            int count = reply.readInt();
            ArrayList<MusicListItem> items = new ArrayList<>(Math.max(0, Math.min(count, 16)));
            if (count > 0) {
                String elementClass = reply.readString();
                if (elementClass == null) {
                    return items;
                }
                int index = 0;
                while (index < count) {
                    if (reply.readInt() == 0) {
                        reply.readStrongBinder();
                        break;
                    }
                    items.add(MusicListItem.CREATOR.createFromParcel(reply));
                    index++;
                }
            }
            reply.readString();
            reply.readString();
            return items;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private int transactControl(int tx) {
        if (player == null) {
            return -1;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(PLAYER_DESCRIPTOR);
            if (!player.transact(tx, data, reply, 0)) {
                return -1;
            }
            reply.readException();
            int result = reply.readInt();
            Log.d(TAG, "OEM control tx=" + tx + " result=" + result);
            return result;
        } catch (Throwable t) {
            Log.w(TAG, "OEM control tx=" + tx + " failed", t);
            dropConnection();
            return -1;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private final class ProgressListenerBinder extends android.os.Binder {
        private Listener callback;

        void attach(Listener callback) {
            this.callback = callback;
            attachInterface(null, PROGRESS_DESCRIPTOR);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
            if (code == 1) {
                data.enforceInterface(PROGRESS_DESCRIPTOR);
                float percentage = data.readFloat();
                int currentPosition = data.readInt();
                int total = data.readInt();
                Listener cb = callback;
                if (cb != null) {
                    cb.onProgress(percentage, currentPosition, total);
                }
                if (reply != null) {
                    reply.writeNoException();
                }
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    }
}
