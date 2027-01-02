package com.kubryan.sfutilitybridge.music;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 3 復古木質純視覺自動降級、設定解析與基岩 FormImage 路徑推導單元測試（QA 護欄 5）。
 */
class MusicMenuVisualFallbackTest {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void degradesCleanlyWhenPackNotLoaded() {
        Component title = MusicMenu.buildMenuTitle(false, "&d&l♪ 音樂播放器");
        String plain = PLAIN.serialize(title);

        assertEquals("♪ 音樂播放器", plain);
        assertFalse(plain.contains(MusicMenu.GLYPH_BG), "未載入材質包時標題不可含 \\uE100");
        assertFalse(plain.contains(MusicMenu.GLYPH_SHIFT_LEFT_8), "未載入材質包時標題不可含 \\uF808");
        assertFalse(plain.contains(MusicMenu.GLYPH_SHIFT_REWIND_TITLE), "未載入材質包時標題不可含 \\uF829");

        assertNull(MusicMenu.resolveItemModelKey(false, "sfutilitybridge:music/tab_all"));
        assertNull(MusicMenu.resolveItemModelKey(false, MusicMenu.MODEL_EMPTY));
        assertNull(MusicMenu.resolveItemModelKey(false, "sfutilitybridge:music/cover_jaychou"));
    }

    @Test
    void appliesBitmapFontTitleAndItemModelsWhenPackLoaded() {
        Component title = MusicMenu.buildMenuTitle(true, "&d&l♪ 音樂播放器");
        String plain = PLAIN.serialize(title);

        assertTrue(plain.contains(MusicMenu.GLYPH_SHIFT_LEFT_8), "載入材質包時應包含左移位移字元 \\uF808");
        assertTrue(plain.contains(MusicMenu.GLYPH_BG), "載入材質包時應包含底圖字元 \\uE100");
        assertTrue(plain.contains(MusicMenu.GLYPH_SHIFT_REWIND_TITLE), "載入材質包時應包含標題回推字元 \\uF829");
        assertTrue(plain.contains("♪ 音樂播放器"), "底圖後應保留疊加標題文字");

        assertEquals(2, title.children().size());
        assertEquals(MusicMenu.MUSIC_UI_FONT, title.children().get(0).font());

        assertEquals("sfutilitybridge:music/cover_jaychou",
                MusicMenu.resolveItemModelKey(true, "  SFUtilityBridge:Music/Cover_JayChou  "));
        assertNull(MusicMenu.resolveItemModelKey(true, "   "));
        assertNull(MusicMenu.resolveItemModelKey(true, null));
    }

    @Test
    void parsesVisualResourcePackConfigAndIconModels() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("music.enabled", true);
        cfg.set("music.resource-pack.java-ui-pack-assumed-loaded", true);
        cfg.set("music.resource-pack.bedrock-form-images-enabled", false);
        cfg.set("music.playlists.vanilla_classics.title", "&b原版唱片精選");
        cfg.set("music.playlists.vanilla_classics.icon", "JUKEBOX");
        cfg.set("music.playlists.vanilla_classics.icon-model", "sfutilitybridge:music/cover_vinyl");
        cfg.set("music.playlists.vanilla_classics.tracks", java.util.List.of("disc_cat"));
        cfg.set("music.tracks.disc_cat.title", "&bCat");
        cfg.set("music.tracks.disc_cat.type", "VANILLA");
        cfg.set("music.tracks.disc_cat.source", "music_disc.cat");
        cfg.set("music.tracks.disc_cat.icon-model", "sfutilitybridge:music/cover_vinyl");

        MusicConfig parsed = MusicConfig.from(cfg);
        assertTrue(parsed.javaUiPackAssumedLoaded());
        assertFalse(parsed.bedrockFormImagesEnabled());
        assertTrue(MusicMenu.isJavaVisualPackLoaded(null, null, parsed));
        assertEquals("sfutilitybridge:music/cover_vinyl", parsed.playlists().get("vanilla_classics").iconModel());
        assertEquals("sfutilitybridge:music/cover_vinyl", parsed.tracks().get("disc_cat").iconModel());

        YamlConfiguration defaultsCfg = new YamlConfiguration();
        MusicConfig defaults = MusicConfig.from(defaultsCfg);
        assertFalse(defaults.javaUiPackAssumedLoaded());
        assertTrue(defaults.bedrockFormImagesEnabled());
        assertFalse(MusicMenu.isJavaVisualPackLoaded(null, null, defaults));
    }

    @Test
    void derivesBedrockFormImagePathsSafely() {
        assertEquals("textures/items/sfutilitybridge/music/cover_jaychou.png",
                MusicModels.toBedrockFormImagePath("sfutilitybridge:music/cover_jaychou"));
        assertEquals("textures/items/sfutilitybridge/music/btn_prev.png",
                MusicModels.toBedrockFormImagePath("music/btn_prev"));
        assertEquals("textures/items/sfutilitybridge/music/tab_all.png",
                MusicModels.toBedrockFormImagePath("textures/items/sfutilitybridge/music/tab_all.png"));
        assertNull(MusicModels.toBedrockFormImagePath("minecraft:music_disc_cat"));
        assertNull(MusicModels.toBedrockFormImagePath("sfutilitybridge:../secret"));
        assertNull(MusicModels.toBedrockFormImagePath(" "));
        assertNull(MusicModels.toBedrockFormImagePath(null));
    }
}
