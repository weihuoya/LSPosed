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

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.PorterDuff;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.lsposed.lspd.ILSPManagerService;
import org.lsposed.manager.App;
import org.lsposed.manager.BuildConfig;
import org.lsposed.manager.ConfigManager;
import org.lsposed.manager.R;
import org.lsposed.manager.ui.Dialogs;
import org.lsposed.manager.ui.activity.MainActivity;
import org.lsposed.manager.ui.Ui;

public class OverviewPage implements Page {
    private final MainActivity host;
    private final Context context;
    private final ScrollView root;
    private final ImageView statusIcon;
    private final TextView statusTitle;
    private final TextView statusSummary;
    private final LinearLayout warningCard;
    private final TextView warningText;
    private final TextView frameworkVersion;
    private final TextView apiVersion;
    private final TextView dexObfuscate;
    private final TextView dex2oat;
    private final TextView managerPackage;
    private final TextView systemVersion;
    private final TextView device;
    private final TextView abi;
    private final TextView sepolicy;
    private final TextView systemServer;
    private String copyText = "";

    public OverviewPage(MainActivity host) {
        this.host = host;
        this.context = host;

        root = new ScrollView(context);
        root.setFillViewport(true);
        root.setFocusable(false);
        root.setBackgroundColor(Ui.WINDOW_BG);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(context, 24), Ui.dp(context, 16),
                Ui.dp(context, 24), Ui.dp(context, 24));
        root.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout status = Ui.card(context);
        status.setOrientation(LinearLayout.HORIZONTAL);
        status.setGravity(Gravity.CENTER_VERTICAL);
        statusIcon = new ImageView(context);
        statusIcon.setImageResource(R.drawable.ic_round_check_circle_24);
        statusIcon.setColorFilter(Ui.ACCENT, PorterDuff.Mode.SRC_IN);
        status.addView(statusIcon, new LinearLayout.LayoutParams(Ui.dp(context, 36), Ui.dp(context, 36)));
        LinearLayout statusTexts = new LinearLayout(context);
        statusTexts.setOrientation(LinearLayout.VERTICAL);
        statusTexts.setPadding(Ui.dp(context, 14), 0, 0, 0);
        statusTitle = Ui.text(context, "", 20, Ui.TEXT, true);
        statusSummary = Ui.text(context, "", 13, Ui.MUTED);
        statusTexts.addView(statusTitle);
        statusTexts.addView(statusSummary, topMargin(4));
        status.addView(statusTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        content.addView(status, matchWrap());

        warningCard = Ui.card(context);
        warningCard.setBackground(Ui.rounded(0x33FFC75A, Ui.dp(context, 16), Ui.dp(context, 1), 0x66FFC75A));
        warningCard.setVisibility(View.GONE);
        warningCard.addView(Ui.text(context, R.string.partial_activated, 15, Ui.WARN, true));
        warningText = Ui.text(context, "", 13, 0xFFFFE0A3);
        warningText.setLineSpacing(Ui.dp(context, 3), 1f);
        warningCard.addView(warningText, topMargin(8));
        content.addView(warningCard, topMargin(12));

        LinearLayout columns = new LinearLayout(context);
        columns.setOrientation(host.isWide() ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        content.addView(columns, topMargin(16));

        LinearLayout frameworkCard = Ui.card(context);
        frameworkCard.addView(Ui.section(context, context.getString(R.string.section_framework)));
        frameworkVersion = Ui.infoRow(context, frameworkCard,
                context.getString(R.string.info_framework_version), "");
        apiVersion = Ui.infoRow(context, frameworkCard,
                context.getString(R.string.info_api_version), "");
        dexObfuscate = Ui.infoRow(context, frameworkCard,
                context.getString(R.string.settings_xposed_api_call_protection), "");
        dex2oat = Ui.infoRow(context, frameworkCard,
                context.getString(R.string.info_dex2oat_wrapper), "");
        managerPackage = Ui.infoRow(context, frameworkCard,
                context.getString(R.string.info_manager_package_name), "");

        LinearLayout systemCard = Ui.card(context);
        systemCard.addView(Ui.section(context, context.getString(R.string.section_system)));
        systemVersion = Ui.infoRow(context, systemCard,
                context.getString(R.string.info_system_version), "");
        device = Ui.infoRow(context, systemCard, context.getString(R.string.info_device), "");
        abi = Ui.infoRow(context, systemCard, context.getString(R.string.info_system_abi), "");
        sepolicy = Ui.infoRow(context, systemCard, "SELinux", "");
        systemServer = Ui.infoRow(context, systemCard, "system_server", "");

        if (host.isWide()) {
            LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            right.leftMargin = Ui.dp(context, 20);
            columns.addView(frameworkCard, left);
            columns.addView(systemCard, right);
        } else {
            columns.addView(frameworkCard, matchWrap());
            columns.addView(systemCard, topMargin(14));
        }

        LinearLayout actions = Ui.row(context);
        TextView copy = Ui.accentButton(context, context.getString(R.string.copy_info));
        copy.setOnClickListener(v -> copyInfo());
        actions.addView(copy);
        TextView refresh = Ui.button(context, context.getString(R.string.refresh));
        refresh.setOnClickListener(v -> refresh());
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        refreshParams.leftMargin = Ui.dp(context, 10);
        actions.addView(refresh, refreshParams);
        content.addView(actions, topMargin(18));
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams topMargin(int dp) {
        LinearLayout.LayoutParams params = matchWrap();
        params.topMargin = Ui.dp(context, dp);
        return params;
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public CharSequence getTitle() {
        return context.getString(R.string.overview);
    }

    @Override
    public CharSequence getSubtitle() {
        return context.getString(R.string.overview_subtitle);
    }

    @Override
    public void onShow() {
        refresh();
    }

    public void refresh() {
        App.getExecutorService().execute(() -> {
            boolean alive = ConfigManager.isBinderAlive();
            String versionName = alive ? ConfigManager.getXposedVersionName() : "";
            int versionCode = alive ? ConfigManager.getXposedVersionCode() : -1;
            int api = alive ? ConfigManager.getXposedApiVersion() : -1;
            boolean dexObfuscated = alive && ConfigManager.isDexObfuscateEnabled();
            boolean sepolicyLoaded = alive && ConfigManager.isSepolicyLoaded();
            boolean systemServerOk = alive && ConfigManager.systemServerRequested();

            String dex2oatText;
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                dex2oatText = context.getString(R.string.unsupported) + " ("
                        + context.getString(R.string.android_version_unsatisfied) + ")";
            } else if (!alive) {
                dex2oatText = context.getString(R.string.not_installed);
            } else if (ConfigManager.getDex2OatWrapperCompatibility() == ILSPManagerService.DEX2OAT_OK
                    || ConfigManager.dex2oatFlagsLoaded()) {
                dex2oatText = context.getString(R.string.supported);
            } else {
                dex2oatText = context.getString(R.string.unsupported) + " ("
                        + dex2oatReason(ConfigManager.getDex2OatWrapperCompatibility()) + ")";
            }
            boolean dex2oatOk = alive && (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                    || ConfigManager.getDex2OatWrapperCompatibility() == ILSPManagerService.DEX2OAT_OK
                    || ConfigManager.dex2oatFlagsLoaded());

            String deviceName = getDevice();
            String abiName = Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "?";
            String system = String.format("%s (API %d)", Build.VERSION.RELEASE, Build.VERSION.SDK_INT);
            String framework = versionName + " (" + versionCode + ")";

            StringBuilder warnings = new StringBuilder();
            if (alive) {
                if (!sepolicyLoaded) append(warnings, context.getString(R.string.selinux_policy_not_loaded_summary));
                if (!systemServerOk) append(warnings, context.getString(R.string.system_inject_fail_summary));
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !dex2oatOk) {
                    append(warnings, context.getString(R.string.system_prop_incorrect_summary));
                }
            }

            boolean healthy = alive && warnings.length() == 0;
            String status;
            if (!alive) {
                status = context.getString(R.string.not_installed);
            } else if (!healthy) {
                status = context.getString(R.string.partial_activated);
            } else {
                status = context.getString(R.string.activated);
            }

            String managerPkg = BuildConfig.APPLICATION_ID;
            String copy = context.getString(R.string.info_api_version) + "\n" + api + "\n\n"
                    + context.getString(R.string.settings_xposed_api_call_protection) + "\n"
                    + (dexObfuscated ? context.getString(R.string.enabled) : context.getString(R.string.not_enabled)) + "\n\n"
                    + context.getString(R.string.info_dex2oat_wrapper) + "\n" + dex2oatText + "\n\n"
                    + context.getString(R.string.info_framework_version) + "\n" + framework + "\n\n"
                    + context.getString(R.string.info_manager_package_name) + "\n" + managerPkg + "\n\n"
                    + context.getString(R.string.info_system_version) + "\n" + system + "\n\n"
                    + context.getString(R.string.info_device) + "\n" + deviceName + "\n\n"
                    + context.getString(R.string.info_system_abi) + "\n" + abiName;

            App.getMainHandler().post(() -> {
                statusTitle.setText(status);
                statusSummary.setText(alive
                        ? framework + " · API " + api
                        : context.getString(R.string.not_install_summary));
                if (!alive) {
                    statusIcon.setImageResource(R.drawable.ic_round_error_outline_24);
                    statusIcon.setColorFilter(Ui.DANGER, PorterDuff.Mode.SRC_IN);
                } else if (!healthy) {
                    statusIcon.setImageResource(R.drawable.ic_round_warning_24);
                    statusIcon.setColorFilter(Ui.WARN, PorterDuff.Mode.SRC_IN);
                } else {
                    statusIcon.setImageResource(R.drawable.ic_round_check_circle_24);
                    statusIcon.setColorFilter(Ui.ACCENT, PorterDuff.Mode.SRC_IN);
                }
                frameworkVersion.setText(alive ? framework : context.getString(R.string.not_installed));
                apiVersion.setText(alive ? String.valueOf(api) : context.getString(R.string.not_installed));
                dexObfuscate.setText(dexObfuscated ? R.string.enabled : R.string.not_enabled);
                dex2oat.setText(dex2oatText);
                managerPackage.setText(managerPkg);
                systemVersion.setText(system);
                device.setText(deviceName);
                abi.setText(abiName);
                sepolicy.setText(!alive ? R.string.not_installed
                        : sepolicyLoaded ? R.string.enabled : R.string.not_enabled);
                systemServer.setText(!alive ? R.string.not_installed
                        : systemServerOk ? R.string.enabled : R.string.not_enabled);
                warningCard.setVisibility(warnings.length() == 0 ? View.GONE : View.VISIBLE);
                warningText.setText(warnings);
                copyText = copy;
                host.setStatus(status, healthy);
            });
        });
    }

    private String dex2oatReason(int compatibility) {
        switch (compatibility) {
            case ILSPManagerService.DEX2OAT_CRASHED:
                return context.getString(R.string.crashed);
            case ILSPManagerService.DEX2OAT_MOUNT_FAILED:
                return context.getString(R.string.mount_failed);
            case ILSPManagerService.DEX2OAT_SELINUX_PERMISSIVE:
                return context.getString(R.string.selinux_permissive);
            case ILSPManagerService.DEX2OAT_SEPOLICY_INCORRECT:
                return context.getString(R.string.sepolicy_incorrect);
            default:
                return context.getString(R.string.unsupported);
        }
    }

    private void copyInfo() {
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("LSPosed", copyText));
        Dialogs.toast(context, context.getString(R.string.info_copied));
    }

    private void append(StringBuilder builder, String line) {
        if (builder.length() > 0) builder.append('\n');
        builder.append(line);
    }

    private String getDevice() {
        String manufacturer = capitalize(Build.MANUFACTURER);
        String brand = capitalize(Build.BRAND);
        if (!brand.isEmpty() && !brand.equals(manufacturer)) {
            if (!manufacturer.isEmpty()) manufacturer += " ";
            manufacturer += brand;
        }
        String model = Build.MODEL == null ? "" : Build.MODEL;
        return (manufacturer + " " + model).trim();
    }

    private static String capitalize(String value) {
        if (value == null || value.isEmpty()) return "";
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }
}
