package com.termux.filepicker;

import android.content.Context;
import android.content.pm.ProviderInfo;
import android.provider.DocumentsContract.Document;

import com.termux.storage.CallerIdentity;
import com.termux.storage.ConsentPresenter;
import com.termux.storage.StorageAccessGate;
import com.termux.storage.StorageAccessGranularity;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The scope the provider asks for when it calls the gate: what the user is shown a consent for, and
 * what a granted consent then covers. This is the half a gate unit test cannot see, because the
 * provider decides which path and which operation reach the gate.
 */
@RunWith(RobolectricTestRunner.class)
public class OpenDocumentScopeTest {

    private static final String PKG = "com.example.reader";
    private static final int UID = 10123;
    private static final int MY_UID = 10437;
    private static final long NOW = 1_000_000L;

    @Rule
    public final TemporaryFolder tmp = new TemporaryFolder();

    private StorageAccessManager mManager;
    private RecordingPresenter mPresenter;
    private FakeIdentity mIdentity;
    private String mVolume;
    private TermuxDocumentsProvider mProvider;

    @Before
    public void setUp() throws IOException {
        mManager = StorageAccessManager.getInstance(RuntimeEnvironment.getApplication());
        mManager.setLevel(StorageAccessLevel.MEDIUM);
        mPresenter = new RecordingPresenter();
        mIdentity = new FakeIdentity();

        final File volumeDir = tmp.newFolder("volume");
        mVolume = volumeDir.getCanonicalPath();
        Assert.assertTrue(new File(volumeDir, "DCIM").mkdir());
        Assert.assertTrue(new File(mVolume + "/DCIM/a.jpg").createNewFile());
        Assert.assertTrue(new File(mVolume + "/DCIM/b.jpg").createNewFile());
        Assert.assertTrue(new File(volumeDir, "Download").mkdir());
        Assert.assertTrue(new File(mVolume + "/Download/song.mp3").createNewFile());

        mProvider = new ScopeProvider(mVolume);
        attach(RuntimeEnvironment.getApplication(), mProvider);
    }

    /** FILE granularity: a grant is for one file, so the next file in the same folder is asked again. */
    @Test
    public void fileGranularityAsksAgainForTheNextFile() throws IOException {
        mManager.setGranularity(StorageAccessGranularity.FILE);
        final String first = mVolume + "/DCIM/a.jpg";
        final String second = mVolume + "/DCIM/b.jpg";

        assertDenied(first);
        Assert.assertEquals(Collections.singletonList(first), mPresenter.scopes);
        Assert.assertEquals(Collections.singletonList(Boolean.FALSE), mPresenter.folderScopes);

        allow(first, true);
        open(first);

        assertDenied(second);
        Assert.assertEquals("the second file needs its own consent", 2, mPresenter.scopes.size());
        Assert.assertEquals(second, mPresenter.scopes.get(1));
    }

    /** FOLDER granularity: one consent covers the rest of the folder, and nothing else. */
    @Test
    public void folderGranularityCoversTheFolderButNotASibling() throws IOException {
        mManager.setGranularity(StorageAccessGranularity.FOLDER);
        final String folder = mVolume + "/DCIM";

        assertDenied(folder + "/a.jpg");
        Assert.assertEquals(Collections.singletonList(folder), mPresenter.scopes);
        Assert.assertEquals("the notification says the whole folder is meant",
            Collections.singletonList(Boolean.TRUE), mPresenter.folderScopes);

        allow(folder, true);
        open(folder + "/a.jpg");
        open(folder + "/b.jpg");
        Assert.assertEquals("the sibling file is covered by the folder grant", 1, mPresenter.scopes.size());

        assertDenied(mVolume + "/Download/song.mp3");
        Assert.assertEquals(2, mPresenter.scopes.size());
        Assert.assertEquals(mVolume + "/Download", mPresenter.scopes.get(1));
    }

