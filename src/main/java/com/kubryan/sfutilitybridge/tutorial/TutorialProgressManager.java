package com.kubryan.sfutilitybridge.tutorial;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 透過玩家 PersistentDataContainer 保存教學閱讀進度：
 * - 已讀章節 ID 清單（使用穩定 ID，日後插入或調整章節順序不錯位）
 * - 上次閱讀的章節 ID 與頁面 ID
 * - 是否已顯示過首次進服教學提示
 */
public final class TutorialProgressManager {

    private final NamespacedKey readChaptersKey;
    private final NamespacedKey lastChapterKey;
    private final NamespacedKey lastPageKey;
    private final NamespacedKey firstPromptShownKey;

    public TutorialProgressManager(SFUtilityBridge plugin) {
        this.readChaptersKey = new NamespacedKey(plugin, "tutorial_read_chapters");
        this.lastChapterKey = new NamespacedKey(plugin, "tutorial_last_chapter");
        this.lastPageKey = new NamespacedKey(plugin, "tutorial_last_page");
        this.firstPromptShownKey = new NamespacedKey(plugin, "tutorial_first_prompt_shown");
    }

    public Set<String> getReadChapterIds(Player player) {
        if (player == null) {
            return Collections.emptySet();
        }
        String raw = player.getPersistentDataContainer().get(readChaptersKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return Collections.emptySet();
        }
        Set<String> set = new LinkedHashSet<>();
        for (String token : raw.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                set.add(trimmed);
            }
        }
        return set;
    }

    public boolean isChapterRead(Player player, String chapterId) {
        if (player == null || chapterId == null || chapterId.isBlank()) {
            return false;
        }
        return getReadChapterIds(player).contains(chapterId);
    }

    public void markChapterRead(Player player, String chapterId) {
        if (player == null || chapterId == null || chapterId.isBlank()) {
            return;
        }
        Set<String> read = new LinkedHashSet<>(getReadChapterIds(player));
        if (read.add(chapterId)) {
            player.getPersistentDataContainer().set(
                    readChaptersKey,
                    PersistentDataType.STRING,
                    String.join(",", read)
            );
        }
    }

    public String getLastChapterId(Player player) {
        if (player == null) {
            return null;
        }
        return player.getPersistentDataContainer().get(lastChapterKey, PersistentDataType.STRING);
    }

    public String getLastPageId(Player player) {
        if (player == null) {
            return null;
        }
        return player.getPersistentDataContainer().get(lastPageKey, PersistentDataType.STRING);
    }

    public void saveLastProgress(Player player, String chapterId, String pageId) {
        if (player == null || chapterId == null || pageId == null) {
            return;
        }
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        pdc.set(lastChapterKey, PersistentDataType.STRING, chapterId);
        pdc.set(lastPageKey, PersistentDataType.STRING, pageId);
    }

    public boolean hasSeenFirstJoinPrompt(Player player) {
        if (player == null) {
            return true;
        }
        Byte flag = player.getPersistentDataContainer().get(firstPromptShownKey, PersistentDataType.BYTE);
        return flag != null && flag == (byte) 1;
    }

    public void markFirstJoinPromptShown(Player player) {
        if (player == null) {
            return;
        }
        player.getPersistentDataContainer().set(firstPromptShownKey, PersistentDataType.BYTE, (byte) 1);
    }

    public void resetProgress(Player player) {
        if (player == null) {
            return;
        }
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        pdc.remove(readChaptersKey);
        pdc.remove(lastChapterKey);
        pdc.remove(lastPageKey);
    }
}
