package com.termux.filepicker;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Point;
import android.os.Binder;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import android.webkit.MimeTypeMap;

import com.termux.R;
import com.termux.shared.termux.TermuxConstants;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.storage.StorageAccessGate;
import com.termux.storage.StorageAccessLevel;
import com.termux.storage.StorageAccessManager;
import com.termux.storage.StorageAccessNotifier;
import com.termux.storage.StorageAccessOperation;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedList;

/**
 * A document provider for the Storage Access Framework which exposes the files in the
 * $HOME/ directory to other apps.
 * <p/>
 * Files outside $HOME (for example the shared storage reached through the {@code ~/storage}
 * symlinks) are only reachable after the user grants that specific app permission; see
 * {@link StorageAccessGate}. Metadata (listing) for such paths is available once the feature is
 * enabled, because the framework itself browses on behalf of the picking app and cannot be
 * attributed to it.
 * <p/>
 * Note that this replaces providing an activity matching the ACTION_GET_CONTENT intent:
 * <p/>
 * "A document provider and ACTION_GET_CONTENT should be considered mutually exclusive. If you
 * support both of them simultaneously, your app will appear twice in the system picker UI,
 * offering two different ways of accessing your stored data. This would be confusing for users."
 * - http://developer.android.com/guide/topics/providers/document-provider.html#43
 */
public class TermuxDocumentsProvider extends DocumentsProvider {

    private static final String LOG_TAG = "TermuxDocumentsProvider";

    private static final String ALL_MIME_TYPES = "*/*";

    private static final File BASE_DIR = TermuxConstants.TERMUX_HOME_DIR;


    // The default columns to return information about a root if no specific
    // columns are requested in a query.
    private static final String[] DEFAULT_ROOT_PROJECTION = new String[]{
        Root.COLUMN_ROOT_ID,
        Root.COLUMN_MIME_TYPES,
        Root.COLUMN_FLAGS,
        Root.COLUMN_ICON,
        Root.COLUMN_TITLE,
        Root.COLUMN_SUMMARY,
        Root.COLUMN_DOCUMENT_ID,
        Root.COLUMN_AVAILABLE_BYTES
    };

    // The default columns to return information about a document if no specific
    // columns are requested in a query.
    private static final String[] DEFAULT_DOCUMENT_PROJECTION = new String[]{
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_LAST_MODIFIED,
        Document.COLUMN_FLAGS,
        Document.COLUMN_SIZE
    };

    private volatile StorageAccessNotifier mNotifier;

    private StorageAccessNotifier getNotifier(Context context) {
        StorageAccessNotifier notifier = mNotifier;
        if (notifier == null) {
            notifier = new StorageAccessNotifier(context, StorageAccessManager.getInstance(context));
            mNotifier = notifier;
        }
        return notifier;
    }

