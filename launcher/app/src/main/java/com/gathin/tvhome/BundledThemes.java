package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Fork: the themes from upstream's themes/ folder, shipped in assets/themes/<name>/, applied on the TV from
 * Launcher settings. Does on the set what tools/theme.sh does over adb: replaces config.json, wallpaper.jpg and
 * wallpapers/ in {@link Config#dir}, then writes a fresh theme_revision so the on-TV choices reset as after a push.
 */
final class BundledThemes {
    static final String CHOICE_KEY = "bundled_theme";
    private static final String ROOT = "themes";

    private BundledThemes() {}

    /** The bundled theme folders, sorted. */
    static String[] names(Context ctx) {
        try {
            String[] names = ctx.getAssets().list(ROOT);
            if (names == null) return new String[0];
            Arrays.sort(names);
            return names;
        } catch (IOException e) {
            return new String[0];
        }
    }

    /** "istanbul_v2" -> "Istanbul v2". */
    static String label(String name) {
        String s = name.replace('-', ' ').replace('_', ' ');
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    /**
     * Applies [name] (null: Built-in, no theme) and records it, whether or not Launcher settings is still open:
     * the new theme_revision is read first (resetting on-TV choices, as after a push), the owner's layout choices
     * ({@link #KEPT}) and tile order are put back, then the name is saved and the settings revision moves, so Home rebuilds at its next resume. Call off the main thread.
     */
    static synchronized void pick(Context app, String name) throws IOException {
        SharedPreferences choices = app.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        Map<String, Object> kept = kept(choices.getAll());
        File orderFile = Order.file(app);
        Order order = Order.load(orderFile);
        Config before = Config.load(app);
        apply(app, name);
        Config config = Config.load(app);
        SharedPreferences.Editor e = choices.edit();
        // Unlike a push, a pick keeps what the owner set on the TV: only the wallpaper goes with the theme.
        for (Map.Entry<String, Object> k : kept.entrySet()) {
            Object v = k.getValue();
            if (v instanceof Integer) e.putInt(k.getKey(), (Integer) v);
            else if (v instanceof Boolean) e.putBoolean(k.getKey(), (Boolean) v);
            else if (v instanceof String) e.putString(k.getKey(), (String) v);
        }
        Order rekeyed = rekey(order, before.dockApps, config.dockApps, config.fillDock, before.columns);
        if (rekeyed != null) Order.save(orderFile, rekeyed);
        if (name == null) e.remove(CHOICE_KEY);
        else e.putString(CHOICE_KEY, name);
        e.putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).commit();
    }

    /** The picture the theme picker shows for [name] while it has focus: wallpaper.jpg, else its first collection image. */
    static String previewAsset(String name, String[] top, String[] wallpapers) {
        String base = ROOT + "/" + name + "/";
        if (top != null && Arrays.asList(top).contains(Config.WALLPAPER_NAME)) return base + Config.WALLPAPER_NAME;
        if (wallpapers == null) return null;
        String[] sorted = wallpapers.clone();
        Arrays.sort(sorted);
        for (String w : sorted) if (ThemeFiles.collectionImage(w)) return base + ThemeFiles.WALLPAPERS + "/" + w;
        return null;
    }

    /** [name]'s preview picture, decoded at about [width] px wide, or null (Built-in, no picture, unreadable). */
    static Bitmap preview(Context ctx, String name, int width) {
        if (name == null) return null;
        AssetManager assets = ctx.getAssets();
        try {
            String path = previewAsset(name, assets.list(ROOT + "/" + name), assets.list(ROOT + "/" + name + "/" + ThemeFiles.WALLPAPERS));
            if (path == null) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = assets.open(path)) { BitmapFactory.decodeStream(in, null, o); }
            o.inSampleSize = 1;
            while (o.outWidth / (o.inSampleSize * 2) >= width) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            try (InputStream in = assets.open(path)) { return BitmapFactory.decodeStream(in, null, o); }
        } catch (IOException e) {
            return null;
        }
    }

    /** Choices Launcher settings saves that a theme pick keeps (the wallpaper choice indexes the old theme's). */
    static final List<String> KEPT = Arrays.asList("columns", Config.ROWS_BELOW_DOCK_KEY, "animations",
            "advanced_effects", Config.DOCK_OPACITY_KEY, Config.CLOCK_FORMAT_KEY);

    static Map<String, Object> kept(Map<String, ?> choices) {
        Map<String, Object> kept = new HashMap<>();
        for (String k : KEPT) if (choices.get(k) != null) kept.put(k, choices.get(k));
        return kept;
    }

    /**
     * The owner's tile order under the new theme's dock_apps, or null when there is none or it no longer applied.
     * An order saved with every dock slot filled (docked -1) records its dock size, the first [oldColumns] tiles, when
     * the new theme leaves slots free: else the dock would be worked out from the new dock_apps against the old order.
     */
    static Order rekey(Order order, List<String> oldDock, List<String> newDock, boolean newFillDock, int oldColumns) {
        if (order == null || !order.dock.equals(Order.dockKey(oldDock)) || oldDock.equals(newDock)) return null;
        int docked = order.docked < 0 && !newFillDock ? Math.min(oldColumns, order.keys.size()) : order.docked;
        return new Order(Order.dockKey(newDock), order.keys, docked);
    }

    /**
     * Puts [name]'s files in place of the current theme's. Everything is copied to a staging folder first, so a
     * failed copy (a full disk) leaves the current theme as it was.
     */
    private static void apply(Context ctx, String name) throws IOException {
        File dir = Config.dir(ctx);
        if (dir == null) throw new IOException("no external files dir");
        File stage = new File(dir, ".theme_new");
        deleteTree(stage);
        if (!stage.mkdirs()) throw new IOException("can't make " + stage);
        try {
            if (name != null) {
                AssetManager assets = ctx.getAssets();
                String base = ROOT + "/" + name;
                copy(assets, base + "/" + Config.FILE_NAME, new File(stage, Config.FILE_NAME));
                String[] top = assets.list(base);
                if (top != null && Arrays.asList(top).contains(Config.WALLPAPER_NAME)) {
                    copy(assets, base + "/" + Config.WALLPAPER_NAME, new File(stage, Config.WALLPAPER_NAME));
                }
                String[] images = assets.list(base + "/" + ThemeFiles.WALLPAPERS);
                if (images != null && images.length > 0) {
                    File walls = new File(stage, ThemeFiles.WALLPAPERS);
                    if (!walls.mkdirs()) throw new IOException("can't make " + walls);
                    for (String image : images) {
                        if (!ThemeFiles.collectionImage(image) && !WallpaperCaptions.FILE_NAME.equals(image)) continue;
                        copy(assets, base + "/" + ThemeFiles.WALLPAPERS + "/" + image, new File(walls, image));
                    }
                }
            }
        } catch (IOException e) {
            deleteTree(stage);
            throw e;
        }
        // The swap: renames inside dir, which the launcher owns (even over a wallpapers/ left by an adb push).
        File wallpapers = new File(dir, ThemeFiles.WALLPAPERS);
        File old = new File(dir, ".wallpapers_old");
        deleteTree(old);
        if (wallpapers.exists() && !wallpapers.renameTo(old)) deleteTree(wallpapers);
        for (String f : new String[]{Config.FILE_NAME, Config.WALLPAPER_NAME}) {
            delete(new File(dir, f));
            File staged = new File(stage, f);
            if (staged.isFile() && !staged.renameTo(new File(dir, f))) throw new IOException("can't move " + f);
        }
        File stagedWalls = new File(stage, ThemeFiles.WALLPAPERS);
        if (stagedWalls.isDirectory() && !stagedWalls.renameTo(wallpapers)) throw new IOException("can't move wallpapers");
        deleteTree(stage);
        deleteTree(old);
        try (OutputStream out = new FileOutputStream(new File(dir, "theme_revision"))) {
            out.write(UUID.randomUUID().toString().getBytes("UTF-8"));
        }
    }

    private static void copy(AssetManager assets, String from, File to) throws IOException {
        try (InputStream in = assets.open(from); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    private static void deleteTree(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteTree(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private static void delete(File f) {
        if (f.isFile()) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }
}