    /**
     * CREATE is scoped to the folder the file is created in, at both granularities. Shifting it
     * once more would cover the grandparent and every sibling folder the user never saw.
     */
    @Test
    public void createIsScopedToTheParentFolderAtBothGranularities() throws FileNotFoundException {
        for (StorageAccessGranularity granularity : StorageAccessGranularity.values()) {
            mManager.setGranularity(granularity);
            mPresenter.reset();
            final String folder = mVolume + "/" + granularity + "-create";
            Assert.assertTrue(new File(folder).mkdir());

            assertCreateDenied(folder);
            Assert.assertEquals(granularity + " must ask for the folder itself",
                Collections.singletonList(folder), mPresenter.scopes);
            Assert.assertEquals("creating is never a folder-wide grant",
                Collections.singletonList(Boolean.FALSE), mPresenter.folderScopes);

            // A consent for the volume must not authorise a write inside one of its folders.
            allow(mVolume, false);
            assertCreateDenied(folder);
            Assert.assertFalse(new File(folder, "new.txt").exists());

            allow(folder, false);
            final String created = mProvider.createDocument(folder, "text/plain", "new.txt");
            Assert.assertEquals(folder + "/new.txt", created);
            Assert.assertTrue(new File(created).exists());
        }
    }

    @Test
    public void createDocumentRejectsANameThatEscapesTheFolder() {
        mManager.setGranularity(StorageAccessGranularity.FILE);
        for (String name : new String[]{"..", "../x", "/abs", "a/b", "a\\b", ""}) {
            try {
                mProvider.createDocument(mVolume + "/Download", "text/plain", name);
                Assert.fail("expected FileNotFoundException for name '" + name + "'");
            } catch (FileNotFoundException expected) {
                // no consent was asked for, so nothing may be created either
            }
        }
        Assert.assertTrue(mPresenter.scopes.isEmpty());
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

    private void assertDenied(String documentId) {
        try {
            open(documentId);
            Assert.fail("expected a denial for " + documentId);
        } catch (FileNotFoundException expected) {
            // denied means "no consent yet": a file error, never a crash
        } catch (IOException other) {
            throw new AssertionError("expected a denial, got " + other, other);
        }
    }

    private void assertCreateDenied(String parentDocumentId) {
        try {
            mProvider.createDocument(parentDocumentId, "text/plain", "new.txt");
            Assert.fail("expected a denial for " + parentDocumentId);
        } catch (FileNotFoundException expected) {
            // as above
        }
    }

    private void open(String documentId) throws IOException {
        mProvider.openDocument(documentId, "r", null).close();
    }

    private void allow(String scopePath, boolean readOnly) {
        mManager.clearPending(PKG);
        mManager.grantToken(PKG, UID, scopePath, NOW, false, readOnly);
    }

    /**
     * The volume under test stands in for shared storage: the real {@code ~/storage} symlinks do
     * not exist on a machine that is not the phone, so the gate is given the temporary tree.
     */
    private final class ScopeProvider extends TermuxDocumentsProvider {
        private final String mVolumePath;

        ScopeProvider(String volumePath) {
            mVolumePath = volumePath;
        }

        @Override
        protected StorageAccessGate createGate(Context context, String callingPackage, int callingUid) {
            return new StorageAccessGate(mManager, mPresenter, mIdentity, () -> NOW,
                "/nonexistent-home", Collections.singletonList(mVolumePath));
        }
    }

    private static final class FakeIdentity implements CallerIdentity {
        @Override public String callingPackage() { return PKG; }
        @Override public int callingUid() { return UID; }
        @Override public int myUid() { return MY_UID; }
        @Override public int uidOf(String packageName) { return UID; }
        @Override public boolean isSameUser(int uid) { return true; }
        @Override public String certificateDigest(String packageName) { return null; }
    }

    private static final class RecordingPresenter implements ConsentPresenter {
        final List<String> scopes = new ArrayList<>();
        final List<Boolean> folderScopes = new ArrayList<>();

        void reset() {
            scopes.clear();
            folderScopes.clear();
        }

        @Override public boolean canPresent() { return true; }

        @Override public void present(String packageName, int uid, String scopePath,
                                      String requestedPath, StorageAccessOperation operation,
                                      boolean folderScope) {
            scopes.add(scopePath);
            folderScopes.add(folderScope);
        }
    }
}
