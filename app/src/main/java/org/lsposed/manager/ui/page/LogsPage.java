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
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.lsposed.manager.App;
import org.lsposed.manager.ConfigManager;
import org.lsposed.manager.R;
import org.lsposed.manager.ui.Dialogs;
import org.lsposed.manager.ui.activity.MainActivity;
import org.lsposed.manager.ui.Ui;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class LogsPage implements Page {
    private static final int MAX_DISPLAY_LINES = 2000;

    private final MainActivity host;
    private final Context context;
    private final LinearLayout root;
    private final TextView[] tabs = new TextView[2];
    private final TextView status;
    private final TextView empty;
    private final RecyclerView list;
    private final LogAdapter adapter;
    private final View[] actions;
    private boolean verbose;
    private int generation;

    public LogsPage(MainActivity host) {
        this.host = host;
        this.context = host;

        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(context, 24), Ui.dp(context, 14),
                Ui.dp(context, 24), 0);

        LinearLayout tabRow = Ui.row(context);
        tabs[0] = Ui.chip(context, context.getString(R.string.nav_item_logs_module), true);
        tabs[1] = Ui.chip(context, context.getString(R.string.nav_item_logs_verbose), false);
        tabs[0].setOnClickListener(v -> setVerbose(false));
        tabs[1].setOnClickListener(v -> setVerbose(true));
        tabRow.addView(tabs[0]);
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        second.leftMargin = Ui.dp(context, 8);
        tabRow.addView(tabs[1], second);
        root.addView(tabRow);

        status = Ui.text(context, "", 12, Ui.MUTED);
        status.setPadding(Ui.dp(context, 2), Ui.dp(context, 10), 0, Ui.dp(context, 8));
        root.addView(status);

        FrameLayout area = new FrameLayout(context);
        list = new RecyclerView(context);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, Ui.dp(context, 16));
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setFocusable(!Ui.hasTouchscreen(context));
        adapter = new LogAdapter();
        list.setAdapter(adapter);
        area.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        empty = Ui.text(context, "", 14, Ui.MUTED);
        empty.setGravity(Gravity.CENTER);
        area.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(area, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView refresh = Ui.button(context, context.getString(R.string.refresh));
        refresh.setOnClickListener(v -> load());
        TextView clear = Ui.button(context, context.getString(R.string.logs_clear));
        clear.setOnClickListener(v -> confirmClear());
        TextView save = Ui.button(context, context.getString(R.string.menuSaveToSd));
        save.setOnClickListener(v -> host.pickSaveLog());
        actions = new View[]{refresh, clear, save};
    }

    @Override
    public View getView() {
        return root;
    }

    @Override
    public CharSequence getTitle() {
        return context.getString(R.string.Logs);
    }

    @Override
    public CharSequence getSubtitle() {
        return verbose ? context.getString(R.string.enabled_verbose_log)
                : context.getString(R.string.disabled_verbose_log);
    }

    @Override
    public List<View> getActions() {
        List<View> list = new ArrayList<>();
        Collections.addAll(list, actions);
        return list;
    }

    @Override
    public void onShow() {
        load();
    }

    private void setVerbose(boolean verbose) {
        if (this.verbose == verbose) return;
        this.verbose = verbose;
        tabs[0].setTextColor(verbose ? Ui.MUTED : Ui.ACCENT);
        tabs[0].setTypeface(null, verbose ? android.graphics.Typeface.NORMAL : android.graphics.Typeface.BOLD);
        tabs[0].setBackground(verbose
                ? Ui.rounded(Ui.BUTTON_BG, Ui.dp(context, 9), Ui.dp(context, 1), Ui.BORDER)
                : Ui.rounded(0x263DDC97, Ui.dp(context, 9), Ui.dp(context, 1), 0x553DDC97));
        tabs[1].setTextColor(verbose ? Ui.ACCENT : Ui.MUTED);
        tabs[1].setTypeface(null, verbose ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        tabs[1].setBackground(verbose
                ? Ui.rounded(0x263DDC97, Ui.dp(context, 9), Ui.dp(context, 1), 0x553DDC97)
                : Ui.rounded(Ui.BUTTON_BG, Ui.dp(context, 9), Ui.dp(context, 1), Ui.BORDER));
        Ui.focusable(tabs[0], Ui.dp(context, 9), verbose ? Ui.ACCENT : Ui.FOCUS_LIGHT);
        Ui.focusable(tabs[1], Ui.dp(context, 9), verbose ? Ui.FOCUS_LIGHT : Ui.ACCENT);
        host.invalidateTopbar(this);
        load();
    }

    private void load() {
        final int currentGeneration = ++generation;
        final boolean verbose = this.verbose;
        status.setText(R.string.loading);
        empty.setVisibility(View.GONE);
        App.getExecutorService().execute(() -> {
            ArrayDeque<String> tail = new ArrayDeque<>(MAX_DISPLAY_LINES);
            String error = null;
            ParcelFileDescriptor fd = ConfigManager.getLog(verbose);
            if (fd == null) {
                error = context.getString(ConfigManager.isBinderAlive()
                        ? R.string.logs_empty : R.string.not_installed);
            } else {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(new FileInputStream(fd.getFileDescriptor())))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (tail.size() == MAX_DISPLAY_LINES) tail.removeFirst();
                        tail.addLast(line);
                    }
                } catch (Throwable e) {
                    error = e.toString();
                } finally {
                    try {
                        fd.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
            List<String> lines = new ArrayList<>(tail);
            String finalError = error;
            App.getMainHandler().post(() -> {
                if (currentGeneration != this.generation) return;
                adapter.submit(lines);
                status.setText(context.getString(R.string.logs_line_count, lines.size(),
                        verbose ? context.getString(R.string.nav_item_logs_verbose)
                                : context.getString(R.string.nav_item_logs_module)));
                if (finalError != null) {
                    empty.setText(finalError);
                    empty.setVisibility(View.VISIBLE);
                } else if (lines.isEmpty()) {
                    empty.setText(R.string.logs_empty);
                    empty.setVisibility(View.VISIBLE);
                } else {
                    empty.setVisibility(View.GONE);
                    list.scrollToPosition(0);
                }
            });
        });
    }

    private void confirmClear() {
        Dialogs.show(context, context.getString(R.string.menuClearLog), null,
                context.getString(R.string.menuClearLog), () ->
                        App.getExecutorService().execute(() -> {
                            boolean ok = ConfigManager.clearLogs(verbose);
                            App.getMainHandler().post(() -> {
                                Dialogs.toast(context, context.getString(ok
                                        ? R.string.logs_cleared : R.string.logs_clear_failed_2));
                                load();
                            });
                        }),
                context.getString(android.R.string.cancel), null);
    }

    public void saveTo(Uri uri) {
        App.getExecutorService().execute(() -> {
            boolean ok = false;
            try (ParcelFileDescriptor fd = context.getContentResolver()
                    .openFileDescriptor(uri, "wt")) {
                if (fd != null) ok = ConfigManager.saveLogsToFd(fd);
            } catch (Throwable ignored) {
            }
            boolean result = ok;
            App.getMainHandler().post(() -> Dialogs.toast(context, context.getString(result
                    ? R.string.logs_saved : R.string.logs_save_failed2, "")));
        });
    }

    private class LogAdapter extends RecyclerView.Adapter<LogHolder> {
        private final List<String> lines = new ArrayList<>();

        void submit(List<String> newLines) {
            lines.clear();
            lines.addAll(newLines);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public LogHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            TextView view = new TextView(context);
            view.setTextSize(11);
            view.setTextColor(Ui.TEXT);
            view.setTypeface(android.graphics.Typeface.MONOSPACE);
            view.setPadding(0, Ui.dp(context, 1), 0, Ui.dp(context, 1));
            view.setTextIsSelectable(Ui.hasTouchscreen(context));
            view.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new LogHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull LogHolder holder, int position) {
            holder.text.setText(lines.get(position));
        }

        @Override
        public int getItemCount() {
            return lines.size();
        }
    }

    private static class LogHolder extends RecyclerView.ViewHolder {
        final TextView text;

        LogHolder(TextView text) {
            super(text);
            this.text = text;
        }
    }
}
