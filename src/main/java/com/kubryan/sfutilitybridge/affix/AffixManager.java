package com.kubryan.sfutilitybridge.affix;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 裝備詞綴與寶石系統總控管理器（Part 1）。
 */
public final class AffixManager implements BridgeModule {

    private final SFUtilityBridge plugin;
    private final AffixConfig config;
    private final AffixItemCodec codec;
    private final GemItemCodec gemCodec;
    private final AffixEssenceCodec essenceCodec;
    private final AffixAttributeManager attributeManager;
    private final AffixCombatListener combatListener;
    private final AffixProtectionListener protectionListener;
    private final AffixSourceListener sourceListener;
    private final AffixDropVisualService dropVisualService;
    private final LockedSlotSession lockedSlots;
    private final ReforgeSeedStore seedStore;

    public AffixManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = new AffixConfig();
        this.config.load(plugin.getConfig());
        this.codec = new AffixItemCodec(plugin, config);
        this.gemCodec = new GemItemCodec(plugin, config);
        this.essenceCodec = new AffixEssenceCodec(plugin);
        this.attributeManager = new AffixAttributeManager(plugin, config, codec);
        this.combatListener = new AffixCombatListener(plugin, config, codec, attributeManager);
        this.protectionListener = new AffixProtectionListener(plugin, config, codec, gemCodec, attributeManager);
        this.sourceListener = new AffixSourceListener(plugin, config, codec, attributeManager, essenceCodec);
        this.dropVisualService = new AffixDropVisualService(plugin, config, codec, attributeManager);
        this.lockedSlots = new LockedSlotSession();
        this.seedStore = new ReforgeSeedStore(plugin);
    }

    @Override
    public String id() {
        return "affix";
    }

    @Override
    public String displayName() {
        return "裝備詞綴與寶石系統";
    }

    public boolean isEnabled() {
        return config.isEnabled();
    }

    public void start() {
        seedStore.initialize();
        dropVisualService.start();
        combatListener.start();
    }

    public void registerEvents(PluginManager pm) {
        pm.registerEvents(combatListener, plugin);
        pm.registerEvents(protectionListener, plugin);
        pm.registerEvents(sourceListener, plugin);
        pm.registerEvents(dropVisualService, plugin);
        pm.registerEvents(lockedSlots, plugin);
    }

    public void registerSlimefunItems() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        new AffixSlimefunRegistry(plugin, this).register();
    }

    @Override
    public void reload() {
        config.load(plugin.getConfig());
    }

    public void shutdown() {
        combatListener.stop();
        dropVisualService.shutdown();
        lockedSlots.clearAll();
        seedStore.shutdown();
    }

    public AffixConfig getConfig() {
        return config;
    }

    public AffixItemCodec getCodec() {
        return codec;
    }

    public GemItemCodec getGemCodec() {
        return gemCodec;
    }

    public AffixEssenceCodec getEssenceCodec() {
        return essenceCodec;
    }

    public AffixAttributeManager getAttributeManager() {
        return attributeManager;
    }

    public AffixCombatListener getCombatListener() {
        return combatListener;
    }

    public LockedSlotSession getLockedSlots() {
        return lockedSlots;
    }

    public ReforgeSeedStore getSeedStore() {
        return seedStore;
    }

    public boolean isSlotLocked(UUID playerId, int slot) {
        return lockedSlots.isLocked(playerId, slot);
    }

    public void syncItemAttributesAndLore(ItemStack item) {
        attributeManager.syncAttributes(item);
    }

    public void openReforgeTable(Player player) {
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isAvailableFor(player)) {
            if (plugin.getBedrockFormManager().openAffixReforgeForm(player)) {
                return;
            }
        }
        new ReforgeGui(plugin, player, this).open();
    }

    public void openSocketTable(Player player) {
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isAvailableFor(player)) {
            if (plugin.getBedrockFormManager().openAffixSocketForm(player)) {
                return;
            }
        }
        new SocketGui(plugin, player, this).open();
    }

    public void openSalvageTable(Player player) {
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isAvailableFor(player)) {
            if (plugin.getBedrockFormManager().openAffixSalvageForm(player)) {
                return;
            }
        }
        new SalvageGui(plugin, player, this).open();
    }

    /**
     * 執行指定檔位的詞綴重鑄（驗證材料、扣除青金石與經驗等級、寫入詞綴並推進種子、保留既有寶石）。
     *
     * @return 成功回傳 {@code null}，失敗回傳錯誤訊息。
     */
    public String performReforge(Player player, int inventorySlot, int tierIndex, int worldTierBonus) {
        ItemStack target = player.getInventory().getItem(inventorySlot);
        if (target == null || target.getType().isAir()) {
            return "目標槽位裝備已不存在。";
        }
        if (attributeManager.isInsuredBroken(target)) {
            return "裝備處於耐久保險待修復狀態，無法重鑄。";
        }
        EquipCategory cat = EquipCategory.classify(target, config.getSlimefunWhitelist());
        if (cat == null) {
            return "此物品不支援詞綴重鑄。";
        }
        int lapisCost = config.getReforgeLapisCost(tierIndex);
        int levelCost = config.getReforgeLevelCost(tierIndex);
        int dustCost = config.getReforgeGemDustCost(tierIndex);
        AffixEssenceTier essenceTier = config.getReforgeEssenceTier(tierIndex);
        int essenceCost = config.isSalvageEnabled() && essenceTier != null ? config.getReforgeEssenceCost(tierIndex) : 0;
        if (player.getLevel() < levelCost) {
            return "經驗等級不足（需要 " + levelCost + " 級）。";
        }
        if (ReforgeGui.countMaterial(player, Material.LAPIS_LAZULI) < lapisCost) {
            return "青金石數量不足（需要 " + lapisCost + " 個）。";
        }
        var apotheosis = plugin.getApotheosisManager();
        if (dustCost > 0 && apotheosis != null && apotheosis.getConfig().isGemCrushingEnabled()) {
            int ownedDust = apotheosis.getGemDustCodec().countInInventory(player);
            if (ownedDust < dustCost) {
                return "詞綴寶石粉不足（需要 " + dustCost + " 份，可用鐵砧砸碎寶石或在拆解台分解取得）。";
            }
        }
        if (essenceCost > 0 && essenceCodec.countInInventory(player, essenceTier) < essenceCost) {
            return "詞綴材料不足（需要 " + essenceTier.getDisplayName() + " &c×" + essenceCost + "，請至 SFU 拆解台分解詞綴裝或 4 合 1 升階）。";
        }

        // 扣除消耗
        consumePlainMaterial(player, Material.LAPIS_LAZULI, lapisCost);
        if (dustCost > 0 && apotheosis != null && apotheosis.getConfig().isGemCrushingEnabled()) {
            apotheosis.getGemDustCodec().consumeFromInventory(player, dustCost);
        }
        if (essenceCost > 0) {
            essenceCodec.consumeFromInventory(player, essenceTier, essenceCost);
        }
        player.setLevel(Math.max(0, player.getLevel() - levelCost));

        long baseSeed = seedStore.getOrCreateSeed(player.getUniqueId());
        long optionSeed = ReforgeGui.computeOptionSeed(baseSeed, target.getType(), tierIndex);
        AffixData rolled = AffixItemCodec.rollDeterministic(
                optionSeed, cat, target.getType(), config, config.getReforgeRarityBias(tierIndex), worldTierBonus
        );

        // 保留既有已鑲嵌寶石與不低於現有數量的槽位
        AffixData oldData = codec.read(target);
        List<AffixData.SocketedGem> preservedGems = oldData != null ? oldData.gems() : List.of();
        int finalSockets = Math.max(rolled.socketCount(), preservedGems.size());
        AffixData merged = new AffixData(rolled.rarity(), rolled.rolls(), finalSockets, preservedGems);

        codec.write(target, merged);
        attributeManager.syncAttributes(target);
        player.getInventory().setItem(inventorySlot, target);
        seedStore.advanceSeed(player.getUniqueId());
        return null;
    }

    public String socketGemFromSlot(Player player, int equipSlot, int gemSlot) {
        ItemStack equip = player.getInventory().getItem(equipSlot);
        ItemStack gemStack = player.getInventory().getItem(gemSlot);
        if (equip == null || equip.getType().isAir()) {
            return "目標裝備已不存在。";
        }
        if (attributeManager.isInsuredBroken(equip)) {
            return "裝備處於耐久保險待修復狀態，無法鑲嵌寶石。";
        }
        AffixData.SocketedGem gem = gemCodec.readGem(gemStack);
        if (gem == null) {
            return "選取的物品不是有效的詞綴寶石。";
        }
        AffixData data = codec.read(equip);
        if (data == null || data.emptySockets() <= 0) {
            return "此裝備沒有剩餘的空寶石槽，請先擴充槽位。";
        }

        // 扣除 1 顆寶石
        if (gemStack.getAmount() <= 1) {
            player.getInventory().setItem(gemSlot, null);
        } else {
            gemStack.setAmount(gemStack.getAmount() - 1);
            player.getInventory().setItem(gemSlot, gemStack);
        }

        List<AffixData.SocketedGem> nextGems = new ArrayList<>(data.gems());
        nextGems.add(gem);
        codec.write(equip, data.withGems(nextGems));
        attributeManager.syncAttributes(equip);
        player.getInventory().setItem(equipSlot, equip);
        return null;
    }

    public String unsocketGem(Player player, int equipSlot, int gemIndex) {
        ItemStack equip = player.getInventory().getItem(equipSlot);
        if (equip == null || equip.getType().isAir()) {
            return "目標裝備已不存在。";
        }
        AffixData data = codec.read(equip);
        if (data == null || gemIndex < 0 || gemIndex >= data.gems().size()) {
            return "該槽位目前沒有鑲嵌寶石。";
        }
        int cost = config.getSocketRemoveLevelCost();
        if (player.getLevel() < cost) {
            return "經驗等級不足（拆下寶石需要 " + cost + " 級）。";
        }
        player.setLevel(Math.max(0, player.getLevel() - cost));

        List<AffixData.SocketedGem> nextGems = new ArrayList<>(data.gems());
        AffixData.SocketedGem removed = nextGems.remove(gemIndex);
        codec.write(equip, data.withGems(nextGems));
        attributeManager.syncAttributes(equip);
        player.getInventory().setItem(equipSlot, equip);

        ItemStack gemItem = gemCodec.createGem(removed.type(), removed.purity(), 1);
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(gemItem);
        for (ItemStack leftover : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
        return null;
    }

    public String addSocketSlot(Player player, int equipSlot) {
        ItemStack equip = player.getInventory().getItem(equipSlot);
        if (equip == null || equip.getType().isAir()) {
            return "目標裝備已不存在。";
        }
        if (attributeManager.isInsuredBroken(equip)) {
            return "裝備處於耐久保險待修復狀態，無法開槽。";
        }
        EquipCategory cat = EquipCategory.classify(equip, config.getSlimefunWhitelist());
        if (cat == null) {
            return "此物品不支援寶石槽位。";
        }
        AffixData data = codec.read(equip);
        int currentSockets = data != null ? data.socketCount() : 0;
        if (currentSockets >= 3) {
            return "此裝備已達最大寶石槽上限（3 格）。";
        }
        int cost = config.getSocketAddLevelCost();
        if (player.getLevel() < cost) {
            return "經驗等級不足（需要 " + cost + " 級）。";
        }
        if (ReforgeGui.countMaterial(player, Material.AMETHYST_BLOCK) < 1) {
            return "需要 1 個紫水晶塊。";
        }
        consumePlainMaterial(player, Material.AMETHYST_BLOCK, 1);
        player.setLevel(Math.max(0, player.getLevel() - cost));

        AffixData next = (data == null)
                ? new AffixData(AffixRarity.COMMON, List.of(), 1, List.of())
                : data.withSocketCount(currentSockets + 1);
        codec.write(equip, next);
        attributeManager.syncAttributes(equip);
        player.getInventory().setItem(equipSlot, equip);
        return null;
    }

    /**
     * 安全拆解詞綴裝備（自動退回已鑲嵌寶石）或整組詞綴寶石（轉為寶石粉）。
     * 回傳以 {@code "ERR:"} 開頭表示失敗，否則為成功提示訊息。
     */
    public String performSalvage(Player player, int inventorySlot) {
        if (!config.isSalvageEnabled()) {
            return "ERR:詞綴拆解系統目前已停用。";
        }
        ItemStack target = player.getInventory().getItem(inventorySlot);
        if (target == null || target.getType().isAir()) {
            return "ERR:目標槽位物品已不存在。";
        }
        if (attributeManager.isInsuredBroken(target)) {
            return "ERR:裝備處於耐久保險待修復狀態，無法拆解。";
        }

        // 分支 A：整組寶石 → 詞綴寶石粉
        AffixData.SocketedGem gem = gemCodec.readGem(target);
        if (gem != null) {
            var apotheosis = plugin.getApotheosisManager();
            int stackAmount = target.getAmount();
            int totalYield = (apotheosis != null)
                    ? com.kubryan.sfutilitybridge.apotheosis.GemDustCodec.computeTotalYield(gem.purity(), stackAmount, apotheosis.getConfig())
                    : stackAmount;
            player.getInventory().setItem(inventorySlot, null);
            if (apotheosis != null) {
                giveOrDrop(player, apotheosis.getGemDustCodec().createDust(totalYield), totalYield);
            }
            return "已拆解寶石 ×" + stackAmount + "，獲得 &d詞綴寶石粉 ×" + totalYield + "&a。";
        }

        // 分支 B：詞綴裝備 → 對應階級詞綴材料 + 安全退回已鑲嵌寶石
        AffixData data = codec.read(target);
        if (data == null) {
            return "ERR:僅支援拆解帶有詞綴的裝備或詞綴寶石。";
        }
        AffixEssenceTier tier = AffixEssenceTier.forRarity(data.rarity());
        int yield = config.getSalvageYield(data.rarity());
        List<AffixData.SocketedGem> refundGems = new ArrayList<>(data.gems());

        player.getInventory().setItem(inventorySlot, null);
        for (AffixData.SocketedGem g : refundGems) {
            giveOrDropSingle(player, gemCodec.createGem(g.type(), g.purity(), 1));
        }
        giveOrDrop(player, essenceCodec.createEssence(tier, 1), yield);

        String msg = "已拆解 " + data.rarity().getColoredName() + " &a裝備，獲得 " + tier.getDisplayName() + " &f×" + yield;
        if (!refundGems.isEmpty()) {
            msg += " &b（已退回 " + refundGems.size() + " 顆寶石）";
        }
        return msg + "&a。";
    }

    /**
     * 4 合 1 升階詞綴材料（LOW → MID、MID → HIGH）。
     */
    public String upgradeEssence(Player player, AffixEssenceTier from) {
        if (!config.isSalvageEnabled()) {
            return "詞綴拆解系統目前已停用。";
        }
        AffixEssenceTier next = (from != null) ? from.nextTier() : null;
        if (next == null) {
            return "已達最高階級，無法繼續升階。";
        }
        int ratio = AffixEssenceTier.UPGRADE_RATIO;
        if (essenceCodec.countInInventory(player, from) < ratio) {
            return "材料不足（需要 " + from.getDisplayName() + " &c×" + ratio + "）。";
        }
        essenceCodec.consumeFromInventory(player, from, ratio);
        giveOrDropSingle(player, essenceCodec.createEssence(next, 1));
        return null;
    }

    private static void giveOrDrop(Player player, ItemStack template, int totalAmount) {
        int remaining = totalAmount;
        int maxStack = Math.max(1, template.getMaxStackSize());
        while (remaining > 0) {
            int give = Math.min(remaining, maxStack);
            ItemStack part = template.clone();
            part.setAmount(give);
            giveOrDropSingle(player, part);
            remaining -= give;
        }
    }

    private static void giveOrDropSingle(Player player, ItemStack stack) {
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
        for (ItemStack leftover : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }

    private static void consumePlainMaterial(Player player, Material material, int amount) {
        int remaining = amount;
        ItemStack[] storage = player.getInventory().getStorageContents();
        for (int i = 0; i < storage.length && remaining > 0; i++) {
            ItemStack s = storage[i];
            if (s != null && s.getType() == material && !s.hasItemMeta()) {
                int take = Math.min(remaining, s.getAmount());
                remaining -= take;
                if (s.getAmount() <= take) {
                    storage[i] = null;
                } else {
                    s.setAmount(s.getAmount() - take);
                }
            }
        }
        player.getInventory().setStorageContents(storage);
    }
}
