package com.kubryan.sfutilitybridge.accessory;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 飾品欄系統總控管理器（Phase 1 + Phase 2 + Phase 3）。
 */
public final class AccessoryManager implements BridgeModule {

    private final SFUtilityBridge plugin;
    private final AccessoryConfig config;
    private final AccessoryRepository repository;
    private final PotionCharmCodec charmCodec;
    private final AccessoryEffectEngine effectEngine;
    /** 防重入鎖：禁止同一玩家同時開啟多個飾品介面 */
    private final Set<UUID> openUiLocks = ConcurrentHashMap.newKeySet();

    public AccessoryManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = new AccessoryConfig();
        this.config.load(plugin.getConfig());
        this.repository = new AccessoryRepository(plugin);
        this.charmCodec = new PotionCharmCodec(plugin);
        this.effectEngine = new AccessoryEffectEngine(plugin, config, repository, charmCodec);
    }

    @Override
    public String id() {
        return "accessory";
    }

    @Override
    public String displayName() {
        return "飾品欄系統（護符／戰鬥／探索）";
    }

    public boolean isFeatureEnabled() {
        return config.isEnabled();
    }

    public void registerEvents(PluginManager pm) {
        pm.registerEvents(charmCodec, plugin);
        pm.registerEvents(effectEngine, plugin);
    }

    public void registerSlimefunItems() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        new AccessorySlimefunRegistry(plugin, config).register();
    }

    public void start() {
        repository.initialize();
        effectEngine.start();
    }

    @Override
    public void reload() {
        config.load(plugin.getConfig());
        for (Player p : Bukkit.getOnlinePlayers()) {
            effectEngine.recalculatePlayerAttributes(p);
        }
    }

    public void shutdown() {
        openUiLocks.clear();
        effectEngine.shutdown();
        repository.shutdown();
    }

    public AccessoryConfig getConfig() { return config; }
    public AccessoryRepository getRepository() { return repository; }
    public PotionCharmCodec getCharmCodec() { return charmCodec; }
    public AccessoryEffectEngine getEffectEngine() { return effectEngine; }

    public void releaseOpenLock(UUID playerId) {
        openUiLocks.remove(playerId);
    }

    public void openHub(Player player) {
        if (effectEngine.isBlockedFromAccessoryUi(player, true)) {
            return;
        }
        // 若玩家當前並未開啟飾品子頁，清除任何殘留鎖定
        if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof AccessoryPageMenu)) {
            openUiLocks.remove(player.getUniqueId());
        }
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isAvailableFor(player)) {
            if (plugin.getBedrockFormManager().openAccessoryHubForm(player)) {
                return;
            }
        }
        new AccessoryHubMenu(plugin, player, this).open();
    }

    public void openPage(Player player, AccessoryPage page) {
        if (effectEngine.isBlockedFromAccessoryUi(player, true)) {
            return;
        }
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isAvailableFor(player)) {
            if (plugin.getBedrockFormManager().openAccessoryPageForm(player, page)) {
                return;
            }
        }
        if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof AccessoryPageMenu)) {
            openUiLocks.remove(player.getUniqueId());
        }
        if (!openUiLocks.add(player.getUniqueId())) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[飾品] 你已經開啟了飾品介面。"));
            return;
        }
        try {
            new AccessoryPageMenu(plugin, player, this, player.getUniqueId(), page, false).open();
        } catch (Throwable ex) {
            openUiLocks.remove(player.getUniqueId());
            throw ex;
        }
    }

    public void openAdminReadOnlyView(Player admin, UUID targetOwnerId, AccessoryPage page) {
        new AccessoryPageMenu(plugin, admin, this, targetOwnerId, page, true).open();
    }

    /**
     * 主執行緒原子交換：將背包內合法飾品裝入對應分頁空位。
     */
    public String equipFromInventory(Player player, AccessoryPage page, int invSlot) {
        ItemStack source = player.getInventory().getItem(invSlot);
        if (source == null || source.getType().isAir() || source.getAmount() != 1) {
            return "請點擊單件可裝入的飾品物品。";
        }
        AccessorySlotType requiredType = resolveSlotTypeForItem(source);
        if (requiredType == null || requiredType.getPage() != page) {
            return "此物品不屬於「" + page.getDisplayName() + "」。";
        }

        AccessoryProfile profile = repository.getOrLoad(player.getUniqueId());
        int targetSlot = -1;
        for (int i = 0; i < page.slotCount(); i++) {
            if (page.slotTypeAt(i) == requiredType && profile.getItem(page, i) == null) {
                targetSlot = i;
                break;
            }
        }
        if (targetSlot < 0) {
            return "「" + requiredType.getLabel() + "」槽位已滿，請先取下舊飾品。";
        }

        // 先清除背包格再寫入飾品欄（原子交換防複製）
        player.getInventory().setItem(invSlot, null);
        profile.setItem(page, targetSlot, source);
        profile.setSlotEnabled(page, targetSlot, true);
        repository.saveProfileAsync(profile);
        effectEngine.recalculatePlayerAttributes(player);
        return null;
    }

    public String unequipToInventory(Player player, AccessoryPage page, int slotIndex) {
        AccessoryProfile profile = repository.getOrLoad(player.getUniqueId());
        ItemStack equipped = profile.getItem(page, slotIndex);
        if (equipped == null || equipped.getType().isAir()) {
            return "該槽位目前沒有裝備任何飾品。";
        }
        if (page == AccessoryPage.CHARM) {
            effectEngine.flushCharmBufferToProfile(player.getUniqueId());
            equipped = profile.getItem(page, slotIndex);
        }
        if (player.getInventory().firstEmpty() == -1) {
            return "背包空間不足，請先清出至少 1 格空位。";
        }
        profile.setItem(page, slotIndex, null);
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(equipped.clone());
        for (ItemStack leftover : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
        repository.saveProfileAsync(profile);
        effectEngine.recalculatePlayerAttributes(player);
        return null;
    }

    public boolean toggleSlot(Player player, AccessoryPage page, int slotIndex) {
        AccessoryProfile profile = repository.getOrLoad(player.getUniqueId());
        boolean next = profile.toggleSlotEnabled(page, slotIndex);
        repository.saveProfileAsync(profile);
        effectEngine.recalculatePlayerAttributes(player);
        return next;
    }

    public String salvageHeldDuplicateRelic(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        AccessoryType type = AccessoryType.fromItem(hand);
        if (type == null || !type.isRelic()) {
            return "請手持一件多餘的探索寶物再點擊分解。";
        }
        if (plugin.getApotheosisManager() == null) {
            return "寶石粉模組尚未就緒。";
        }
        if (hand.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(null);
        } else {
            hand.setAmount(hand.getAmount() - 1);
            player.getInventory().setItemInMainHand(hand);
        }
        ItemStack dust = plugin.getApotheosisManager().getGemDustCodec().createDust(config.getSalvageRelicDustYield());
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(dust);
        for (ItemStack leftover : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
        return null;
    }

    public List<ItemStack> getActiveCombatAccessories(Player player) {
        List<ItemStack> out = new ArrayList<>();
        if (player == null || !config.isEnabled()) {
            return out;
        }
        AccessoryProfile profile = repository.getOrLoad(player.getUniqueId());
        for (int i = 0; i < AccessoryPage.COMBAT.slotCount(); i++) {
            if (!profile.isSlotEnabled(AccessoryPage.COMBAT, i)) continue;
            ItemStack item = profile.getItem(AccessoryPage.COMBAT, i);
            if (item != null && !item.getType().isAir()) {
                out.add(item);
            }
        }
        return out;
    }

    public AccessorySlotType resolveSlotTypeForItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        AccessoryType type = AccessoryType.fromItem(item);
        if (type != null) {
            return type.getSlotType();
        }
        if (charmCodec.isChargedCharm(item)) {
            return AccessorySlotType.CHARM;
        }
        return null;
    }
}
