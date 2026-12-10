package com.termux.storage;

import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;

/**
 * A request that was denied and announced in a notification, kept so that the notification action
 * knows what the user is actually approving.
 *
 * <p>Stored in preferences rather than in the PendingIntent extras, so a stale action can never be
 * pointed at a different document and the action still works if the process was restarted. Free
 * text fields are Base64 encoded because a file name may contain the separator or a newline.
 */
public final class PendingRequest {

    /** A notification that nobody answered must not stay valid forever. */
    static final long TTL_MS = 10 * 60 * 1000L;

    private final String mRequestId;
    private final long mCreatedAt;
    private final @NonNull StorageAccessOperation mOperation;
    private final @NonNull String mDocumentId;
    private final @NonNull String mDisplayName;
    private final String mCertificateDigest;
    private final boolean mFolderScope;

    public PendingRequest(@NonNull String requestId, long createdAt,
                          @NonNull StorageAccessOperation operation,
                          @NonNull String documentId, @NonNull String displayName,
                          boolean folderScope, String certificateDigest) {
        mRequestId = requestId;
        mCreatedAt = createdAt;
        mOperation = operation;
        mDocumentId = documentId;
        mDisplayName = displayName;
        mCertificateDigest = certificateDigest;
        mFolderScope = folderScope;
    }

    public static PendingRequest create(@NonNull String requestId,
                                        @NonNull StorageAccessOperation operation,
                                        @NonNull String documentId, @NonNull String displayName,
                                        boolean folderScope, String certificateDigest) {
        return new PendingRequest(requestId, System.currentTimeMillis(), operation, documentId,
            displayName, folderScope, certificateDigest);
    }

    /** Digest of the signing certificate at the moment the notification was shown. */
    public boolean isFolderScope() {
        return mFolderScope;
    }

    public String getCertificateDigest() {
        return mCertificateDigest;
    }

    public boolean isExpired(long now) {
        return now - mCreatedAt > TTL_MS;
    }

    @NonNull
    public String getRequestId() {
        return mRequestId;
    }

    @NonNull
    public StorageAccessOperation getOperation() {
        return mOperation;
    }

    @NonNull
    public String getDocumentId() {
        return mDocumentId;
    }

    @NonNull
    public String getDisplayName() {
        return mDisplayName;
    }

    @NonNull
    String encode() {
        return mRequestId + "|" + mCreatedAt + "|" + mOperation.name() + "|"
            + base64(mDocumentId) + "|" + base64(mDisplayName) + "|"
            + base64(mCertificateDigest == null ? "" : mCertificateDigest) + "|"
            + (mFolderScope ? "1" : "0");
    }

    /** @return the decoded request, or {@code null} when the stored value cannot be understood. */
    @Nullable
    public static PendingRequest decode(String value) {
        if (value == null) return null;
        String[] parts = value.split("\\|", 7);
        if (parts.length != 7) return null;
        try {
            return new PendingRequest(parts[0], Long.parseLong(parts[1]),
                StorageAccessOperation.valueOf(parts[2]), unbase64(parts[3]), unbase64(parts[4]),
                "1".equals(parts[6]), unbase64(parts[5]));
        } catch (Throwable t) {
            return null;
        }
    }

    private static String base64(@NonNull String value) {
        return Base64.encodeToString(value.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static String unbase64(@NonNull String value) {
        return new String(Base64.decode(value, Base64.NO_WRAP), StandardCharsets.UTF_8);
    }
}
