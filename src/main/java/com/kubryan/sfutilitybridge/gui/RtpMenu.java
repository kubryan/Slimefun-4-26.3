package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.provider.essentials.EssentialsRtpService;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 隨機傳送（RTP）專屬控制與鑽石預存次數面板（27 格，套用個人 {@link GuiTheme}）：
 * <ul>
 *     <li>可一鍵發動隨機傳送，優先序為：新手免費 → 鑽石預存 → 背包原版鑽石。</li>
 *     <li>支援消耗背包純原版鑽石，單次預存 +1、+5 或全部預存（上限可於 teleport.yml 設定）。</li>
 * </ul>
 */
public final class RtpMenu extends BaseMenu {

    private final Map<Integer, Runnable> handlers = new HashMap<>();

    public RtpMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "gui.rtp", "&8&lSFUtilityBridge &7| &6隨機傳送與次數預存", 27);
    }

    @Override
    protected void setupItems() {
        handlers.clear();
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack canvas = theme.createCanvasItem();

        for (int i = 0; i < 27; i++) {
            inventory.setItem(i, bezel);
        }
        for (int i = 9; i <= 17; i++) {
            inventory.setItem(i, canvas);
        }

        RtpService rtp = plugin.getServiceManager().getRtpService();
        if (rtp == null || !rtp.isEnabled()) {
            placeButton(13, Material.BARRIER, 1, "&c隨機傳送目前尚未啟用",
                    List.of("&7請聯繫管理員啟用此功能"), false, viewer::closeInventory);
            placeButton(22, Material.ARROW, 1, "&7&l返回主選單",
                    List.of("&7回到傳送分類"), false, () -> openMainTeleportTab(viewer));
            return;
        }

        int freeLeft = rtp.getRemainingFreeUses(viewer);
        int maxFree = rtp.getMaxFreeUses();
        int stored = rtp.getStoredUses(viewer);
        int maxStored = rtp.getMaxStoredUses();
        int diamondCost = rtp.getDiamondCost();
        int ownedDiamonds = rtp.countAvailableDiamonds(viewer);

        EssentialsRtpService.ChargeSource chargeSource =
                EssentialsRtpService.resolveChargeSource(freeLeft, stored, ownedDiamonds, diamondCost);

        // Slot 4: 總覽資訊卡
        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7新手免費剩餘：" + (freeLeft > 0 ? "&a" + freeLeft : "&70") + " &8/ &f" + maxFree + " 次");
        infoLore.add("&7鑽石預存次數：&b" + stored + (maxStored > 0 ? " &8/ &f" + maxStored + " 次" : " 次 &8(無上限)"));
        infoLore.add("&7背包原版鑽石：&b" + ownedDiamonds + " 顆 &8(單次需 " + diamondCost + " 顆)");
        infoLore.add("");
        infoLore.add("&7扣次優先順序：&a免費 &7→ &b預存 &7→ &e背包鑽石");
        infoLore.add("&8僅接受純原版鑽石，不含黏液科技或特殊物品");
        placeButton(4, Material.NETHER_STAR, 1, "&6&l隨機傳送額度總覽", infoLore, true, null);

        // Slot 10: 立即隨機傳送
        List<String> launchLore = new ArrayList<>();
        launchLore.add("&7以目前位置為中心隨機傳送至安全地點");
        launchLore.add("");
        switch (chargeSource) {
            case FREE -> launchLore.add("&a✔ 本次將優先消耗 1 次新手免費額度");
            case STORED -> launchLore.add("&a✔ 本次將優先消耗 1 次鑽石預存次數");
            case DIRECT_DIAMOND -> launchLore.add(diamondCost > 0
                    ? "&e✔ 本次將直接消耗背包 &b" + diamondCost + " 顆原版鑽石"
                    : "&a✔ 本次隨機傳送免費");
            case INSUFFICIENT -> {
                launchLore.add("&c✘ 免費與預存次數皆已用完，且背包原版鑽石不足");
                launchLore.add("&7請先攜帶原版鑽石並點擊右側預存次數");
            }
        }
        launchLore.add("");
        launchLore.add(chargeSource != EssentialsRtpService.ChargeSource.INSUFFICIENT
                ? "&e▸ 點擊立即開始隨機傳送"
                : "&8（次數或原版鑽石不足）");
        placeButton(
                10,
                Material.FIREWORK_ROCKET,
                1,
                "&6&l立即隨機傳送",
                launchLore,
                chargeSource != EssentialsRtpService.ChargeSource.INSUFFICIENT,
                () -> executeServiceAction(viewer, "rtp", () -> rtp.randomTeleport(viewer), true)
        );

        // Slot 12: 預存 +1 次
        placeDepositButton(12, Material.DIAMOND, 1, 1, "&b&l預存 +1 次傳送", stored, maxStored, ownedDiamonds, diamondCost, rtp);

        // Slot 14: 預存 +5 次
        placeDepositButton(14, Material.DIAMOND, 5, 5, "&b&l預存 +5 次傳送", stored, maxStored, ownedDiamonds, diamondCost, rtp);

        // Slot 16: 全部鑽石預存
        placeDepositMaxButton(16, stored, maxStored, ownedDiamonds, diamondCost, rtp);

        // Slot 22: 返回主選單
        placeButton(22, Material.ARROW, 1, "&7&l返回主選單",
                List.of("&7回到傳送分類選單"), false, () -> openMainTeleportTab(viewer));
    }

    private void placeDepositButton(
            int slot,
            Material material,
            int stackAmount,
            int requestedUses,
            String title,
            int currentStored,
            int maxStored,
            int ownedDiamonds,
            int diamondCost,
            RtpService rtp
    ) {
        EssentialsRtpService.DepositPlan plan = EssentialsRtpService.planDeposit(
                requestedUses, currentStored, maxStored, ownedDiamonds, diamondCost
        );
        List<String> lore = new ArrayList<>();
        switch (plan.status()) {
            case FREE_RTP_NO_DEPOSIT -> {
                lore.add("&7目前隨機傳送不需消耗鑽石");
                lore.add("&8無須額外預存次數");
            }
            case CAP_REACHED -> {
                lore.add("&e預存次數已達上限（&b" + maxStored + " 次&e）");
                lore.add("&7請先使用部分預存次數後再存入");
            }
            case NOT_ENOUGH_DIAMONDS -> {
                int targetUses = (maxStored > 0) ? Math.min(requestedUses, Math.max(0, maxStored - currentStored)) : requestedUses;
                lore.add("&7將預存：&e+" + targetUses + " 次 &8(需 &b" + plan.totalDiamondCost() + " 顆原版鑽石&8)");
                lore.add("&c✘ 背包原版鑽石不足 &8(目前 " + ownedDiamonds + " 顆)");
            }
            case SUCCESS -> {
                lore.add("&7將預存：&a+" + plan.usesToAdd() + " 次 &8(存入後共 &b" + plan.resultingStoredUses() + " 次&8)");
                lore.add("&7本次消耗：&b" + plan.totalDiamondCost() + " 顆原版鑽石");
                lore.add("");
                lore.add("&e▸ 點擊消耗原版鑽石並存入次數");
            }
        }
        placeButton(slot, material, stackAmount, title, lore, plan.isSuccess(), () -> handleDeposit(rtp, requestedUses));
    }

    private void placeDepositMaxButton(
            int slot,
            int currentStored,
            int maxStored,
            int ownedDiamonds,
            int diamondCost,
            RtpService rtp
    ) {
        EssentialsRtpService.DepositPlan plan = EssentialsRtpService.planDeposit(
                0, currentStored, maxStored, ownedDiamonds, diamondCost
        );
        List<String> lore = new ArrayList<>();
        lore.add("&7一次將背包內所有可兌換的原版鑽石");
        lore.add("&7轉換為預存隨機傳送次數");
        lore.add("");
        switch (plan.status()) {
            case FREE_RTP_NO_DEPOSIT -> lore.add("&8目前隨機傳送免費，無須預存");
            case CAP_REACHED -> lore.add("&e預存次數已達上限（&b" + maxStored + " 次&e）");
            case NOT_ENOUGH_DIAMONDS -> {
                lore.add("&7至少需要 &b" + diamondCost + " 顆原版鑽石 &7才能預存 1 次");
                lore.add("&c✘ 背包原版鑽石不足 &8(目前 " + ownedDiamonds + " 顆)");
            }
            case SUCCESS -> {
                lore.add("&7本次可存入：&a+" + plan.usesToAdd() + " 次 &8(存入後共 &b" + plan.resultingStoredUses() + " 次&8)");
                lore.add("&7預計消耗：&b" + plan.totalDiamondCost() + " 顆原版鑽石");
                lore.add("");
                lore.add("&e▸ 點擊全部預存");
            }
        }
        placeButton(slot, Material.DIAMOND_BLOCK, 1, "&3&l全部鑽石預存（Max）", lore, plan.isSuccess(), () -> handleDepositMax(rtp));
    }

    private void handleDeposit(RtpService rtp, int uses) {
        ServiceResult result = rtp.depositUses(viewer, uses);
        handleDepositResult(result);
    }

    private void handleDepositMax(RtpService rtp) {
        ServiceResult result = rtp.depositMaxUses(viewer);
        handleDepositResult(result);
    }

    private void handleDepositResult(ServiceResult result) {
        if (result.status() == ServiceResult.Status.SUCCESS) {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.25f);
        } else {
            playErrorSound(viewer);
        }
        sendResult(plugin, viewer, result);
        setupItems();
    }

    private void openMainTeleportTab(Player player) {
        playClickSound(player);
        new MainMenu(plugin, player, MainMenu.Category.TELEPORT).open();
    }

    private void placeButton(
            int slot,
            Material mat,
            int amount,
            String name,
            List<String> lore,
            boolean glint,
            Runnable onClick
    ) {
        ItemStack stack = new ItemStack(mat, Math.max(1, Math.min(64, amount)));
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
}
