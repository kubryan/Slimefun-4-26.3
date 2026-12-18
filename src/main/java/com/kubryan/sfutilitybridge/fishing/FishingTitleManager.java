package com.kubryan.sfutilitybridge.fishing;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.node.types.PrefixNode;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 生態釣魚稱號與 LuckPerms 前綴堆疊整合（軟依賴，未安裝 LuckPerms 時安全略過不報錯）。
 * <ul>
 *     <li>門檻依當期啟用魚種總數動態計算（目前 31 條：8 / 16 / 24 / 31）。</li>
 *     <li>使用獨立低優先權（預設 {@code 10}）之 {@link PrefixNode}，絕不覆寫玩家原有權限組前綴。</li>
 * </ul>
 */
public final class FishingTitleManager {

    public enum FishingTitle {
        ANGLER_APPRENTICE("angler_apprentice", "垂釣學徒", "&a[垂釣學徒] ", 0.25),
        ECOLOGY_FISHER("ecology_fisher", "生態漁夫", "&b[生態漁夫] ", 0.50),
        MASTER_COLLECTOR("master_collector", "秘境釣師", "&5[秘境釣師] ", 0.78),
        OCEAN_SOVEREIGN("ocean_sovereign", "萬海圖鑑大師", "&6[萬海大師] ", 1.00);

        private final String id;
        private final String displayName;
        private final String prefix;
        private final double progressRatio;

        FishingTitle(String id, String displayName, String prefix, double progressRatio) {
            this.id = id;
            this.displayName = displayName;
            this.prefix = prefix;
            this.progressRatio = progressRatio;
        }

        public String getId() { return id; }
        public String getDisplayName() { return displayName; }
        public String getPrefix() { return prefix; }

        public int requiredSpecies(int activeTotal) {
            return Math.max(1, (int) Math.round(activeTotal * progressRatio));
        }

        public static FishingTitle fromId(String id) {
            if (id == null || id.isBlank()) return null;
            for (FishingTitle t : values()) {
                if (t.id.equalsIgnoreCase(id.trim())) return t;
            }
            return null;
        }
    }

    private final SFUtilityBridge plugin;
    private final FishingConfig config;
    private final FishingCodexRepository repository;

    public FishingTitleManager(SFUtilityBridge plugin, FishingConfig config, FishingCodexRepository repository) {
        this.plugin = plugin;
        this.config = config;
        this.repository = repository;
    }

    public List<FishingTitle> getUnlockedTitles(UUID playerId) {
        int activeTotal = FishSpecies.getActiveSpecies().size();
        int unlockedCount = repository.getUniqueUnlockedCount(playerId);
        List<FishingTitle> result = new ArrayList<>();
        for (FishingTitle t : FishingTitle.values()) {
            if (unlockedCount >= t.requiredSpecies(activeTotal)) {
                result.add(t);
            }
        }
        return result;
    }

    public FishingTitle getHighestUnlocked(UUID playerId) {
        List<FishingTitle> list = getUnlockedTitles(playerId);
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    public void selectAndApplyTitle(Player player, FishingTitle title) {
        if (player == null) {
            return;
        }
        repository.setSelectedTitle(player.getUniqueId(), title == null ? "" : title.getId());
        applyPrefixToLuckPerms(player.getUniqueId(), title);
    }

    public void syncPlayerTitle(Player player) {
        if (player == null) {
            return;
        }
        String stored = repository.getSelectedTitle(player.getUniqueId());
        FishingTitle effective;
        if (stored == null) {
            effective = getHighestUnlocked(player.getUniqueId());
        } else if (stored.isBlank()) {
            effective = null; // 玩家手動關閉顯示
        } else {
            effective = FishingTitle.fromId(stored);
        }
        applyPrefixToLuckPerms(player.getUniqueId(), effective);
    }

    private void applyPrefixToLuckPerms(UUID playerId, FishingTitle title) {
        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            return;
        }
        try {
            LuckPerms lp = LuckPermsProvider.get();
            int priority = config.getLuckPermsPrefixPriority();
            lp.getUserManager().modifyUser(playerId, (User user) -> {
                // 只清除本系統專屬 priority 的 PrefixNode，不動玩家原權限組前綴
                user.data().clear(node -> node.getType() == NodeType.PREFIX
                        && node instanceof PrefixNode pn
                        && pn.getPriority() == priority);
                if (title != null) {
                    user.data().add(PrefixNode.builder(title.getPrefix(), priority).build());
                }
            });
        } catch (Throwable ignored) {
        }
    }
}
