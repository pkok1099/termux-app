package com.termux.storage;

import androidx.annotation.NonNull;

/**
 * Shows the "allow this app?" notification. Injected so tests can assert what would be shown
 * without a notification manager.
 */
public interface ConsentPresenter {

    /** @return false when a consent screen cannot be shown at all (fail-closed). */
    boolean canPresent();

    /**
     * Posts the request notification. The gate has already denied the current call: whatever the
     * user answers applies to the next attempt.
     */
    void present(@NonNull String packageName, int uid, @NonNull String scopePath,
                 @NonNull String requestedPath, @NonNull StorageAccessOperation operation,
                 boolean folderScope);
}
