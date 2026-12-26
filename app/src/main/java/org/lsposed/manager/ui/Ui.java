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

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Shared visual language for the manager: charcoal background, flat cards
 * with a hairline border, and a green accent.
 */
public final class Ui {
    public static final int WINDOW_BG = Color.rgb(22, 23, 26);
    public static final int PANEL_BG = Color.rgb(27, 28, 33);
    public static final int CARD_BG = Color.rgb(35, 37, 43);
    public static final int BUTTON_BG = Color.rgb(43, 45, 51);
    public static final int TEXT = Color.rgb(236, 238, 241);
    public static final int MUTED = Color.rgb(125, 130, 139);
    public static final int BORDER = Color.argb(18, 255, 255, 255);
    public static final int ACCENT = Color.rgb(61, 220, 151);
    public static final int ACCENT_TEXT = Color.rgb(11, 26, 18);
    public static final int FOCUS_LIGHT = Color.rgb(242, 245, 247);
    public static final int DANGER = Color.rgb(255, 138, 136);
    public static final int WARN = Color.rgb(255, 199, 90);
    public static final int INFO = Color.rgb(140, 180, 255);

    private Ui() {
    }

    public static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    public static boolean hasTouchscreen(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
    }

    public static void focusable(final View view, int radius) {
        focusable(view, radius, ACCENT);
    }

    public static void focusable(final View view, int radius, final int strokeColor) {
        view.setFocusable(true);
        view.setFocusableInTouchMode(false);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            view.setDefaultFocusHighlightEnabled(false);
        }
        final Drawable ring = rounded(Color.TRANSPARENT, radius,
                Math.max(2, dp(view.getContext(), 2)), strokeColor);
        view.setOnFocusChangeListener((v, hasFocus) ->
                v.setForeground(hasFocus ? ring : null));
        view.setForeground(view.isFocused() ? ring : null);
    }

    public static View firstFocusable(View parent) {
        if (parent.getVisibility() != View.VISIBLE || !parent.isEnabled()) return null;
        if (parent.isFocusable()) return parent;
        if (parent instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) parent;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = firstFocusable(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    public static void longPressKey(final View view, final Runnable longAction) {
        view.setOnKeyListener(new LongPressKeyListener(longAction));
    }

    private static final class LongPressKeyListener implements View.OnKeyListener {
        private final Runnable longAction;
        private final Runnable longTask = new Runnable() {
            @Override
            public void run() {
                longFired = true;
                down = false;
                if (pressedView != null) pressedView.setPressed(false);
                longAction.run();
            }
        };
        private View pressedView;
        private boolean down;
        private boolean longFired;

        LongPressKeyListener(Runnable longAction) {
            this.longAction = longAction;
        }

        @Override
        public boolean onKey(View v, int keyCode, KeyEvent event) {
            if (keyCode != KeyEvent.KEYCODE_DPAD_CENTER
                    && keyCode != KeyEvent.KEYCODE_ENTER) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) {
                    down = true;
                    longFired = false;
                    pressedView = v;
                    v.setPressed(true);
                    v.removeCallbacks(longTask);
                    v.postDelayed(longTask, ViewConfiguration.getLongPressTimeout());
                }
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                v.removeCallbacks(longTask);
                v.setPressed(false);
                if (!down) return true;
                down = false;
                pressedView = null;
                if (!longFired) v.performClick();
                return true;
            }
            return false;
        }
    }

    public static GradientDrawable rounded(int color, int radius) {
        return rounded(color, radius, 0, Color.TRANSPARENT);
    }

    public static GradientDrawable rounded(int color, int radius, int strokeWidth, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        if (strokeWidth > 0) drawable.setStroke(strokeWidth, strokeColor);
        return drawable;
    }

    public static Drawable selectable(int color, int radius) {
        return selectable(color, radius, 0, Color.TRANSPARENT);
    }

    public static Drawable selectable(int color, int radius, int strokeWidth, int strokeColor) {
        GradientDrawable content = rounded(color, radius, strokeWidth, strokeColor);
        return new RippleDrawable(ColorStateList.valueOf(0x24FFFFFF), content, null);
    }

    public static TextView text(Context context, int text, float size, int color) {
        return text(context, context.getString(text), size, color, false);
    }

    public static TextView text(Context context, int text, float size, int color, boolean bold) {
        return text(context, context.getString(text), size, color, bold);
    }

    public static TextView text(Context context, CharSequence text, float size, int color) {
        return text(context, text, size, color, false);
    }

    public static TextView text(Context context, CharSequence text, float size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    public static TextView title(Context context, CharSequence text) {
        TextView view = text(context, text, 26, TEXT, true);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    public static TextView subtitle(Context context, CharSequence text) {
        return text(context, text, 12.5f, MUTED);
    }

    public static TextView section(Context context, CharSequence text) {
        TextView view = text(context, text, 15, TEXT, true);
        view.setPadding(0, dp(context, 6), 0, dp(context, 8));
        return view;
    }

    public static LinearLayout card(Context context) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(CARD_BG, dp(context, 16), dp(context, 1), BORDER));
        card.setPadding(dp(context, 18), dp(context, 16), dp(context, 18), dp(context, 16));
        return card;
    }

    public static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    /** Label on the left, value on the right, used inside info cards. */
    public static TextView infoRow(Context context, LinearLayout parent, String label, String value) {
        LinearLayout row = row(context);
        TextView name = text(context, label, 13, MUTED);
        row.addView(name, new LinearLayout.LayoutParams(dp(context, 138), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView val = text(context, value, 14, TEXT);
        val.setTextIsSelectable(hasTouchscreen(context));
        row.addView(val, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (parent.getChildCount() > 0) params.topMargin = dp(context, 10);
        parent.addView(row, params);
        return val;
    }

    public static TextView button(Context context, CharSequence text) {
        TextView view = text(context, text, 14, TEXT);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(context, 16), dp(context, 9), dp(context, 16), dp(context, 9));
        view.setBackground(selectable(BUTTON_BG, dp(context, 10)));
        view.setClickable(true);
        focusable(view, dp(context, 10));
        return view;
    }

    public static TextView accentButton(Context context, CharSequence text) {
        TextView view = text(context, text, 14, ACCENT_TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(context, 16), dp(context, 9), dp(context, 16), dp(context, 9));
        view.setBackground(selectable(ACCENT, dp(context, 10)));
        view.setClickable(true);
        focusable(view, dp(context, 10), FOCUS_LIGHT);
        return view;
    }

    public static TextView chip(Context context, CharSequence text, boolean checked) {
        TextView view = text(context, text, 13, checked ? ACCENT : MUTED, checked);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(context, 14), dp(context, 7), dp(context, 14), dp(context, 7));
        view.setBackground(checked
                ? rounded(0x263DDC97, dp(context, 9), dp(context, 1), 0x553DDC97)
                : rounded(BUTTON_BG, dp(context, 9), dp(context, 1), BORDER));
        view.setClickable(true);
        focusable(view, dp(context, 9), checked ? FOCUS_LIGHT : ACCENT);
        return view;
    }

    public static TextView pill(Context context, CharSequence text, boolean ok) {
        TextView view = text(context, text, 12, ok ? ACCENT : WARN, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6));
        view.setBackground(rounded(ok ? 0x263DDC97 : 0x26FFC75A, dp(context, 20)));
        return view;
    }

    public static View divider(Context context) {
        View view = new View(context);
        view.setBackgroundColor(BORDER);
        view.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(context, 1))));
        return view;
    }

    public static void setEnabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.4f);
    }

    public static LinearLayout.LayoutParams lp(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    public static LinearLayout.LayoutParams lpw(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }
}
