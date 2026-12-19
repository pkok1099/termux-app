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
import com.termux.storage.StorageAccessGranularity;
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
        screen.addPreference(granularityPreference(context));
        screen.addPreference(grantWindowPreference(context));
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
            // setPersistent(false) plus returning false means the widget would keep showing the old
            // value, so the selection looked impossible to change. Show the accepted value.
            ((ListPreference) p).setValue(String.valueOf(level.getValue()));
            p.setSummary(levelDescription(level));
            return false; // the value is stored by the manager, not by the preference
        });
        return preference;
    }

    private ListPreference granularityPreference(Context context) {
        ListPreference preference = new ListPreference(context);
        preference.setTitle(R.string.termux_storage_access_granularity_title);
        preference.setKey("storage_access_granularity_ui");
        preference.setPersistent(false);
        preference.setEntries(new CharSequence[]{
            getString(R.string.termux_storage_access_granularity_file),
            getString(R.string.termux_storage_access_granularity_folder)});
        preference.setEntryValues(new CharSequence[]{
            String.valueOf(StorageAccessGranularity.FILE.getValue()),
            String.valueOf(StorageAccessGranularity.FOLDER.getValue())});
        preference.setValue(String.valueOf(mManager.getGranularity().getValue()));
        preference.setSummary(getString(mManager.getGranularity() == StorageAccessGranularity.FOLDER
            ? R.string.termux_storage_access_granularity_folder_summary
            : R.string.termux_storage_access_granularity_file_summary));
        preference.setOnPreferenceChangeListener((p, newValue) -> {
            StorageAccessGranularity granularity =
                StorageAccessGranularity.fromValue(Integer.parseInt(String.valueOf(newValue)));
            mManager.setGranularity(granularity);
            ((ListPreference) p).setValue(String.valueOf(granularity.getValue()));
            p.setSummary(getString(granularity == StorageAccessGranularity.FOLDER
                ? R.string.termux_storage_access_granularity_folder_summary
                : R.string.termux_storage_access_granularity_file_summary));
            return false;
        });
        return preference;
    }

    private ListPreference grantWindowPreference(Context context) {
        ListPreference preference = new ListPreference(context);
        preference.setTitle(R.string.termux_storage_access_window_title);
        preference.setKey("storage_access_window_ui");
        preference.setPersistent(false);
        long[] windows = {30_000L, 60_000L, 300_000L};
        CharSequence[] entries = new CharSequence[windows.length];
        CharSequence[] values = new CharSequence[windows.length];
        for (int i = 0; i < windows.length; i++) {
            entries[i] = getString(R.string.termux_storage_access_window_value, (int) (windows[i] / 1000));
            values[i] = String.valueOf(windows[i]);
        }
        preference.setEntries(entries);
        preference.setEntryValues(values);
        preference.setValue(String.valueOf(mManager.getGrantWindowMs()));
        preference.setOnPreferenceChangeListener((p, newValue) -> {
            long window = Long.parseLong(String.valueOf(newValue));
            mManager.setGrantWindowMs(window);
            ((ListPreference) p).setValue(String.valueOf(window));
            p.setSummary(getString(R.string.termux_storage_access_window_value, (int) (window / 1000)));
            return false;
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
                return getString(R.string.termux_storage_access_level_strict);
            case LOCKDOWN:
            default:
                return getString(R.string.termux_storage_access_level_lockdown);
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
                return getString(R.string.termux_storage_access_level_strict_summary);
            case LOCKDOWN:
            default:
                return getString(R.string.termux_storage_access_level_lockdown_summary);
        }
    }

    private Preference info(int textRes) {
        Preference preference = new Preference(requireContext());
        preference.setTitle(textRes);
        preference.setSelectable(false);
        return preference;
    }

    private void showAppPicker(Context context) {
        final PackageManager packageManager = context.getPackageManager();
        final List<String> packages = new ArrayList<>();
        final List<String> labels = new ArrayList<>();

        // Only launchable apps: querying every installed package is heavy and most of them have no
        // reason to read ~/storage. Package visibility still applies, so this is best effort.
        android.content.Intent launcher = new android.content.Intent(android.content.Intent.ACTION_MAIN);
        launcher.addCategory(android.content.Intent.CATEGORY_LAUNCHER);
        for (android.content.pm.ResolveInfo info : packageManager.queryIntentActivities(launcher, 0)) {
            String packageName = info.activityInfo.packageName;
            if (packageName.equals(context.getPackageName())) continue;
            if (packages.contains(packageName)) continue;
            if (mManager.getAllowedCertificateDigest(packageName) != null) continue;
            // The picker must never be permanently allowed: it acts for every app that uses it.
            if (com.termux.storage.StorageAccessNotifier.isDocumentsUi(packageName)) continue;
            packages.add(packageName);
            labels.add(String.valueOf(info.loadLabel(packageManager)));
        }

        final android.widget.EditText search = new android.widget.EditText(context);
        search.setHint(R.string.termux_storage_access_search_hint);
        search.setSingleLine(true);

        final List<Integer> visible = new ArrayList<>();
        for (int i = 0; i < packages.size(); i++) visible.add(i);

        final android.widget.ListView list = new android.widget.ListView(context);
        final android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(
            context, android.R.layout.simple_list_item_1, new ArrayList<>());
        list.setAdapter(adapter);

        final Runnable refilter = () -> {
            String needle = search.getText().toString().trim().toLowerCase();
            visible.clear();
            adapter.clear();
            for (int i = 0; i < packages.size(); i++) {
                if (needle.isEmpty()
                    || labels.get(i).toLowerCase().contains(needle)
                    || packages.get(i).toLowerCase().contains(needle)) {
                    visible.add(i);
                    adapter.add(labels.get(i) + "\n" + packages.get(i));
                }
            }
            adapter.notifyDataSetChanged();
        };
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) { refilter.run(); }
        });

        android.widget.LinearLayout column = new android.widget.LinearLayout(context);
        column.setOrientation(android.widget.LinearLayout.VERTICAL);
        column.addView(search);
        column.addView(list, new android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        final androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(context)
            .setTitle(R.string.termux_storage_access_add_app)
            .setView(column)
            .setNegativeButton(android.R.string.cancel, null)
            .create();

        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= visible.size()) return;
            String packageName = packages.get(visible.get(position));
            com.termux.storage.AndroidCallerIdentity identity =
                new com.termux.storage.AndroidCallerIdentity(context, -1, packageName);
            int uid;
            try {
                uid = packageManager.getPackageUid(packageName, 0);
            } catch (Throwable t) {
                return;
            }
            mManager.allowPackage(packageName, identity.certificateDigest(packageName), uid);
            dialog.dismiss();
            reload();
        });

        refilter.run();
        dialog.show();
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
