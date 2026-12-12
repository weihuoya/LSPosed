/*
 * This file is part of LSPosed.
 *
 * LSPosed is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * LSPosed is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with LSPosed.  If not, see <https://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2026 LSPosed Contributors
 */

package org.lsposed.manager.ui.page;

import static android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.text.Editable;
import android.text.TextUtils;
import android.graphics.Typeface;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.lsposed.manager.App;
import org.lsposed.manager.BuildConfig;
import org.lsposed.manager.ConfigManager;
import org.lsposed.manager.R;
import org.lsposed.manager.adapters.AppHelper;
import org.lsposed.manager.ui.Dialogs;
import org.lsposed.manager.ui.IconLoader;
import org.lsposed.manager.ui.activity.MainActivity;
import org.lsposed.manager.ui.ToggleView;
import org.lsposed.manager.ui.Ui;
import org.lsposed.manager.util.ModuleUtil;
import org.lsposed.manager.util.ScopeApp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class ModulesPage implements Page, ModuleUtil.ModuleListener {
    private final MainActivity host;
    private final Context context;
    private final PackageManager pm;
    private final ModuleUtil moduleUtil;
    private final SharedPreferences preferences;
    private final FrameLayout root;

    private final View listView;
    private final EditText listSearch;
    private final TextView listEmpty;
    private final RecyclerView listRecycler;
    private final ModuleAdapter moduleAdapter;

    private View detailView;
    private ModuleUtil.InstalledModule current;
    private int loadGeneration;
    private int xposedApiVersion;
    private boolean showingDetail;
    private boolean appsLoaded;

    private final List<ModuleUtil.InstalledModule> allModules = new ArrayList<>();
    private String moduleQuery = "";
    private String pendingModulePackage;
    private int pendingModuleUser;

    // detail state
    private EditText appSearch;
    private TextView appSummary;
    private TextView appEmpty;
    private RecyclerView appRecycler;
    private AppAdapter appAdapter;
    private TextView enableStatus;
    private ToggleView enableToggle;
    private final Set<ScopeApp> checkedApps = new HashSet<>();
    private final List<AppRow> appRows = new ArrayList<>();
    private final List<AppRow> shownApps = new ArrayList<>();
    private List<String> denyList = new ArrayList<>();
    private List<String> recommendedPackages = new ArrayList<>();
    private String appQuery = "";
    private TextView[] chips;
    private boolean[] chipChecked;

    public ModulesPage(MainActivity host) {
        this.host = host;
        this.context = host;
        this.pm = context.getPackageManager();
        this.moduleUtil = ModuleUtil.getInstance();
        this.preferences = App.getPreferences();
        moduleUtil.addListener(this);

        root = new FrameLayout(context);
        root.setBackgroundColor(Ui.WINDOW_BG);

        listView = buildListView();
        root.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        listSearch = (EditText) listView.findViewWithTag("search");
        listEmpty = (TextView) listView.findViewWithTag("empty");
        listRecycler = (RecyclerView) listView.findViewWithTag("list");
        moduleAdapter = new ModuleAdapter();
        listRecycler.setLayoutManager(new LinearLayoutManager(context));
        listRecycler.setAdapter(moduleAdapter);

        listSearch.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                moduleQuery = s.toString().trim().toLowerCase(Locale.getDefault());
                applyModuleFilter();
            }
        });

        refreshList();
    }

    private View buildListView() {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(context, 24), Ui.dp(context, 16),
                Ui.dp(context, 24), 0);

        LinearLayout toolbar = Ui.row(context);
        EditText search = new EditText(context);
        search.setTag("search");
        styleSearch(search, context.getString(R.string.search_modules));
        int maxSearch = Ui.dp(context, 520);
        int available = context.getResources().getDisplayMetrics().widthPixels
                - Ui.dp(context, 48) - Ui.dp(context, 90);
        toolbar.addView(search, new LinearLayout.LayoutParams(
                Math.min(maxSearch, available), ViewGroup.LayoutParams.WRAP_CONTENT));
        View spacer = new View(context);
        toolbar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView refresh = Ui.button(context, context.getString(R.string.refresh));
        refresh.setOnClickListener(v -> {
            moduleUtil.reloadInstalledModules();
            refreshList();
        });
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        refreshParams.leftMargin = Ui.dp(context, 10);
        toolbar.addView(refresh, refreshParams);
        root.addView(toolbar);

        FrameLayout area = new FrameLayout(context);
        RecyclerView list = new RecyclerView(context);
        list.setTag("list");
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(context, 16));
        area.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView empty = Ui.text(context, "", 14, Ui.MUTED);
        empty.setTag("empty");
        empty.setGravity(Gravity.CENTER);
        area.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(area, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void styleSearch(EditText search, CharSequence hint) {
        search.setHint(hint);
        search.setHintTextColor(Ui.MUTED);
        search.setTextColor(Ui.TEXT);
        search.setTextSize(14);
        search.setSingleLine(true);
        search.setBackground(Ui.rounded(Ui.BUTTON_BG, Ui.dp(context, 10), Ui.dp(context, 1), Ui.BORDER));
        search.setPadding(Ui.dp(context, 14), Ui.dp(context, 9),
                Ui.dp(context, 14), Ui.dp(context, 9));
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public CharSequence getTitle() {
        if (showingDetail && current != null) return current.getAppName();
        return context.getString(R.string.Modules);
    }

    @Override
    public CharSequence getSubtitle() {
        if (showingDetail && current != null) return current.packageName;
        int count = moduleUtil.getEnabledModulesCount();
        if (count < 0) return context.getString(R.string.loading);
        return context.getResources().getQuantityString(R.plurals.modules_enabled_count, count, count);
    }

    @Override
    public void onShow() {
        if (showingDetail) {
            loadApps(false);
        } else {
            refreshList();
        }
    }

    @Override
    public boolean onBack() {
        if (showingDetail) {
            closeDetail();
            return true;
        }
        return false;
    }

    @Override
    public void onModulesReloaded() {
        App.getMainHandler().post(() -> {
            refreshList();
            openPendingModule();
        });
    }

    public void openModule(String packageName, int userId) {
        ModuleUtil.InstalledModule module = moduleUtil.getModule(packageName, userId);
        if (module != null) {
            openDetail(module);
            return;
        }
        pendingModulePackage = packageName;
        pendingModuleUser = userId;
        if (!moduleUtil.isModulesLoaded()) return;
        pendingModulePackage = null;
    }

    private void openPendingModule() {
        if (pendingModulePackage == null) return;
        ModuleUtil.InstalledModule module = moduleUtil.getModule(pendingModulePackage, pendingModuleUser);
        if (module != null) {
            pendingModulePackage = null;
            openDetail(module);
        }
    }

    @Override
    public void onSingleModuleReloaded(ModuleUtil.InstalledModule module) {
        App.getMainHandler().post(this::refreshList);
    }

    @SuppressLint("NotifyDataSetChanged")
    private void refreshList() {
        xposedApiVersion = ConfigManager.isBinderAlive() ? ConfigManager.getXposedApiVersion() : -1;
        List<ModuleUtil.InstalledModule> modules = new ArrayList<>();
        var map = moduleUtil.getModules();
        if (map != null) modules.addAll(map.values());
        modules.sort((a, b) -> {
            boolean ea = moduleUtil.isModuleEnabled(a.packageName);
            boolean eb = moduleUtil.isModuleEnabled(b.packageName);
            if (ea != eb) return ea ? -1 : 1;
            return a.getAppName().compareToIgnoreCase(b.getAppName());
        });
        allModules.clear();
        allModules.addAll(modules);
        applyModuleFilter();

        host.invalidateTopbar(this);
    }

    @SuppressLint("NotifyDataSetChanged")
    private void applyModuleFilter() {
        List<ModuleUtil.InstalledModule> filtered = new ArrayList<>();
        for (ModuleUtil.InstalledModule module : allModules) {
            if (moduleQuery.isEmpty()
                    || module.getAppName().toLowerCase(Locale.getDefault()).contains(moduleQuery)
                    || module.packageName.toLowerCase(Locale.getDefault()).contains(moduleQuery)
                    || module.getDescription().toLowerCase(Locale.getDefault()).contains(moduleQuery)) {
                filtered.add(module);
            }
        }
        moduleAdapter.submit(filtered);
        if (!moduleUtil.isModulesLoaded()) {
            listEmpty.setText(R.string.loading);
            listEmpty.setVisibility(View.VISIBLE);
        } else if (filtered.isEmpty()) {
            listEmpty.setText(allModules.isEmpty() ? R.string.no_modules : R.string.no_matches);
            listEmpty.setVisibility(View.VISIBLE);
        } else {
            listEmpty.setVisibility(View.GONE);
        }
    }

    private void openDetail(ModuleUtil.InstalledModule module) {
        current = module;
        showingDetail = true;
        appRows.clear();
        shownApps.clear();
        checkedApps.clear();
        appQuery = "";
        loadGeneration++;
        detailView = buildDetailView();
        root.addView(detailView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        listView.setVisibility(View.GONE);
        host.invalidateTopbar(this);
        loadApps(false);
    }

    private void closeDetail() {
        if (showingDetail && current != null && appsLoaded
                && moduleUtil.isModuleEnabled(current.packageName) && checkedApps.isEmpty()) {
            boolean hasRecommended = !recommendedPackages.isEmpty();
            List<String> options = new ArrayList<>();
            if (hasRecommended) options.add(context.getString(R.string.use_recommended));
            options.add(context.getString(R.string.disable_module));
            options.add(context.getString(R.string.stay));
            Dialogs.list(context, hasRecommended
                            ? context.getString(R.string.no_scope_selected_has_recommended)
                            : context.getString(R.string.no_scope_selected),
                    options, index -> {
                        if (hasRecommended) {
                            if (index == 0) applyRecommended();
                            else if (index == 1) disableCurrentModule();
                        } else if (index == 0) {
                            disableCurrentModule();
                        }
                        closeDetailNow();
                    });
            return;
        }
        closeDetailNow();
    }

    private void disableCurrentModule() {
        if (current == null) return;
        moduleUtil.setModuleEnabled(current.packageName, false);
        refreshList();
    }

    private void closeDetailNow() {
        showingDetail = false;
        current = null;
        if (detailView != null) root.removeView(detailView);
        detailView = null;
        listView.setVisibility(View.VISIBLE);
        refreshList();
        host.invalidateTopbar(this);
    }

    private View buildDetailView() {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(context, 24), Ui.dp(context, 12),
                Ui.dp(context, 24), 0);

        LinearLayout header = Ui.row(context);
        TextView back = Ui.text(context, "\u2039", 30, Ui.TEXT, true);
        back.setGravity(Gravity.CENTER);
        back.setPadding(Ui.dp(context, 6), 0, Ui.dp(context, 12), Ui.dp(context, 4));
        back.setOnClickListener(v -> onBack());
        header.addView(back);
        ImageView icon = new ImageView(context);
        header.addView(icon, new LinearLayout.LayoutParams(Ui.dp(context, 48), Ui.dp(context, 48)));
        IconLoader.load(icon, "module:" + current.packageName + ":" + current.userId,
                () -> current.app.loadIcon(pm));
        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(Ui.dp(context, 12), 0, 0, 0);
        titles.addView(Ui.text(context, current.getAppName(), 19, Ui.TEXT, true));
        TextView pkg = Ui.text(context, current.packageName + " · " + current.versionName, 12, Ui.MUTED);
        pkg.setSingleLine(true);
        pkg.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(pkg, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout enableCard = Ui.card(context);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.topMargin = Ui.dp(context, 14);
        LinearLayout enableRow = Ui.row(context);
        LinearLayout enableTexts = new LinearLayout(context);
        enableTexts.setOrientation(LinearLayout.VERTICAL);
        enableTexts.addView(Ui.text(context, context.getString(R.string.enable_module), 15, Ui.TEXT, true));
        enableStatus = Ui.text(context, "", 12, Ui.MUTED);
        enableTexts.addView(enableStatus, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        enableRow.addView(enableTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        enableToggle = new ToggleView(context);
        enableToggle.setChecked(moduleUtil.isModuleEnabled(current.packageName));
        enableToggle.setOnCheckedChangeListener(checked -> {
            boolean ok = moduleUtil.setModuleEnabled(current.packageName, checked);
            if (!ok) {
                enableToggle.setChecked(!checked);
                Dialogs.toast(context, context.getString(R.string.failed_to_save_scope_list));
                return;
            }
            if (checked && !checkedApps.isEmpty()) {
                ConfigManager.setModuleScope(current.packageName, current.legacy, checkedApps);
            }
            updateEnableStatus();
            if (appAdapter != null) appAdapter.notifyDataSetChanged();
            refreshList();
        });
        enableRow.addView(enableToggle, new LinearLayout.LayoutParams(
                Ui.dp(context, 56), Ui.dp(context, 32)));
        enableCard.addView(enableRow);
        updateEnableStatus();
        root.addView(enableCard, cardParams);

        LinearLayout actions = Ui.row(context);
        actions.setPadding(0, Ui.dp(context, 12), 0, Ui.dp(context, 6));
        TextView recommended = Ui.button(context, context.getString(R.string.use_recommended));
        recommended.setOnClickListener(v -> applyRecommended());
        actions.addView(recommended);
        TextView backup = Ui.button(context, context.getString(R.string.menu_backup));
        backup.setOnClickListener(v -> host.pickBackup(current.packageName));
        actions.addView(backup, leftMargin(8));
        TextView restore = Ui.button(context, context.getString(R.string.menu_restore));
        restore.setOnClickListener(v -> host.pickRestore(current.packageName));
        actions.addView(restore, leftMargin(8));
        Intent settingsIntent = AppHelper.getSettingsIntent(current.packageName, current.userId);
        if (settingsIntent != null) {
            TextView settings = Ui.button(context, context.getString(R.string.module_settings));
            settings.setOnClickListener(v ->
                    ConfigManager.startActivityAsUserWithFeature(settingsIntent, current.userId));
            actions.addView(settings, leftMargin(8));
        }
        root.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout searchRow = Ui.row(context);
        EditText search = new EditText(context);
        styleSearch(search, context.getString(R.string.search_apps));
        search.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                appQuery = s.toString().trim().toLowerCase(Locale.getDefault());
                applyAppFilter();
            }
        });
        appSearch = search;
        int maxSearch = Ui.dp(context, 520);
        int available = context.getResources().getDisplayMetrics().widthPixels
                - Ui.dp(context, 48);
        searchRow.addView(search, new LinearLayout.LayoutParams(
                Math.min(maxSearch, available), ViewGroup.LayoutParams.WRAP_CONTENT));
        View searchSpacer = new View(context);
        searchRow.addView(searchSpacer, new LinearLayout.LayoutParams(0, 1, 1f));
        root.addView(searchRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout filterRow = Ui.row(context);
        filterRow.setPadding(0, Ui.dp(context, 8), 0, 0);
        chips = new TextView[4];
        chipChecked = new boolean[]{
                preferences.getBoolean("filter_system_apps", true),
                preferences.getBoolean("filter_games", true),
                preferences.getBoolean("filter_modules", true),
                preferences.getBoolean("filter_denylist", false)
        };
        String[] chipLabels = {
                context.getString(R.string.menu_show_system_apps),
                context.getString(R.string.menu_show_games),
                context.getString(R.string.menu_show_modules),
                context.getString(R.string.menu_show_denylist)
        };
        for (int i = 0; i < chips.length; i++) {
            final int index = i;
            chips[i] = Ui.chip(context, chipLabels[i], chipChecked[i]);
            chips[i].setOnClickListener(v -> {
                chipChecked[index] = !chipChecked[index];
                preferences.edit().putBoolean(filterKey(index), chipChecked[index]).apply();
                updateChips();
                loadApps(false);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) params.leftMargin = Ui.dp(context, 8);
            filterRow.addView(chips[i], params);
        }
        root.addView(filterRow);

        appSummary = Ui.text(context, "", 12, Ui.MUTED);
        appSummary.setPadding(Ui.dp(context, 2), Ui.dp(context, 10), 0, Ui.dp(context, 6));
        root.addView(appSummary);

        FrameLayout appArea = new FrameLayout(context);
        appRecycler = new RecyclerView(context);
        appRecycler.setClipToPadding(false);
        appRecycler.setPadding(0, 0, 0, Ui.dp(context, 16));
        appRecycler.setLayoutManager(new LinearLayoutManager(context));
        appAdapter = new AppAdapter();
        appRecycler.setAdapter(appAdapter);
        appArea.addView(appRecycler, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        appEmpty = Ui.text(context, R.string.loading, 14, Ui.MUTED);
        appEmpty.setGravity(Gravity.CENTER);
        appArea.addView(appEmpty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(appArea, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private LinearLayout.LayoutParams leftMargin(int dp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = Ui.dp(context, dp);
        return params;
    }

    private String filterKey(int index) {
        switch (index) {
            case 0:
                return "filter_system_apps";
            case 1:
                return "filter_games";
            case 2:
                return "filter_modules";
            default:
                return "filter_denylist";
        }
    }

    private void updateChips() {
        if (chips == null) return;
        String[] labels = {
                context.getString(R.string.menu_show_system_apps),
                context.getString(R.string.menu_show_games),
                context.getString(R.string.menu_show_modules),
                context.getString(R.string.menu_show_denylist)
        };
        for (int i = 0; i < chips.length; i++) {
            chips[i].setText(labels[i]);
            chips[i].setTextColor(chipChecked[i] ? Ui.ACCENT : Ui.MUTED);
            chips[i].setTypeface(Typeface.DEFAULT, chipChecked[i] ? Typeface.BOLD : Typeface.NORMAL);
            chips[i].setBackground(chipChecked[i]
                    ? Ui.rounded(0x263DDC97, Ui.dp(context, 9), Ui.dp(context, 1), 0x553DDC97)
                    : Ui.rounded(Ui.BUTTON_BG, Ui.dp(context, 9), Ui.dp(context, 1), Ui.BORDER));
        }
    }

    private void updateEnableStatus() {
        if (enableStatus == null || current == null) return;
        boolean enabled = moduleUtil.isModuleEnabled(current.packageName);
        enableStatus.setText(enabled ? R.string.enabled : R.string.not_enabled);
        enableStatus.setTextColor(enabled ? Ui.ACCENT : Ui.MUTED);
    }

    private void applyRecommended() {
        if (current == null) return;
        if (recommendedPackages.isEmpty()) {
            Dialogs.toast(context, R.string.no_scope_selected_has_recommended);
            return;
        }
        Set<ScopeApp> next = new HashSet<>(checkedApps);
        next.removeIf(app -> app.userId == current.userId);
        for (String pkg : recommendedPackages) {
            next.add(new ScopeApp(pkg, current.userId));
        }
        if (!ConfigManager.setModuleScope(current.packageName, current.legacy, next)) {
            Dialogs.toast(context, R.string.failed_to_save_scope_list);
            return;
        }
        checkedApps.clear();
        checkedApps.addAll(next);
        refreshScopeState();
    }

    private void loadApps(boolean force) {
        if (current == null) return;
        final int generation = ++loadGeneration;
        final ModuleUtil.InstalledModule module = current;
        appsLoaded = false;
        appEmpty.setText(R.string.loading);
        appEmpty.setVisibility(View.VISIBLE);
        App.getExecutorService().execute(() -> {
            List<PackageInfo> packages = AppHelper.getAppList(force);
            List<String> deny = AppHelper.getDenyList(force);
            Set<ScopeApp> checked = new HashSet<>(ConfigManager.getModuleScope(module.packageName));
            List<String> recommended = new ArrayList<>();
            List<String> scopeList = module.getScopeList();
            if (scopeList != null) recommended.addAll(scopeList);

            Set<ScopeApp> installed = new HashSet<>();
            List<AppRow> rows = new ArrayList<>();
            boolean emptyChecked = checked.isEmpty();
            for (PackageInfo info : packages) {
                int userId = info.applicationInfo.uid / App.PER_USER_RANGE;
                if (info.packageName.equals(module.packageName)
                        || info.packageName.equals(BuildConfig.APPLICATION_ID)
                        || (info.packageName.equals("system") && userId != 0)
                        || userId != module.userId) {
                    continue;
                }
                ScopeApp app = new ScopeApp(info.packageName, userId);
                installed.add(app);
                boolean isRecommended = recommended.contains(info.packageName);
                if (isRecommended && emptyChecked) checked.add(app);
                if (!isRecommended && shouldHide(info, app, checked, deny)) continue;
                AppRow row = new AppRow();
                row.info = info;
                row.scope = app;
                row.recommended = isRecommended;
                row.denied = deny.contains(info.packageName);
                row.label = info.packageName.equals("system")
                        ? context.getString(R.string.android_framework)
                        : AppHelper.getAppLabel(info, pm);
                rows.add(row);
            }
            checked.retainAll(installed);
            Set<ScopeApp> finalChecked = checked;
            rows.sort((a, b) -> {
                boolean ca = finalChecked.contains(a.scope);
                boolean cb = finalChecked.contains(b.scope);
                if (ca != cb) return ca ? -1 : 1;
                if (a.recommended != b.recommended) return a.recommended ? -1 : 1;
                return String.valueOf(a.label).compareToIgnoreCase(String.valueOf(b.label));
            });

            App.getMainHandler().post(() -> {
                if (generation != loadGeneration || current != module) return;
                checkedApps.clear();
                checkedApps.addAll(finalChecked);
                appsLoaded = true;
                denyList = deny;
                recommendedPackages = recommended;
                appRows.clear();
                appRows.addAll(rows);
                applyAppFilter();
            });
        });
    }

    private boolean shouldHide(PackageInfo info, ScopeApp app, Set<ScopeApp> checked, List<String> deny) {
        if (info.packageName.equals("system")) return false;
        if (checked.contains(app)) return false;
        if (preferences.getBoolean("filter_denylist", false)
                && deny.contains(info.packageName)) return true;
        if (preferences.getBoolean("filter_modules", true)
                && moduleUtil.getModule(info.packageName,
                info.applicationInfo.uid / App.PER_USER_RANGE) != null) return true;
        if (preferences.getBoolean("filter_games", true)) {
            if (info.applicationInfo.category == ApplicationInfo.CATEGORY_GAME) return true;
            //noinspection deprecation
            if ((info.applicationInfo.flags & ApplicationInfo.FLAG_IS_GAME) != 0) return true;
        }
        return preferences.getBoolean("filter_system_apps", true)
                && (info.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
    }

    @SuppressLint("NotifyDataSetChanged")
    private void applyAppFilter() {
        if (appAdapter == null) return;
        shownApps.clear();
        for (AppRow row : appRows) {
            if (appQuery.isEmpty()
                    || String.valueOf(row.label).toLowerCase(Locale.getDefault()).contains(appQuery)
                    || row.info.packageName.toLowerCase(Locale.getDefault()).contains(appQuery)) {
                shownApps.add(row);
            }
        }
        appAdapter.notifyDataSetChanged();
        if (appEmpty == null) return;
        if (appRows.isEmpty()) {
            appEmpty.setText(appQuery.isEmpty() ? R.string.list_empty : R.string.no_matches);
            appEmpty.setVisibility(View.VISIBLE);
        } else if (shownApps.isEmpty()) {
            appEmpty.setText(R.string.no_matches);
            appEmpty.setVisibility(View.VISIBLE);
        } else {
            appEmpty.setVisibility(View.GONE);
        }
        if (appSummary != null) {
            appSummary.setText(context.getString(R.string.scope_selected_count, checkedApps.size()));
        }
    }

    private void refreshScopeState() {
        appAdapter.notifyDataSetChanged();
        if (appSummary != null) {
            appSummary.setText(context.getString(R.string.scope_selected_count, checkedApps.size()));
        }
        updateEnableStatus();
        host.invalidateTopbar(this);
    }

    private void toggleScope(AppRow row, boolean checked) {
        if (current == null) return;
        Set<ScopeApp> next = new HashSet<>(checkedApps);
        if (checked) next.add(row.scope);
        else next.remove(row.scope);
        if (!ConfigManager.setModuleScope(current.packageName, current.legacy, next)) {
            Dialogs.toast(context, R.string.failed_to_save_scope_list);
            appAdapter.notifyDataSetChanged();
            return;
        }
        checkedApps.clear();
        checkedApps.addAll(next);
        if (checked && row.denied) {
            Dialogs.toast(context, context.getString(R.string.deny_list, row.label));
        }
        if (checked && row.info.packageName.equals("system")) {
            host.showRebootRequired();
        }
        refreshScopeState();
    }

    private void showModuleMenu(ModuleUtil.InstalledModule module) {
        List<String> items = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        Intent settingsIntent = AppHelper.getSettingsIntent(module.packageName, module.userId);
        if (settingsIntent != null) {
            items.add(context.getString(R.string.module_settings));
            actions.add(() -> ConfigManager.startActivityAsUserWithFeature(settingsIntent, module.userId));
        }
        items.add(context.getString(R.string.module_app_info));
        actions.add(() -> ConfigManager.startActivityAsUserWithFeature(
                new Intent(ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", module.packageName, null)), module.userId));
        items.add(context.getString(R.string.compile_speed));
        actions.add(() -> optimize(module.pkg.applicationInfo, module.getAppName().toString()));
        items.add(context.getString(R.string.module_uninstall));
        actions.add(() -> confirmUninstall(module));
        Dialogs.list(context, module.getAppName(), items, index -> actions.get(index).run());
    }

    private void confirmUninstall(ModuleUtil.InstalledModule module) {
        Dialogs.show(context, module.getAppName(),
                context.getString(R.string.module_uninstall_message),
                context.getString(R.string.module_uninstall), () -> {
                    App.getExecutorService().execute(() -> {
                        boolean ok = ConfigManager.uninstallPackage(module.packageName, module.userId);
                        App.getMainHandler().post(() -> {
                            Dialogs.toast(context, context.getString(ok
                                    ? R.string.module_uninstalled
                                    : R.string.module_uninstall_failed, module.getAppName()));
                            if (ok) moduleUtil.reloadSingleModule(module.packageName, module.userId);
                            refreshList();
                        });
                    });
                },
                context.getString(android.R.string.cancel), null);
    }

    private void showAppMenu(AppRow row) {
        final int userId = row.info.applicationInfo.uid / App.PER_USER_RANGE;
        List<String> items = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        Intent launch = AppHelper.getLaunchIntentForPackage(row.info.packageName, userId);
        if (launch != null) {
            items.add(context.getString(R.string.app_launch));
            actions.add(() -> ConfigManager.startActivityAsUserWithFeature(launch, userId));
        }
        items.add(context.getString(R.string.module_app_info));
        actions.add(() -> ConfigManager.startActivityAsUserWithFeature(
                new Intent(ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", row.info.packageName, null)), userId));
        items.add(context.getString(R.string.force_stop));
        actions.add(() -> {
            if (row.info.packageName.equals("system")) {
                host.showRebootRequired();
            } else {
                Dialogs.show(context, context.getString(R.string.force_stop_dlg_title),
                        context.getString(R.string.force_stop_dlg_text),
                        context.getString(R.string.force_stop), () ->
                                ConfigManager.forceStopPackage(row.info.packageName, userId),
                        context.getString(android.R.string.cancel), null);
            }
        });
        items.add(context.getString(R.string.compile_speed));
        actions.add(() -> optimize(row.info.applicationInfo, String.valueOf(row.label)));
        Dialogs.list(context, row.label, items, index -> actions.get(index).run());
    }

    private void optimize(ApplicationInfo info, String label) {
        Dialog progress = Dialogs.progress(context, context.getString(R.string.compile_speed),
                context.getString(R.string.compile_speed_msg));
        App.getExecutorService().execute(() -> {
            boolean ok = ConfigManager.clearApplicationProfileData(info.packageName)
                    && ConfigManager.performDexOptMode(info.packageName);
            App.getMainHandler().post(() -> {
                progress.dismiss();
                Dialogs.toast(context, context.getString(ok
                        ? R.string.compile_done : R.string.compile_failed));
            });
        });
    }

    private class ModuleAdapter extends RecyclerView.Adapter<ModuleHolder> {
        private final List<ModuleUtil.InstalledModule> items = new ArrayList<>();

        @SuppressLint("NotifyDataSetChanged")
        void submit(List<ModuleUtil.InstalledModule> modules) {
            items.clear();
            items.addAll(modules);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ModuleHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(context, 12), Ui.dp(context, 10),
                    Ui.dp(context, 12), Ui.dp(context, 10));
            row.setBackground(Ui.selectable(Ui.CARD_BG, Ui.dp(context, 12)));
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = Ui.dp(context, 6);
            row.setLayoutParams(params);

            ImageView icon = new ImageView(context);
            row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(context, 48), Ui.dp(context, 48)));
            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 10), 0);
            TextView name = Ui.text(context, "", 16, Ui.TEXT, true);
            texts.addView(name);
            TextView description = Ui.text(context, "", 12, Ui.MUTED);
            description.setMaxLines(2);
            description.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(description);
            TextView warning = Ui.text(context, "", 11.5f, Ui.DANGER);
            warning.setVisibility(View.GONE);
            texts.addView(warning);
            TextView version = Ui.text(context, "", 11.5f, Ui.MUTED);
            texts.addView(version);
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ToggleView toggle = new ToggleView(context);
            row.addView(toggle, new LinearLayout.LayoutParams(Ui.dp(context, 56), Ui.dp(context, 32)));
            ModuleHolder holder = new ModuleHolder(row, icon, name, description, warning, version, toggle);
            row.setOnClickListener(v -> {
                if (holder.module != null) openDetail(holder.module);
            });
            row.setOnLongClickListener(v -> {
                if (holder.module != null) showModuleMenu(holder.module);
                return true;
            });
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull ModuleHolder holder, int position) {
            ModuleUtil.InstalledModule module = items.get(position);
            holder.module = module;
            holder.name.setText(module.getAppName());
            String description = module.getDescription();
            holder.description.setText(description.isEmpty()
                    ? context.getString(R.string.module_empty_description) : description);
            String warning = warningFor(module);
            holder.warning.setText(warning);
            holder.warning.setVisibility(warning == null ? View.GONE : View.VISIBLE);
            holder.version.setText(context.getString(R.string.app_version, module.versionName));
            IconLoader.load(holder.icon, "module:" + module.packageName + ":" + module.userId,
                    () -> module.app.loadIcon(pm));
            boolean enabled = moduleUtil.isModuleEnabled(module.packageName);
            holder.toggle.setOnCheckedChangeListener(null);
            holder.toggle.setChecked(enabled);
            holder.itemView.setAlpha(enabled ? 1f : 0.55f);
            holder.toggle.setOnCheckedChangeListener(checked -> {
                if (!moduleUtil.setModuleEnabled(module.packageName, checked)) {
                    holder.toggle.setChecked(!checked);
                    Dialogs.toast(context, context.getString(R.string.failed_to_save_scope_list));
                    return;
                }
                holder.itemView.setAlpha(checked ? 1f : 0.55f);
                refreshList();
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private String warningFor(ModuleUtil.InstalledModule module) {
        if (module.minVersion == 0) return context.getString(R.string.no_min_version_specified);
        if (xposedApiVersion > 0 && module.minVersion > xposedApiVersion)
            return context.getString(R.string.warning_xposed_min_version, module.minVersion);
        if (module.targetVersion > xposedApiVersion)
            return context.getString(R.string.warning_target_version_higher, module.targetVersion);
        if (module.minVersion < ModuleUtil.MIN_MODULE_VERSION)
            return context.getString(R.string.warning_min_version_too_low,
                    module.minVersion, ModuleUtil.MIN_MODULE_VERSION);
        if (module.isInstalledOnExternalStorage())
            return context.getString(R.string.warning_installed_on_external_storage);
        return null;
    }

    private class AppAdapter extends RecyclerView.Adapter<AppHolder> {
        @NonNull
        @Override
        public AppHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(context, 12), Ui.dp(context, 8),
                    Ui.dp(context, 12), Ui.dp(context, 8));
            row.setBackground(Ui.selectable(Ui.CARD_BG, Ui.dp(context, 10)));
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = Ui.dp(context, 4);
            row.setLayoutParams(params);
            ImageView icon = new ImageView(context);
            row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(context, 40), Ui.dp(context, 40)));
            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 8), 0);
            TextView name = Ui.text(context, "", 15, Ui.TEXT);
            texts.addView(name);
            TextView pkg = Ui.text(context, "", 11.5f, Ui.MUTED);
            pkg.setSingleLine(true);
            pkg.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(pkg);
            TextView hint = Ui.text(context, "", 11.5f, Ui.ACCENT);
            hint.setVisibility(View.GONE);
            texts.addView(hint);
            row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            CheckBox check = new CheckBox(context);
            check.setButtonTintList(ColorStateList.valueOf(Ui.ACCENT));
            check.setClickable(false);
            row.addView(check, new LinearLayout.LayoutParams(Ui.dp(context, 40), Ui.dp(context, 40)));
            AppHolder holder = new AppHolder(row, icon, name, pkg, hint, check);
            row.setOnClickListener(v -> {
                if (holder.row != null && current != null
                        && moduleUtil.isModuleEnabled(current.packageName)) {
                    holder.check.setChecked(!holder.check.isChecked());
                }
            });
            row.setOnLongClickListener(v -> {
                if (holder.row != null) showAppMenu(holder.row);
                return true;
            });
            check.setOnCheckedChangeListener((button, checked) -> {
                if (holder.binding || holder.row == null) return;
                toggleScope(holder.row, checked);
            });
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull AppHolder holder, int position) {
            if (current == null || position >= shownApps.size()) return;
            AppRow row = shownApps.get(position);
            holder.binding = true;
            holder.row = row;
            holder.name.setText(row.label);
            holder.pkg.setText(row.info.packageName);
            boolean denied = denyList.contains(row.info.packageName) || row.denied;
            holder.itemView.setAlpha(row.denied ? 0.5f : 1f);
            if (row.recommended || denied) {
                holder.hint.setVisibility(View.VISIBLE);
                holder.hint.setTextColor(denied ? Ui.DANGER : Ui.ACCENT);
                holder.hint.setText(denied
                        ? context.getString(R.string.deny_list, row.label)
                        : context.getString(R.string.requested_by_module));
            } else {
                holder.hint.setVisibility(View.GONE);
            }
            IconLoader.load(holder.icon, "app:" + row.info.packageName + ":" + row.scope.userId,
                    () -> row.info.applicationInfo.loadIcon(pm));
            holder.check.setEnabled(moduleUtil.isModuleEnabled(current.packageName));
            holder.check.setChecked(checkedApps.contains(row.scope));
            holder.check.setOnCheckedChangeListener((button, checked) -> {
                if (holder.binding) return;
                toggleScope(row, checked);
            });
            holder.binding = false;
        }

        @Override
        public int getItemCount() {
            return shownApps.size();
        }
    }

    private static class ModuleHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;
        final TextView description;
        final TextView warning;
        final TextView version;
        final ToggleView toggle;
        ModuleUtil.InstalledModule module;

        ModuleHolder(View itemView, ImageView icon, TextView name, TextView description,
                     TextView warning, TextView version, ToggleView toggle) {
            super(itemView);
            this.icon = icon;
            this.name = name;
            this.description = description;
            this.warning = warning;
            this.version = version;
            this.toggle = toggle;
        }
    }

    private static class AppHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;
        final TextView pkg;
        final TextView hint;
        final CheckBox check;
        AppRow row;
        boolean binding;

        AppHolder(View itemView, ImageView icon, TextView name, TextView pkg, TextView hint, CheckBox check) {
            super(itemView);
            this.icon = icon;
            this.name = name;
            this.pkg = pkg;
            this.hint = hint;
            this.check = check;
        }
    }

    private static class AppRow {
        PackageInfo info;
        ScopeApp scope;
        CharSequence label;
        boolean recommended;
        boolean denied;
    }

    private abstract static class SimpleWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }
    }
}
