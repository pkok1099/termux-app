package com.termux.storage;

/** Whether one consent covers a single file or everything inside its folder. */
public enum StorageAccessGranularity {

    /** One approval per file (default). */
    FILE(0),

    /** One approval covers every file inside the same folder for the grant window. */
    FOLDER(1);

    private final int mValue;

    StorageAccessGranularity(int value) {
        mValue = value;
    }

    public int getValue() {
        return mValue;
    }

    public static StorageAccessGranularity fromValue(int value) {
        for (StorageAccessGranularity granularity : values()) {
            if (granularity.mValue == value) return granularity;
        }
        return FILE;
    }
}
