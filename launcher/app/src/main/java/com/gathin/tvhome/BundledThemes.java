package com.gathin.tvhome;

import android.content.Context;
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

    /** Puts [name]'s files in place of the current theme's; null removes the theme (back to config.xml). */
    static void apply(Context ctx, String name) throws IOException {
        File dir = Config.dir(ctx);
        if (dir == null) throw new IOException("no external files dir");
        File wallpapers = new File(dir, ThemeFiles.WALLPAPERS);
        delete(new File(dir, Config.FILE_NAME));
        delete(new File(dir, Config.WALLPAPER_NAME));
        File[] old = wallpapers.listFiles();
        if (old != null) for (File f : old) delete(f);
        if (name != null) {
            AssetManager assets = ctx.getAssets();
            String base = ROOT + "/" + name;
            copy(assets, base + "/" + Config.FILE_NAME, new File(dir, Config.FILE_NAME));
            String[] top = assets.list(base);
            if (top != null && Arrays.asList(top).contains(Config.WALLPAPER_NAME)) {
                copy(assets, base + "/" + Config.WALLPAPER_NAME, new File(dir, Config.WALLPAPER_NAME));
            }
            String[] images = assets.list(base + "/" + ThemeFiles.WALLPAPERS);
            if (images != null && images.length > 0) {
                if (!wallpapers.isDirectory() && !wallpapers.mkdirs()) throw new IOException("can't make " + wallpapers);
                for (String image : images) {
                    if (!ThemeFiles.collectionImage(image) && !WallpaperCaptions.FILE_NAME.equals(image)) continue;
                    copy(assets, base + "/" + ThemeFiles.WALLPAPERS + "/" + image, new File(wallpapers, image));
                }
            }
        }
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

    private static void delete(File f) {
        if (f.isFile()) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }
}
