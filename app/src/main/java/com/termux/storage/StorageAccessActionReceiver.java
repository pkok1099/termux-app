package com.termux.storage;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;

/**
 * Handles the three notification actions. Everything is re-validated here: an action is only
 * honoured when it matches the pending request that was recorded when the notification was posted,
 * the feature level is unchanged and the app is still installed. Anything else is a no-op.
 *
 * <p>The receiver is declared {@code exported="false"} in the manifest, so no other app can send
 * these intents; the request id is a second line of defence against a stale or forged action.
 */
public final class StorageAccessActionReceiver extends BroadcastReceiver {

    private static final String LOG_TAG = "StorageAccessReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || intent.getAction() == null) return;
        Context appContext = context.getApplicationContext();
        StorageAccessManager manager = StorageAccessManager.getInstance(appContext);
        String packageName = intent.getStringExtra(StorageAccessNotifier.EXTRA_PACKAGE);
        String requestId = intent.getStringExtra(StorageAccessNotifier.EXTRA_REQUEST_ID);
        String action = intent.getAction();

        try {
            handle(appContext, manager, packageName, requestId, action);
        } catch (Throwable t) {
            Log.e(LOG_TAG, "action handling failed: " + t);
        }
    }

    private void handle(@NonNull Context context, @NonNull StorageAccessManager manager,
                        String packageName, String requestId, @NonNull String action) {
        if (packageName == null || requestId == null) return;

        PendingRequest pending = manager.getPending(packageName);
        if (pending == null || !pending.getRequestId().equals(requestId)) {
            Log.i(LOG_TAG, "ignoring stale action " + action + " for " + packageName);
            return;
        }
        if (pending.isExpired(System.currentTimeMillis())) {
            Log.i(LOG_TAG, "ignoring expired action " + action + " for " + packageName);
            manager.clearPending(packageName);
            cancel(context, packageName);
            return;
        }
        StorageAccessLevel level = manager.getLevel();
        if (level == StorageAccessLevel.OFF || level == StorageAccessLevel.LOCKDOWN) {
            manager.clearPending(packageName);
            cancel(context, packageName);
            return;
        }

        // The app must still be the one the notification was about: same uid, same signing key.
        int currentUid = uidOf(context, packageName);
        if (currentUid < 0) {
            manager.clearPending(packageName);
            cancel(context, packageName);
            return;
        }

        // Same package, different signing key since the notification was shown: not the app the
        // user was looking at, so the approval must not apply (spec §9).
        String currentDigest = new AndroidCallerIdentity(context, currentUid, packageName)
            .certificateDigest(packageName);
        String notifiedDigest = pending.getCertificateDigest();
        // No digest on either side means we cannot prove it is the same app: refuse rather than
        // hand out a grant to whatever now owns that package name.
        if (notifiedDigest == null || notifiedDigest.isEmpty()
            || currentDigest == null || !notifiedDigest.equals(currentDigest)) {
            Log.i(LOG_TAG, "signing certificate changed for " + packageName + ", ignoring action");
            manager.clearPending(packageName);
            cancel(context, packageName);
            return;
        }

        switch (action) {
            case StorageAccessNotifier.ACTION_DISMISSED:
                manager.clearPending(packageName);
                return;

            case StorageAccessNotifier.ACTION_ALLOW_ONCE:
                if (pending.getOperation().isWrite()) {
                    // "Allow once" is a read grant by definition (spec §5): a write needs the
                    // standing allow list, which the user can revoke later.
                    manager.clearPending(packageName);
                    cancel(context, packageName);
                    return;
                }
                manager.grantToken(packageName, currentUid, pending.getDocumentId(),
                    System.currentTimeMillis(), level.isSingleUse(), true);
                manager.resetDenials(packageName);
                manager.clearPending(packageName);
                cancel(context, packageName);
                break;

            case StorageAccessNotifier.ACTION_ALLOW_ALWAYS:
                // DocumentsUI must never be permanently allowed: it calls the provider on behalf of
                // every app that uses the picker.
                if (StorageAccessNotifier.isDocumentsUi(packageName)
                    || level == StorageAccessLevel.STRICT
                    || !level.canGrant(StorageAccessOperation.READ)) {
                    manager.clearPending(packageName);
                    cancel(context, packageName);
                    return;
                }
                AndroidCallerIdentity identity = new AndroidCallerIdentity(context, -1, packageName);
                manager.allowPackage(packageName, identity.certificateDigest(packageName), currentUid);
                manager.resetDenials(packageName);
                manager.clearPending(packageName);
                cancel(context, packageName);
                break;

            case StorageAccessNotifier.ACTION_DENY:
                manager.clearPending(packageName);
                manager.recordDenial(packageName, System.currentTimeMillis());
                cancel(context, packageName);
                break;

            default:
                Log.i(LOG_TAG, "unknown action " + action);
        }
    }

    private static int uidOf(@NonNull Context context, @NonNull String packageName) {
        try {
            return context.getPackageManager().getPackageUid(packageName, 0);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static void cancel(@NonNull Context context, @NonNull String packageName) {
        try {
            NotificationManagerCompat.from(context).cancel(packageName, StorageAccessNotifier.NOTIFICATION_ID);
        } catch (Throwable ignored) {
            // Nothing to do.
        }
    }
}
