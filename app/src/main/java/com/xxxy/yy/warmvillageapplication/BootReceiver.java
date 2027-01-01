package com.xxxy.yy.warmvillageapplication;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 手机重启后在已登录状态下恢复后台摔倒守护。 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            FallGuardService.start(context);
        }
    }
}
