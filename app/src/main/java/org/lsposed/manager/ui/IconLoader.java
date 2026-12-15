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

import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.widget.ImageView;

import org.lsposed.manager.App;

/**
 * Tiny replacement for Glide for application icons. Icons are 40-48dp, so a
 * modest LRU is enough and loading them on a small pool keeps list scrolling
 * responsive.
 */
public final class IconLoader {
    public interface Loader {
        Drawable load();
    }

    private static final LruCache<String, Drawable> cache = new LruCache<>(192);

    private IconLoader() {
    }

    public static void clear() {
        cache.evictAll();
    }

    public static void load(ImageView view, String key, Loader loader) {
        Drawable cached = cache.get(key);
        if (cached != null) {
            view.setImageDrawable(cached);
            view.setTag(key);
            return;
        }
        view.setTag(key);
        view.setImageDrawable(null);
        App.getExecutorService().execute(() -> {
            Drawable drawable;
            try {
                drawable = loader.load();
            } catch (Throwable e) {
                drawable = null;
            }
            if (drawable != null) cache.put(key, drawable);
            Drawable result = drawable;
            App.getMainHandler().post(() -> {
                if (!key.equals(view.getTag())) return;
                view.setImageDrawable(result != null ? result
                        : view.getContext().getPackageManager().getDefaultActivityIcon());
            });
        });
    }
}
