package com.google.android.settings.experiments;

import android.content.ContentProviderClient;
import android.content.ContentResolver;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public abstract class GServicesProxy {
    private static final String TAG = "GServicesProxy";
    private static final Uri PROXY_AUTHORITY =
            new Uri.Builder()
                    .scheme("content")
                    .authority("com.google.android.settings.intelligence.provider.serviceflags")
                    .build();
    private static final ExecutorService sExecutor = createExecutor();

    private static ExecutorService createExecutor() {
        ThreadPoolExecutor executor =
                new ThreadPoolExecutor(
                        /* corePoolSize= */ 2,
                        /* maximumPoolSize= */ 2,
                        /* keepAliveTime= */ 30L,
                        TimeUnit.SECONDS,
                        new LinkedBlockingQueue<>(),
                        runnable -> {
                            Thread thread = new Thread(runnable, "GServicesProxy");
                            thread.setDaemon(true);
                            return thread;
                        });
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    public static boolean getBoolean(
            ContentResolver contentResolver, String key, boolean defaultValue) {
        Bundle request = buildRequest(key);
        request.putBoolean("default", defaultValue);
        Bundle result = getResult(contentResolver, "getBooleanForKey", request);
        return result == null ? defaultValue : result.getBoolean("value", defaultValue);
    }

    public static String getString(
            ContentResolver contentResolver, String key, String defaultValue) {
        Bundle request = buildRequest(key);
        Bundle result = getResult(contentResolver, "getStringForKey", request);
        // Matches stock: the default is added after the query, so the provider never sees it.
        request.putString("default", defaultValue);
        return result == null ? defaultValue : result.getString("value", defaultValue);
    }

    public static long getLong(ContentResolver contentResolver, String key, long defaultValue) {
        Bundle request = buildRequest(key);
        request.putLong("default", defaultValue);
        Bundle result = getResult(contentResolver, "getLongForKey", request);
        return result == null ? defaultValue : result.getLong("value", defaultValue);
    }

    private static Bundle buildRequest(String key) {
        Bundle bundle = new Bundle();
        bundle.putString("key", key);
        return bundle;
    }

    private static Bundle getResult(
            final ContentResolver contentResolver, final String method, final Bundle extras) {
        Future<Bundle> future = null;
        try {
            future =
                    sExecutor.submit(
                            () -> {
                                try (ContentProviderClient client =
                                        contentResolver.acquireUnstableContentProviderClient(
                                                PROXY_AUTHORITY)) {
                                    if (client == null) {
                                        return null;
                                    }
                                    return client.call(method, null, extras);
                                }
                            });
            return future.get(100L, TimeUnit.MILLISECONDS);
        } catch (TimeoutException unused) {
            if (future != null) {
                future.cancel(true);
            }
            Log.w(TAG, "Timeout to query service flag provider for method " + method);
            return null;
        } catch (InterruptedException e) {
            if (future != null) {
                future.cancel(true);
            }
            Thread.currentThread().interrupt();
            Log.w(TAG, "Interrupted while querying service flag provider for method " + method, e);
            return null;
        } catch (Exception e) {
            Log.e(TAG, "Failed to query service flag provider for method " + method, e);
            return null;
        }
    }
}
