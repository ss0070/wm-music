package cn.ss0070;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "BtAutoSwitch";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            return;
        }
        Log.d(TAG, "BOOT_COMPLETED, starting BridgeService");
        try {
            context.startService(new Intent(context, BridgeService.class)
                    .setAction(BridgeService.ACTION_ENABLE));
        } catch (Throwable t) {
            Log.w(TAG, "Boot service start failed", t);
        }
        try {
            Intent ui = new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            context.startActivity(ui);
        } catch (Throwable t) {
            Log.w(TAG, "Boot UI start failed", t);
        }
    }
}
