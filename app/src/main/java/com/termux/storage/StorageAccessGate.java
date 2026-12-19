package com.termux.storage;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import android.content.Context;
import android.util.Log;

import com.termux.shared.termux.TermuxConstants;

import com.termux.storage.StorageAccessGranularity;

import java.io.File;
import java.io.IOException;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * The single decision point for "may this caller touch this path outside $HOME?".
 *
 * <p>Order of evaluation is fixed and fail-closed (spec §4): inside $HOME first (no gate at all),
 * then the OFF level (before the own-uid exemption, so OFF keeps the audited behaviour for every
 * caller), own uid, caller identity, user profile, operation class, block list, allow list,
 * one-shot grant, pending request, notification availability. Any exception means deny.
 */
public final class StorageAccessGate {

    private static final String LOG_TAG = "StorageAccessGate";

    /** Document ids come from the caller, so they are truncated before being logged. */
    private static final int MAX_LOGGED_LENGTH = 256;

    private final StorageAccessManager mManager;
    private final ConsentPresenter mPresenter;
    private final CallerIdentity mIdentity;
    private final LongSupplier mClock;
    /** Set only when a scope was passed in; production reads it from the device, lazily. */
    @Nullable private final String mHomePathOverride;
    @Nullable private final java.util.List<String> mStorageRootsOverride;

    private static volatile String sCanonicalHomePath;

    public StorageAccessGate(@NonNull StorageAccessManager manager, @NonNull ConsentPresenter presenter,
                             @NonNull CallerIdentity identity, @NonNull LongSupplier clock) {
        this(manager, presenter, identity, clock, null, null);
    }

    /**
     * Constructor with an explicit scope. Production reads the scope from the device lazily: the
     * home directory and the canonical targets of the {@code ~/storage} symlinks. This overload
     * lets a test hand in a temporary tree instead, because neither path can be relied on when the
     * process is not running on the phone (there is no {@code ~/storage} to scan, and $HOME is not
     * writable).
     */
    @VisibleForTesting
    public StorageAccessGate(@NonNull StorageAccessManager manager, @NonNull ConsentPresenter presenter,
                             @NonNull CallerIdentity identity, @NonNull LongSupplier clock,
                             @Nullable String homePath,
                             @Nullable java.util.List<String> storageRoots) {
        mManager = manager;
        mPresenter = presenter;
        mIdentity = identity;
        mClock = clock;
        mHomePathOverride = homePath;
        mStorageRootsOverride = storageRoots;
    }

    @Nullable
    private String homePath() {
        return mHomePathOverride != null ? mHomePathOverride : canonicalHomePath();
    }

    @NonNull
    private java.util.List<String> storageRoots() {
        return mStorageRootsOverride != null ? mStorageRootsOverride : metadataRoots();
    }

    @NonNull
    public static StorageAccessGate create(@NonNull Context context,
                                           @NonNull StorageAccessNotifier notifier,
                                           @Nullable String callingPackage, int callingUid) {
        StorageAccessManager manager = StorageAccessManager.getInstance(context);
        AndroidCallerIdentity identity = new AndroidCallerIdentity(context, callingUid, callingPackage);
        return new StorageAccessGate(manager, notifier, identity, System::currentTimeMillis);
    }

    /**
     * Rejects document ids that no honest SAF client sends: relative ids and ids with "." or ".."
     * segments. The provider never emits those, and they are the raw material for escaping a tree.
     */
    public static boolean isValidDocumentId(@Nullable String documentId) {
        if (documentId == null || documentId.isEmpty()) return false;
        if (!documentId.startsWith("/")) return false;
        if (documentId.contains("//")) return false;
        String[] segments = documentId.split("/", -1);
        for (String segment : segments) {
            if (".".equals(segment) || "..".equals(segment)) return false;
        }
        return true;
    }

    /** Whether the (canonical) path is inside $HOME, i.e. needs no permission at all. */
    public static boolean isInsideHome(@NonNull String canonicalPath) {
        String home = canonicalHomePath();
        if (home == null) return false;
        return canonicalPath.equals(home) || canonicalPath.startsWith(home + File.separator);
    }

    private static volatile java.util.List<String> sMetadataRoots;

    /** Canonical targets of the symlinks directly inside {@code ~/storage}. */
    @NonNull
    private static java.util.List<String> metadataRoots() {
        java.util.List<String> roots = sMetadataRoots;
        if (roots != null) return roots;
        java.util.List<String> computed = new java.util.ArrayList<>();
        // Termux creates ~/sdcard as a symlink straight inside $HOME, and termux-setup-storage
        // creates one entry per target inside ~/storage. Both are part of the feature, so scan both
        // places; anything whose canonical target is outside $HOME counts as a storage root.
        addOutsideSymlinkTargets(TermuxConstants.TERMUX_HOME_DIR, computed);
        addOutsideSymlinkTargets(new File(TermuxConstants.TERMUX_HOME_DIR, "storage"), computed);
        // Only cache a non-empty result: the user may create ~/storage after the provider started.
        if (!computed.isEmpty()) sMetadataRoots = computed;
        return computed;
    }

