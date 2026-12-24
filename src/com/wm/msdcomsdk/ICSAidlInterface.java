package com.wm.msdcomsdk;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;
import com.wm.msdcomsdk.constant.CSMessage;

public interface ICSAidlInterface extends IInterface {
    int getSubDispMode() throws RemoteException;

    void registerClientCallback(String str, ICSCallbackAidlInterface iCSCallbackAidlInterface) throws RemoteException;

    boolean sendJsonMsg(int i, String str, String str2, String str3) throws RemoteException;

    boolean sendParcelMsg(int i, String str, CSMessage cSMessage) throws RemoteException;

    void unRegisterClientCallback(String str, ICSCallbackAidlInterface iCSCallbackAidlInterface) throws RemoteException;

    abstract class Stub extends Binder implements ICSAidlInterface {
        private static final String DESCRIPTOR = "com.wm.msdcomsdk.ICSAidlInterface";
        static final int TRANSACTION_getSubDispMode = 5;
        static final int TRANSACTION_registerClientCallback = 1;
        static final int TRANSACTION_sendJsonMsg = 3;
        static final int TRANSACTION_sendParcelMsg = 4;
        static final int TRANSACTION_unRegisterClientCallback = 2;

        public Stub() {
            attachInterface(this, DESCRIPTOR);
        }

        public static ICSAidlInterface asInterface(IBinder obj) {
            if (obj == null) {
                return null;
            }
            IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
            if (iin != null && (iin instanceof ICSAidlInterface)) {
                return (ICSAidlInterface) iin;
            }
            return new Proxy(obj);
        }

        @Override
        public IBinder asBinder() {
            return this;
        }

        @Override
        public boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            CSMessage msg;
            switch (code) {
                case 1:
                    data.enforceInterface(DESCRIPTOR);
                    String arg0 = data.readString();
                    ICSCallbackAidlInterface arg1 = ICSCallbackAidlInterface.Stub.asInterface(data.readStrongBinder());
                    registerClientCallback(arg0, arg1);
                    reply.writeNoException();
                    return true;
                case 2:
                    data.enforceInterface(DESCRIPTOR);
                    String arg3 = data.readString();
                    ICSCallbackAidlInterface arg4 = ICSCallbackAidlInterface.Stub.asInterface(data.readStrongBinder());
                    unRegisterClientCallback(arg3, arg4);
                    reply.writeNoException();
                    return true;
                case 3:
                    data.enforceInterface(DESCRIPTOR);
                    int arg5 = data.readInt();
                    String arg6 = data.readString();
                    String arg7 = data.readString();
                    String arg8 = data.readString();
                    boolean result = sendJsonMsg(arg5, arg6, arg7, arg8);
                    reply.writeNoException();
                    reply.writeInt(result ? 1 : 0);
                    return true;
                case 4:
                    data.enforceInterface(DESCRIPTOR);
                    int arg9 = data.readInt();
                    String arg10 = data.readString();
                    if (data.readInt() != 0) {
                        msg = CSMessage.CREATOR.createFromParcel(data);
                    } else {
                        msg = null;
                    }
                    boolean result2 = sendParcelMsg(arg9, arg10, msg);
                    reply.writeNoException();
                    reply.writeInt(result2 ? 1 : 0);
                    return true;
                case 5:
                    data.enforceInterface(DESCRIPTOR);
                    int result3 = getSubDispMode();
                    reply.writeNoException();
                    reply.writeInt(result3);
                    return true;
                case 1598968902:
                    reply.writeString(DESCRIPTOR);
                    return true;
                default:
                    return super.onTransact(code, data, reply, flags);
            }
        }

        private static class Proxy implements ICSAidlInterface {
            private IBinder mRemote;

            Proxy(IBinder remote) {
                this.mRemote = remote;
            }

            @Override
            public IBinder asBinder() {
                return this.mRemote;
            }

            @Override
            public void registerClientCallback(String CID, ICSCallbackAidlInterface callback) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    data.writeString(CID);
                    data.writeStrongBinder(callback != null ? callback.asBinder() : null);
                    this.mRemote.transact(1, data, reply, 0);
                    reply.readException();
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }

            @Override
            public void unRegisterClientCallback(String CID, ICSCallbackAidlInterface callback) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    data.writeString(CID);
                    data.writeStrongBinder(callback != null ? callback.asBinder() : null);
                    this.mRemote.transact(2, data, reply, 0);
                    reply.readException();
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }

            @Override
            public boolean sendJsonMsg(int target, String CID, String id, String dataStr) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    data.writeInt(target);
                    data.writeString(CID);
                    data.writeString(id);
                    data.writeString(dataStr);
                    this.mRemote.transact(3, data, reply, 0);
                    reply.readException();
                    return reply.readInt() != 0;
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }

            @Override
            public boolean sendParcelMsg(int target, String CID, CSMessage msg) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    data.writeInt(target);
                    data.writeString(CID);
                    if (msg != null) {
                        data.writeInt(1);
                        msg.writeToParcel(data, 0);
                    } else {
                        data.writeInt(0);
                    }
                    this.mRemote.transact(4, data, reply, 0);
                    reply.readException();
                    return reply.readInt() != 0;
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }

            @Override
            public int getSubDispMode() throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    this.mRemote.transact(5, data, reply, 0);
                    reply.readException();
                    return reply.readInt();
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }
        }
    }
}
