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
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import org.lsposed.manager.R;

/**
 * Compact switch in the manager's flat style. Uses a pill track and a round
 * thumb; 56x32dp matches the touch target used by the control panels.
 */
public class ToggleView extends View {
    public interface OnCheckedChangeListener {
        void onCheckedChanged(boolean checked);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private boolean checked;
    private boolean enabled = true;
    private OnCheckedChangeListener listener;
    private final int width;
    private final int height;
    private final int padding;

    public ToggleView(Context context) {
        super(context);
        width = Ui.dp(context, 56);
        height = Ui.dp(context, 32);
        padding = Ui.dp(context, 4);
        setClickable(true);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setContentDescription(getContext().getString(R.string.enabled));
    }

    public void setChecked(boolean checked) {
        setChecked(checked, false);
    }

    public void setChecked(boolean checked, boolean notify) {
        if (this.checked == checked) return;
        this.checked = checked;
        setContentDescription(getContext().getString(checked ? R.string.enabled : R.string.not_enabled));
        invalidate();
        if (notify && listener != null) listener.onCheckedChanged(checked);
    }

    public boolean isChecked() {
        return checked;
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener listener) {
        this.listener = listener;
    }

    @Override
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.4f);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        track.set(0, 0, width, height);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(checked ? Ui.ACCENT : Ui.BUTTON_BG);
        canvas.drawRoundRect(track, height / 2f, height / 2f, paint);
        if (!checked) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.dp(getContext(), 1));
            paint.setColor(0x33FFFFFF);
            canvas.drawRoundRect(track, height / 2f, height / 2f, paint);
        }
        float radius = (height - padding * 2) / 2f;
        float cx = checked ? width - padding - radius : padding + radius;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(checked ? Color.rgb(242, 245, 247) : Color.rgb(200, 203, 210));
        canvas.drawCircle(cx, height / 2f, radius, paint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!enabled) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_UP:
                if (event.getX() >= 0 && event.getX() <= getWidth()
                        && event.getY() >= 0 && event.getY() <= getHeight()) {
                    performClick();
                }
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        if (!enabled) return false;
        setChecked(!checked, true);
        super.performClick();
        return true;
    }
}
