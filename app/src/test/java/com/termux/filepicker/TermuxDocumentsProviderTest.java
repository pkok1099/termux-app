package com.termux.filepicker;

import android.content.Context;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;

import com.termux.storage.CallerIdentity;
import com.termux.storage.ConsentPresenter;
import com.termux.storage.StorageAccessGate;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The provider half of the consent feature: the ids it hands out, and whether an id can be opened.
 * The gate has its own policy tests; these cover the parts that only broke on a device - a child
 * id that canonicalises outside its tree makes the picker show every level below the first as
 * empty, and a search hit published as {@code rootId/name} opens a different file.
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

    private Context mContext;
    private TermuxDocumentsProvider mProvider;
    private String mHome;

    @Before
    public void setUp() throws IOException {
        mContext = RuntimeEnvironment.getApplication();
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

        mProvider = new TestProvider(mHome);
        attach(mContext, mProvider);
    }

    @Test
    public void childDocumentIdsStayLexicalInsideTheRequestedTree() throws FileNotFoundException {
        Cursor cursor = null;
        try {
            cursor = mProvider.queryChildDocuments(mHome, PROJECTION, (String) null);
            Assert.assertEquals(new HashSet<>(Arrays.asList(
                mHome + "/DCIM", mHome + "/notes.txt", mHome + "/report.txt")), documentIds(cursor));
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    /** The "depth 2 is empty" regression: this listing used to come back with zero rows. */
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
            Assert.assertEquals(new HashSet<>(Arrays.asList(id)), documentIds(cursor));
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

    // ------------------------------------------------------------------ helpers

    /** DocumentsProvider.attachInfo() registers the authority, so it cannot be null. */
    private static void attach(android.content.Context context, android.content.ContentProvider provider) {
        ProviderInfo info = new ProviderInfo();
        info.authority = "com.termux.documents.test";
        info.packageName = context.getPackageName();
        info.exported = true;
        info.grantUriPermissions = true;
        // Mirrors the manifest: a DocumentsProvider refuses to attach unless both
        // permissions are MANAGE_DOCUMENTS.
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
     * writable $HOME, so the provider is asked about the temporary tree instead.
     */
    private static final class TestProvider extends TermuxDocumentsProvider {
        private final String mHomePath;
        private final StorageAccessManager mManager;

        TestProvider(String homePath) {
            mHomePath = homePath;
            mManager = StorageAccessManager.getInstance(RuntimeEnvironment.getApplication());
        }

        @Override
        protected boolean isInsideHome(String canonicalPath) {
            return canonicalPath.equals(mHomePath) || canonicalPath.startsWith(mHomePath + File.separator);
        }

        @Override
        protected boolean isMetadataAllowed(String canonicalPath) {
            return isInsideHome(canonicalPath);
        }

        @Override
        protected StorageAccessGate createGate(Context context, String callingPackage, int callingUid) {
            // The id tests are about the ids, not about the policy: a gate that treats the tree as
            // $HOME lets every open through so "openable" can be asserted.
            return new StorageAccessGate(mManager, new SilentPresenter(), new OwnUidIdentity(),
                () -> 1_000_000L, mHomePath, java.util.Collections.emptyList());
        }
    }

    private static final class OwnUidIdentity implements CallerIdentity {
        @Override public String callingPackage() { return "com.termux"; }
        @Override public int callingUid() { return 10437; }
        @Override public int myUid() { return 10437; }
        @Override public int uidOf(String packageName) { return 10437; }
        @Override public boolean isSameUser(int uid) { return true; }
        @Override public String certificateDigest(String packageName) { return null; }
    }

    private static final class SilentPresenter implements ConsentPresenter {
        final List<String> requests = new ArrayList<>();

        @Override public boolean canPresent() { return false; }
        @Override public void present(String packageName, int uid, String scopePath,
                                      String requestedPath, StorageAccessOperation operation,
                                      boolean folderScope) {
            requests.add(scopePath);
        }
    }
}