    /** Collects the canonical targets of the entries in {@code dir} that point outside $HOME. */
    private static void addOutsideSymlinkTargets(@NonNull File dir,
                                                 @NonNull java.util.List<String> into) {
        File[] entries = dir.listFiles();
        if (entries == null) return;
        for (File entry : entries) {
            try {
                String target = entry.getCanonicalPath();
                // Only real storage volumes may become a consent/metadata scope. Accepting any
                // target outside $HOME would let a user symlink (e.g. ~/usrlink -> $PREFIX/usr)
                // become an approvable scope, which is the code-execution path we keep closed.
                if (isStorageRootTarget(target) && !into.contains(target)) into.add(target);
            } catch (IOException ignored) {
                // Skip entries that cannot be resolved.
            }
        }
    }

    /**
     * The one line that keeps the feature from offering a scope for {@code $PREFIX}: writing there
     * is code execution, so a symlink pointing anywhere outside shared storage is skipped.
     */
    static boolean isStorageRootTarget(@NonNull String canonicalTarget) {
        return canonicalTarget.startsWith("/storage/");
    }

    /** True when {@code canonicalPath} is {@code root} or lives below it. */
    static boolean isUnder(@Nullable String root, @NonNull String canonicalPath) {
        if (root == null || root.isEmpty()) return false;
        return canonicalPath.equals(root) || canonicalPath.startsWith(root + File.separator);
    }

    /** Metadata (name, size, mime) is only exposed for $HOME and the storage targets. */
    public static boolean isMetadataAllowed(@NonNull String canonicalPath) {
        return isMetadataAllowed(canonicalPath, canonicalHomePath(), metadataRoots());
    }

    /**
     * The pure rule behind {@link #isMetadataAllowed(String)}. The roots come from the filesystem
     * on a device, so they are passed in: a test cannot rely on {@code ~/storage} existing, and a
     * rule that only holds on a configured device is not a rule.
     */
    static boolean isMetadataAllowed(@NonNull String canonicalPath, @Nullable String home,
                                     @NonNull java.util.List<String> storageRoots) {
        if (isUnder(home, canonicalPath)) return true;
        for (String root : storageRoots) {
            if (isUnder(root, canonicalPath)) return true;
        }
        return false;
    }

    /** True when the path is inside a storage volume the feature is allowed to talk about. */
    static boolean isSharedStorage(@NonNull String canonicalPath) {
        return isSharedStorage(canonicalPath, metadataRoots());
    }

    static boolean isSharedStorage(@NonNull String canonicalPath,
                                   @NonNull java.util.List<String> storageRoots) {
        if (canonicalPath.startsWith("/storage/")) return true;
        for (String root : storageRoots) {
            if (isUnder(root, canonicalPath)) return true;
        }
        return false;
    }

    /** The key a grant is remembered under: the file itself, or its folder in FOLDER mode. */
    @NonNull
    private String tokenPathFor(@NonNull String canonicalPath) {
        if (mManager.getGranularity() != StorageAccessGranularity.FOLDER) return canonicalPath;
        File parent = new File(canonicalPath).getParentFile();
        return parent == null ? canonicalPath : parent.getAbsolutePath();
    }

    /** Serialises the "nothing pending? then ask" decision per package. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Object> sPackageLocks =
        new java.util.concurrent.ConcurrentHashMap<>();

    @NonNull
    private static Object lockFor(@NonNull String packageName) {
        return sPackageLocks.computeIfAbsent(packageName, key -> new Object());
    }

    @Nullable
    private static String canonicalHomePath() {
        String home = sCanonicalHomePath;
        if (home != null) return home;
        try {
            home = TermuxConstants.TERMUX_HOME_DIR.getCanonicalPath();
            sCanonicalHomePath = home;
            return home;
        } catch (IOException e) {
            Log.e(LOG_TAG, "cannot resolve home directory: " + e);
            return null;
        }
    }

    /**
     * @param canonicalFile the already resolved file that the caller is about to open or change.
     * @return true when the operation may proceed.
     */
    public boolean allowAccess(@NonNull File canonicalFile, @NonNull StorageAccessOperation operation) {
        try {
            return decide(canonicalFile.getAbsolutePath(), canonicalFile.getName(), operation);
        } catch (Throwable t) {
            // The provider runs in the main Termux process: an exception here would kill sessions.
            Log.e(LOG_TAG, "gate failure, denying access: " + t);
            return false;
        }
    }

