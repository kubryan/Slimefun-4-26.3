package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.PlayerLandProfile;
import com.kubryan.sfutilitybridge.land.SelectionManager;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class LandMenu extends BaseMenu {

    private static final int[] CLAIM_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    public LandMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "gui.land-menu", "&8&lSFUtilityBridge &7| &a領地管理", 54);
    }

    @Override
    public void open() {
        if (InputValidator.isBedrockPlayer(viewer)
                && plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().openLandForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ClaimManager cm = plugin.getClaimManager();
        SelectionManager sm = plugin.getSelectionManager();
        if (cm == null || sm == null || !cm.settings().isEnabled()) {
            placeIcon(22, "back-main", Material.BARRIER, "&c領地系統目前未啟用", List.of("&7點擊返回主選單"), false);
            fillBackground();
            return;
        }

        UUID uuid = viewer.getUniqueId();
        PlayerLandProfile profile = cm.getOrCreateProfile(uuid);
        long maxArea = cm.getMaxAllowedArea(uuid);
        long usedArea = cm.getUsedArea(uuid);
        long remainArea = cm.getRemainingArea(uuid);
        List<Claim> claims = cm.getPlayerClaims(uuid);
        SelectionManager.SelectionPoint firstPoint = sm.getFirstPoint(uuid);

        // 頂部導覽分隔線
        ItemStack darkPane = createPlainPane(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int s = 9; s <= 17; s++) {
            getInventory().setItem(s, darkPane);
        }

        // Slot 2: 腳下領地速查
        Claim standingClaim = cm.getClaimAt(viewer.getLocation());
        if (standingClaim != null) {
            boolean canManage = cm.flagResolver().canManageClaim(viewer, standingClaim);
            boolean canExpand = cm.flagResolver().canExpandClaim(viewer, standingClaim);
            String ownerName = resolvePlayerName(standingClaim.owner());
            List<String> standLore = new ArrayList<>();
            standLore.add("&7領地名稱：&a&l" + standingClaim.name());
            standLore.add("&7擁有者：&f" + ownerName);
            standLore.add("&7範圍：&fX(" + standingClaim.minX() + "~" + standingClaim.maxX() + ") Z(" + standingClaim.minZ() + "~" + standingClaim.maxZ() + ")");
            standLore.add("&7尺寸：&e" + standingClaim.width() + "×" + standingClaim.depth() + " &8(" + standingClaim.area() + " 格)");
            standLore.add("");
            if (canManage) {
                standLore.add("&e▸ 左鍵點擊：&7直接進入此領地管理");
                standLore.add("&b▸ 右鍵點擊：&7顯示此領地粒子邊界");
            } else if (canExpand) {
                standLore.add("&a▸ 左鍵點擊：&7使用個人額度協助擴充此領地");
                standLore.add("&b▸ 右鍵點擊：&7顯示此領地粒子邊界");
            } else {
                standLore.add("&b▸ 點擊：&7顯示此領地粒子邊界");
            }
            placeIcon(2, "standing-claim:" + standingClaim.id(), Material.COMPASS, "&b&l腳下位置：領地內", standLore, true);
        } else {
            Location loc = viewer.getLocation();
            String worldName = (loc.getWorld() != null) ? loc.getWorld().getName() : "unknown";
            boolean allowed = cm.settings().isWorldAllowed(worldName);
            placeIcon(
                    2,
                    "standing-wild",
                    Material.COMPASS,
                    "&7&l腳下位置：&a荒野（無主地）",
                    List.of(
                            "&7所在世界：&f" + formatWorldDisplay(plugin, worldName, loc.getWorld() != null),
                            "&7目前座標：&e(" + loc.getBlockX() + ", " + loc.getBlockZ() + ")",
                            "&7是否可圈地：" + (allowed ? "&a可建立領地" : "&c此世界未開放圈地")
                    ),
                    false
            );
        }

        // Slot 4: 玩家真實頭顱 + 額度進度條與有效遊玩時間總覽
        long totalMinutes = profile.activePlaytimeSeconds() / 60L;
        long hours = totalMinutes / 60L;
        long minutes = totalMinutes % 60L;
        int usagePct = (maxArea > 0L) ? (int) Math.min(100L, Math.round((usedArea * 100.0) / maxArea)) : 0;
        String progressBar = buildProgressBar(usagePct);
        long contributedToOthers = cm.getContributedAreaToOthers(uuid);
        List<String> quotaLore = new ArrayList<>();
        quotaLore.add("&7面積使用率：" + progressBar + " &e" + usagePct + "%");
        quotaLore.add("&7可領總面積：&e" + maxArea + " &7格 &8(上限 " + cm.settings().maxArea() + ")");
        quotaLore.add("&7已使用面積：&6" + usedArea + " &7格");
        if (contributedToOthers > 0L) {
            quotaLore.add("&7其中贊助好友領地：&d" + contributedToOthers + " &7格");
        }
        quotaLore.add("&7剩餘可用額度：&a" + remainArea + " &7格");
        quotaLore.add("&7領地數量：&b" + claims.size() + " &7/ &e" + cm.settings().maxClaimsPerPlayer() + " &7塊");
        quotaLore.add("");
        quotaLore.add("&7有效遊玩時間：&f" + hours + " 小時 " + minutes + " 分鐘");
        quotaLore.add("&8（每小時有效遊玩自動增加 +" + cm.settings().areaPerHour() + " 格）");
        placePlayerHead(
                4,
                "info",
                viewer,
                "&a&l" + viewer.getName() + " 的領地額度",
                quotaLore
        );

        // Slot 6: 快速教學與說明
        placeIcon(
                6,
                "guide",
                Material.BOOK,
                "&e&l領地系統快速指南",
                List.of(
                        "&7▪ &f兩點圈地&7：點下方「設置領地」或領取工具",
                        "&7▪ &f全高度保護&7：從基岩到天空皆受保護",
                        "&7▪ &f一鍵信任好友&7：進領地 ➔ 指定玩家權限 ➔ 右鍵好友",
                        "&7▪ &f免費成長&7：持續遊玩即自動增加可圈面積",
                        "&8（不扣金錢、不提供飛行，保護基地與黏液科技機器）"
                ),
                false
        );

        // 領地清單（Rows 3–4）
        if (claims.isEmpty()) {
            placeIcon(
                    22,
                    "empty",
                    Material.OAK_SIGN,
                    "&7尚未建立任何領地",
                    List.of(
                            "&7點擊下方「設置領地」或領取專用圈地工具即可開始圈地",
                            "&8（最小尺寸 " + cm.settings().minWidth() + "×" + cm.settings().minDepth() + " 格）"
                    ),
                    false
            );
        } else {
            for (int i = 0; i < claims.size() && i < CLAIM_SLOTS.length; i++) {
                Claim claim = claims.get(i);
                boolean worldLoaded = Bukkit.getWorld(claim.worldName()) != null;
                String worldDisplay = formatWorldDisplay(plugin, claim.worldName(), worldLoaded);
                int friendCount = claim.getPlayerFlagsView().size();
                int customFlagCount = claim.getClaimFlagsView().size();
                boolean isHere = standingClaim != null && standingClaim.id().equals(claim.id());

                List<String> lore = new ArrayList<>();
                lore.add("&7世界：&f" + worldDisplay);
                lore.add("&7範圍：&fX(" + claim.minX() + "~" + claim.maxX() + ") Z(" + claim.minZ() + "~" + claim.maxZ() + ")");
                lore.add("&7尺寸：&e" + claim.width() + "×" + claim.depth() + " &8(" + claim.area() + " 格)");
                lore.add("&7權限設定：&b" + friendCount + " &7位好友 &8| &e" + customFlagCount + " &7項自訂 Flag");
                lore.add("");
                lore.add("&a▸ 左鍵點擊：&7進入領地詳細管理");
                lore.add("&b▸ 右鍵點擊：&7立即顯示粒子邊界");

                Material claimIcon = isHere ? Material.BEACON : Material.GRASS_BLOCK;
                if (claim.iconMaterial() != null && !claim.iconMaterial().isBlank()) {
                    Material custom = Material.matchMaterial(claim.iconMaterial());
                    if (custom != null && custom.isItem() && !custom.isAir()) {
                        claimIcon = custom;
                    }
                }
                placeIcon(
                        CLAIM_SLOTS[i],
                        "claim:" + claim.id(),
                        claimIcon,
                        (isHere ? "&a&l★ " : "&a&l") + claim.name() + (isHere ? " &7[目前所在]" : ""),
                        lore,
                        isHere
                );
            }
        }

        // 底部操作列（Row 5）
        if (firstPoint == null) {
            placeIcon(
                    38,
                    "select-feet",
                    Material.LIME_DYE,
                    "&a&l設置領地（設定第一點）",
                    List.of(
                            "&7以你目前腳下座標作為領地第一個角落",
                            "&7走到對角後再點一次即可建立領地",
                            "&e▸ 點擊設定第一點"
                    ),
                    false
            );
            placeIcon(
                    40,
                    "refresh",
                    Material.SUNFLOWER,
                    "&e&l重新整理領地清單",
                    List.of("&7刷新額度、腳下位置與領地狀態"),
                    false
            );
        } else {
            List<String> secondLore = new ArrayList<>();
            secondLore.add("&a已設定第一點：&f(" + firstPoint.x() + ", " + firstPoint.z() + ")");
            Location cur = viewer.getLocation();
            if (cur.getWorld() != null && cur.getWorld().getName().equalsIgnoreCase(firstPoint.worldName())) {
                long estW = Math.abs(cur.getBlockX() - firstPoint.x()) + 1L;
                long estD = Math.abs(cur.getBlockZ() - firstPoint.z()) + 1L;
                long estArea = estW * estD;
                boolean enough = estArea <= remainArea;
                secondLore.add("&7預估尺寸：&e" + estW + "×" + estD + " &7(" + (enough ? "&a" : "&c") + estArea + " 格&7 / 剩餘 " + remainArea + ")");
            } else {
                secondLore.add("&c⚠ 目前與第一點不在同一個世界");
            }
            secondLore.add("&7以目前腳下座標作為第二點並建立領地");
            secondLore.add("&e▸ 點擊完成建立");

            placeIcon(38, "select-feet", Material.EMERALD, "&a&l設置領地（設定第二點並建立）", secondLore, true);
            placeIcon(
                    40,
                    "cancel-select",
                    Material.RED_DYE,
                    "&c&l取消目前選區",
                    List.of("&7清除已設定的第一點與邊界粒子", "&e▸ 點擊取消選區"),
                    false
            );
        }

        placeIcon(
                42,
                "give-tool",
                cm.settings().selectionToolMaterial(),
                "&6&l領取專用圈地工具",
                List.of(
                        "&7右鍵點擊方塊設定領地兩點",
                        "&7與選單共用同一份選區狀態",
                        "&e▸ 點擊領取工具"
                ),
                false
        );

        placeIcon(
                49,
                "back-main",
                Material.ARROW,
                "&7&l返回主選單",
                List.of("&7回到 SFUtilityBridge 主選單"),
                false
        );

        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }
        Player player = (Player) event.getWhoClicked();
        ClaimManager cm = plugin.getClaimManager();
        SelectionManager sm = plugin.getSelectionManager();

        if (action.startsWith("standing-claim:")) {
            try {
                UUID claimId = UUID.fromString(action.substring("standing-claim:".length()));
                Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
                if (claim == null) {
                    new LandMenu(plugin, player).open();
                    return;
                }
                boolean canManage = cm.flagResolver().canManageClaim(player, claim);
                boolean canExpand = cm.flagResolver().canExpandClaim(player, claim);
                if ((!canManage && !canExpand) || event.isRightClick()) {
                    if (plugin.getBoundaryDisplayManager() != null) {
                        plugin.getBoundaryDisplayManager().showClaim(player, claim);
                    }
                    playSuccessSound(player);
                    sendConfigMessage(plugin, player, "messages.land-boundary-shown",
                            "&a已顯示領地 &f" + claim.name() + " &a的粒子邊界。");
                    player.closeInventory();
                } else if (canManage) {
                    playClickSound(player);
                    new LandDetailMenu(plugin, player, claimId).open();
                } else {
                    playClickSound(player);
                    new LandDetailMenu(plugin, player, claimId, LandDetailMenu.ViewMode.EXPAND, null, null).open();
                }
            } catch (IllegalArgumentException ignored) {
            }
            return;
        }

        if (action.startsWith("claim:")) {
            try {
                UUID claimId = UUID.fromString(action.substring("claim:".length()));
                Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
                if (claim == null) {
                    new LandMenu(plugin, player).open();
                    return;
                }
                if (event.isRightClick()) {
                    if (plugin.getBoundaryDisplayManager() != null) {
                        plugin.getBoundaryDisplayManager().showClaim(player, claim);
                    }
                    playSuccessSound(player);
                    sendConfigMessage(plugin, player, "messages.land-boundary-shown",
                            "&a已顯示領地 &f" + claim.name() + " &a的粒子邊界。");
                    player.closeInventory();
                } else {
                    playClickSound(player);
                    new LandDetailMenu(plugin, player, claimId).open();
                }
            } catch (IllegalArgumentException ignored) {
            }
            return;
        }

        switch (action) {
            case "select-feet" -> {
                if (sm == null) {
                    return;
                }
                ServiceResult res = sm.selectAtPlayerFeet(player);
                playResultSound(player, res.status());
                sendResult(plugin, player, res);
                player.closeInventory();
            }
            case "cancel-select" -> {
                if (sm == null) {
                    return;
                }
                ServiceResult res = sm.cancelSelection(player);
                playResultSound(player, res.status());
                sendResult(plugin, player, res);
                new LandMenu(plugin, player).open();
            }
            case "refresh" -> {
                playClickSound(player);
                new LandMenu(plugin, player).open();
            }
            case "give-tool" -> {
                if (sm == null) {
                    return;
                }
                ServiceResult res = sm.giveSelectionTool(player);
                playResultSound(player, res.status());
                sendResult(plugin, player, res);
                player.closeInventory();
            }
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player, MainMenu.Category.SURVIVAL).open();
            }
            default -> {
            }
        }
    }

    private static String buildProgressBar(int percent) {
        int filled = Math.clamp((int) Math.round(percent / 10.0), 0, 10);
        String color = (percent >= 90) ? "&c" : (percent >= 70 ? "&e" : "&a");
        return color + "█".repeat(filled) + "&8" + "░".repeat(10 - filled);
    }

    private static String resolvePlayerName(UUID uuid) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        String name = op.getName();
        return (name != null && !name.isBlank()) ? name : uuid.toString().substring(0, 8);
    }

    private static ItemStack createPlainPane(Material material, String name) {
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private void placePlayerHead(int slot, String actionKey, Player target, String name, List<String> loreLines) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.setPlayerProfile(target.getPlayerProfile());
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            head.setItemMeta(meta);
        }
        getInventory().setItem(slot, head);
        slotActions.put(slot, actionKey);
    }

    private void placeIcon(int slot, String actionKey, Material material, String name, List<String> loreLines, boolean glint) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        getInventory().setItem(slot, item);
        slotActions.put(slot, actionKey);
    }
}
