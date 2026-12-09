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
}
