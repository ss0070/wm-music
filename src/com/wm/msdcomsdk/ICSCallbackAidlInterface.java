package com.wm.msdcomsdk;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;
import com.wm.msdcomsdk.constant.CSMessage;

public interface ICSCallbackAidlInterface extends IInterface {
    void replyJsonMsg(String str, String str2) throws RemoteException;

    void replyMsg(boolean z) throws RemoteException;

    void replyParcelMsg(CSMessage cSMessage) throws RemoteException;

    abstract class Stub extends Binder implements ICSCallbackAidlInterface {
        private static final String DESCRIPTOR = "com.wm.msdcomsdk.ICSCallbackAidlInterface";
        static final int TRANSACTION_replyJsonMsg = 2;
        static final int TRANSACTION_replyMsg = 1;
        static final int TRANSACTION_replyParcelMsg = 3;

        public Stub() {
            attachInterface(this, DESCRIPTOR);
        }

        public static ICSCallbackAidlInterface asInterface(IBinder obj) {
            if (obj == null) {
                return null;
            }
            IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
            if (iin != null && (iin instanceof ICSCallbackAidlInterface)) {
                return (ICSCallbackAidlInterface) iin;
            }
            return new Proxy(obj);
        }

        @Override
        public IBinder asBinder() {
            return this;
        }

        @Override
        public boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            switch (code) {
                case 1:
                    data.enforceInterface(DESCRIPTOR);
                    boolean arg1 = data.readInt() != 0;
                    replyMsg(arg1);
                    reply.writeNoException();
                    return true;
                case 2:
                    data.enforceInterface(DESCRIPTOR);
                    String arg2 = data.readString();
                    String arg3 = data.readString();
                    replyJsonMsg(arg2, arg3);
                    reply.writeNoException();
                    return true;
                case 3:
                    data.enforceInterface(DESCRIPTOR);
                    CSMessage arg0;
                    if (data.readInt() != 0) {
                        arg0 = CSMessage.CREATOR.createFromParcel(data);
                    } else {
                        arg0 = null;
                    }
                    replyParcelMsg(arg0);
                    reply.writeNoException();
                    return true;
                case 1598968902:
                    reply.writeString(DESCRIPTOR);
                    return true;
                default:
                    return super.onTransact(code, data, reply, flags);
            }
        }

        private static class Proxy implements ICSCallbackAidlInterface {
            private IBinder mRemote;

            Proxy(IBinder remote) {
                this.mRemote = remote;
            }

            @Override
            public IBinder asBinder() {
                return this.mRemote;
            }

            @Override
            public void replyMsg(boolean isok) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    data.writeInt(isok ? 1 : 0);
                    this.mRemote.transact(1, data, reply, 0);
                    reply.readException();
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }

            @Override
            public void replyJsonMsg(String id, String dataStr) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    data.writeString(id);
                    data.writeString(dataStr);
                    this.mRemote.transact(2, data, reply, 0);
                    reply.readException();
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }

            @Override
            public void replyParcelMsg(CSMessage msg) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    if (msg != null) {
                        data.writeInt(1);
                        msg.writeToParcel(data, 0);
                    } else {
                        data.writeInt(0);
                    }
                    this.mRemote.transact(3, data, reply, 0);
                    reply.readException();
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }
        }
    }
}