    @Override
    public Cursor queryRoots(String[] projection) {
        final MatrixCursor result = new MatrixCursor(projection != null ? projection : DEFAULT_ROOT_PROJECTION);
        final String applicationName = getContext().getString(R.string.application_name);

        final MatrixCursor.RowBuilder row = result.newRow();
        row.add(Root.COLUMN_ROOT_ID, getDocIdForFile(BASE_DIR));
        row.add(Root.COLUMN_DOCUMENT_ID, getDocIdForFile(BASE_DIR));
        row.add(Root.COLUMN_SUMMARY, null);
        row.add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE | Root.FLAG_SUPPORTS_SEARCH | Root.FLAG_SUPPORTS_IS_CHILD);
        row.add(Root.COLUMN_TITLE, applicationName);
        row.add(Root.COLUMN_MIME_TYPES, ALL_MIME_TYPES);
        row.add(Root.COLUMN_AVAILABLE_BYTES, BASE_DIR.getFreeSpace());
        row.add(Root.COLUMN_ICON, R.mipmap.ic_launcher);
        return result;
    }

    @Override
    public Cursor queryDocument(String documentId, String[] projection) throws FileNotFoundException {
        final MatrixCursor result = new MatrixCursor(projection != null ? projection : DEFAULT_DOCUMENT_PROJECTION);
        includeFile(result, resolveForMetadata(documentId), documentId);
        return result;
    }

    @Override
    public Cursor queryChildDocuments(String parentDocumentId, String[] projection, String sortOrder) throws FileNotFoundException {
        final MatrixCursor result = new MatrixCursor(projection != null ? projection : DEFAULT_DOCUMENT_PROJECTION);
        final File parent = resolveForMetadata(parentDocumentId);
        // listFiles() returns null for a non-directory or unreadable path, and this path can now be
        // any file in shared storage, so a null array must not crash the provider process.
        final File[] children = parent.listFiles();
        if (children != null) {
            for (File file : children) {
                // The published document id stays lexically inside the requested tree. If we handed
                // out the canonical path instead, DocumentsProvider.enforceTree() would reject it
                // (a ~/sdcard child canonicalises to /storage/... which is outside $HOME) and the
                // picker would show every folder below the first level as empty.
                includeFile(result, file, childDocId(parentDocumentId, file.getName()));
            }
        }
        return result;
    }

    @Override
    public ParcelFileDescriptor openDocument(final String documentId, String mode, CancellationSignal signal) throws FileNotFoundException {
        // openDocument is the only door for both reading and writing, so the decision is made from
        // the mode argument: a "w" mode is a write even though the method name says "open".
        final StorageAccessOperation operation = isWriteMode(mode)
            ? StorageAccessOperation.CREATE : StorageAccessOperation.READ;
        // Validate the mode before doing any gate work: parseMode() accepts only the documented
        // r/rt/w/wt/wa/rw/rwt set, and a client that sends something else (e.g. "rb") must get a
        // file error, not an IllegalArgumentException surfacing as a provider crash.
        final int accessMode;
        try {
            // "rt" is a documented ContentResolver read mode that ParcelFileDescriptor.parseMode()
            // does not accept, so it is normalised to "r" instead of failing the open.
            accessMode = ParcelFileDescriptor.parseMode("rt".equals(mode) ? "r" : mode);
        } catch (IllegalArgumentException e) {
            throw new FileNotFoundException("Unsupported mode '" + mode + "'");
        }
        final File file = resolveForOperation(documentId, operation);
        return ParcelFileDescriptor.open(file, accessMode);
    }

    @Override
    public AssetFileDescriptor openDocumentThumbnail(String documentId, Point sizeHint, CancellationSignal signal) throws FileNotFoundException {
        final File file = resolveForOperation(documentId, StorageAccessOperation.THUMBNAIL);
        final ParcelFileDescriptor pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        return new AssetFileDescriptor(pfd, 0, file.length());
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String createDocument(String parentDocumentId, String mimeType, String displayName) throws FileNotFoundException {
        // The display name is chosen by the client, so it must be a single name inside the granted
        // parent: "..", a path separator or an absolute name would otherwise create files anywhere
        // the Termux uid can write, e.g. in $PREFIX/bin which gives code execution inside Termux.
        if (displayName == null || displayName.isEmpty() || ".".equals(displayName) ||
            "..".equals(displayName) || displayName.contains("/") || displayName.contains("\\")) {
            throw new FileNotFoundException("Invalid document name '" + displayName + "'");
        }

        // The parent is gated: a new file outside $HOME needs a write grant for this app.
        final File parentFile = resolveForOperation(parentDocumentId, StorageAccessOperation.CREATE);
        if (!parentFile.isDirectory()) {
            throw new FileNotFoundException(parentFile.getAbsolutePath() + " is not a directory");
        }

        File newFile = new File(parentFile, displayName);
        int noConflictId = 2;
        while (newFile.exists()) {
            newFile = new File(parentFile, displayName + " (" + noConflictId++ + ")");
        }

        try {
            final String canonicalParentPath = parentFile.getCanonicalPath();
            if (!newFile.getCanonicalPath().startsWith(canonicalParentPath + File.separator)) {
                throw new FileNotFoundException("Invalid document name '" + displayName + "'");
            }
        } catch (IOException e) {
            throw new FileNotFoundException("Cannot resolve document name '" + displayName + "'");
        }

        try {
            boolean succeeded;
            if (Document.MIME_TYPE_DIR.equals(mimeType)) {
                succeeded = newFile.mkdir();
            } else {
                succeeded = newFile.createNewFile();
            }
            if (!succeeded) {
                throw new FileNotFoundException("Failed to create document with id " + newFile.getPath());
            }
        } catch (IOException e) {
            throw new FileNotFoundException("Failed to create document with id " + newFile.getPath());
        }
        return newFile.getPath();
    }

    @Override
    public void deleteDocument(String documentId) throws FileNotFoundException {
        File file = resolveForOperation(documentId, StorageAccessOperation.DELETE);
        if (!file.delete()) {
            throw new FileNotFoundException("Failed to delete document with id " + documentId);
        }
    }

    @Override
    public String getDocumentType(String documentId) throws FileNotFoundException {
        File file = resolveForMetadata(documentId);
        return getMimeType(file);
    }

    @Override
    public Cursor querySearchDocuments(String rootId, String query, String[] projection) throws FileNotFoundException {
        final MatrixCursor result = new MatrixCursor(projection != null ? projection : DEFAULT_DOCUMENT_PROJECTION);
        final File parent = resolveForMetadata(rootId);

        // This example implementation searches file names for the query and doesn't rank search
        // results, so we can stop as soon as we find a sufficient number of matches.  Other
        // implementations might rank search results and use other data about files, rather than the
        // file name, to produce a match.
        final LinkedList<File> pending = new LinkedList<>();
        pending.add(parent);

        final int MAX_SEARCH_RESULTS = 50;
        while (!pending.isEmpty() && result.getCount() < MAX_SEARCH_RESULTS) {
            final File file = pending.removeFirst();
            // Search stays inside $HOME: unlike listing, it is not needed to make the feature
            // usable, and it would walk the whole shared storage.
            boolean isInsideHome;
            try {
                isInsideHome = isInsideHome(file.getCanonicalPath());
            } catch (IOException e) {
                isInsideHome = true;
            }
            if (isInsideHome) {
                if (file.isDirectory()) {
                    final File[] children = file.listFiles();
                    if (children != null) Collections.addAll(pending, children);
                } else {
                    if (file.getName().toLowerCase().contains(query)) {
                        // The hit can be several levels below rootId, so the id must be its real
                        // path: rootId/name would point at a different file (or open the wrong
                        // one when a same-named file exists at the root). Search stays inside
                        // $HOME, and an absolute path there is still lexically inside the tree.
                        includeFile(result, file, file.getAbsolutePath());
                    }
                }
            }
        }

        return result;
    }

    @Override
    public boolean isChildDocument(String parentDocumentId, String documentId) {
        // A document id is supplied by the client, so containment has to be decided on canonical
        // paths with a separator boundary: a raw startsWith() also reports ".../home/a" as the
        // parent of ".../home/abc" and ignores ".." segments and symlinks, so a tree-granted app
        // could name a document outside its tree.
        if (!StorageAccessGate.isValidDocumentId(parentDocumentId) ||
            !StorageAccessGate.isValidDocumentId(documentId)) {
            return false;
        }

        // Lexical containment first. It is what makes a storage tree usable at all: a child that is
        // a symlink into shared storage resolves to a path outside its parent, so a purely canonical
        // answer would make DocumentsProvider.enforceTree() reject it before the gate ever runs.
        // This is only safe because isValidDocumentId() rejects "." and ".." segments, so a lexical
        // child cannot climb out of the tree.
        if (documentId.equals(parentDocumentId)) return true;
        if (documentId.startsWith(parentDocumentId + File.separator)) return true;

        // Canonical containment still covers everything else (e.g. ".../home/a" is not the parent
        // of ".../home/abc").
        try {
            final String canonicalParentPath = new File(parentDocumentId).getCanonicalPath();
            final String canonicalDocumentPath = new File(documentId).getCanonicalPath();
            // A tree document is a member of its own tree (DocumentsProvider.enforceTree() asks
            // about the granted tree itself as well), so equality counts as contained.
            if (canonicalDocumentPath.equals(canonicalParentPath)) return true;
            return canonicalDocumentPath.startsWith(canonicalParentPath + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Get the document id given a file. This document id must be consistent across time as other
     * applications may save the ID and use it to reference documents later.
     */
    private static String getDocIdForFile(File file) {
        return file.getAbsolutePath();
    }

    /**
     * Turns a client supplied document id into a file, with no policy decision: the id must be a
     * plain absolute path, and the returned file is the canonical path that will actually be used
     * (so the check and the open cannot disagree).
     */
    private static File resolveDocument(String documentId) throws FileNotFoundException {
        if (!StorageAccessGate.isValidDocumentId(documentId)) {
            throw new FileNotFoundException("Invalid document id");
        }
        final File file = new File(documentId);
        final String canonicalPath;
        try {
            canonicalPath = file.getCanonicalPath();
        } catch (IOException e) {
            throw new FileNotFoundException("Cannot resolve document id");
        }
        final File canonicalFile = new File(canonicalPath);
        if (!canonicalFile.exists()) throw new FileNotFoundException(canonicalPath + " not found");
        return canonicalFile;
    }

    /** Whether the permission feature is on at all; when it is off, outside paths stay invisible. */
    private boolean isFeatureEnabled() {
        Context context = getContext();
        if (context == null) return false;
        return StorageAccessManager.getInstance(context).getLevel() != StorageAccessLevel.OFF;
    }

    /**
     * Whether the (canonical) path is inside $HOME, i.e. needs no permission at all. Overridden in
     * tests: the tree under test is a temporary directory, because $HOME is not writable on a
     * machine that is not the phone.
     */
    boolean isInsideHome(@NonNull String canonicalPath) {
        return StorageAccessGate.isInsideHome(canonicalPath);
    }

    /** Whether metadata may be disclosed for this canonical path. Overridden in tests. */
    boolean isMetadataAllowed(@NonNull String canonicalPath) {
        return StorageAccessGate.isMetadataAllowed(canonicalPath);
    }

    /**
     * Metadata (listing, mime type) for a document. Paths outside $HOME stay hidden while the
     * feature is off, which keeps the behaviour identical to the audited patch.
     */
    private File resolveForMetadata(String documentId) throws FileNotFoundException {
        final File file = resolveDocument(documentId);
        try {
            final String canonicalPath = file.getAbsolutePath();
            if (isInsideHome(canonicalPath)) return file;
            // Outside $HOME, metadata is only exposed for the storage the feature is about, and only
            // while the feature is on: otherwise it would be a name/size/MIME oracle over any path
            // the Termux uid can stat.
            if (!isFeatureEnabled() || !isMetadataAllowed(canonicalPath)) {
                throw new FileNotFoundException(canonicalPath + " not under " + BASE_DIR.getAbsolutePath());
            }
            return file;
        } catch (FileNotFoundException refused) {
            throw refused;
        } catch (Throwable t) {
            // Same reason as resolveForOperation: this runs in the process that hosts the terminal
            // sessions, so a failure while reading the settings must deny, not escape.
            throw new FileNotFoundException("Metadata denied: cannot evaluate the request");
        }
    }

    /**
     * Content access: the gate decides whether this caller may touch this path. Returns the same
     * canonical file that was evaluated, never a re-parsed id.
     */
    private File resolveForOperation(String documentId, StorageAccessOperation operation) throws FileNotFoundException {
        final File file = resolveDocument(documentId);
        Context context = getContext();
        if (context == null) throw new FileNotFoundException("Provider has no context");
        final StorageAccessGate gate;
        try {
            gate = createGate(context, getCallingPackage(), Binder.getCallingUid());
        } catch (Throwable t) {
            // Fail closed: building the gate must not be the one step whose failure escapes into
            // the process that hosts the terminal sessions (spec §4).
            throw new FileNotFoundException("Access denied: cannot evaluate the request");
        }
        if (!gate.allowAccess(file, operation)) {
            throw new FileNotFoundException("Access denied: " + operation.getLabel());
        }
        return file;
    }

    /**
     * Builds the gate for the current call. Overridden in tests: under Robolectric the calling uid
     * is the test process itself, which the gate rightly treats as "Termux itself", so without this
     * seam a provider test would never exercise the permission path.
     */
    StorageAccessGate createGate(@NonNull android.content.Context context,
                                           @Nullable String callingPackage, int callingUid) {
        return StorageAccessGate.create(context, getNotifier(context), callingPackage, callingUid);
    }

    /** {@code openDocument} modes: only "r" and "rt" read; every other mode is a write. */
    static boolean isWriteMode(String mode) {
        // Only the two documented read modes are reads; anything else (including modes added in a
        // future platform release) is treated as a write.
        return !("r".equals(mode) || "rt".equals(mode));
    }

    private static String getMimeType(File file) {
        if (file.isDirectory()) {
            return Document.MIME_TYPE_DIR;
        } else {
            final String name = file.getName();
            final int lastDot = name.lastIndexOf('.');
            if (lastDot >= 0) {
                final String extension = name.substring(lastDot + 1).toLowerCase();
                final String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
                if (mime != null) return mime;
            }
            return "application/octet-stream";
        }
    }

    /**
     * Add a representation of a file to a cursor.
     *
     * @param result the cursor to modify
     * @param file   the File object representing the desired file
     */
    /** {@code parentDocId/name}, kept lexical so the document stays inside its tree. */
    private static String childDocId(String parentDocumentId, String name) {
        if (parentDocumentId.endsWith(File.separator)) return parentDocumentId + name;
        return parentDocumentId + File.separator + name;
    }

    private void includeFile(MatrixCursor result, File file, String documentId) {
        int flags = 0;
        if (file.isDirectory()) {
            if (file.canWrite()) flags |= Document.FLAG_DIR_SUPPORTS_CREATE;
        } else if (file.canWrite()) {
            flags |= Document.FLAG_SUPPORTS_WRITE;
        }
        if (file.getParentFile() != null && file.getParentFile().canWrite()) flags |= Document.FLAG_SUPPORTS_DELETE;

        final String displayName = file.getName();
        final String mimeType = getMimeType(file);
        if (mimeType.startsWith("image/")) flags |= Document.FLAG_SUPPORTS_THUMBNAIL;

        final MatrixCursor.RowBuilder row = result.newRow();
        row.add(Document.COLUMN_DOCUMENT_ID, documentId);
        row.add(Document.COLUMN_DISPLAY_NAME, displayName);
        row.add(Document.COLUMN_SIZE, file.length());
        row.add(Document.COLUMN_MIME_TYPE, mimeType);
        row.add(Document.COLUMN_LAST_MODIFIED, file.lastModified());
        row.add(Document.COLUMN_FLAGS, flags);
        row.add(Document.COLUMN_ICON, R.mipmap.ic_launcher);
    }

}
