package com.kubryan.sfutilitybridge.inscription;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ForgeSession;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ValidationResult;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 鑄魂銘刻台 27 格雙端統一單擊介面（套用個人 {@link GuiTheme}）：
 * <p>
 * <ul>
 *     <li>左到右直覺流：{@code [10 原版基底] ＋ [12 Slimefun 來源] → [14 開始／進度] → [16 預覽／成品領取]}</li>
 *     <li>Java 與基岩版皆可直接單擊下方背包裝備自動放入對應槽位，全程不依賴右鍵或 Shift+左鍵。</li>
 *     <li>開啟介面期間每 10 ticks 自動刷新進度與電量，關閉介面即自動停止排程。</li>
 * </ul>
 */
public final class SoulInscriptionMenu extends BaseMenu {

    private final String blockKey;
    private final Map<Integer, Runnable> handlers = new HashMap<>();
    private BukkitTask liveRefreshTask;
    private long confirmOverwriteUntil = 0L;

    public SoulInscriptionMenu(SFUtilityBridge plugin, Player viewer, String blockKey) {
        super(plugin, viewer, "gui.soul-inscription", "&8&lSFUtilityBridge &7| &3鑄魂銘刻台", 27);
        this.blockKey = blockKey;
    }

    public String getBlockKey() {
        return blockKey;
    }

    @Override
    public void open() {
        super.open();
        startLiveRefresh();
    }

