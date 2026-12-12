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

import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.lsposed.manager.App;
import org.lsposed.manager.BuildConfig;
import org.lsposed.manager.ConfigManager;
import org.lsposed.manager.R;
import org.lsposed.manager.ui.Dialogs;
import org.lsposed.manager.ui.activity.MainActivity;
import org.lsposed.manager.ui.ToggleView;
import org.lsposed.manager.ui.Ui;
import org.lsposed.manager.util.ShortcutUtil;

public class SettingsPage implements Page {
    private final MainActivity host;
    private final Context context;
    private final ScrollView root;
    private ToggleView verboseToggle;
    private ToggleView dexToggle;
    private ToggleView notificationToggle;
    private ToggleView hiddenIconToggle;
    private TextView notificationSummary;

    public SettingsPage(MainActivity host) {
        this.host = host;
        this.context = host;

        root = new ScrollView(context);
        root.setFillViewport(true);
        root.setBackgroundColor(Ui.WINDOW_BG);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(context, 24), Ui.dp(context, 16),
                Ui.dp(context, 24), Ui.dp(context, 24));
        root.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout framework = Ui.card(context);
        framework.addView(Ui.section(context, context.getString(R.string.section_framework)));
        verboseToggle = addToggleRow(framework, context.getString(R.string.settings_verbose_log),
                context.getString(R.string.settings_verbose_log_summary), checked -> {
                    if (!ConfigManager.setVerboseLogEnabled(checked)) {
                        Dialogs.toast(context, context.getString(R.string.failed_to_save_scope_list));
                        verboseToggle.setChecked(!checked);
                    }
                });
        dexToggle = addToggleRow(framework, context.getString(R.string.settings_xposed_api_call_protection),
                context.getString(R.string.settings_xposed_api_call_protection_summary), checked -> {
                    if (!ConfigManager.setDexObfuscateEnabled(checked)) {
                        Dialogs.toast(context, context.getString(R.string.failed_to_save_scope_list));
                        dexToggle.setChecked(!checked);
                        return;
                    }
                    Dialogs.show(context, context.getString(R.string.reboot_required), null,
                            context.getString(R.string.reboot), () -> ConfigManager.reboot(),
                            context.getString(android.R.string.cancel), null);
                });
        content.addView(framework, matchWrap());

        LinearLayout application = Ui.card(context);
        LinearLayout.LayoutParams applicationParams = matchWrap();
        applicationParams.topMargin = Ui.dp(context, 16);
        application.addView(Ui.section(context, context.getString(R.string.section_application)));

        notificationToggle = addToggleRow(application,
                context.getString(R.string.settings_enable_status_notification),
                context.getString(R.string.settings_enable_status_notification_summary), checked -> {
                    if (!ConfigManager.setEnableStatusNotification(checked)) {
                        notificationToggle.setChecked(!checked);
                        Dialogs.toast(context, context.getString(R.string.failed_to_save_scope_list));
                    }
                });
        notificationSummary = (TextView) notificationToggle.getTag();
        if (App.isParasitic && !ShortcutUtil.isLaunchShortcutPinned()) {
            notificationToggle.setEnabled(false);
            notificationSummary.setText(context.getString(R.string.disable_status_notification_error));
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            hiddenIconToggle = addToggleRow(application,
                    context.getString(R.string.settings_show_hidden_icon_apps_enabled),
                    context.getString(R.string.settings_show_hidden_icon_apps_enabled_summary), checked ->
                            ConfigManager.setHiddenIcon(!checked));
        }

        if (App.isParasitic) {
            addActionRow(application, context.getString(R.string.create_shortcut),
                    context.getString(R.string.settings_create_shortcut_summary), () -> {
                        if (!ShortcutUtil.requestPinLaunchShortcut(() ->
                                Dialogs.toast(context, context.getString(R.string.settings_shortcut_pinned_hint)))) {
                            Dialogs.toast(context, context.getString(R.string.settings_unsupported_pin_shortcut_summary));
                        }
                    });
        }
        addActionRow(application, context.getString(R.string.menu_backup),
                context.getString(R.string.settings_backup_summery), () -> host.pickBackup(null));
        addActionRow(application, context.getString(R.string.menu_restore),
                context.getString(R.string.settings_restore_summery), () -> host.pickRestore(null));
        content.addView(application, applicationParams);

