package com.termux.storage;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Persistent state of the "access outside $HOME" permission feature: level, allow list (bound to the
 * signing certificate), block list, denial counters and the short lived one-shot grants.
 *
 * <p>Threading: provider entry points run on binder threads, so grants live in a
 * {@link ConcurrentHashMap} keyed by package+uid+document with an {@link AtomicInteger} counter, and
 * the denial counters are written under a single lock. Corrupt state is treated as
 * {@link StorageAccessLevel#OFF} rather than guessed at.
 */
public final class StorageAccessManager {

    private static final String LOG_TAG = "StorageAccessManager";

    static final String PREFS_NAME = "storage_access";

    /** Default grant window; the user can change it from settings. */
    static final long GRANT_WINDOW_MS = 60_000L;
    static final int DENY_LIMIT = 3;
    static final long DENY_WINDOW_MS = 60_000L;

    private static final String KEY_LEVEL = "level";
    private static final String PREFIX_ALLOW = "allow.";
    private static final String PREFIX_ALLOW_UID = "allow_uid.";
    private static final String PREFIX_BLOCKED = "blocked.";
    private static final String PREFIX_DENY_COUNT = "deny_count.";
    private static final String PREFIX_DENY_WINDOW = "deny_window.";
    private static final String PREFIX_PENDING = "pending.";
    private static final String KEY_GRANULARITY = "granularity";
    private static final String KEY_GRANT_WINDOW_MS = "grant_window_ms";
    private static final String KEY_SEPARATOR = "\u0000";

    private static volatile StorageAccessManager sInstance;

    private final SharedPreferences mPreferences;
    private final Map<String, GrantToken> mTokens = new ConcurrentHashMap<>();
    private final Object mDenyLock = new Object();

    StorageAccessManager(@NonNull SharedPreferences preferences) {
        mPreferences = preferences;
    }

    @NonNull
    public static StorageAccessManager getInstance(@NonNull Context context) {
        StorageAccessManager instance = sInstance;
        if (instance == null) {
            synchronized (StorageAccessManager.class) {
                instance = sInstance;
                if (instance == null) {
                    instance = new StorageAccessManager(context.getApplicationContext()
                        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE));
                    sInstance = instance;
                }
            }
        }
        return instance;
    }

    // ------------------------------------------------------------------ level

    @NonNull
    public StorageAccessLevel getLevel() {
        // The consent channel needs API 24+ (NotificationManagerCompat); below that the feature
        // must behave exactly like OFF instead of denying silently with no way to approve.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.N) {
            return StorageAccessLevel.OFF;
        }
        try {
            int value = mPreferences.getInt(KEY_LEVEL, StorageAccessLevel.OFF.getValue());
            return StorageAccessLevel.fromValue(value);
        } catch (Throwable t) {
            // Unreadable state must never be read as "allow".
            Log.e(LOG_TAG, "corrupt level state, treating feature as OFF: " + t);
            return StorageAccessLevel.OFF;
        }
    }

    public void setLevel(@NonNull StorageAccessLevel level) {
        mPreferences.edit().putInt(KEY_LEVEL, level.getValue()).apply();
    }

    @NonNull
    public StorageAccessGranularity getGranularity() {
        try {
            return StorageAccessGranularity.fromValue(
                mPreferences.getInt(KEY_GRANULARITY, StorageAccessGranularity.FILE.getValue()));
        } catch (Throwable t) {
            return StorageAccessGranularity.FILE;
        }
    }

    public void setGranularity(@NonNull StorageAccessGranularity granularity) {
        mPreferences.edit().putInt(KEY_GRANULARITY, granularity.getValue()).apply();
    }

    /** How long an "allow once" grant stays usable (30 s, 60 s or 5 min). */
    public long getGrantWindowMs() {
        try {
            long value = mPreferences.getLong(KEY_GRANT_WINDOW_MS, GRANT_WINDOW_MS);
            return value >= 10_000L && value <= 3_600_000L ? value : GRANT_WINDOW_MS;
        } catch (Throwable t) {
            return GRANT_WINDOW_MS;
        }
    }

    public void setGrantWindowMs(long windowMs) {
        mPreferences.edit().putLong(KEY_GRANT_WINDOW_MS, windowMs).apply();
    }

    // ------------------------------------------------------------------ allow / block lists

    /** @return the signing certificate digest recorded when the user approved, or null. */
    @Nullable
    public String getAllowedCertificateDigest(@NonNull String packageName) {
        try {
            return mPreferences.getString(PREFIX_ALLOW + packageName, null);
        } catch (Throwable t) {
            return null;
        }
    }

    public void allowPackage(@NonNull String packageName, @Nullable String certificateDigest, int uid) {
        if (StorageAccessNotifier.isDocumentsUi(packageName)) {
            // The picker calls the provider on behalf of every app, so a permanent grant to it
            // would be a permanent grant to all of them.
            Log.w(LOG_TAG, "refusing to allow DocumentsUI permanently: " + packageName);
            return;
        }
        SharedPreferences.Editor editor = mPreferences.edit();
        editor.putString(PREFIX_ALLOW + packageName, certificateDigest == null ? "" : certificateDigest);
        editor.putInt(PREFIX_ALLOW_UID + packageName, uid);
        editor.remove(PREFIX_BLOCKED + packageName);
        editor.remove(PREFIX_DENY_COUNT + packageName);
        editor.remove(PREFIX_DENY_WINDOW + packageName);
        editor.apply();
    }

    /** Uid recorded when the user approved the app, or -1. */
    public int getAllowedUid(@NonNull String packageName) {
        try {
            return mPreferences.getInt(PREFIX_ALLOW_UID + packageName, -1);
        } catch (Throwable t) {
            return -1;
        }
    }

    public void revokePackage(@NonNull String packageName) {
        mPreferences.edit()
            .remove(PREFIX_ALLOW + packageName)
            .remove(PREFIX_ALLOW_UID + packageName)
            .apply();
    }

    public boolean isPackageBlocked(@NonNull String packageName) {
        return mPreferences.contains(PREFIX_BLOCKED + packageName);
    }

    public void blockPackage(@NonNull String packageName, long now) {
        mPreferences.edit()
            .putLong(PREFIX_BLOCKED + packageName, now)
            .remove(PREFIX_DENY_COUNT + packageName)
            .remove(PREFIX_DENY_WINDOW + packageName)
            .apply();
    }

    /** Unblocking resets the counters, otherwise the next denial would block again. */
    public void unblockPackage(@NonNull String packageName) {
        mPreferences.edit()
            .remove(PREFIX_BLOCKED + packageName)
            .remove(PREFIX_DENY_COUNT + packageName)
            .remove(PREFIX_DENY_WINDOW + packageName)
            .apply();
    }

    @NonNull
    public Set<String> getAllowlist() {
        Set<String> allowed = new HashSet<>();
        for (String key : mPreferences.getAll().keySet()) {
            if (key.startsWith(PREFIX_ALLOW)) allowed.add(key.substring(PREFIX_ALLOW.length()));
        }
        return allowed;
    }

    @NonNull
    public Set<String> getBlocklist() {
        Set<String> blocked = new HashSet<>();
        for (String key : mPreferences.getAll().keySet()) {
            if (key.startsWith(PREFIX_BLOCKED)) blocked.add(key.substring(PREFIX_BLOCKED.length()));
        }
        return blocked;
    }

    public void pruneMissingPackages(@NonNull Set<String> installedPackages) {
        SharedPreferences.Editor editor = null;
        for (String key : new HashSet<>(mPreferences.getAll().keySet())) {
            String packageName = null;
            if (key.startsWith(PREFIX_ALLOW)) packageName = key.substring(PREFIX_ALLOW.length());
            else if (key.startsWith(PREFIX_BLOCKED)) packageName = key.substring(PREFIX_BLOCKED.length());
            if (packageName == null || installedPackages.contains(packageName)) continue;
            if (editor == null) editor = mPreferences.edit();
            editor.remove(key);
            editor.remove(PREFIX_ALLOW_UID + packageName);
            editor.remove(PREFIX_DENY_COUNT + packageName);
            editor.remove(PREFIX_DENY_WINDOW + packageName);
            editor.remove(PREFIX_PENDING + packageName);
        }
        if (editor != null) editor.apply();
    }

    // ------------------------------------------------------------------ one-shot grants

    private static String tokenKey(@NonNull String packageName, int uid, @NonNull String documentId) {
        // The uid is part of the key: uids are recycled after a reinstall, so keying on the uid
        // alone would let a different app inherit a live grant.
        return packageName + KEY_SEPARATOR + uid + KEY_SEPARATOR + documentId;
    }

    @NonNull
    public GrantToken grantToken(@NonNull String packageName, int uid, @NonNull String documentId,
                                 long now, boolean singleUse, boolean readOnly) {
        GrantToken token = new GrantToken(packageName, documentId, now + getGrantWindowMs(), singleUse,
            readOnly);
        mTokens.put(tokenKey(packageName, uid, documentId), token);
        return token;
    }

    /**
     * Spends a grant. Single use grants are decremented with a CAS loop and removed with a
     * compare-and-remove, so two binder threads cannot spend the same last open.
     */
    public boolean consumeToken(@NonNull String packageName, int uid, @NonNull String documentId,
                                long now, @NonNull StorageAccessOperation operation) {
        String key = tokenKey(packageName, uid, documentId);
        GrantToken token = mTokens.get(key);
        if (token == null) return false;
        if (!token.allows(operation)) return false;
        if (token.isExpired(now)) {
            mTokens.remove(key, token);
            return false;
        }
        if (!token.isSingleUse()) return true;

        AtomicInteger remaining = token.remainingOpen();
        while (true) {
            int current = remaining.get();
            if (current <= 0) {
                mTokens.remove(key, token);
                return false;
            }
            if (remaining.compareAndSet(current, current - 1)) {
                if (current - 1 == 0) mTokens.remove(key, token);
                return true;
            }
        }
    }

    int liveGrantCount() {
        return mTokens.size();
    }

    void clearGrants() {
        mTokens.clear();
    }

    // ------------------------------------------------------------------ denial / cooldown

    /** @return true when this denial crossed the limit and blocked the app. */
    public boolean recordDenial(@NonNull String packageName, long now) {
        synchronized (mDenyLock) {
            int count = mPreferences.getInt(PREFIX_DENY_COUNT + packageName, 0);
            long windowStart = mPreferences.getLong(PREFIX_DENY_WINDOW + packageName, 0L);
            if (windowStart == 0L || now < windowStart || now - windowStart > DENY_WINDOW_MS) {
                count = 0;
                windowStart = now;
            }
            count++;

            SharedPreferences.Editor editor = mPreferences.edit();
            boolean blocked = count >= DENY_LIMIT;
            if (blocked) {
                editor.putLong(PREFIX_BLOCKED + packageName, now);
                editor.remove(PREFIX_DENY_COUNT + packageName);
                editor.remove(PREFIX_DENY_WINDOW + packageName);
                    } else {
                editor.putInt(PREFIX_DENY_COUNT + packageName, count);
                editor.putLong(PREFIX_DENY_WINDOW + packageName, windowStart);
            }
            editor.apply();
            return blocked;
        }
    }

    public void resetDenials(@NonNull String packageName) {
        synchronized (mDenyLock) {
            mPreferences.edit()
                .remove(PREFIX_DENY_COUNT + packageName)
                .remove(PREFIX_DENY_WINDOW + packageName)
                .apply();
        }
    }

    int denyCount(@NonNull String packageName) {
        return mPreferences.getInt(PREFIX_DENY_COUNT + packageName, 0);
    }

    // ------------------------------------------------------------------ pending request

    @Nullable
    public PendingRequest getPending(@NonNull String packageName) {
        String value;
        try {
            value = mPreferences.getString(PREFIX_PENDING + packageName, null);
        } catch (Throwable t) {
            return null;
        }
        return PendingRequest.decode(value);
    }

    public void setPending(@NonNull String packageName, @NonNull PendingRequest request) {
        mPreferences.edit().putString(PREFIX_PENDING + packageName, request.encode()).apply();
    }

    public void clearPending(@NonNull String packageName) {
        mPreferences.edit().remove(PREFIX_PENDING + packageName).apply();
    }
}
