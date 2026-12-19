package com.termux.filepicker;

import android.os.ParcelFileDescriptor;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** Only the two documented read modes are reads; everything else is treated as a write. */
@RunWith(RobolectricTestRunner.class)
public class OpenModeTest {

    @Test
    public void onlyROrRtAreReads() {
        Assert.assertFalse(TermuxDocumentsProvider.isWriteMode("r"));
        Assert.assertFalse(TermuxDocumentsProvider.isWriteMode("rt"));

        Assert.assertTrue(TermuxDocumentsProvider.isWriteMode("w"));
        Assert.assertTrue(TermuxDocumentsProvider.isWriteMode("wt"));
        Assert.assertTrue(TermuxDocumentsProvider.isWriteMode("wa"));
        Assert.assertTrue(TermuxDocumentsProvider.isWriteMode("rw"));
        Assert.assertTrue(TermuxDocumentsProvider.isWriteMode("rwt"));
    }

    @Test
    public void unknownModesFailClosedAsWrites() {
        Assert.assertTrue(TermuxDocumentsProvider.isWriteMode(null));
        Assert.assertTrue(TermuxDocumentsProvider.isWriteMode(""));
        Assert.assertTrue(TermuxDocumentsProvider.isWriteMode("rb"));
        Assert.assertTrue(TermuxDocumentsProvider.isWriteMode("r+"));
    }

    /** "rb" is not part of the contract: the platform rejects it, which the provider maps to a file error. */
    @Test
    public void javaStyleModeIsRejectedByThePlatform() {
        Assert.assertThrows(IllegalArgumentException.class, () -> ParcelFileDescriptor.parseMode("rb"));
        Assert.assertNotNull(ParcelFileDescriptor.parseMode("r"));
        Assert.assertNotNull(ParcelFileDescriptor.parseMode("rwt"));
    }
}
