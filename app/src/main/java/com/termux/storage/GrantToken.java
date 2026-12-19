package com.termux.storage;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * A one-shot permission the user gave from a notification: "allow this app to open this document".
 *
 * <p>Mutable and shared between binder threads, so the remaining opens are kept in an
 * {@link AtomicInteger} and the token is removed with a compare-and-remove (see
 * {@link StorageAccessManager#consumeToken}).
 */
final class GrantToken {

    private final String mPackageName;
    private final String mDocumentId;
    private final long mExpiresAt;
    private final boolean mSingleUse;
    private final boolean mReadOnly;
    private final AtomicInteger mRemainingOpen;

    GrantToken(String packageName, String documentId, long expiresAt, boolean singleUse,
               boolean readOnly) {
        mPackageName = packageName;
        mDocumentId = documentId;
        mExpiresAt = expiresAt;
        mSingleUse = singleUse;
        mReadOnly = readOnly;
        // Single use means exactly one open; otherwise the token serves until it expires.
        mRemainingOpen = new AtomicInteger(singleUse ? 1 : Integer.MAX_VALUE);
    }

    String getPackageName() {
        return mPackageName;
    }

    String getDocumentId() {
        return mDocumentId;
    }

    boolean isExpired(long now) {
        return now >= mExpiresAt;
    }

    boolean isSingleUse() {
        return mSingleUse;
    }

    /**
     * A grant for reading must never authorise writing: the user approved "open this file", not
     * "replace or delete it".
     */
    boolean allows(StorageAccessOperation operation) {
        return !mReadOnly || !operation.isWrite();
    }

    AtomicInteger remainingOpen() {
        return mRemainingOpen;
    }
}
