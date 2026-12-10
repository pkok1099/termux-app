package com.termux.storage;

/**
 * How strictly access outside {@code $HOME} is guarded when requested through
 * {@code TermuxDocumentsProvider}.
 *
 * <p>Note that {@link #OFF} does not mean "allow": it means the whole permission feature is off and
 * every access outside {@code $HOME} is still denied. Turning the feature off must never reopen the
 * path that audit finding X-6ae80bcf28 reported.
 */
public enum StorageAccessLevel {

    /** Feature off: deny everything outside {@code $HOME}, silently. */
    OFF(0),

    /** Read and thumbnails may be granted per app; writes are always denied. */
    LOW(1),

    /** Reads, thumbnails, creates, deletes and renames may be granted per app. */
    MEDIUM(2),

    /** Like {@link #MEDIUM} for reads, but a grant is single use and writes are always denied. */
    STRICT(3),

    /**
     * Deny everything outside {@code $HOME}, ignoring the allow list and any pending request.
     * Different from {@link #OFF}: the configuration is kept, so switching back restores it.
     */
    LOCKDOWN(4);

    private final int mValue;

    StorageAccessLevel(int value) {
        mValue = value;
    }

    public int getValue() {
        return mValue;
    }

    public static StorageAccessLevel fromValue(int value) {
        for (StorageAccessLevel level : values()) {
            if (level.mValue == value) return level;
        }
        return OFF;
    }

    /** Whether a request may be escalated to the user at all. */
    public boolean requestsConsent() {
        return this != OFF && this != LOCKDOWN;
    }

    /** Whether this level can grant the given operation, as opposed to denying it outright. */
    public boolean canGrant(StorageAccessOperation operation) {
        if (this == OFF || this == LOCKDOWN) return false;
        if (operation.isWrite()) return this == MEDIUM;
        return true;
    }

    /** Whether a grant covers a single open instead of the whole 60 second window. */
    public boolean isSingleUse() {
        return this == STRICT;
    }
}
