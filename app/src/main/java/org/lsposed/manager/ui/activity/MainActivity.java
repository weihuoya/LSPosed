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
 * Copyright (C) 2021 LSPosed Contributors
 */

package org.lsposed.manager.ui.activity;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.lsposed.manager.App;
import org.lsposed.manager.BuildConfig;
import org.lsposed.manager.ui.Dialogs;
import org.lsposed.manager.ui.Ui;
import org.lsposed.manager.R;
import org.lsposed.manager.ui.page.LogsPage;
import org.lsposed.manager.ui.page.ModulesPage;
import org.lsposed.manager.ui.page.OverviewPage;
import org.lsposed.manager.ui.page.Page;
import org.lsposed.manager.ui.page.SettingsPage;
import org.lsposed.manager.util.BackupUtils;
import org.lsposed.manager.util.ModuleUtil;
import org.lsposed.manager.util.ShortcutUtil;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQ_BACKUP = 0x51;
    private static final int REQ_RESTORE = 0x52;
    private static final int REQ_SAVE_LOG = 0x53;
    private static final String STATE_PAGE = "page";

    private TextView[] navItems;
    private final int[] navIcons = {
            R.drawable.ic_baseline_home_24,
            R.drawable.ic_baseline_extension_24,
            R.drawable.ic_baseline_assignment_24,
            R.drawable.ic_baseline_settings_24
    };
    private FrameLayout pageHost;
    private LinearLayout actionBar;
    private TextView pageTitle;
    private TextView pageSubtitle;
    private TextView statusPill;
    private Page[] pages;
    private int selected = -1;
    private boolean wide;
    private String pendingBackupPackage;
    private String pendingRestorePackage;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.AppTheme);
        super.onCreate(savedInstanceState);
        Window window = getWindow();
        window.setStatusBarColor(Ui.PANEL_BG);
        window.setNavigationBarColor(Ui.WINDOW_BG);
        wide = getResources().getDisplayMetrics().widthPixels
                >= Ui.dp(this, 900);
        setContentView(buildRoot());
        selectPage(savedInstanceState == null ? 0 : savedInstanceState.getInt(STATE_PAGE, 0));
        handleIntent(getIntent());
        if (!Ui.hasTouchscreen(this) && navItems != null && navItems.length > 0) {
            final int initial = selected >= 0 && selected < navItems.length ? selected : 0;
            navItems[initial].post(() -> {
                if (!isDetailShowing()) navItems[initial].requestFocus();
            });
        }
    }

    private boolean isDetailShowing() {
        return pages != null && selected >= 0 && selected < pages.length
                && pages[selected] instanceof ModulesPage modules && modules.isShowingDetail();
    }

    public boolean isWide() {
        return wide;
    }

    private View buildRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(Ui.WINDOW_BG);

        ScrollView sidebarScroll = new ScrollView(this);
        sidebarScroll.setFillViewport(true);
        sidebarScroll.setFocusable(false);
        sidebarScroll.setVerticalScrollBarEnabled(false);
        sidebarScroll.setBackgroundColor(Ui.PANEL_BG);
        root.addView(sidebarScroll, new LinearLayout.LayoutParams(
                Ui.dp(this, wide ? 212 : 168), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout sidebar = new LinearLayout(this);
        sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setPadding(Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 16));
        sidebar.setBackgroundColor(Ui.PANEL_BG);
        sidebarScroll.addView(sidebar, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_launcher);
        brand.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        LinearLayout brandTexts = new LinearLayout(this);
        brandTexts.setOrientation(LinearLayout.VERTICAL);
        brandTexts.setPadding(Ui.dp(this, 12), 0, 0, 0);
        TextView name = Ui.text(this, "LSPosed", 19, Ui.TEXT, true);
        brandTexts.addView(name);
        brandTexts.addView(Ui.text(this, "Manager", 11, Ui.MUTED));
        brand.addView(brandTexts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sidebar.addView(brand, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView device = Ui.text(this, getString(R.string.sidebar_device), 11, Ui.MUTED);
        device.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), 0, Ui.dp(this, 20));
        sidebar.addView(device);

        String[] labels = BuildConfig.LSPOSED_NO_LOGCAT
                ? new String[]{getString(R.string.overview), getString(R.string.Modules),
                getString(R.string.Settings)}
                : new String[]{getString(R.string.overview), getString(R.string.Modules),
                getString(R.string.Logs), getString(R.string.Settings)};
        navItems = new TextView[labels.length];
        for (int i = 0; i < navItems.length; i++) {
            final int index = i;
            TextView item = Ui.text(this, labels[i], 17, Ui.TEXT);
            item.setGravity(Gravity.CENTER);
            item.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
            item.setMinHeight(Ui.dp(this, 86));
            item.setBackground(Ui.selectable(0x00000000, Ui.dp(this, 12)));
            item.setCompoundDrawablePadding(Ui.dp(this, 8));
            item.setOnClickListener(v -> selectPage(index));
            Ui.focusable(item, Ui.dp(this, 12));
            navItems[i] = item;
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = Ui.dp(this, 6);
            sidebar.addView(item, params);
        }
        View spacer = new View(this);
        sidebar.addView(spacer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), 0, 0);
        footer.addView(Ui.text(this, getString(R.string.app_name) + " Manager", 11, Ui.MUTED));
        footer.addView(Ui.text(this, getString(R.string.sidebar_hint), 11, Ui.MUTED));
        sidebar.addView(footer);

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setBackgroundColor(Ui.WINDOW_BG);
        root.addView(main, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout topbar = new LinearLayout(this);
        topbar.setOrientation(LinearLayout.HORIZONTAL);
        topbar.setGravity(Gravity.CENTER_VERTICAL);
        topbar.setPadding(Ui.dp(this, 24), Ui.dp(this, 14), Ui.dp(this, 24), Ui.dp(this, 12));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        pageTitle = Ui.title(this, "");
        pageSubtitle = Ui.subtitle(this, "");
        pageSubtitle.setPadding(0, Ui.dp(this, 3), 0, 0);
        titles.addView(pageTitle);
        titles.addView(pageSubtitle);
        topbar.addView(titles, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actionBar = new LinearLayout(this);
        actionBar.setOrientation(LinearLayout.HORIZONTAL);
        actionBar.setGravity(Gravity.CENTER_VERTICAL);
        topbar.addView(actionBar);
        statusPill = Ui.pill(this, getString(R.string.loading), true);
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pillParams.leftMargin = Ui.dp(this, 12);
        topbar.addView(statusPill, pillParams);
        main.addView(topbar);

        View divider = Ui.divider(this);
        main.addView(divider);

        pageHost = new FrameLayout(this);
        pageHost.setBackgroundColor(Ui.WINDOW_BG);
        main.addView(pageHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private int settingsPageIndex() {
        return BuildConfig.LSPOSED_NO_LOGCAT ? 2 : 3;
    }

    private void selectPage(int index) {
        if (index < 0 || index >= navItems.length) index = 0;
        if (index == selected) {
            if (pages != null && pages[index] instanceof ModulesPage modules) {
                if (modules.onBack()) invalidateTopbar(modules);
            }
            return;
        }
        if (pages == null) pages = new Page[navItems.length];
        selected = index;
        updateNav();
        Page page = pages[index];
        if (page == null) {
            page = createPage(index);
            pages[index] = page;
        }
        pageHost.removeAllViews();
        pageHost.addView(page.getView(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        invalidateTopbar(page);
        page.onShow();
    }

    private Page createPage(int index) {
        switch (index) {
            case 1:
                return new ModulesPage(this);
            case 2:
                return BuildConfig.LSPOSED_NO_LOGCAT ? new SettingsPage(this) : new LogsPage(this);
            case 3:
                return new SettingsPage(this);
            default:
                return new OverviewPage(this);
        }
    }

    private void updateNav() {
        for (int i = 0; i < navItems.length; i++) {
            boolean active = i == selected;
            navItems[i].setTextColor(active ? Ui.ACCENT : Ui.TEXT);
            int iconRes = i == settingsPageIndex() ? R.drawable.ic_baseline_settings_24 : navIcons[i];
            Drawable icon = getDrawable(iconRes).mutate();
            icon.setColorFilter(active ? Ui.ACCENT : Ui.MUTED, PorterDuff.Mode.SRC_IN);
            navItems[i].setCompoundDrawablesWithIntrinsicBounds(null, icon, null, null);
            navItems[i].setBackground(active
                    ? Ui.rounded(0x263DDC97, Ui.dp(this, 12))
                    : Ui.selectable(0x00000000, Ui.dp(this, 12)));
        }
    }

    public void invalidateTopbar(Page page) {
        if (pages == null || selected < 0 || pages[selected] != page) return;
        pageTitle.setText(page.getTitle());
        pageSubtitle.setText(page.getSubtitle());
        actionBar.removeAllViews();
        List<View> actions = page.getActions();
        for (int i = 0; i < actions.size(); i++) {
            View action = actions.get(i);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) params.leftMargin = Ui.dp(this, 8);
            actionBar.addView(action, params);
        }
    }

    public void setStatus(CharSequence text, boolean healthy) {
        statusPill.setText(text);
        statusPill.setTextColor(healthy ? Ui.ACCENT : Ui.WARN);
        statusPill.setBackground(Ui.rounded(healthy ? 0x263DDC97 : 0x26FFC75A, Ui.dp(this, 20)));
    }

    public void showRebootRequired() {
        Dialogs.show(this, getString(R.string.reboot_required), null,
                getString(R.string.reboot), () -> org.lsposed.manager.ConfigManager.reboot(),
                getString(android.R.string.cancel), null);
    }

    public void pickBackup(String packageName) {
        pendingBackupPackage = packageName;
        String timestamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/gzip")
                .putExtra(Intent.EXTRA_TITLE, "LSPosed_" + timestamp + ".lsp");
        try {
            startActivityForResult(intent, REQ_BACKUP);
        } catch (Throwable e) {
            Dialogs.toast(this, getString(R.string.enable_documentui));
        }
    }

    public void pickRestore(String packageName) {
        pendingRestorePackage = packageName;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        try {
            startActivityForResult(intent, REQ_RESTORE);
        } catch (Throwable e) {
            Dialogs.toast(this, getString(R.string.enable_documentui));
        }
    }

    public void pickSaveLog() {
        String timestamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip")
                .putExtra(Intent.EXTRA_TITLE, "LSPosed_" + timestamp + ".zip");
        try {
            startActivityForResult(intent, REQ_SAVE_LOG);
        } catch (Throwable e) {
            Dialogs.toast(this, getString(R.string.enable_documentui));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_BACKUP) {
            App.getExecutorService().execute(() -> {
                try {
                    BackupUtils.backup(uri, pendingBackupPackage);
                    App.getMainHandler().post(() -> Dialogs.toast(this, getString(R.string.backup_done)));
                } catch (Throwable e) {
                    App.getMainHandler().post(() -> Dialogs.toast(this,
                            getString(R.string.settings_backup_failed2, e.getMessage())));
                }
            });
        } else if (requestCode == REQ_RESTORE) {
            App.getExecutorService().execute(() -> {
                try {
                    BackupUtils.restore(uri, pendingRestorePackage);
                    ModuleUtil.getInstance().reloadInstalledModules();
                    App.getMainHandler().post(() -> Dialogs.toast(this, getString(R.string.restore_done)));
                } catch (Throwable e) {
                    App.getMainHandler().post(() -> Dialogs.toast(this,
                            getString(R.string.settings_restore_failed2, e.getMessage())));
                }
            });
        } else if (requestCode == REQ_SAVE_LOG) {
            App.getExecutorService().execute(() -> {
                boolean ok = false;
                try (ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(uri, "wt")) {
                    if (fd != null) ok = org.lsposed.manager.ConfigManager.saveLogsToFd(fd);
                } catch (Throwable ignored) {
                }
                boolean result = ok;
                App.getMainHandler().post(() -> Dialogs.toast(this, getString(result
                        ? R.string.logs_saved : R.string.logs_save_failed2, "")));
            });
        }
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_APPLICATION_PREFERENCES.equals(intent.getAction())) {
            selectPage(settingsPageIndex());
            return;
        }
        String dataString = intent.getDataString();
        if (dataString == null) return;
        switch (dataString) {
            case "modules":
                selectPage(1);
                break;
            case "logs":
                if (!BuildConfig.LSPOSED_NO_LOGCAT) selectPage(2);
                break;
            case "settings":
                selectPage(settingsPageIndex());
                break;
            default:
                Uri data = intent.getData();
                if (data != null && "module".equals(data.getScheme())) {
                    selectPage(1);
                    String pkg = data.getHost();
                    int userId = data.getPort();
                    if (pages[1] instanceof ModulesPage modules) {
                        modules.openModule(pkg, userId);
                    }
                }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    public void onBackPressed() {
        if (pages != null && selected >= 0) {
            Page page = pages[selected];
            if (page.onBack()) {
                invalidateTopbar(page);
                return;
            }
            if (selected != 0) {
                selectPage(0);
                if (!Ui.hasTouchscreen(this) && navItems != null && navItems.length > 0) {
                    navItems[0].requestFocus();
                }
                return;
            }
        }
        super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_PAGE, Math.max(selected, 0));
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!App.isParasitic) return;
        for (ActivityManager.AppTask task : getSystemService(ActivityManager.class).getAppTasks()) {
            task.setExcludeFromRecents(false);
        }
        try {
            setTaskDescription(new ActivityManager.TaskDescription(
                    getString(R.string.app_name), R.drawable.ic_launcher));
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (App.isParasitic) {
            ShortcutUtil.updateShortcut();
        }
    }
}