    private void startLiveRefresh() {
        stopLiveRefresh();
        liveRefreshTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!viewer.isOnline() || viewer.getOpenInventory().getTopInventory().getHolder() != this) {
                stopLiveRefresh();
                return;
            }
            setupItems();
        }, 10L, 10L);
    }

    private void stopLiveRefresh() {
        if (liveRefreshTask != null) {
            liveRefreshTask.cancel();
            liveRefreshTask = null;
        }
    }

    @Override
    protected void setupItems() {
        handlers.clear();
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack canvas = theme.createCanvasItem();

        for (int i = 0; i < 27; i++) inventory.setItem(i, bezel);
        for (int i = 9; i <= 17; i++) inventory.setItem(i, canvas);

        SoulInscriptionManager mgr = plugin.getSoulInscriptionManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            placeButton(13, Material.BARRIER, "&c鑄魂銘刻台目前已停用", List.of(), false, viewer::closeInventory);
            return;
        }

        ForgeSession session = mgr.getSession(blockKey);
        if (session == null) {
            placeButton(13, Material.BARRIER, "&c找不到此鑄魂銘刻台", List.of("&7核心方塊可能已被拆除"), false, viewer::closeInventory);
            return;
        }

        int storedEnergy = mgr.getCoreStoredEnergy(session);
        int coreCap = mgr.getCoreCapacity();
        boolean isElytraSource = SoulInscriptionManager.isVanillaElytraStack(session.getSourceItem());
        int stepEnergy = mgr.getEnergyPerTickFor(isElytraSource);
        int reqTicks = mgr.getProcessTicksFor(isElytraSource);
        int totalEnergy = stepEnergy * reqTicks;
        int durationSec = Math.max(1, reqTicks / 2);

        // Slot 4: 能量與規則總覽卡
        placeButton(
                4,
                Material.SCULK_SHRIEKER,
                "&3&l鑄魂銘刻台 &8(3×3×2)",
                List.of(
                        "&7核心蓄電：&b" + storedEnergy + " &8/ &f" + coreCap + " J",
                        "&7單次需求：&b" + totalEnergy + " J &8(" + stepEnergy + " J/sf-tick，約 " + durationSec + " 秒)",
                        "",
                        "&e▸ 操作方式：直接單擊下方背包中的原版盔甲＋同部位 Slimefun 盔甲或原版鞘翅",
                        "&8僅限原版四部位盔甲；外觀／防禦／附魔／改名完全保留"
                ),
                session.isRunning() && !session.isPausedNoPower(),
                null
        );

        // Slot 10: 原版基底槽
        ItemStack base = session.getBaseItem();
        if (base != null) {
            inventory.setItem(10, base);
            handlers.put(10, () -> handleResult(mgr.withdrawBase(viewer, session)));
        } else {
            placeButton(
                    10,
                    Material.DIAMOND_CHESTPLATE,
                    "&e&l[1] 原版盔甲基底槽（空）",
                    List.of(
                            "&7保留此裝備之外觀、防禦、韌性、耐久、附魔與改名",
                            "&7僅接受純原版頭盔／胸甲／護腿／靴子（含海龜殼）",
                            "",
                            "&e▸ 單擊下方背包中的原版盔甲即可放入"
                    ),
                    false,
                    null
            );
        }

        // Slot 12: Slimefun 效果來源槽
        ItemStack source = session.getSourceItem();
        if (source != null) {
            inventory.setItem(12, source);
            handlers.put(12, () -> handleResult(mgr.withdrawSource(viewer, session)));
        } else {
            placeButton(
                    12,
                    Material.ENCHANTED_BOOK,
                    "&b&l[2] 效果來源槽（空）",
                    List.of(
                            "&7此裝備於銘刻完成後會被&c消耗&7，將效果移轉至原版裝備",
                            "&7支援：同部位 Slimefun 盔甲（含頭顱擴充頭盔）",
                            "&7支援：&d原版鞘翅&7（與原版胸甲融合，與黏液胸甲互斥）",
                            "&8排除：噴射裝／太空衣／彩虹裝／SlimeTinker／FoxyMachines／Obsidian-Armor",
                            "",
                            "&e▸ 單擊下方背包中的 Slimefun 盔甲或原版鞘翅即可放入"
                    ),
                    false,
                    null
            );
        }

        // Slot 14 (中央操作／進度) & Slot 16 (成品預覽／領取)
        ItemStack output = session.getOutputItem();
        if (output != null) {
            placeButton(
                    14,
                    Material.EMERALD_BLOCK,
                    "&a&l✔ 鑄魂銘刻已完成！",
                    List.of(
                            "&7原版裝備已成功獲得來源 Slimefun 盔甲之效果",
                            "&7請點擊右側成品槽領取你的裝備"
                    ),
                    true,
                    null
            );
            inventory.setItem(16, output);
            handlers.put(16, () -> {
                ServiceResult res = mgr.claimOutput(viewer, session);
                handleResult(res);
            });
        } else if (session.isRunning()) {
            int pct = (int) Math.round(session.progressRatio() * 100.0);
            int filled = (int) Math.round(session.progressRatio() * 10.0);
            String bar = "&b" + "█".repeat(filled) + "&8" + "█".repeat(10 - filled);
            if (session.isPausedNoPower()) {
                placeButton(
                        14,
                        Material.REDSTONE_TORCH,
                        "&c&l⚡ 電力不足／結構不完整（暫停 " + pct + "%）",
                        List.of(
                                "&7進度：" + bar + " &f" + pct + "%",
                                "&7目前核心蓄電：&b" + storedEnergy + " J &8(每 tick 需 " + mgr.getEnergyPerTick() + " J)",
                                "&7已安全鎖定材料不吞料，恢復供電後將自動續跑！"
                        ),
                        false,
                        null
                );
            } else {
                placeButton(
                        14,
                        Material.SOUL_LANTERN,
                        "&3&l✦ 鑄魂銘刻進行中 &b" + pct + "%",
                        List.of(
                                "&7進度：" + bar + " &f" + pct + "%",
                                "&7核心剩餘蓄電：&b" + storedEnergy + " J",
                                "&8加工期間材料鎖定，防誤拿與防複製"
                        ),
                        true,
                        null
                );
            }
            placeButton(
                    16,
                    Material.CLOCK,
                    "&7&l鑄魂產物凝聚中...",
                    List.of("&7完成後將顯示於此槽位供單擊領取"),
                    false,
                    null
            );
        } else {
            ValidationResult check = SoulInscriptionRules.validateRuntimePair(
                    plugin, base, source, mgr.getExtraBlacklist(), mgr.getExtraBlacklistAddons()
            );
            if (check.valid()) {
                List<String> startLore = new ArrayList<>();
                startLore.add("&7裝備部位：&f" + check.slot().displayName());
                startLore.add("&7銘刻來源：&b" + check.sourceDisplayName());
                startLore.add("&7預期效果：&a" + check.effectSummary());
                boolean needsOverwriteConfirm = check.willRemoveExistingElytra() || check.willOverwriteExisting();
                boolean confirmPending = needsOverwriteConfirm && System.currentTimeMillis() <= confirmOverwriteUntil;
                if (check.willRemoveExistingElytra()) {
                    startLore.add("");
                    startLore.add("&c&l⚠ 警告：此胸甲已融合鞘翅，啟動後將覆蓋並移除原有鞘翅滑翔（不退還鞘翅）！");
                } else if (check.willOverwriteExisting()) {
                    startLore.add("");
                    startLore.add("&c⚠ 注意：此原版裝備已有舊銘刻，啟動後將覆蓋舊效果且不退還舊材料！");
                }
                startLore.add("");
                startLore.add("&7消耗電力：&b" + totalEnergy + " J &8(約 " + durationSec + " 秒)");
                startLore.add(confirmPending
                        ? "&c&l▸ 請於 3 秒內再次點擊確認覆蓋並啟動！"
                        : (needsOverwriteConfirm ? "&e▸ 單擊一次進入覆蓋確認（防誤燒舊銘刻／鞘翅）" : "&e▸ 單擊立即啟動鑄魂銘刻"));
                placeButton(
                        14,
                        confirmPending ? Material.RED_CONCRETE : Material.NETHER_STAR,
                        confirmPending ? "&c&l⚠ 再次點擊確認覆蓋並啟動！" : "&a&l▶ 開始鑄魂銘刻",
                        startLore,
                        true,
                        () -> {
                            if (needsOverwriteConfirm && System.currentTimeMillis() > confirmOverwriteUntil) {
                                confirmOverwriteUntil = System.currentTimeMillis() + 3000L;
                                viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.8f);
                                viewer.sendActionBar(colorizeItemText("&c⚠ 將覆蓋原有鞘翅／舊銘刻且不退還！請於 3 秒內再次點擊確認啟動"));
                                setupItems();
                                return;
                            }
                            confirmOverwriteUntil = 0L;
                            ServiceResult res = mgr.startForging(viewer, session);
                            handleResult(res);
                        }
                );

                placeButton(
                        16,
                        base.getType(),
                        "&b&l[預覽] 銘刻成品",
                        List.of(
                                "&7保留原版數值、外觀、附魔與改名",
                                "&3✦ 鑄魂銘刻：&b" + check.sourceDisplayName(),
                                "&7效果：&a" + check.effectSummary(),
                                "",
                                "&8請點擊左側星芒啟動加工"
                        ),
                        true,
                        null
                );
            } else {
                placeButton(
                        14,
                        Material.GRAY_DYE,
                        "&7&l等待放入有效盔甲配對",
                        List.of(
                                check.message(),
                                "",
                                "&8請於下方背包單擊 1 件原版盔甲＋1 件同部位 Slimefun 盔甲或原版鞘翅"
                        ),
                        false,
                        null
                );
                placeButton(
                        16,
                        Material.RED_STAINED_GLASS_PANE,
                        "&c&l無法銘刻",
                        List.of(check.message()),
                        false,
                        null
                );
            }
        }

        // 底排：中止／規則說明／關閉
        if (session.isRunning()) {
            placeButton(
                    22,
                    Material.TNT,
                    "&c&l中止加工並退還材料",
                    List.of(
                            "&7立即中斷本次鑄魂並清空進度",
                            "&7原版基底與 Slimefun 來源裝備將完整退回背包"
                    ),
                    false,
                    () -> handleResult(mgr.cancelForging(viewer, session))
            );
        } else {
            placeButton(
                    22,
                    Material.BOOK,
                    "&b&l支援效果與規則說明",
                    List.of(
                            "&a✔ 原版胸甲 × 原版鞘翅融合（原生滑翔，與黏液胸甲互斥）",
                            "&a✔ 全插件藥水盔甲與頭顱材質擴充頭盔",
                            "&a✔ 多重保護套裝（防化／養蜂／無盡甲，輻射＋蜜蜂＋防撞牆完整保留）",
                            "&a✔ 農夫鞋／踐踏靴／終界靴／長墜靴／太陽能／鞘翅頭盔",
                            "&c✘ 禁止：噴射裝／太空衣／彩虹裝／SlimeTinker／FoxyMachines／Obsidian-Armor",
                            "&7砂輪洗附魔與鐵砧修復皆完整保留銘刻與鞘翅滑翔"
                    ),
                    false,
                    null
            );
        }

        placeButton(26, Material.BARRIER, "&c&l關閉介面", List.of("&7關閉介面不影響進行中的鑄魂進度"), false, viewer::closeInventory);
    }

    private void handleResult(ServiceResult res) {
        if (res.status() == ServiceResult.Status.SUCCESS) {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.25f);
        } else {
            playErrorSound(viewer);
        }
        sendResult(plugin, viewer, res);
        setupItems();
    }

    private void placeButton(int slot, Material mat, String name, List<String> lore, boolean glint, Runnable onClick) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (lore != null && !lore.isEmpty()) {
                List<Component> lines = new ArrayList<>(lore.size());
                for (String s : lore) {
                    lines.add(colorizeItemText(s));
                }
                meta.lore(lines);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
                meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            }
            stack.setItemMeta(meta);
        }
        inventory.setItem(slot, stack);
        if (onClick != null) {
            handlers.put(slot, onClick);
        }
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        Runnable action = handlers.get(event.getRawSlot());
        if (action != null) {
            action.run();
        }
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        SoulInscriptionManager mgr = plugin.getSoulInscriptionManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return;
        }
        ForgeSession session = mgr.getSession(blockKey);
        if (session == null) {
            return;
        }
        ServiceResult res = mgr.tryInsertFromPlayerSlot(viewer, session, event.getSlot());
        handleResult(res);
    }

    @Override
    public void handleClose(InventoryCloseEvent event) {
        stopLiveRefresh();
    }
}
