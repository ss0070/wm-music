package cn.ss0070;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

public class BluetoothSwitchActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        startService(new Intent(this, BridgeService.class)
                .setAction(BridgeService.ACTION_SWITCH_BLUETOOTH));
        Toast.makeText(this, "正在切换到蓝牙音乐…", Toast.LENGTH_SHORT).show();
        finish();
    }
}
