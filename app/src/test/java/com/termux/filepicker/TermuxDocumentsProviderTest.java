package com.termux.filepicker;

import android.content.Context;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;

import com.termux.storage.CallerIdentity;
import com.termux.storage.ConsentPresenter;
import com.termux.storage.StorageAccessGate;
import com.termux.storage.StorageAccessLevel;
import com.termux.storage.StorageAccessManager;
import com.termux.storage.StorageAccessOperation;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The provider half of the consent feature: the ids it hands out, and whether an id can be opened.
 * The gate has its own policy tests; these cover the parts that only broke on a device.
 * <p>
 * The fixture mirrors the phone: {@code ~/storage} is a symlink to a volume outside $HOME, so a
 * child of it canonicalises outside the tree it was listed from. That is the shape that made
 * {@code enforceTree()} reject the published id and show every level below the first as empty, and
 * it is the only shape in which the lexical-id rule can fail.
 */
@RunWith(RobolectricTestRunner.class)
public class TermuxDocumentsProviderTest {

    private static final String[] PROJECTION = new String[]{
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE,
        Document.COLUMN_LAST_MODIFIED,
        Document.COLUMN_FLAGS,
    };

    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    private StorageAccessManager mManager;
    private TermuxDocumentsProvider mProvider;
    /** The temporary tree that stands in for $HOME. */
    private String mHome;
    /** The canonical target of {@code $HOME/storage}, i.e. what a real shared storage volume is. */
    private String mVolume;

    @Before
    public void setUp() throws IOException {
        final Context context = RuntimeEnvironment.getApplication();
        mManager = StorageAccessManager.getInstance(context);
        mManager.setLevel(StorageAccessLevel.MEDIUM);

        final File homeDir = tmp.newFolder("home");
        mHome = homeDir.getCanonicalPath();

        new File(homeDir, "notes.txt").createNewFile();
        new File(homeDir, "report.txt").createNewFile();
        final File dcim = new File(homeDir, "DCIM");
        Assert.assertTrue(dcim.mkdir());
        new File(dcim, "a.jpg").createNewFile();
        new File(dcim, "report.txt").createNewFile();
        final File sub = new File(dcim, "sub");
        Assert.assertTrue(sub.mkdir());
        new File(sub, "b.png").createNewFile();

        final File volumeDir = tmp.newFolder("volume");
        mVolume = volumeDir.getCanonicalPath();
        new File(volumeDir, "vol.txt").createNewFile();
        final File deep = new File(volumeDir, "deep");
        Assert.assertTrue(deep.mkdir());
        new File(deep, "inner.txt").createNewFile();
        // termux-setup-storage does exactly this: a symlink in $HOME pointing at the volume.
        Files.createSymbolicLink(new File(homeDir, "storage").toPath(), volumeDir.toPath());
        // If this is ever swapped for a plain directory the lexical-id test stops being able to
        // fail, so the fixture shape is asserted too.
        Assert.assertTrue(Files.isSymbolicLink(new File(homeDir, "storage").toPath()));

        mProvider = new TestProvider(mHome, mVolume);
        attach(context, mProvider);
    }

