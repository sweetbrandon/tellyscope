package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Locale;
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
     * the new theme_revision is read first (resetting on-TV choices, as after a push), then the name is saved and
     * the settings revision moves, so Home rebuilds at its next resume. Call off the main thread.
     */
    static synchronized void pick(Context app, String name) throws IOException {
        apply(app, name);
        Config.load(app);
        SharedPreferences choices = app.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor e = choices.edit();
        if (name == null) e.remove(CHOICE_KEY);
        else e.putString(CHOICE_KEY, name);
        e.putLong(Config.SETTINGS_REVISION_KEY, choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).commit();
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
