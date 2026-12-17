package com.google.android.libraries.launcherclient;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import app.lawnchair.FeedBridge;

public class BaseClientService implements ServiceConnection {
    /**
     * Fugueti: binding the feed service resolves the bridge (resolveService and a signature check
     * through PackageManager) and calls bindService()/unbindService(), all binder calls into
     * system_server. LauncherClient binds on every onStart() and unbinds on every onStop(), so
     * this ran on the main thread during the return-home transition and blocked it for up to
     * ~45 ms while the window manager was busy. Every bind and unbind now runs, in order, on this
     * one thread; {@link #mConnected} is only touched here. Connection callbacks still arrive on
     * the main thread (Android delivers them there, and LauncherClientBridge posts its own).
     */
    private static final Handler sConnectionHandler;

    static {
        HandlerThread thread = new HandlerThread("FuguetiFeedConnection");
        thread.start();
        sConnectionHandler = new Handler(thread.getLooper());
    }

    private static final Handler sMainHandler = new Handler(Looper.getMainLooper());

    private boolean mConnected;
    private final Context mContext;
    private final int mFlags;
    private final ServiceConnection mBridge;

    BaseClientService(Context context, int flags) {
        mContext = context;
        mFlags = flags;
        mBridge = FeedBridge.useBridge(context)
                ? new LauncherClientBridge(this, flags)
                : this;
    }

    /**
     * Fugueti: binds {@code first} and then {@code second} (in that order, the second only if the
     * first is connected) on the connection thread, and runs {@code onFailure} on the main thread
     * if either could not be bound.
     */
    static void connectAsync(BaseClientService first, BaseClientService second, Runnable onFailure) {
        sConnectionHandler.post(() -> {
            if (!first.connectNow() || !second.connectNow()) {
                sMainHandler.post(onFailure);
            }
        });
    }

    public final void disconnect() {
        sConnectionHandler.post(this::disconnectNow);
    }

    private boolean connectNow() {
        if (!mConnected) {
            try {
                mConnected = mContext.bindService(LauncherClient.getIntent(mContext,
                        FeedBridge.useBridge(mContext)), mBridge, mFlags);
            } catch (Throwable e) {
                Log.e("LauncherClient", "Unable to connect to overlay service", e);
            }
        }
        return mConnected;
    }

    private void disconnectNow() {
        if (mConnected) {
            mConnected = false;
            try {
                mContext.unbindService(mBridge);
            } catch (IllegalArgumentException e) {
                // Already unbound by Android (the activity was destroyed first).
            }
        }
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder service) {
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
    }
}