        LinearLayout about = Ui.card(context);
        LinearLayout.LayoutParams aboutParams = matchWrap();
        aboutParams.topMargin = Ui.dp(context, 16);
        about.addView(Ui.section(context, context.getString(R.string.section_about)));
        Ui.infoRow(context, about, context.getString(R.string.manager_label), BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
        Ui.infoRow(context, about, context.getString(R.string.info_framework_version),
                ConfigManager.isBinderAlive()
                        ? ConfigManager.getXposedVersionName() + " (" + ConfigManager.getXposedVersionCode() + ")"
                        : context.getString(R.string.not_installed));
        TextView hint = Ui.text(context, context.getString(R.string.settings_ui_hint), 12, Ui.MUTED);
        hint.setLineSpacing(Ui.dp(context, 3), 1f);
        hint.setPadding(0, Ui.dp(context, 12), 0, 0);
        about.addView(hint);
        content.addView(about, aboutParams);
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private ToggleView addToggleRow(LinearLayout card, String title, String summary,
                                    ToggleView.OnCheckedChangeListener listener) {
        LinearLayout row = Ui.row(context);
        row.setPadding(0, Ui.dp(context, 10), 0, Ui.dp(context, 10));
        row.setBackground(Ui.selectable(0x00000000, Ui.dp(context, 10)));
        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.text(context, title, 15, Ui.TEXT));
        TextView summaryView = Ui.text(context, summary, 12, Ui.MUTED);
        summaryView.setLineSpacing(Ui.dp(context, 2), 1f);
        texts.addView(summaryView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ToggleView toggle = new ToggleView(context);
        toggle.setTag(summaryView);
        row.addView(toggle, new LinearLayout.LayoutParams(Ui.dp(context, 56), Ui.dp(context, 32)));
        toggle.setOnCheckedChangeListener(listener);
        row.setOnClickListener(v -> toggle.performClick());
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return toggle;
    }

    private void addActionRow(LinearLayout card, String title, String summary, Runnable action) {
        LinearLayout row = Ui.row(context);
        row.setPadding(0, Ui.dp(context, 10), 0, Ui.dp(context, 10));
        row.setBackground(Ui.selectable(0x00000000, Ui.dp(context, 10)));
        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.text(context, title, 15, Ui.TEXT));
        TextView summaryView = Ui.text(context, summary, 12, Ui.MUTED);
        texts.addView(summaryView);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView chevron = Ui.text(context, "\u203a", 22, Ui.MUTED);
        chevron.setGravity(Gravity.CENTER);
        row.addView(chevron);
        row.setOnClickListener(v -> action.run());
        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public CharSequence getTitle() {
        return context.getString(R.string.Settings);
    }

    @Override
    public CharSequence getSubtitle() {
        return ConfigManager.isBinderAlive()
                ? ConfigManager.getXposedVersionName() + " (" + ConfigManager.getXposedVersionCode() + ")"
                : context.getString(R.string.not_installed);
    }

    @Override
    public void onShow() {
        refresh();
    }

    private void refresh() {
        boolean alive = ConfigManager.isBinderAlive();
        verboseToggle.setEnabled(alive);
        verboseToggle.setChecked(alive && ConfigManager.isVerboseLogEnabled());
        dexToggle.setEnabled(alive);
        dexToggle.setChecked(alive && ConfigManager.isDexObfuscateEnabled());
        notificationToggle.setEnabled(alive && (!App.isParasitic || ShortcutUtil.isLaunchShortcutPinned()));
        notificationToggle.setChecked(alive && ConfigManager.enableStatusNotification());
        if (hiddenIconToggle != null && alive) {
            hiddenIconToggle.setChecked(Settings.Global.getInt(context.getContentResolver(),
                    "show_hidden_icon_apps_enabled", 1) != 0);
        }
    }
}