    @Test
    public void childDocumentIdsStayLexicalInsideTheRequestedTree() throws FileNotFoundException {
        Cursor cursor = null;
        try {
            cursor = mProvider.queryChildDocuments(mHome, PROJECTION, (String) null);
            Assert.assertEquals(new HashSet<>(Arrays.asList(
                mHome + "/DCIM", mHome + "/notes.txt", mHome + "/report.txt", mHome + "/storage")),
                documentIds(cursor));
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    /**
     * The "depth 2 is empty" regression. Listing a symlinked storage folder used to publish the
     * canonical path of each child, which is outside the tree the client asked about, so
     * {@code enforceTree()} rejected every id and the folder looked empty.
     */
    @Test
    public void childrenOfASymlinkedStorageFolderStayInsideTheirTree() throws FileNotFoundException {
        final String parent = mHome + "/storage";
        Cursor cursor = null;
        try {
            cursor = mProvider.queryChildDocuments(parent, PROJECTION, (String) null);
            final Set<String> ids = documentIds(cursor);
            Assert.assertEquals(new HashSet<>(Arrays.asList(parent + "/vol.txt", parent + "/deep")), ids);
            for (String id : ids) {
                Assert.assertTrue(id + " must stay inside the tree it was listed from",
                    mProvider.isChildDocument(mHome, id));
                Assert.assertTrue(id + " must be a child of the folder it was listed from",
                    mProvider.isChildDocument(parent, id));
            }
            Assert.assertFalse("publishing the canonical path is the bug: " + mVolume,
                ids.contains(mVolume + "/vol.txt"));
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    @Test
    public void secondLevelListingIsNotEmptyAndItsIdsAreChildren() throws FileNotFoundException {
        Cursor cursor = null;
        try {
            cursor = mProvider.queryChildDocuments(mHome + "/DCIM", PROJECTION, (String) null);
            final Set<String> ids = documentIds(cursor);
            Assert.assertEquals(3, ids.size());
            Assert.assertTrue(ids.contains(mHome + "/DCIM/a.jpg"));
            Assert.assertTrue(ids.contains(mHome + "/DCIM/sub"));
            for (String id : ids) {
                Assert.assertTrue(id + " must be inside its own tree",
                    mProvider.isChildDocument(mHome, id));
            }
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    /** A client keeps the id it was given; the provider must not answer with a different one. */
    @Test
    public void queryDocumentEchoesTheCallersDocumentId() throws FileNotFoundException {
        final String id = mHome + "/DCIM/a.jpg";
        Cursor cursor = null;
        try {
            cursor = mProvider.queryDocument(id, PROJECTION);
            Assert.assertEquals(1, cursor.getCount());
            Assert.assertEquals(new HashSet<>(Collections.singletonList(id)), documentIds(cursor));
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    /** Two files with the same name: the hit must be its real path, never {@code rootId/name}. */
    @Test
    public void searchPublishesTheRealPathOfEachHit() throws FileNotFoundException {
        Cursor cursor = null;
        try {
            cursor = mProvider.querySearchDocuments(mHome, "report", PROJECTION);
            Assert.assertEquals(new HashSet<>(Arrays.asList(
                mHome + "/report.txt", mHome + "/DCIM/report.txt")), documentIds(cursor));
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    @Test
    public void everyListedFileCanBeOpened() throws IOException {
        Cursor cursor = null;
        try {
            cursor = mProvider.queryChildDocuments(mHome + "/DCIM", PROJECTION, (String) null);
            while (cursor.moveToNext()) {
                final String id = cursor.getString(0);
                final String mime = cursor.getString(2);
                if (Document.MIME_TYPE_DIR.equals(mime)) continue;
                ParcelFileDescriptor descriptor = mProvider.openDocument(id, "r", null);
                Assert.assertNotNull(id, descriptor);
                descriptor.close();
            }
        } finally {
            if (cursor != null) cursor.close();
        }
        Assert.assertTrue("$HOME needs no consent at any level",
            ((TestProvider) mProvider).mPresenter.requests.isEmpty());
    }

    @Test
    public void invalidDocumentIdsAreFileNotFoundInsteadOfACrash() {
        assertNotFound("relative/path");
        assertNotFound(mHome + "/../../etc/passwd");
        assertNotFound(mHome + "//notes.txt");
        assertNotFound(mHome + "/does-not-exist.txt");
    }

    @Test
    public void parentBoundaryIsDecidedOnSegmentsNotOnStringPrefix() {
        Assert.assertTrue(mProvider.isChildDocument(mHome, mHome + "/DCIM"));
        Assert.assertTrue(mProvider.isChildDocument(mHome, mHome));
        Assert.assertFalse("a shared string prefix is not a child",
            mProvider.isChildDocument(mHome, mHome + "work/notes.txt"));
        Assert.assertFalse("a traversal id is not a child",
            mProvider.isChildDocument(mHome, mHome + "/../other.txt"));
    }

    /**
     * Parity with the audited patch: while the feature is off, metadata for shared storage stays
     * hidden, so listing below {@code ~/storage} is a file error and not a name/size oracle.
     */
    @Test
    public void sharedStorageMetadataIsHiddenWhileTheFeatureIsOff() throws FileNotFoundException {
        mManager.setLevel(StorageAccessLevel.OFF);
        try {
            Cursor cursor = mProvider.queryChildDocuments(mHome + "/storage", PROJECTION, (String) null);
            cursor.close();
            Assert.fail("the listing must be refused while the feature is off");
        } catch (FileNotFoundException expected) {
            // as documented: OFF behaves exactly like the audited patch
        }
        // ...while $HOME itself stays listable. The inside-$HOME return has to come before the
        // feature-level check, otherwise turning the feature off empties the picker root.
        Cursor home = mProvider.queryChildDocuments(mHome, PROJECTION, (String) null);
        try {
            Assert.assertEquals(4, home.getCount());
        } finally {
            home.close();
        }
    }

    /** ...and it is served once the feature is on, for the storage the feature is about. */
    @Test
    public void sharedStorageMetadataIsServedWhileTheFeatureIsOn() throws FileNotFoundException {
        Cursor cursor = null;
        try {
            cursor = mProvider.queryChildDocuments(mHome + "/storage", PROJECTION, (String) null);
            Assert.assertEquals(2, cursor.getCount());
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    /**
     * The gate is really consulted on the provider's storage paths: without a grant the open is a
     * file error, and with the grant for that file it opens. A test whose gate always allows would
     * pass even if the provider forgot to call the gate at all.
     */
    @Test
    public void storageFileNeedsTheGateBeforeItOpens() throws IOException {
        mManager.setGranularity(com.termux.storage.StorageAccessGranularity.FILE);
        final String id = mHome + "/storage/vol.txt";
        try {
            mProvider.openDocument(id, "r", null).close();
            Assert.fail("expected a denial for " + id);
        } catch (FileNotFoundException expected) {
            // no consent yet
        }
        mManager.clearPending("com.example.reader");
        mManager.grantToken("com.example.reader", 10123, mVolume + "/vol.txt", 1_000_000L, false, true);
        mProvider.openDocument(id, "r", null).close();
    }

    /**
     * The provider must build the gate for the binder caller, not for itself. Under Robolectric
     * both are the same uid, so the caller uid is shadowed to prove which one is forwarded.
     */
    @Test
    public void theGateIsBuiltForTheBinderCaller() {
        final int callerUid = 10123;
        org.robolectric.shadows.ShadowBinder.setCallingUid(callerUid);
        try {
            mProvider.openDocument(mHome + "/storage/vol.txt", "r", null).close();
            Assert.fail("the foreign caller has no grant yet");
        } catch (IOException expected) {
            // denied; what matters is the uid the provider handed to the gate
        }
        Assert.assertEquals(callerUid, ((TestProvider) mProvider).mSeenCallingUid);
    }

    // ------------------------------------------------------------------ helpers

    private static void attach(Context context, android.content.ContentProvider provider) {
        // Mirrors the manifest: DocumentsProvider refuses to attach without an authority, a
        // grantUriPermissions flag and MANAGE_DOCUMENTS on both read and write.
        ProviderInfo info = new ProviderInfo();
        info.authority = "com.termux.documents.test";
        info.packageName = context.getPackageName();
        info.exported = true;
        info.grantUriPermissions = true;
        info.readPermission = android.Manifest.permission.MANAGE_DOCUMENTS;
        info.writePermission = android.Manifest.permission.MANAGE_DOCUMENTS;
        provider.attachInfo(context, info);
    }

    private void assertNotFound(String documentId) {
        try {
            Cursor cursor = mProvider.queryDocument(documentId, PROJECTION);
            cursor.close();
            Assert.fail("expected FileNotFoundException for " + documentId);
        } catch (FileNotFoundException expected) {
            // The provider runs in the process that hosts the terminal sessions, so a bad id has to
            // end as a file error and never as an unchecked exception.
        }
    }

    private static Set<String> documentIds(Cursor cursor) {
        final Set<String> ids = new HashSet<>();
        while (cursor.moveToNext()) ids.add(cursor.getString(0));
        return ids;
    }

    /**
     * The tree under test stands in for $HOME: on a machine that is not the phone there is no
     * writable $HOME, so the provider is asked about the temporary tree instead. The volume is the
     * counterpart of the canonical target of {@code ~/storage}, so the metadata bound and the gate
     * scope are exercised with the same shape they have on a device.
     */
    private static final class TestProvider extends TermuxDocumentsProvider {
        private final String mHomePath;
        private final String mVolumePath;
        private final StorageAccessManager mManager;
        /** What the provider forwarded, so a regression to its own uid can be caught. */
        int mSeenCallingUid = Integer.MIN_VALUE;
        final SilentPresenter mPresenter = new SilentPresenter();

        TestProvider(String homePath, String volumePath) {
            mHomePath = homePath;
            mVolumePath = volumePath;
            mManager = StorageAccessManager.getInstance(RuntimeEnvironment.getApplication());
        }

        @Override
        boolean isInsideHome(String canonicalPath) {
            return isUnder(mHomePath, canonicalPath);
        }

        @Override
        boolean isMetadataAllowed(String canonicalPath) {
            return isUnder(mHomePath, canonicalPath) || isUnder(mVolumePath, canonicalPath);
        }

        @Override
        StorageAccessGate createGate(Context context, String callingPackage, int callingUid) {
            mSeenCallingUid = callingUid;
            // These tests are about the ids, not the policy: a gate that treats the tree as $HOME
            // and the volume as shared storage lets an allow through so "openable" can be asserted.
            return new StorageAccessGate(mManager, mPresenter, new OwnUidIdentity(),
                () -> 1_000_000L, mHomePath, Collections.singletonList(mVolumePath));
        }

        private static boolean isUnder(String root, String path) {
            return path.equals(root) || path.startsWith(root + File.separator);
        }
    }

    private static final class OwnUidIdentity implements CallerIdentity {
        @Override public String callingPackage() { return "com.example.reader"; }
        @Override public int callingUid() { return 10123; }
        @Override public int myUid() { return 10437; }
        @Override public int uidOf(String packageName) { return 10123; }
        @Override public boolean isSameUser(int uid) { return true; }
        @Override public String certificateDigest(String packageName) { return null; }
    }

    private static final class SilentPresenter implements ConsentPresenter {
        final List<String> requests = new ArrayList<>();

        @Override public boolean canPresent() { return true; }
        @Override public void present(String packageName, int uid, String scopePath,
                                      String requestedPath, StorageAccessOperation operation,
                                      boolean folderScope) {
            requests.add(scopePath);
        }
    }
}
