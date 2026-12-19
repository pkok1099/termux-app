package com.termux.storage;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;

/** Posts the "allow this app?" notification and wires its three actions to the receiver. */
public final class StorageAccessNotifier implements ConsentPresenter {

    static final String CHANNEL_ID = "storage_access";

    /** Notification id is constant per package because the tag carries the package name. */
    static final int NOTIFICATION_ID = 1;

    static final String ACTION_ALLOW_ONCE = "com.termux.storage.ALLOW_ONCE";
    static final String ACTION_ALLOW_ALWAYS = "com.termux.storage.ALLOW_ALWAYS";
    static final String ACTION_DENY = "com.termux.storage.DENY";
    static final String ACTION_DISMISSED = "com.termux.storage.DISMISSED";

    static final String EXTRA_PACKAGE = "package";
    static final String EXTRA_REQUEST_ID = "request_id";

    private final Context mContext;
    private final StorageAccessManager mManager;

    public StorageAccessNotifier(@NonNull Context context, @NonNull StorageAccessManager manager) {
        mContext = context.getApplicationContext();
        mManager = manager;
    }

    @Override
    public boolean canPresent() {
        try {
            NotificationManagerCompat manager = NotificationManagerCompat.from(mContext);
            if (!manager.areNotificationsEnabled()) return false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationManager system = mContext.getSystemService(NotificationManager.class);
                if (system == null) return false;
                NotificationChannel channel = system.getNotificationChannel(CHANNEL_ID);
                if (channel == null) return true; // created on first post
                return channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void present(@NonNull String packageName, int uid, @NonNull String scopePath,
                        @NonNull String requestedPath, @NonNull StorageAccessOperation operation,
                        boolean folderScope) {
        try {
            AndroidCallerIdentity identity = new AndroidCallerIdentity(mContext, uid, packageName);
            PendingRequest request = PendingRequest.create(StorageAccessGate.newRequestId(),
                operation, scopePath, requestedPath, folderScope, identity.certificateDigest(packageName));
            mManager.setPending(packageName, request);

            String appLabel = label(packageName);
            boolean documentsUi = isDocumentsUi(packageName);

            Notification.Builder builder = new Notification.Builder(mContext)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle("Akses penyimpanan diminta")
                .setContentText(appLabel + " (" + packageName + ") ingin " + operation.getLabel())
                .setStyle(new Notification.BigTextStyle().bigText(
                    appLabel + " (" + packageName + ")\n"
                        + "ingin " + operation.getLabel() + ": " + requestedPath + "\n"
                        + (folderScope
                            ? "Persetujuan ini berlaku untuk semua berkas di folder "
                              + scopePath + " selama " + (mManager.getGrantWindowMs() / 1000) + " detik.\n\n"
                            : "")
                        + "Pembaca bisa berupa proses pembantu milik aplikasi itu. "
                        + "Setelah disetujui, buka ulang berkasnya."))
                .setAutoCancel(true)
                .setDeleteIntent(dismissIntent(packageName, request.getRequestId()))
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion())
                .setContentIntent(contentIntent());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                builder.setTimeoutAfter(10 * 60 * 1000L);
            }

            if (!operation.isWrite()) {
                builder.addAction(action("Izinkan sekali", ACTION_ALLOW_ONCE, packageName, request.getRequestId()));
            }
            if (!documentsUi) {
                builder.addAction(action("Selalu izinkan", ACTION_ALLOW_ALWAYS, packageName, request.getRequestId()));
            }
            builder.addAction(action("Tolak", ACTION_DENY, packageName, request.getRequestId()));

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "Akses penyimpanan", NotificationManager.IMPORTANCE_DEFAULT);
                channel.setDescription("Permintaan izin untuk berkas di luar folder Termux");
                NotificationManager system = mContext.getSystemService(NotificationManager.class);
                if (system == null) return;
                system.createNotificationChannel(channel);
                builder.setChannelId(CHANNEL_ID);
            }

            NotificationManagerCompat.from(mContext).notify(packageName, NOTIFICATION_ID, builder.build());
        } catch (Throwable t) {
            mManager.clearPending(packageName);
        }
    }

    /** Clears the pending request when the user swipes the notification away. */
    private PendingIntent dismissIntent(@NonNull String packageName, @NonNull String requestId) {
        Intent intent = new Intent(mContext, StorageAccessActionReceiver.class);
        intent.setAction(ACTION_DISMISSED);
        intent.putExtra(EXTRA_PACKAGE, packageName);
        intent.putExtra(EXTRA_REQUEST_ID, requestId);
        return PendingIntent.getBroadcast(mContext,
            (packageName + "#dismissed#" + requestId).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static boolean isDocumentsUi(@NonNull String packageName) {
        return "com.google.android.documentsui".equals(packageName)
            || "com.android.documentsui".equals(packageName);
    }

    private Notification.Action action(String title, String action, String packageName, String requestId) {
        Intent intent = new Intent(mContext, StorageAccessActionReceiver.class);
        intent.setAction(action);
        intent.putExtra(EXTRA_PACKAGE, packageName);
        intent.putExtra(EXTRA_REQUEST_ID, requestId);
        // FLAG_IMMUTABLE is a compile time constant that older releases ignore, so no API branch
        // is needed; the receiver re-validates the request id against pending.<package> anyway.
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        // The request id is part of the request code: two different pending requests must never
        // share a PendingIntent, or a tap on the visible file could act on the next one.
        int requestCode = (packageName + "#" + action + "#" + requestId).hashCode();
        PendingIntent pendingIntent = PendingIntent.getBroadcast(mContext, requestCode, intent, flags);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return new Notification.Action.Builder(null, title, pendingIntent).build();
        }
        //noinspection deprecation
        return new Notification.Action.Builder(android.R.drawable.stat_sys_warning, title, pendingIntent).build();
    }

    /** Contents of a redacted public version so a file name does not appear on the lock screen. */
    private Notification publicVersion() {
        Notification.Builder builder = new Notification.Builder(mContext)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("Akses penyimpanan diminta")
            .setContentText("Buka perangkat untuk melihat detail")
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) builder.setChannelId(CHANNEL_ID);
        return builder.build();
    }

    private PendingIntent contentIntent() {
        Intent intent = new Intent();
        intent.setClassName(mContext, "com.termux.app.activities.SettingsActivity");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(mContext, 0, intent, flags);
    }

    private String label(@NonNull String packageName) {
        try {
            return mContext.getPackageManager()
                .getApplicationLabel(mContext.getPackageManager().getApplicationInfo(packageName, 0))
                .toString();
        } catch (Throwable t) {
            return packageName;
        }
    }
}
