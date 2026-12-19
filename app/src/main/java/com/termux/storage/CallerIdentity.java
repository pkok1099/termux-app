package com.termux.storage;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Who is asking. Split out from the gate so the whole policy matrix can be unit tested without a
 * real binder caller, and so the platform calls live in one place.
 */
public interface CallerIdentity {

    /** {@code getCallingPackage()}: null when the caller cannot be attributed. */
    @Nullable
    String callingPackage();

    /** {@code Binder.getCallingUid()}. */
    int callingUid();

    /** Uid of this Termux process (Termux itself and its shared-uid family). */
    int myUid();

    /** @return the uid that owns the package, or {@code -1} when the package is unknown. */
    int uidOf(@NonNull String packageName);

    /** @return whether the caller runs in the same Android user as this process. */
    boolean isSameUser(int uid);

    /** @return the SHA-256 of the package signing certificate, or null when unavailable. */
    @Nullable
    String certificateDigest(@NonNull String packageName);
}
