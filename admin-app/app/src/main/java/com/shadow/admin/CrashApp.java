package com.shadow.admin;

import android.app.Application;

/** Installs the crash shield as early as possible (before any Activity). */
public class CrashApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        CrashShield.install(this);
    }
}
