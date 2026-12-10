package com.termux.storage;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Process;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.security.MessageDigest;

/** The platform side of {@link CallerIdentity}: one instance per provider call. */
public final class AndroidCallerIdentity implements CallerIdentity {

    private final Context mContext;
    private final int mCallingUid;
    private final @Nullable String mCallingPackage;

    public AndroidCallerIdentity(@NonNull Context context, int callingUid, @Nullable String callingPackage) {
        mContext = context;
        mCallingUid = callingUid;
        mCallingPackage = callingPackage;
    }

    @Nullable
    @Override
    public String callingPackage() {
        return mCallingPackage;
    }

    @Override
    public int callingUid() {
        return mCallingUid;
    }

    @Override
    public int myUid() {
        return Process.myUid();
    }

    @Override
    public int uidOf(@NonNull String packageName) {
        try {
            return mContext.getPackageManager().getPackageUid(packageName, 0);
        } catch (Throwable t) {
            return -1;
        }
    }

    @Override
    public boolean isSameUser(int uid) {
        // The Android user id is the uid prefix (uid = userId * 100000 + appId). Comparing the
        // prefix avoids the UserHandle APIs entirely, which keeps this correct on every API level.
        if (uid < 0) return false;
        return (uid / 100000) == (Process.myUid() / 100000);
    }

    private static String toHex(byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return hex.toString();
    }

    @Nullable
    @Override
    public String certificateDigest(@NonNull String packageName) {
        try {
            PackageManager packageManager = mContext.getPackageManager();
            Signature[] signatures;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageInfo info = packageManager.getPackageInfo(packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES);
                if (info.signingInfo == null) return null;
                signatures = info.signingInfo.hasMultipleSigners()
                    ? info.signingInfo.getApkContentsSigners()
                    : info.signingInfo.getSigningCertificateHistory();
            } else {
                PackageInfo info = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES);
                signatures = info.signatures;
            }
            if (signatures == null || signatures.length == 0) return null;
            // All signers, sorted, so a multi-signer APK always produces the same digest
            // regardless of the order the platform happens to report them in.
            java.util.List<String> perSigner = new java.util.ArrayList<>();
            for (Signature signature : signatures) {
                MessageDigest sha = MessageDigest.getInstance("SHA-256");
                perSigner.add(toHex(sha.digest(signature.toByteArray())));
            }
            java.util.Collections.sort(perSigner);
            MessageDigest combined = MessageDigest.getInstance("SHA-256");
            // String.join() is API 26; concatenating by hand keeps this working on 24/25.
            StringBuilder joined = new StringBuilder();
            for (int i = 0; i < perSigner.size(); i++) {
                if (i > 0) joined.append(',');
                joined.append(perSigner.get(i));
            }
            return toHex(combined.digest(joined.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Throwable t) {
            return null;
        }
    }
}
