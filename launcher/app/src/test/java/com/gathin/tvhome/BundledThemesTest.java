package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;

import org.junit.Test;

public class BundledThemesTest {
    private static final File ROOT = new File("src/main/assets/themes");

    @Test public void labelsReadAsWords() {
        assertEquals("Istanbul v2", BundledThemes.label("istanbul_v2"));
        assertEquals("Midnight glass", BundledThemes.label("midnight-glass"));
    }

    /** Every bundled file is one the picker copies: a config.json, and pictures ThemeFiles accepts. */
    @Test public void everyBundledThemeHasAConfigAndAcceptedPictures() throws Exception {
        File[] themes = ROOT.listFiles(File::isDirectory);
        assertTrue("no bundled themes in " + ROOT.getAbsolutePath(), themes != null && themes.length >= 35);
        for (File theme : themes) {
            File config = new File(theme, Config.FILE_NAME);
            assertTrue(theme.getName() + " has no config.json", config.isFile());
            assertTrue(theme.getName() + "'s config.json is over 64 KB", config.length() <= 65536);
            File[] images = new File(theme, ThemeFiles.WALLPAPERS).listFiles();
            if (images == null) continue;
            for (File image : images) {
                assertTrue(theme.getName() + "/" + image.getName(),
                        ThemeFiles.collectionImage(image.getName()) || WallpaperCaptions.FILE_NAME.equals(image.getName()));
            }
        }
    }

    /** Icons per row and the other layout choices survive a theme pick; the wallpaper choice does not. */
    @Test public void aPickKeepsLayoutChoicesButNotTheWallpaper() {
        java.util.Map<String, Object> choices = new java.util.HashMap<>();
        choices.put("columns", 6);
        choices.put(Config.ROWS_BELOW_DOCK_KEY, 2);
        choices.put(Config.WALLPAPER_CHOICE_KEY, "3");
        choices.put(BundledThemes.CHOICE_KEY, "aurora");
        java.util.Map<String, Object> kept = BundledThemes.kept(choices);
        assertEquals(6, kept.get("columns"));
        assertEquals(2, kept.get(Config.ROWS_BELOW_DOCK_KEY));
        assertEquals(2, kept.size());
    }

    @Test public void theTileOrderFollowsTheNewDock() {
        java.util.List<String> a = java.util.Arrays.asList("com.netflix.ninja"), b = java.util.Arrays.asList("com.google.android.youtube.tv");
        Order saved = new Order(Order.dockKey(a), java.util.Arrays.asList("x/.A", "y/.B"), 1);
        Order moved = BundledThemes.rekey(saved, a, b, true, 4);
        assertEquals(Order.dockKey(b), moved.dock);
        assertEquals(saved.keys, moved.keys);
        assertEquals(1, moved.docked);
        assertEquals(null, BundledThemes.rekey(saved, b, a, true, 4));     // it no longer applied: leave it ignored
        assertEquals(null, BundledThemes.rekey(saved, a, a, true, 4));     // same dock: nothing to rewrite
        assertEquals(null, BundledThemes.rekey(null, a, b, true, 4));
    }

    /** The picker previews every bundled theme that ships a picture with one of them; the rest show black, as on Home. */
    @Test public void everyBundledThemeWithAPictureHasAPreview() {
        for (File theme : ROOT.listFiles(File::isDirectory)) {
            String[] walls = new File(theme, ThemeFiles.WALLPAPERS).list();
            boolean pictures = new File(theme, Config.WALLPAPER_NAME).isFile() || (walls != null && walls.length > 0);
            String path = BundledThemes.previewAsset(theme.getName(), theme.list(), walls);
            assertEquals(theme.getName(), pictures, path != null && new File(ROOT.getParentFile(), path).isFile());
        }
    }

    /** A full-dock order moving to a fill_dock false theme keeps the dock the owner saw, not the new dock_apps. */
    @Test public void aFullDockOrderRecordsItsDockForAThemeWithFreeSlots() {
        java.util.List<String> a = java.util.Arrays.asList("com.netflix.ninja"), b = java.util.Arrays.asList("com.google.android.youtube.tv");
        java.util.List<String> keys = java.util.Arrays.asList("p/.A", "q/.B", "r/.C", "s/.D", "t/.E", "u/.F");
        Order full = new Order(Order.dockKey(a), keys, -1);
        assertEquals(5, BundledThemes.rekey(full, a, b, false, 5).docked);
        assertEquals(-1, BundledThemes.rekey(full, a, b, true, 5).docked);
        assertEquals(2, BundledThemes.rekey(new Order(Order.dockKey(a), keys.subList(0, 2), -1), a, b, false, 5).docked);
        assertEquals(3, BundledThemes.rekey(new Order(Order.dockKey(a), keys, 3), a, b, false, 5).docked);
    }
}
