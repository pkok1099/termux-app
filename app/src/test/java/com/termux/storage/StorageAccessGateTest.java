package com.termux.storage;

import android.content.Context;
import android.content.SharedPreferences;

import com.termux.shared.termux.TermuxConstants;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** The policy matrix of the storage-access feature, without a device. */
@RunWith(RobolectricTestRunner.class)
public class StorageAccessGateTest {

    private static final String PKG = "com.example.reader";
    private static final int UID = 10123;
    private static final int MY_UID = 10437;
    private static final String DIGEST = "digest-a";

    private StorageAccessManager mManager;
    private FakeIdentity mIdentity;
    private RecordingPresenter mPresenter;
    private AtomicLong mClock;
    private StorageAccessGate mGate;

    private final File mOutside = new File("/storage/emulated/0/Download/song.mp3");
    private final File mInside = new File(TermuxConstants.TERMUX_HOME_DIR_PATH + "/notes.txt");

    @Before
    public void setUp() {
        Context context = RuntimeEnvironment.getApplication();
        SharedPreferences preferences = context.getSharedPreferences("test_storage_access", Context.MODE_PRIVATE);
        preferences.edit().clear().apply();
        mManager = new StorageAccessManager(preferences);
        mIdentity = new FakeIdentity();
        mPresenter = new RecordingPresenter(true, mManager);
        mClock = new AtomicLong(1_000_000L);
        mGate = new StorageAccessGate(mManager, mPresenter, mIdentity, mClock::get);
    }

    @Test
    public void insideHomeNeedsNoPermissionAtAnyLevel() {
        for (StorageAccessLevel level : StorageAccessLevel.values()) {
            mManager.setLevel(level);
            Assert.assertTrue(level + " must allow $HOME reads", mGate.allowAccess(mInside, StorageAccessOperation.READ));
        }
    }

