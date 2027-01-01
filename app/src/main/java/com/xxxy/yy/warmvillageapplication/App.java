package com.xxxy.yy.warmvillageapplication;

import android.app.Application;

/** 应用入口：初始化本地会话配置。 */
public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Session.init(this);
    }
}
