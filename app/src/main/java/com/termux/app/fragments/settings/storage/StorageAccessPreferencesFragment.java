package com.termux.app.fragments.settings.storage;

import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;

import androidx.annotation.Keep;
import androidx.appcompat.app.AlertDialog;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceScreen;

import com.termux.R;
import com.termux.storage.StorageAccessLevel;
import com.termux.storage.StorageAccessManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

/**
 * Settings page for the "access outside $HOME" permission feature. Built in code rather than in
 * XML because both lists are dynamic.
 */
@Keep
public class StorageAccessPreferencesFragment extends PreferenceFragmentCompat {

    private StorageAccessManager mManager;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;
        mManager = StorageAccessManager.getInstance(context);
        mManager.pruneMissingPackages(installedPackages(context));

        PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(context);
        setPreferenceScreen(screen);

        screen.addPreference(info(R.string.termux_storage_access_explanation));
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.N) {
            // The consent channel needs API 24+; below that the feature is permanently OFF.
            screen.addPreference(info(R.string.termux_storage_access_api_too_low));
        }
        screen.addPreference(levelPreference(context));
        screen.addPreference(info(R.string.termux_storage_access_strict_note));
        screen.addPreference(info(R.string.termux_storage_access_picker_note));
        screen.addPreference(info(R.string.termux_storage_access_process_note));

        PreferenceCategory allowed = new PreferenceCategory(context);
        allowed.setTitle(R.string.termux_storage_access_allowed_title);
        screen.addPreference(allowed);

        Preference add = new Preference(context);
        add.setTitle(R.string.termux_storage_access_add_app);
        add.setOnPreferenceClickListener(preference -> {
            showAppPicker(context);
            return true;
        });
        screen.addPreference(add);

        for (String packageName : sorted(mManager.getAllowlist())) {
            Preference item = new Preference(context);
            item.setTitle(label(context, packageName));
            item.setSummary(packageName + " — " + getString(R.string.termux_storage_access_tap_to_revoke));
            item.setOnPreferenceClickListener(preference -> {
                mManager.revokePackage(packageName);
                reload();
                return true;
            });
            screen.addPreference(item);
        }

        PreferenceCategory blocked = new PreferenceCategory(context);
        blocked.setTitle(R.string.termux_storage_access_blocked_title);
        screen.addPreference(blocked);

        Set<String> blocklist = mManager.getBlocklist();
        if (blocklist.isEmpty()) {
            blocked.addPreference(info(R.string.termux_storage_access_blocked_empty));
        } else {
            for (String packageName : sorted(blocklist)) {
                Preference item = new Preference(context);
                item.setTitle(label(context, packageName));
                item.setSummary(packageName + " — " + getString(R.string.termux_storage_access_tap_to_unblock));
                item.setOnPreferenceClickListener(preference -> {
                    mManager.unblockPackage(packageName);
                    reload();
                    return true;
                });
                blocked.addPreference(item);
            }
        }
    }

    /** Rebuilds the page in place; PreferenceFragmentCompat has no recreate(). */
    private void reload() {
        PreferenceScreen screen = getPreferenceScreen();
        if (screen == null) return;
        screen.removeAll();
        onCreatePreferences(null, null);
    }

    private ListPreference levelPreference(Context context) {
        ListPreference preference = new ListPreference(context);
        preference.setTitle(R.string.termux_storage_access_level_title);
        preference.setKey("storage_access_level_ui");
        preference.setPersistent(false);

        StorageAccessLevel[] levels = StorageAccessLevel.values();
        CharSequence[] entries = new CharSequence[levels.length];
        CharSequence[] values = new CharSequence[levels.length];
        for (int i = 0; i < levels.length; i++) {
            entries[i] = levelName(levels[i]);
            values[i] = String.valueOf(levels[i].getValue());
        }
        preference.setEntries(entries);
        preference.setEntryValues(values);
        preference.setValue(String.valueOf(mManager.getLevel().getValue()));
        preference.setSummary(levelDescription(mManager.getLevel()));
        preference.setOnPreferenceChangeListener((p, newValue) -> {
            StorageAccessLevel level = StorageAccessLevel.fromValue(Integer.parseInt(String.valueOf(newValue)));
            mManager.setLevel(level);
            p.setSummary(levelDescription(level));
            return false; // the value is stored by the manager, not by the preference
        });
        return preference;
    }

    private String levelName(StorageAccessLevel level) {
        switch (level) {
            case OFF:
                return getString(R.string.termux_storage_access_level_off);
            case LOW:
                return getString(R.string.termux_storage_access_level_low);
            case MEDIUM:
                return getString(R.string.termux_storage_access_level_medium);
            case STRICT:
            default:
                return getString(R.string.termux_storage_access_level_strict);
        }
    }

    private String levelDescription(StorageAccessLevel level) {
        switch (level) {
            case OFF:
                return getString(R.string.termux_storage_access_level_off_summary);
            case LOW:
                return getString(R.string.termux_storage_access_level_low_summary);
            case MEDIUM:
                return getString(R.string.termux_storage_access_level_medium_summary);
            case STRICT:
            default:
                return getString(R.string.termux_storage_access_level_strict_summary);
        }
    }

    private Preference info(int textRes) {
        Preference preference = new Preference(requireContext());
        preference.setTitle(textRes);
        preference.setSelectable(false);
        return preference;
    }

    private void showAppPicker(Context context) {
        PackageManager packageManager = context.getPackageManager();
        List<ApplicationInfo> installed = packageManager.getInstalledApplications(0);
        final List<String> packages = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        for (ApplicationInfo info : installed) {
            String packageName = info.packageName;
            if (packageName.equals(context.getPackageName())) continue;
            if (mManager.getAllowedCertificateDigest(packageName) != null) continue;
            // The picker must never be permanently allowed: it acts for every app that uses it.
            if (com.termux.storage.StorageAccessNotifier.isDocumentsUi(packageName)) continue;
            packages.add(packageName);
            labels.add(String.valueOf(packageManager.getApplicationLabel(info)));
        }
        // Sort the two lists together by label, without needing a Comparator on CharSequence.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < packages.size(); i++) order.add(i);
        Collections.sort(order, (left, right) ->
            labels.get(left).compareToIgnoreCase(labels.get(right)));

        CharSequence[] items = new CharSequence[order.size()];
        for (int i = 0; i < order.size(); i++) items[i] = labels.get(order.get(i));

        new AlertDialog.Builder(context)
            .setTitle(R.string.termux_storage_access_add_app)
            .setItems(items, (DialogInterface dialog, int which) -> {
                if (which < 0 || which >= order.size()) return;
                String packageName = packages.get(order.get(which));
                com.termux.storage.AndroidCallerIdentity identity =
                    new com.termux.storage.AndroidCallerIdentity(context, -1, packageName);
                int uid;
                try {
                    uid = packageManager.getPackageUid(packageName, 0);
                } catch (Throwable t) {
                    return;
                }
                mManager.allowPackage(packageName, identity.certificateDigest(packageName), uid);
                reload();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private Set<String> installedPackages(Context context) {
        Set<String> packages = new HashSet<>();
        for (ApplicationInfo info : context.getPackageManager().getInstalledApplications(0)) {
            packages.add(info.packageName);
        }
        return packages;
    }

    private List<String> sorted(Set<String> values) {
        List<String> list = new ArrayList<>(values);
        Collections.sort(list, String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    private String label(Context context, String packageName) {
        try {
            return context.getPackageManager()
                .getApplicationLabel(context.getPackageManager().getApplicationInfo(packageName, 0))
                .toString();
        } catch (Throwable t) {
            return packageName;
        }
    }
}