    private boolean decide(@NonNull String canonicalPath, @NonNull String displayName,
                           @NonNull StorageAccessOperation operation) {
        if (isUnder(homePath(), canonicalPath)) return true;

        // The OFF invariant comes first: at that level the behaviour must be identical to the
        // audited patch, which denies every caller - including Termux itself.
        StorageAccessLevel level = mManager.getLevel();
        if (level == StorageAccessLevel.OFF) return deny(canonicalPath, operation, "feature off");
        if (level == StorageAccessLevel.LOCKDOWN) {
            return deny(canonicalPath, operation, "lockdown: every path outside $HOME is denied");
        }

        // Only shared storage is in scope for consent. $PREFIX, /data/local/tmp or another app's
        // data stay denied silently: a consent screen for those would be meaningless (and writing
        // to $PREFIX is code execution, not a file permission).
        if (!isSharedStorage(canonicalPath, storageRoots())) {
            return deny(canonicalPath, operation, "not shared storage, out of scope");
        }

        int uid = mIdentity.callingUid();
        // Termux itself and its shared-uid plugin family already have direct filesystem access.
        if (uid == mIdentity.myUid()) return true;

        String packageName = mIdentity.callingPackage();
        if (packageName == null || packageName.isEmpty()) {
            return deny(canonicalPath, operation, "caller not attributable");
        }
        int expectedUid = mIdentity.uidOf(packageName);
        if (expectedUid < 0 || expectedUid != uid) {
            return deny(canonicalPath, operation, "uid does not match package");
        }
        if (!mIdentity.isSameUser(uid)) {
            return deny(canonicalPath, operation, "different user profile");
        }
        if (!level.canGrant(operation)) {
            return deny(canonicalPath, operation, "operation not grantable at level " + level);
        }
        if (mManager.isPackageBlocked(packageName)) {
            return deny(canonicalPath, operation, "package blocked");
        }

        // STRICT promises "exactly one open", so a standing allow-list entry must not bypass it.
        String approvedDigest = level == StorageAccessLevel.STRICT
            ? null : mManager.getAllowedCertificateDigest(packageName);
        if (approvedDigest != null) {
            String currentDigest = mIdentity.certificateDigest(packageName);
            if (currentDigest != null && currentDigest.equals(approvedDigest)) return true;
            // Same package name, different signing key: not the app the user approved.
            mManager.revokePackage(packageName);
            return deny(canonicalPath, operation, "signing certificate changed, permission revoked");
        }

        // For CREATE the canonical path *is* the parent folder, so shifting it again would scope
        // the grant to the grandparent and cover sibling folders the user never saw.
        final String scopePath = operation == StorageAccessOperation.CREATE
            ? canonicalPath : tokenPathFor(canonicalPath);

        long now = mClock.getAsLong();
        if (mManager.consumeToken(packageName, uid, scopePath, now, operation)) return true;

        // A request that is still on screen is never retargeted: the user may be looking at file A
        // while this call is for file B, so B is refused silently and A stays pending.
        // The whole check-then-present is serialised per package: two binder threads for the same
        // app must not both see "nothing pending" and post two notifications with the same
        // (tag, id), which would replace the first one and break "the old notification is never
        // changed".
        synchronized (lockFor(packageName)) {
            PendingRequest pending = mManager.getPending(packageName);
            if (pending != null && !pending.isExpired(now)) {
                return deny(canonicalPath, operation, "consent already pending for this app");
            }
            if (pending != null) mManager.clearPending(packageName);
            if (!mPresenter.canPresent()) {
                return deny(canonicalPath, operation, "consent cannot be shown");
            }

            mPresenter.present(packageName, uid, scopePath, canonicalPath, operation,
                mManager.getGranularity() == StorageAccessGranularity.FOLDER
                    && operation != StorageAccessOperation.CREATE);
        }
        return deny(canonicalPath, operation, "consent requested");
    }

    private static boolean deny(@NonNull String canonicalPath, @NonNull StorageAccessOperation operation,
                                @NonNull String reason) {
        Log.i(LOG_TAG, "denied " + operation.getLabel() + " for " + safe(canonicalPath) + ": " + reason);
        return false;
    }

    /** Caller supplied text must not be able to forge log lines. */
    private static String safe(@NonNull String value) {
        String cleaned = value.replace('\n', ' ').replace('\r', ' ');
        return cleaned.length() > MAX_LOGGED_LENGTH ? cleaned.substring(0, MAX_LOGGED_LENGTH) + "..." : cleaned;
    }

    /** Convenience for the receiver: a fresh, unguessable request id. */
    @NonNull
    public static String newRequestId() {
        return UUID.randomUUID().toString();
    }
}
