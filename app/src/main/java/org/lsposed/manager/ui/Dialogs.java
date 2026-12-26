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

package org.lsposed.manager.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public final class Dialogs {
    public interface Action {
        void run();
    }

    public interface OnItem {
        void onClick(int index);
    }

    private Dialogs() {
    }

    public static void toast(Context context, CharSequence text) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
    }

    public static void toast(Context context, int text) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
    }

    public static Dialog show(Context context, CharSequence title, CharSequence message,
                              CharSequence positive, Action positiveAction,
                              CharSequence negative, Action negativeAction) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel(context);
        TextView titleView = Ui.text(context, title, 18, Ui.TEXT, true);
        panel.addView(titleView);
        if (message != null && message.length() > 0) {
            TextView messageView = Ui.text(context, message, 14, Ui.MUTED);
            messageView.setLineSpacing(Ui.dp(context, 3), 1f);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = Ui.dp(context, 10);
            panel.addView(messageView, params);
        }
        LinearLayout buttons = Ui.row(context);
        buttons.setGravity(Gravity.END);
        if (negative != null) {
            TextView negativeView = dialogButton(context, negative, Ui.MUTED);
            negativeView.setOnClickListener(v -> {
                dialog.dismiss();
                if (negativeAction != null) negativeAction.run();
            });
            buttons.addView(negativeView);
        }
        if (positive != null) {
            TextView positiveView = dialogButton(context, positive, Ui.ACCENT);
            positiveView.setOnClickListener(v -> {
                dialog.dismiss();
                if (positiveAction != null) positiveAction.run();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.leftMargin = Ui.dp(context, 4);
            buttons.addView(positiveView, params);
        }
        if (buttons.getChildCount() > 0) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = Ui.dp(context, 18);
            panel.addView(buttons, params);
        }
        attach(dialog, context, panel, false);
        return dialog;
    }

    public static Dialog list(Context context, CharSequence title, List<String> items, OnItem onItem) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel = panel(context);
        panel.setPadding(Ui.dp(context, 18), Ui.dp(context, 16), Ui.dp(context, 18), Ui.dp(context, 10));
        if (title != null) {
            TextView titleView = Ui.text(context, title, 16, Ui.TEXT, true);
            titleView.setPadding(Ui.dp(context, 6), 0, 0, Ui.dp(context, 6));
            panel.addView(titleView);
        }
        ScrollView scroll = new ScrollView(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < items.size(); i++) {
            final int index = i;
            TextView item = Ui.text(context, items.get(i), 15, Ui.TEXT);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(Ui.dp(context, 6), Ui.dp(context, 12), Ui.dp(context, 6), Ui.dp(context, 12));
            item.setBackground(Ui.selectable(Color.TRANSPARENT, Ui.dp(context, 8)));
            Ui.focusable(item, Ui.dp(context, 8));
            item.setOnClickListener(v -> {
                dialog.dismiss();
                if (onItem != null) onItem.onClick(index);
            });
            list.addView(item, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        scroll.setFocusable(false);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        attach(dialog, context, panel, false);
        return dialog;
    }

    public static Dialog progress(Context context, CharSequence title, CharSequence message) {
        Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        LinearLayout panel = panel(context);
        panel.addView(Ui.text(context, title, 18, Ui.TEXT, true));
        LinearLayout row = Ui.row(context);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = Ui.dp(context, 16);
        ProgressBar bar = new ProgressBar(context);
        bar.setIndeterminate(true);
        bar.getIndeterminateDrawable().setColorFilter(Ui.ACCENT, PorterDuff.Mode.SRC_IN);
        row.addView(bar, new LinearLayout.LayoutParams(Ui.dp(context, 24), Ui.dp(context, 24)));
        TextView text = Ui.text(context, message, 14, Ui.MUTED);
        text.setPadding(Ui.dp(context, 12), 0, 0, 0);
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        panel.addView(row, rowParams);
        attach(dialog, context, panel, true);
        return dialog;
    }

    private static LinearLayout panel(Context context) {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(context, 22), Ui.dp(context, 20), Ui.dp(context, 22), Ui.dp(context, 16));
        panel.setBackground(Ui.rounded(Ui.CARD_BG, Ui.dp(context, 18), Ui.dp(context, 1), Ui.BORDER));
        return panel;
    }

    private static TextView dialogButton(Context context, CharSequence text, int color) {
        TextView view = Ui.text(context, text, 14, color, color == Ui.ACCENT);
        view.setGravity(Gravity.CENTER);
        view.setPadding(Ui.dp(context, 14), Ui.dp(context, 10), Ui.dp(context, 14), Ui.dp(context, 10));
        view.setBackground(Ui.selectable(Color.TRANSPARENT, Ui.dp(context, 8)));
        Ui.focusable(view, Ui.dp(context, 8));
        return view;
    }

    private static void attach(Dialog dialog, Context context, View content, boolean wide) {
        dialog.setContentView(content);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.62f;
            window.setAttributes(params);
        }
        dialog.show();
        if (window != null) {
            int width = Math.min(context.getResources().getDisplayMetrics().widthPixels
                            - Ui.dp(context, 96),
                    Ui.dp(context, wide ? 420 : 520));
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (!Ui.hasTouchscreen(context)) {
            content.post(() -> {
                View first = Ui.firstFocusable(content);
                if (first != null) first.requestFocus();
            });
        }
    }
}
