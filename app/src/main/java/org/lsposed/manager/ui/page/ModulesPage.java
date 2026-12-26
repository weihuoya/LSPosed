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
import android.widget.ScrollView;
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
    private TextView listInstalled;
    private TextView listEnabledStat;
    private TextView listInstalledStat;
    private final RecyclerView listRecycler;
    private final ModuleAdapter moduleAdapter;

    private View detailView;
    private View detailBack;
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
        root.setOrientation(host.isWide() ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(context, 24), Ui.dp(context, 16),
                Ui.dp(context, 24), 0);

        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);

        LinearLayout toolbar = Ui.row(context);
        EditText search = new EditText(context);
        search.setTag("search");
        styleSearch(search, context.getString(R.string.search_modules));
        int maxSearch = Ui.dp(context, 480);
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
        left.addView(toolbar);

        LinearLayout listHeader = Ui.row(context);
        listHeader.setPadding(Ui.dp(context, 2), Ui.dp(context, 14), 0, Ui.dp(context, 6));
        listHeader.addView(Ui.section(context, context.getString(R.string.installed_modules)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        listInstalled = Ui.text(context, "", 12, Ui.MUTED);
        listInstalled.setGravity(Gravity.CENTER_VERTICAL);
        listHeader.addView(listInstalled);
        left.addView(listHeader);

        FrameLayout area = new FrameLayout(context);
        RecyclerView list = new RecyclerView(context);
        list.setTag("list");
        list.setFocusable(false);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(context, 16));
        area.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView empty = Ui.text(context, "", 14, Ui.MUTED);
        empty.setTag("empty");
        empty.setGravity(Gravity.CENTER);
        area.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        left.addView(area, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        if (host.isWide()) {
            root.addView(left, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

            LinearLayout right = new LinearLayout(context);
            right.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(
                    Ui.dp(context, 320), ViewGroup.LayoutParams.MATCH_PARENT);
            rightParams.leftMargin = Ui.dp(context, 20);

            LinearLayout statusCard = Ui.card(context);
            statusCard.addView(Ui.section(context, context.getString(R.string.modules_status)));
            listInstalledStat = Ui.infoRow(context, statusCard,
                    context.getString(R.string.stat_installed), "0");
            listEnabledStat = Ui.infoRow(context, statusCard,
                    context.getString(R.string.stat_enabled), "0");
            right.addView(statusCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout hintCard = Ui.card(context);
            LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hintParams.topMargin = Ui.dp(context, 12);
            TextView hint = Ui.text(context, context.getString(R.string.modules_hint), 12, Ui.MUTED);
            hint.setLineSpacing(Ui.dp(context, 3), 1f);
            hintCard.addView(hint);
            right.addView(hintCard, hintParams);
            View rightSpacer = new View(context);
            right.addView(rightSpacer, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            root.addView(right, rightParams);
        } else {
            root.addView(left, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }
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

    public boolean isShowingDetail() {
        return showingDetail;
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
        if (listInstalled != null) {
            listInstalled.setText(context.getString(R.string.modules_installed_count, allModules.size()));
        }
        if (listInstalledStat != null) {
            listInstalledStat.setText(String.valueOf(allModules.size()));
        }
        if (listEnabledStat != null) {
            int enabledCount = 0;
            for (ModuleUtil.InstalledModule module : allModules) {
                if (moduleUtil.isModuleEnabled(module.packageName)) enabledCount++;
            }
            listEnabledStat.setText(String.valueOf(enabledCount));
        }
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
        if (!Ui.hasTouchscreen(context) && detailBack != null) {
            detailBack.post(() -> {
                if (showingDetail && detailBack != null) detailBack.requestFocus();
            });
        }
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
        detailBack = null;
        listView.setVisibility(View.VISIBLE);
        refreshList();
        host.invalidateTopbar(this);
        if (!Ui.hasTouchscreen(context)) {
            listRecycler.post(() -> {
                if (showingDetail) return;
                View target = listRecycler.getChildCount() > 0
                        ? listRecycler.getChildAt(0) : Ui.firstFocusable(listView);
                if (target != null) target.requestFocus();
            });
        }
    }

    private View buildDetailView() {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(host.isWide() ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(context, 24), Ui.dp(context, 12),
                Ui.dp(context, 24), Ui.dp(context, 16));

        LinearLayout left = new LinearLayout(context);
        left.setOrientation(LinearLayout.VERTICAL);

        TextView back = Ui.text(context, "\u2039 " + context.getString(R.string.back_to_modules),
                14, Ui.ACCENT, true);
        back.setPadding(Ui.dp(context, 4), Ui.dp(context, 2), Ui.dp(context, 4), Ui.dp(context, 10));
        back.setOnClickListener(v -> onBack());
        Ui.focusable(back, Ui.dp(context, 8));
        detailBack = back;
        left.addView(back);

        LinearLayout moduleCard = Ui.card(context);
        LinearLayout head = Ui.row(context);
        ImageView icon = new ImageView(context);
        head.addView(icon, new LinearLayout.LayoutParams(Ui.dp(context, 52), Ui.dp(context, 52)));
        IconLoader.load(icon, "module:" + current.packageName + ":" + current.userId,
                () -> current.app.loadIcon(pm));
        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(Ui.dp(context, 12), 0, 0, 0);
        titles.addView(Ui.text(context, current.getAppName(), 18, Ui.TEXT, true));
        TextView pkg = Ui.text(context, current.packageName, 11.5f, Ui.MUTED);
        pkg.setSingleLine(true);
        pkg.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(pkg);
        titles.addView(Ui.text(context, context.getString(R.string.app_version, current.versionName),
                11.5f, Ui.MUTED));
        head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        moduleCard.addView(head);

        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, 1));
        dividerParams.topMargin = Ui.dp(context, 14);
        moduleCard.addView(Ui.divider(context), dividerParams);

        LinearLayout enableRow = Ui.row(context);
        LinearLayout.LayoutParams enableParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        enableParams.topMargin = Ui.dp(context, 12);
        LinearLayout enableTexts = new LinearLayout(context);
        enableTexts.setOrientation(LinearLayout.VERTICAL);
        enableTexts.addView(Ui.text(context, context.getString(R.string.enable_module), 14, Ui.TEXT, true));
        enableStatus = Ui.text(context, "", 12, Ui.MUTED);
        enableTexts.addView(enableStatus);
        enableRow.addView(enableTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        enableToggle = new ToggleView(context);
        enableToggle.setChecked(moduleUtil.isModuleEnabled(current.packageName));
        enableToggle.setOnCheckedChangeListener(checked -> {
            boolean hasCurrentScope = checkedApps.stream()
                    .anyMatch(app -> app.userId == current.userId);
            if (checked && (!appsLoaded || !hasCurrentScope)) {
                enableToggle.setChecked(false);
                Dialogs.toast(context, context.getString(R.string.no_scope_selected));
                return;
            }
            boolean ok = moduleUtil.setModuleEnabled(current.packageName, checked);
            if (!ok) {
                enableToggle.setChecked(!checked);
                Dialogs.toast(context, context.getString(R.string.failed_to_save_scope_list));
                return;
            }
            if (checked && !ConfigManager.setModuleScope(current.packageName, current.legacy, checkedApps)) {
                moduleUtil.setModuleEnabled(current.packageName, false);
                enableToggle.setChecked(false);
                Dialogs.toast(context, context.getString(R.string.failed_to_save_scope_list));
                updateEnableStatus();
                return;
            }
            updateEnableStatus();
            if (appAdapter != null) appAdapter.notifyDataSetChanged();
            refreshList();
        });
        enableRow.addView(enableToggle, new LinearLayout.LayoutParams(
                Ui.dp(context, 56), Ui.dp(context, 32)));
        enableRow.setOnClickListener(v -> enableToggle.performClick());
        Ui.focusable(enableRow, Ui.dp(context, 10));
        moduleCard.addView(enableRow, enableParams);
        updateEnableStatus();
        left.addView(moduleCard, matchWrap());

        LinearLayout actionsCard = Ui.card(context);
        LinearLayout.LayoutParams actionsParams = matchWrap();
        actionsParams.topMargin = Ui.dp(context, 12);
        actionsCard.addView(Ui.section(context, context.getString(R.string.actions)));
        addActionRow(actionsCard, context.getString(R.string.use_recommended), this::applyRecommended);
        Intent settingsIntent = AppHelper.getSettingsIntent(current.packageName, current.userId);
        if (settingsIntent != null) {
            addActionRow(actionsCard, context.getString(R.string.module_settings), () ->
                    ConfigManager.startActivityAsUserWithFeature(settingsIntent, current.userId));
        }
        addActionRow(actionsCard, context.getString(R.string.menu_backup),
                () -> host.pickBackup(current.packageName));
        addActionRow(actionsCard, context.getString(R.string.menu_restore),
                () -> host.pickRestore(current.packageName));
        left.addView(actionsCard, actionsParams);

        LinearLayout tip = Ui.card(context);
        tip.setBackground(Ui.rounded(Ui.PANEL_BG, Ui.dp(context, 14), Ui.dp(context, 1), Ui.BORDER));
        LinearLayout.LayoutParams tipParams = matchWrap();
        tipParams.topMargin = Ui.dp(context, 12);
        TextView tipText = Ui.text(context, context.getString(R.string.scope_tip), 12, Ui.MUTED);
        tipText.setLineSpacing(Ui.dp(context, 3), 1f);
        tip.addView(tipText);
        left.addView(tip, tipParams);

        ScrollView leftScroll = new ScrollView(context);
        leftScroll.setFillViewport(false);
        leftScroll.setFocusable(false);
        leftScroll.setVerticalScrollBarEnabled(false);
        leftScroll.setBackgroundColor(Ui.WINDOW_BG);
        leftScroll.addView(left, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (host.isWide()) {
            root.addView(leftScroll, new LinearLayout.LayoutParams(
                    Ui.dp(context, 330), ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            root.addView(leftScroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        LinearLayout scopeCard = Ui.card(context);
        LinearLayout scopeHeader = Ui.row(context);
        scopeHeader.addView(Ui.section(context, context.getString(R.string.scope_title)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        appSummary = Ui.text(context, "", 12, Ui.MUTED);
        appSummary.setGravity(Gravity.CENTER_VERTICAL);
        scopeHeader.addView(appSummary);
        scopeCard.addView(scopeHeader);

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
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchParams.topMargin = Ui.dp(context, 4);
        scopeCard.addView(search, searchParams);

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
        scopeCard.addView(filterRow);

        FrameLayout appArea = new FrameLayout(context);
        appRecycler = new RecyclerView(context);
        appRecycler.setFocusable(false);
        appRecycler.setClipToPadding(false);
        appRecycler.setPadding(0, Ui.dp(context, 8), 0, Ui.dp(context, 8));
        appRecycler.setLayoutManager(new LinearLayoutManager(context));
        appAdapter = new AppAdapter();
        appRecycler.setAdapter(appAdapter);
        appArea.addView(appRecycler, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        appEmpty = Ui.text(context, R.string.loading, 14, Ui.MUTED);
        appEmpty.setGravity(Gravity.CENTER);
        appArea.addView(appEmpty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        scopeCard.addView(appArea, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        if (host.isWide()) {
            LinearLayout.LayoutParams scopeParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            scopeParams.leftMargin = Ui.dp(context, 20);
            root.addView(scopeCard, scopeParams);
        } else {
            LinearLayout.LayoutParams scopeParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            scopeParams.topMargin = Ui.dp(context, 12);
            root.addView(scopeCard, scopeParams);
        }
        return root;
    }

    private void addActionRow(LinearLayout card, String label, Runnable action) {
        LinearLayout row = Ui.row(context);
        row.setPadding(Ui.dp(context, 14), Ui.dp(context, 11),
                Ui.dp(context, 14), Ui.dp(context, 11));
        row.setBackground(Ui.selectable(Ui.BUTTON_BG, Ui.dp(context, 10)));
        row.addView(Ui.text(context, label, 14, Ui.TEXT),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(Ui.text(context, "\u203a", 20, Ui.MUTED));
        row.setOnClickListener(v -> action.run());
        Ui.focusable(row, Ui.dp(context, 10));
        LinearLayout.LayoutParams params = matchWrap();
        params.bottomMargin = Ui.dp(context, 8);
        card.addView(row, params);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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
            Ui.focusable(chips[i], Ui.dp(context, 9),
                    chipChecked[i] ? Ui.FOCUS_LIGHT : Ui.ACCENT);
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
            if (module.staticScope) {
                checked.removeIf(app -> scopeList == null || !scopeList.contains(app.packageName));
            }

            List<AppRow> rows = new ArrayList<>();
            boolean emptyChecked = checked.stream().noneMatch(app -> app.userId == module.userId);
            for (PackageInfo info : packages) {
                int userId = info.applicationInfo.uid / App.PER_USER_RANGE;
                if (info.packageName.equals(module.packageName)
                        || info.packageName.equals(BuildConfig.APPLICATION_ID)
                        || (info.packageName.equals("system") && userId != 0)) {
                    continue;
                }
                ScopeApp app = new ScopeApp(info.packageName, userId);
                if (userId != module.userId) continue;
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

    private boolean isStaticScopePackage(ModuleUtil.InstalledModule module, String packageName) {
        if (module == null || !module.staticScope) return true;
        List<String> scopeList = module.getScopeList();
        return scopeList != null && scopeList.contains(packageName);
    }

    private void toggleScope(AppRow row, boolean checked) {
        if (current == null) return;
        if (!isStaticScopePackage(current, row.info.packageName)) {
            if (appAdapter != null) appAdapter.notifyDataSetChanged();
            return;
        }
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
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(Ui.dp(context, 16), Ui.dp(context, 16),
                    Ui.dp(context, 16), Ui.dp(context, 14));
            card.setBackground(Ui.selectable(Ui.CARD_BG, Ui.dp(context, 14),
                    Ui.dp(context, 1), Ui.BORDER));
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.setMargins(Ui.dp(context, 6), 0, Ui.dp(context, 6), Ui.dp(context, 12));
            card.setLayoutParams(params);
            Ui.focusable(card, Ui.dp(context, 14));

            LinearLayout top = Ui.row(context);
            ImageView icon = new ImageView(context);
            top.addView(icon, new LinearLayout.LayoutParams(Ui.dp(context, 52), Ui.dp(context, 52)));
            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 10), 0);
            TextView name = Ui.text(context, "", 17, Ui.TEXT, true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(name);
            TextView version = Ui.text(context, "", 11.5f, Ui.MUTED);
            texts.addView(version);
            top.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ToggleView toggle = new ToggleView(context);
            top.addView(toggle, new LinearLayout.LayoutParams(Ui.dp(context, 56), Ui.dp(context, 32)));
            card.addView(top, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView description = Ui.text(context, "", 12.5f, Ui.MUTED);
            description.setMaxLines(2);
            description.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            descriptionParams.topMargin = Ui.dp(context, 12);
            card.addView(description, descriptionParams);

            LinearLayout bottom = Ui.row(context);
            LinearLayout.LayoutParams bottomParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bottomParams.topMargin = Ui.dp(context, 10);
            TextView status = Ui.text(context, "", 11.5f, Ui.ACCENT, true);
            bottom.addView(status);
            TextView warning = Ui.text(context, "", 11.5f, Ui.DANGER);
            warning.setGravity(Gravity.END);
            warning.setVisibility(View.GONE);
            bottom.addView(warning, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(bottom, bottomParams);

            ModuleHolder holder = new ModuleHolder(card, icon, name, description, warning, version, toggle, status);
            card.setOnClickListener(v -> {
                if (holder.module != null) openDetail(holder.module);
            });
            card.setOnLongClickListener(v -> {
                if (holder.module != null) showModuleMenu(holder.module);
                return true;
            });
            Ui.longPressKey(card, () -> {
                if (holder.module != null) showModuleMenu(holder.module);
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
            holder.status.setText(enabled ? R.string.enabled : R.string.not_enabled);
            holder.status.setTextColor(enabled ? Ui.ACCENT : Ui.MUTED);
            holder.itemView.setBackground(Ui.selectable(Ui.CARD_BG, Ui.dp(context, 14),
                    Ui.dp(context, 1), enabled ? 0x553DDC97 : Ui.BORDER));
            holder.toggle.setOnCheckedChangeListener(null);
            holder.toggle.setChecked(enabled);
            holder.toggle.setOnCheckedChangeListener(checked -> {
                boolean hasScope = !checked || ConfigManager.getModuleScope(module.packageName).stream()
                        .anyMatch(app -> app.userId == module.userId);
                if (checked && !hasScope) {
                    holder.toggle.setChecked(false);
                    openDetail(module);
                    return;
                }
                if (!moduleUtil.setModuleEnabled(module.packageName, checked)) {
                    holder.toggle.setChecked(!checked);
                    Dialogs.toast(context, context.getString(R.string.failed_to_save_scope_list));
                    return;
                }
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
            row.setPadding(Ui.dp(context, 12), Ui.dp(context, 9),
                    Ui.dp(context, 12), Ui.dp(context, 9));
            row.setBackground(Ui.selectable(0xFF2A2C33, Ui.dp(context, 10),
                    Ui.dp(context, 1), Ui.BORDER));
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = Ui.dp(context, 4);
            row.setLayoutParams(params);
            Ui.focusable(row, Ui.dp(context, 10));
            ImageView icon = new ImageView(context);
            row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(context, 44), Ui.dp(context, 44)));
            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 8), 0);
            TextView name = Ui.text(context, "", 15.5f, Ui.TEXT, true);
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
            check.setFocusable(false);
            check.setFocusableInTouchMode(false);
            row.addView(check, new LinearLayout.LayoutParams(Ui.dp(context, 40), Ui.dp(context, 40)));
            AppHolder holder = new AppHolder(row, icon, name, pkg, hint, check);
            row.setOnClickListener(v -> {
                if (holder.row != null && current != null
                        && holder.check.isEnabled()
                        && moduleUtil.isModuleEnabled(current.packageName)) {
                    holder.check.setChecked(!holder.check.isChecked());
                }
            });
            row.setOnLongClickListener(v -> {
                if (holder.row != null) showAppMenu(holder.row);
                return true;
            });
            Ui.longPressKey(row, () -> {
                if (holder.row != null) showAppMenu(holder.row);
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
            boolean selected = checkedApps.contains(row.scope);
            holder.itemView.setBackground(Ui.selectable(
                    selected ? 0x1A3DDC97 : 0xFF2A2C33, Ui.dp(context, 10),
                    Ui.dp(context, 1), selected ? 0x553DDC97 : Ui.BORDER));
            holder.name.setText(row.label);
            holder.pkg.setText(row.info.packageName);
            boolean denied = denyList.contains(row.info.packageName) || row.denied;
            boolean scopeAllowed = isStaticScopePackage(current, row.info.packageName);
            holder.itemView.setAlpha(row.denied || !scopeAllowed ? 0.5f : 1f);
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
            holder.check.setEnabled(moduleUtil.isModuleEnabled(current.packageName) && scopeAllowed);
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
        final TextView status;
        ModuleUtil.InstalledModule module;

        ModuleHolder(View itemView, ImageView icon, TextView name, TextView description,
                     TextView warning, TextView version, ToggleView toggle, TextView status) {
            super(itemView);
            this.icon = icon;
            this.name = name;
            this.description = description;
            this.warning = warning;
            this.version = version;
            this.toggle = toggle;
            this.status = status;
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