    @Test
    public void offDeniesOutsideWithoutAsking() {
        mManager.setLevel(StorageAccessLevel.OFF);
        Assert.assertFalse(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertEquals("no notification at OFF", 0, mPresenter.requests.size());
    }

    @Test
    public void lowGrantsReadButNeverWrite() {
        mManager.setLevel(StorageAccessLevel.LOW);
        mManager.allowPackage(PKG, DIGEST, UID);

        Assert.assertTrue(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertTrue(mGate.allowAccess(mOutside, StorageAccessOperation.THUMBNAIL));
        Assert.assertFalse("write is not grantable at LOW", mGate.allowAccess(mOutside, StorageAccessOperation.CREATE));
        Assert.assertFalse(mGate.allowAccess(mOutside, StorageAccessOperation.DELETE));
    }

    @Test
    public void mediumGrantsWriteForAllowedPackage() {
        mManager.setLevel(StorageAccessLevel.MEDIUM);
        mManager.allowPackage(PKG, DIGEST, UID);

        Assert.assertTrue(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertTrue(mGate.allowAccess(mOutside, StorageAccessOperation.CREATE));
        Assert.assertTrue(mGate.allowAccess(mOutside, StorageAccessOperation.DELETE));
    }

    @Test
    public void strictTokenIsSpentByOneOpen() {
        mManager.setLevel(StorageAccessLevel.STRICT);
        mManager.grantToken(PKG, UID, mOutside.getAbsolutePath(), mClock.get(), true, true);

        Assert.assertTrue("first open", mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertFalse("second open", mGate.allowAccess(mOutside, StorageAccessOperation.READ));
    }

    @Test
    public void mediumTokenSurvivesRepeatedOpensButExpiresAfterSixtySeconds() {
        mManager.setLevel(StorageAccessLevel.MEDIUM);
        mManager.grantToken(PKG, UID, mOutside.getAbsolutePath(), mClock.get(), false, true);

        Assert.assertTrue(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertTrue("second open allowed in the window", mGate.allowAccess(mOutside, StorageAccessOperation.READ));

        mClock.addAndGet(60_001L);
        mPresenter.requests.clear();
        Assert.assertFalse("expired grant", mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertEquals("expired grant asks again", 1, mPresenter.requests.size());
    }

    /** Regression: a grant the user gave for "read" must never authorise write or delete. */
    @Test
    public void mediumReadTokenDoesNotAuthorizeWriteOrDelete() {
        mManager.setLevel(StorageAccessLevel.MEDIUM);
        mManager.grantToken(PKG, UID, mOutside.getAbsolutePath(), mClock.get(), false, true);

        Assert.assertTrue(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertFalse("a read grant must not allow create",
            mGate.allowAccess(mOutside, StorageAccessOperation.CREATE));
        Assert.assertFalse("a read grant must not allow delete",
            mGate.allowAccess(mOutside, StorageAccessOperation.DELETE));
    }

    /** Regression: STRICT promises exactly one open, so a standing allow entry cannot bypass it. */
    @Test
    public void strictIgnoresTheAllowList() {
        mManager.setLevel(StorageAccessLevel.STRICT);
        mManager.allowPackage(PKG, DIGEST, UID);

        mPresenter.requests.clear();
        Assert.assertFalse("allow-list must not grant in STRICT",
            mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertEquals("STRICT asks the user instead", 1, mPresenter.requests.size());
    }

    /** DocumentsUI acts for every app, so it can never be allowed permanently. */
    @Test
    public void documentsUiCannotBeAllowedPermanently() {
        mManager.setLevel(StorageAccessLevel.LOW);
        mManager.allowPackage("com.google.android.documentsui", DIGEST, UID);
        Assert.assertNull(mManager.getAllowedCertificateDigest("com.google.android.documentsui"));
    }

    @Test
    public void blockedPackageIsDeniedEvenWithALiveToken() {
        mManager.setLevel(StorageAccessLevel.LOW);
        mManager.grantToken(PKG, UID, mOutside.getAbsolutePath(), mClock.get(), false, true);
        mManager.blockPackage(PKG, mClock.get());

        Assert.assertFalse(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
    }

    @Test
    public void changedCertificateRevokesThePermission() {
        mManager.setLevel(StorageAccessLevel.LOW);
        mManager.allowPackage(PKG, DIGEST, UID);
        Assert.assertTrue(mGate.allowAccess(mOutside, StorageAccessOperation.READ));

        mIdentity.digest = "digest-other";
        mPresenter.requests.clear();
        Assert.assertFalse(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertNull("permission is dropped", mManager.getAllowedCertificateDigest(PKG));
        Assert.assertEquals("no notification for a spoofed package", 0, mPresenter.requests.size());
    }

    @Test
    public void unknownCallerIsDeniedAndNotAsked() {
        mManager.setLevel(StorageAccessLevel.LOW);
        mIdentity.callingPackage = null;
        Assert.assertFalse(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertEquals(0, mPresenter.requests.size());

        mIdentity.callingPackage = PKG;
        mIdentity.uidOfPackage = 999; // does not match the calling uid
        Assert.assertFalse(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertEquals(0, mPresenter.requests.size());
    }

    @Test
    public void ownUidIsAllowedButNotWhenTheFeatureIsOff() {
        mIdentity.callingUid = MY_UID;
        mManager.setLevel(StorageAccessLevel.OFF);
        Assert.assertFalse("OFF keeps the audited behaviour for every caller",
            mGate.allowAccess(mOutside, StorageAccessOperation.READ));

        mManager.setLevel(StorageAccessLevel.LOW);
        Assert.assertTrue(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
    }

    @Test
    public void pendingRequestIsNotRetargetedToAnotherFile() {
        mManager.setLevel(StorageAccessLevel.LOW);
        Assert.assertFalse(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertEquals(1, mPresenter.requests.size());

        File otherFile = new File("/storage/emulated/0/Download/other.mp3");
        Assert.assertFalse(mGate.allowAccess(otherFile, StorageAccessOperation.READ));
        Assert.assertEquals("second file is refused silently, no new notification",
            1, mPresenter.requests.size());
        Assert.assertEquals("pending still points at the first file",
            mOutside.getAbsolutePath(), mManager.getPending(PKG).getDocumentId());
    }

    /** Regression: two binder threads for the same app must not post two notifications. */
    @Test
    public void concurrentRequestsPostOnlyOneNotification() throws Exception {
        mManager.setLevel(StorageAccessLevel.LOW);
        final RecordingPresenter slowPresenter = new RecordingPresenter(true, mManager);
        final StorageAccessGate gate = new StorageAccessGate(mManager, slowPresenter, mIdentity, mClock::get);

        final java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        Runnable task = () -> {
            try {
                start.await();
            } catch (InterruptedException ignored) {
                return;
            }
            gate.allowAccess(mOutside, StorageAccessOperation.READ);
        };
        Thread first = new Thread(task);
        Thread second = new Thread(task);
        first.start();
        second.start();
        start.countDown();
        first.join(5_000);
        second.join(5_000);

        Assert.assertEquals("exactly one notification", 1, slowPresenter.requests.size());
        Assert.assertNotNull("and one pending request", mManager.getPending(PKG));
    }

    @Test
    public void lockdownDeniesAnAllowedPackageAndAsksNothing() {
        mManager.setLevel(StorageAccessLevel.LOW);
        mManager.allowPackage(PKG, DIGEST, UID);
        mManager.grantToken(PKG, UID, mOutside.getAbsolutePath(), mClock.get(), false, true);
        mManager.setLevel(StorageAccessLevel.LOCKDOWN);

        mPresenter.requests.clear();
        Assert.assertFalse("allow list must be ignored",
            mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertFalse("a live token must be ignored too",
            mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertEquals("no notification during lockdown", 0, mPresenter.requests.size());
    }

    @Test
    public void folderGranularityCoversTheFolderAndSaysSo() {
        mManager.setLevel(StorageAccessLevel.LOW);
        mManager.setGranularity(StorageAccessGranularity.FOLDER);
        File sibling = new File("/storage/emulated/0/Download/other.mp3");

        Assert.assertFalse(mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertEquals(1, mPresenter.requests.size());
        Assert.assertTrue("the user is told the grant covers the folder",
            mManager.getPending(PKG).isFolderScope());

        // The grant the user gave keys on the folder, so a sibling open is covered.
        mManager.grantToken(PKG, UID, mOutside.getParentFile().getAbsolutePath(), mClock.get(), false, true);
        Assert.assertTrue(mGate.allowAccess(sibling, StorageAccessOperation.READ));
    }

    @Test
    public void grantWindowSettingIsHonoured() {
        mManager.setLevel(StorageAccessLevel.LOW);
        mManager.setGrantWindowMs(30_000L);
        mManager.grantToken(PKG, UID, mOutside.getAbsolutePath(), mClock.get(), false, true);

        mClock.addAndGet(29_000L);
        Assert.assertTrue("still inside the 30 s window",
            mGate.allowAccess(mOutside, StorageAccessOperation.READ));

        mManager.clearGrants();
        mManager.grantToken(PKG, UID, mOutside.getAbsolutePath(), mClock.get(), false, true);
        mClock.addAndGet(30_001L);
        mPresenter.requests.clear();
        Assert.assertFalse("expired after 30 s", mGate.allowAccess(mOutside, StorageAccessOperation.READ));
        Assert.assertEquals(1, mPresenter.requests.size());
    }

    @Test
    public void documentIdPredicateRejectsTraversal() {
        Assert.assertFalse(StorageAccessGate.isValidDocumentId("../etc/passwd"));
        Assert.assertFalse(StorageAccessGate.isValidDocumentId("/data/../etc/passwd"));
        Assert.assertFalse(StorageAccessGate.isValidDocumentId("/data//x"));
        Assert.assertFalse(StorageAccessGate.isValidDocumentId("/data/./x"));
        Assert.assertTrue(StorageAccessGate.isValidDocumentId(TermuxConstants.TERMUX_HOME_DIR_PATH + "/.bashrc"));
        Assert.assertTrue(StorageAccessGate.isValidDocumentId("/storage/emulated/0/Photo.jpg"));
    }

    // ---------------------------------------------------------------- fakes

    private static final class FakeIdentity implements CallerIdentity {
        String callingPackage = PKG;
        int callingUid = UID;
        int uidOfPackage = UID;
        String digest = DIGEST;

        @Override public String callingPackage() { return callingPackage; }
        @Override public int callingUid() { return callingUid; }
        @Override public int myUid() { return MY_UID; }
        @Override public int uidOf(String packageName) { return uidOfPackage; }
        @Override public boolean isSameUser(int uid) { return true; }
        @Override public String certificateDigest(String packageName) { return digest; }
    }

    /** Mirrors the real notifier: it also records the pending request, which the gate relies on. */
    private static final class RecordingPresenter implements ConsentPresenter {
        final List<String> requests = new ArrayList<>();
        final boolean canPresent;
        final StorageAccessManager manager;

        RecordingPresenter(boolean canPresent, StorageAccessManager manager) {
            this.canPresent = canPresent;
            this.manager = manager;
        }

        @Override public boolean canPresent() { return canPresent; }

        @Override public void present(String packageName, int uid, String scopePath,
                                      String requestedPath, StorageAccessOperation operation,
                                      boolean folderScope) {
            requests.add(scopePath);
            manager.setPending(packageName, PendingRequest.create("req-" + requests.size(),
                operation, scopePath, requestedPath, folderScope, "digest-a"));
        }
    }
}
