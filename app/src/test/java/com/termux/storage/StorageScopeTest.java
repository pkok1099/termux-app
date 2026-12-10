package com.termux.storage;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/**
 * Scope rules of the consent feature: what may be asked about, and what must stay out of service.
 * These are the invariants the device tests kept breaking, so they get a test of their own.
 */
@RunWith(RobolectricTestRunner.class)
public class StorageScopeTest {

    @Test
    public void sharedStorageIsInScope() {
        Assert.assertTrue(StorageAccessGate.isSharedStorage("/storage/emulated/0/Download/a.txt"));
        Assert.assertTrue(StorageAccessGate.isSharedStorage("/storage/emulated/0"));
        Assert.assertTrue(StorageAccessGate.isSharedStorage("/storage/1A2B-3C4D/DCIM/b.jpg"));
    }

    @Test
    public void termuxPrefixAndOtherNonStoragePathsAreOutOfScope() {
        // $PREFIX is where code runs: a consent to write there is a consent to run code, so the
        // feature must never even ask.
        Assert.assertFalse(StorageAccessGate.isSharedStorage(
            "/data/data/com.termux/files/usr/bin/bash"));
        Assert.assertFalse(StorageAccessGate.isSharedStorage("/data/local/tmp/x"));
        Assert.assertFalse(StorageAccessGate.isSharedStorage("/data/user/0/com.other/files/db"));
        Assert.assertFalse(StorageAccessGate.isSharedStorage("/proc/self/maps"));
    }

    @Test
    public void onlyACanonicalStorageTargetCanBecomeAScope() {
        // A symlink in ~/storage is how a volume gets in scope. A symlink pointing into $PREFIX
        // would offer a consent whose grant is code execution, so the target must be /storage/...
        Assert.assertTrue(StorageAccessGate.isStorageRootTarget("/storage/emulated/0"));
        Assert.assertTrue(StorageAccessGate.isStorageRootTarget("/storage/1A2B-3C4D"));
        Assert.assertFalse(StorageAccessGate.isStorageRootTarget("/data/data/com.termux/files/usr"));
        Assert.assertFalse(StorageAccessGate.isStorageRootTarget("/data/local/tmp"));
        Assert.assertFalse(StorageAccessGate.isStorageRootTarget("/storage"));
    }

    @Test
    public void metadataIsHomeOrSharedStorageOnly() {
        String home = com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH;
        java.util.List<String> roots = java.util.Arrays.asList("/storage/emulated/0");
        // The roots are read from the device filesystem (canonical targets of the ~/storage
        // symlinks), so a unit test has to supply them; asserting against the live filesystem is
        // what made this test fail on a machine without ~/storage.
        Assert.assertTrue("inside $HOME is always readable",
            StorageAccessGate.isMetadataAllowed(home + "/notes.txt", home, roots));
        Assert.assertTrue(StorageAccessGate.isMetadataAllowed("/storage/emulated/0/Pictures/x.jpg", home, roots));
        Assert.assertTrue(StorageAccessGate.isMetadataAllowed("/storage/emulated/0", home, roots));
        Assert.assertFalse("no metadata oracle outside storage",
            StorageAccessGate.isMetadataAllowed("/data/data/com.termux/files/usr/etc/passwd", home, roots));
        Assert.assertFalse("a shared prefix is not a child",
            StorageAccessGate.isMetadataAllowed("/data/data/com.termux/files/homework/x", home, roots));
    }

    @Test
    public void metadataStaysClosedWhenNoStorageRootIsKnown() {
        String home = com.termux.shared.termux.TermuxConstants.TERMUX_HOME_DIR_PATH;
        // termux-setup-storage not run yet: nothing outside $HOME may be disclosed, not even /storage.
        Assert.assertFalse(StorageAccessGate.isMetadataAllowed("/storage/emulated/0/DCIM/a.jpg",
            home, java.util.Collections.emptyList()));
    }
}
