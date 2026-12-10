package com.termux.storage;

/** The provider operations that can reach a file outside {@code $HOME}. */
public enum StorageAccessOperation {

    READ("read", false),
    THUMBNAIL("thumbnail", false),
    CREATE("create", true),
    DELETE("delete", true),
    RENAME("rename", true);

    private final String mLabel;
    private final boolean mWrite;

    StorageAccessOperation(String label, boolean write) {
        mLabel = label;
        mWrite = write;
    }

    public String getLabel() {
        return mLabel;
    }

    public boolean isWrite() {
        return mWrite;
    }
}
