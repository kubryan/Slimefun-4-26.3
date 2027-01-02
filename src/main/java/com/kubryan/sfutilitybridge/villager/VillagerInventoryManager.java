package com.kubryan.sfutilitybridge.villager;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 類 Tweakeroo 村民背包檢視／編輯器（Shift + 右鍵村民開啟）：
 * - 將村民原生 8 格內部背包封裝為 9 格標準介面（0..7 為真實物品格、8 為資訊鎖定格），Java 與基岩版皆完美相容。
 * - 同一隻村民同時僅允許 1 位玩家開啟，每次操作即時回寫並於死亡／斷線時自動安全關閉，防複製零風險。
 * - 整合領地保護（需 CONTAINER 權限）、自動排除伺服器 NPC，且不與手持拴繩衝突。
 */
public final class VillagerInventoryManager implements Listener {

    private static final int INFO_SLOT = 8;

    private final SFUtilityBridge plugin;
    /** villagerUuid -> activeSession */
    private final Map<UUID, VillagerInvHolder> activeSessions = new ConcurrentHashMap<>();

    private boolean enabled;
    private boolean readOnly;

    public VillagerInventoryManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("villager-inventory.enabled", true);
        this.readOnly = plugin.getConfig().getBoolean("villager-inventory.read-only", false);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public void shutdown() {
        for (VillagerInvHolder holder : new ArrayList<>(activeSessions.values())) {
            syncToVillager(holder);
            restoreVillagerState(holder);
            Player viewer = Bukkit.getPlayer(holder.viewerUuid);
            if (viewer != null && viewer.isOnline()
                    && viewer.getOpenInventory().getTopInventory().getHolder() == holder) {
                viewer.closeInventory();
            }
        }
        activeSessions.clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking()) {
            return;
        }
        // 手持拴繩或命名牌時讓位給原版／栓繩互動，不攔截成開啟村民背包
        Material mainHandType = player.getInventory().getItemInMainHand().getType();
        if (mainHandType == Material.LEAD || mainHandType == Material.NAME_TAG) {
            return;
        }
        if (!(event.getRightClicked() instanceof AbstractVillager villager)) {
            return;
        }
        // 排除伺服器 NPC（如 Citizens 商店村民）
        if (villager.hasMetadata("NPC")) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }

        // 領地容器權限檢查
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(villager.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER)) {
                event.setCancelled(true);
                BaseMenu.sendConfigMessage(plugin, player, "messages.villager-inv-no-land-permission",
                        "&c你在此領地沒有容器權限，無法打開村民背包。");
                return;
            }
        }

        event.setCancelled(true);

        UUID villagerId = villager.getUniqueId();
        VillagerInvHolder existing = activeSessions.get(villagerId);
        if (existing != null && !existing.viewerUuid.equals(player.getUniqueId())) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.villager-inv-in-use",
                    "&e目前已有其他玩家正在檢視這隻村民的背包，請稍候再試。");
            return;
        }

        openVillagerInventory(player, villager);
    }

    private void openVillagerInventory(Player player, AbstractVillager villager) {
        String title = buildTitle(villager);
        boolean origAi = villager.hasAI();
        boolean origPickup = villager.getCanPickupItems();
        VillagerInvHolder holder = new VillagerInvHolder(villager, player.getUniqueId(), title, origAi, origPickup);
        Inventory gui = holder.getInventory();

        // 檢視期間暫停村民 AI 與撿物，杜絕村民一邊丟麵包／種田、玩家一邊覆寫背包造成無限刷物
        villager.setAI(false);
        villager.setCanPickupItems(false);

        // 載入村民原生 8 格背包
        Inventory vInv = villager.getInventory();
        int copyLen = Math.min(8, vInv.getSize());
        for (int i = 0; i < copyLen; i++) {
            ItemStack item = vInv.getItem(i);
            gui.setItem(i, (item != null && !item.getType().isAir()) ? item.clone() : null);
        }

        // Slot 8：村民資訊與一鍵刷新交易格（基岩版／跨端點按直達）
        gui.setItem(INFO_SLOT, createInfoIcon(player, villager));

        activeSessions.put(villager.getUniqueId(), holder);
        player.playSound(villager.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.6f, 1.2f);
        player.openInventory(gui);
    }

    private boolean isWithinRange(org.bukkit.entity.HumanEntity viewer, AbstractVillager villager) {
        return villager.isValid() && !villager.isDead()
                && viewer.getWorld().equals(villager.getWorld())
                && viewer.getLocation().distanceSquared(villager.getLocation()) <= 64.0;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof VillagerInvHolder holder)) {
            return;
        }
        // 第 9 格綠寶石永遠不可拿取；若目標為職業村民且已啟用交易刷新系統，點擊即同步關閉並無縫刷新開啟原生交易視窗
        if (event.getClickedInventory() == holder.getInventory() && event.getRawSlot() == INFO_SLOT) {
            event.setCancelled(true);
            VillagerTradeCycleManager tradeCycle = plugin.getVillagerTradeCycleManager();
            if (tradeCycle != null && tradeCycle.isFeatureEnabled()
                    && event.getWhoClicked() instanceof Player player
                    && holder.villager instanceof Villager v) {
                syncToVillager(holder);
                player.closeInventory();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        tradeCycle.tryCycleTrade(player, v, true);
                    }
                });
            }
            return;
        }
        // 唯讀模式下禁止一切更動
        if (readOnly) {
            event.setCancelled(true);
            return;
        }
        // 檢查村民是否依然存活有效且在互動距離內
        if (!isWithinRange(event.getWhoClicked(), holder.villager)) {
            event.setCancelled(true);
            event.getWhoClicked().closeInventory();
            return;
        }
        // 1 tick 後即時回寫至村民真實背包，確保零複製視窗
        Bukkit.getScheduler().runTask(plugin, () -> syncToVillager(holder));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof VillagerInvHolder holder)) {
            return;
        }
        if (readOnly || event.getRawSlots().contains(INFO_SLOT)) {
            event.setCancelled(true);
            return;
        }
        if (!isWithinRange(event.getWhoClicked(), holder.villager)) {
            event.setCancelled(true);
            event.getWhoClicked().closeInventory();
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> syncToVillager(holder));
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof VillagerInvHolder holder)) {
            return;
        }
        syncToVillager(holder);
        restoreVillagerState(holder);
        activeSessions.remove(holder.villager.getUniqueId(), holder);
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        VillagerInvHolder holder = activeSessions.remove(event.getEntity().getUniqueId());
        if (holder != null) {
            holder.closedByDeath = true;
            restoreVillagerState(holder);
            Player viewer = Bukkit.getPlayer(holder.viewerUuid);
            if (viewer != null && viewer.isOnline()
                    && viewer.getOpenInventory().getTopInventory().getHolder() == holder) {
                viewer.closeInventory();
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        activeSessions.values().removeIf(holder -> {
            if (holder.viewerUuid.equals(uuid)) {
                syncToVillager(holder);
                restoreVillagerState(holder);
                return true;
            }
            return false;
        });
    }

    private void restoreVillagerState(VillagerInvHolder holder) {
        if (holder == null || holder.stateRestored) {
            return;
        }
        holder.stateRestored = true;
        if (holder.villager.isValid() && !holder.villager.isDead()) {
            holder.villager.setAI(holder.origAi);
            holder.villager.setCanPickupItems(holder.origPickup);
        }
    }

    private void syncToVillager(VillagerInvHolder holder) {
        if (holder == null || holder.closedByDeath || !holder.villager.isValid() || holder.villager.isDead()) {
            return;
        }
        Inventory gui = holder.getInventory();
        Inventory vInv = holder.villager.getInventory();
        int copyLen = Math.min(8, vInv.getSize());
        for (int i = 0; i < copyLen; i++) {
            ItemStack item = gui.getItem(i);
            vInv.setItem(i, (item != null && !item.getType().isAir()) ? item.clone() : null);
        }
    }

    private ItemStack createInfoIcon(Player viewer, AbstractVillager villager) {
        ItemStack icon = new ItemStack(Material.EMERALD);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            VillagerTradeCycleManager tradeCycle = plugin.getVillagerTradeCycleManager();
            boolean cycleFeatureOn = tradeCycle != null && tradeCycle.isFeatureEnabled();
            VillagerTradeCycleManager.EligibilityResult eligibility =
                    (cycleFeatureOn && villager instanceof Villager v)
                            ? tradeCycle.checkEligibility(viewer, v)
                            : null;

            meta.displayName(BaseMenu.colorizeItemText(
                    (eligibility != null && eligibility.eligible())
                            ? "&a&l村民資訊 &7| &e點擊刷新交易"
                            : "&a&l村民背包資訊"));
            List<Component> lore = new ArrayList<>();
            if (villager instanceof Villager v) {
                lore.add(BaseMenu.colorizeItemText("&7職業：&e" + VillagerTradeCatalog.formatProfession(v.getProfession())));
                lore.add(BaseMenu.colorizeItemText("&7等級：&bLv." + v.getVillagerLevel()));
            } else {
                lore.add(BaseMenu.colorizeItemText("&7類型：&e流浪商人"));
            }
            lore.add(BaseMenu.colorizeItemText("&7容量：&f8 格（左側 1～8 格）"));
            lore.add(Component.empty());
            lore.add(BaseMenu.colorizeItemText(readOnly
                    ? "&c目前為唯讀檢視模式"
                    : "&a可直接放入食物／種子或取出多餘物品"));
            if (eligibility != null) {
                lore.add(Component.empty());
                if (eligibility.eligible()) {
                    lore.add(BaseMenu.colorizeItemText("&e▸ 點擊立即刷新此村民交易並開啟交易視窗"));
                    lore.add(BaseMenu.colorizeItemText("&8冷卻 " + String.format("%.1f", tradeCycle.getCooldownMs() / 1000.0)
                            + " 秒｜珍稀／關注附魔自動雙重確認防刷過頭"));
                    meta.setEnchantmentGlintOverride(true);
                } else {
                    lore.add(BaseMenu.colorizeItemText("&8無法刷新交易：" + eligibility.reasonMessage()));
                }
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private static String buildTitle(AbstractVillager villager) {
        if (villager instanceof Villager v) {
            return com.kubryan.sfutilitybridge.gui.GuiTitleFormatter.format(
                    "&e&l村民背包 &7· &f&l" + VillagerTradeCatalog.formatProfession(v.getProfession()));
        }
        return com.kubryan.sfutilitybridge.gui.GuiTitleFormatter.format("&e&l流浪商人背包");
    }

    private static final class VillagerInvHolder implements InventoryHolder {
        private final AbstractVillager villager;
        private final UUID viewerUuid;
        private final Inventory inventory;
        private final boolean origAi;
        private final boolean origPickup;
        private boolean closedByDeath = false;
        private boolean stateRestored = false;

        private VillagerInvHolder(AbstractVillager villager, UUID viewerUuid, String title, boolean origAi, boolean origPickup) {
            this.villager = villager;
            this.viewerUuid = viewerUuid;
            this.origAi = origAi;
            this.origPickup = origPickup;
            this.inventory = Bukkit.createInventory(this, 9, BaseMenu.colorizeItemText(title));
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }
}
