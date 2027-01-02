package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.music.MusicModels;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Java 單件傢俱編輯面板（54 格，全單擊按鈕，過濾 Q／數字鍵／F 誤觸）：
 * <ul>
 *     <li>{@link Page#MAIN}：旋轉 ±15°/±90°、三軸微調 ±step、格線歸零、切換木種／換色子頁、互動開關、展示格跳轉、二段確認收回。</li>
 *     <li>{@link Page#WOOD}：11 種原版木種單擊切換（顯示 1 木板消耗與背包存量）。</li>
 *     <li>{@link Page#DYE}：16 色單擊切換（顯示 1 染料消耗與背包存量）。</li>
 *     <li>{@link Page#MUSIC}：復古留聲機曲目清單、播放開關與半徑微調。</li>
 * </ul>
 */
public final class FurnitureEditMenu extends BaseMenu {

    public enum Page {
        MAIN,
        WOOD,
        DYE,
        MUSIC
    }

    private final FurnitureManager manager;
    private final UUID instanceId;
    private Page page;
    private boolean confirmPickup = false;
    private int musicPageIndex = 0;

    public FurnitureEditMenu(
            SFUtilityBridge plugin,
            FurnitureManager manager,
            Player viewer,
            UUID instanceId,
            Page initialPage
    ) {
        super(plugin, viewer, null, "&8&lSFU 終端 &7| &6&l傢俱編輯面板", 54);
        this.manager = manager;
        this.instanceId = instanceId;
        this.page = initialPage != null ? initialPage : Page.MAIN;
    }

    public UUID getInstanceId() {
        return instanceId;
    }

    @Override
    protected void setupItems() {
        FurnitureInstance inst = manager.getById(instanceId);
        if (inst == null) {
            viewer.closeInventory();
            return;
        }
        FurnitureDefinition def = manager.getRegistry().getById(inst.definitionId());
        if (def == null) {
            viewer.closeInventory();
            return;
        }

        fillBorder(Material.GRAY_STAINED_GLASS_PANE);
        switch (page) {
            case MAIN -> renderMainPage(inst, def);
            case WOOD -> renderWoodPage(inst, def);
            case DYE -> renderDyePage(inst, def);
            case MUSIC -> renderMusicPage(inst, def);
        }
    }

    private void renderMainPage(FurnitureInstance inst, FurnitureDefinition def) {
        // 頂部狀態摘要（Slot 4）
        Material icon = FurnitureRenderer.resolveMaterialOrFallback(def.iconMaterial(), Material.OAK_STAIRS);
        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7分類：&f" + def.category().plainName());
        infoLore.add("&7目前朝向：&e" + Math.round(inst.yawDegrees()) + "°");
        infoLore.add(String.format("&7微調偏移：&f(%.3f, %.3f, %.3f)", inst.offsetX(), inst.offsetY(), inst.offsetZ()));
        if (def.supportsWood()) {
            infoLore.add("&7目前木種：&f" + inst.woodType().displayName());
        }
        if (def.supportsDye()) {
            infoLore.add("&7目前配色：&f" + inst.dyeColor().displayName());
        }
        inventory.setItem(4, FurnitureWorkbenchMenu.guiItem(icon, "&6&l" + def.displayName(), infoLore));

        // 第一排：旋轉控制（Slot 11..15）
        int stepDeg = Math.round(manager.getRotateStepDegrees());
        putBtn(11, Material.ORANGE_DYE, "&e逆時針 -90°", List.of("&7單擊旋轉 -90°"), "rot:-90");
        putBtn(12, Material.YELLOW_DYE, "&e細調 -" + stepDeg + "°", List.of("&7單擊微旋轉 -" + stepDeg + "°"), "rot:-step");
        putBtn(13, Material.COMPASS, "&f重設朝向 0°", List.of("&7恢復正南朝向（0°）"), "rot:reset");
        putBtn(14, Material.YELLOW_DYE, "&e細調 +" + stepDeg + "°", List.of("&7單擊微旋轉 +" + stepDeg + "°"), "rot:+step");
        putBtn(15, Material.ORANGE_DYE, "&e順時針 +90°", List.of("&7單擊旋轉 +90°"), "rot:+90");

        // 第二排：三軸微調與格線歸零（Slot 19..25）
        String stepStr = String.format("%.4f", manager.getNudgeStep());
        putBtn(19, Material.RED_CONCRETE, "&cX 軸 -", List.of("&7向西微調 -" + stepStr + " 格"), "nudge:x-");
        putBtn(20, Material.RED_TERRACOTTA, "&cX 軸 +", List.of("&7向東微調 +" + stepStr + " 格"), "nudge:x+");
        putBtn(21, Material.LIME_CONCRETE, "&aY 軸 -", List.of("&7向下微調 -" + stepStr + " 格"), "nudge:y-");
        putBtn(22, Material.LIME_TERRACOTTA, "&aY 軸 +", List.of("&7向上微調 +" + stepStr + " 格"), "nudge:y+");
        putBtn(23, Material.BLUE_CONCRETE, "&bZ 軸 -", List.of("&7向北微調 -" + stepStr + " 格"), "nudge:z-");
        putBtn(24, Material.BLUE_TERRACOTTA, "&bZ 軸 +", List.of("&7向南微調 +" + stepStr + " 格"), "nudge:z+");
        putBtn(25, Material.IRON_BARS, "&f格線對齊歸零", List.of("&7重設偏移為 (0, 0, 0)"), "nudge:reset");

        // 第三排：外觀切換與專屬功能（Slot 29..33）
        if (def.supportsWood()) {
            Material plank = FurnitureRenderer.resolveMaterialOrFallback(inst.woodType().planksMaterial(), Material.OAK_PLANKS);
            putBtn(29, plank, "&6切換木種 &7(" + inst.woodType().displayName() + ")", List.of(
                    "&7支援 11 種原版木種",
                    manager.isVariantCostEnabled() ? "&e每次切換消耗 1 個對應木板（創造免費）" : "&a免費切換",
                    "",
                    "&e▸ 單擊進入木種清單"
            ), "page:wood");
        }
        if (def.supportsDye()) {
            Material dye = FurnitureRenderer.resolveMaterialOrFallback(inst.dyeColor().dyeMaterial(), Material.WHITE_DYE);
            putBtn(30, dye, "&d切換配色 &7(" + inst.dyeColor().displayName() + ")", List.of(
                    "&7支援 16 種原版配色",
                    manager.isVariantCostEnabled() ? "&e每次切換消耗 1 個對應染料（創造免費）" : "&a免費切換",
                    "",
                    "&e▸ 單擊進入配色清單"
            ), "page:dye");
        }
        if (def.isLightToggleable() || def.fireplace()) {
            putBtn(31, inst.active() ? Material.GLOWSTONE : Material.COAL_BLOCK,
                    inst.active() ? "&e開關狀態：已開啟" : "&7開關狀態：已關閉",
                    List.of("&7單擊立即切換真實光照／爐火狀態"), "toggle:active");
        } else if (def.musicPlayer()) {
            putBtn(31, Material.MUSIC_DISC_CAT, "&b留聲機選曲與半徑",
                    List.of(
                            "&7目前狀態：" + (inst.active() ? "&a播放中" : "&7已暫停"),
                            "&7播放半徑：&f" + inst.musicRadius() + " 格",
                            "",
                            "&e▸ 單擊開啟曲庫選單"
                    ), "page:music");
        }
        if (def.hasDisplaySlots()) {
            putBtn(32, def.flowerPot() ? Material.FLOWER_POT : Material.ITEM_FRAME,
                    def.flowerPot() ? "&a管理花盆植栽" : "&a管理展示格 (" + inst.displayItemsView().size() + "/" + def.displaySlots().size() + ")",
                    List.of("&7單擊進入放物／取物／切換直立平放姿勢"), "open:display");
        }
        if (def.isSeat()) {
            putBtn(33, Material.SADDLE, "&a直接入座", List.of("&7關閉面板並坐上此傢俱"), "action:sit");
        }

        // 底排：二段確認收回（Slot 40）與關閉（Slot 49）
        if (confirmPickup) {
            putBtn(40, Material.TNT, "&c&l再次點擊確認收回傢俱！", List.of(
                    "&e收回時會自動退還全部展示物品",
                    "&a並保留目前木種與配色於物品中"
            ), "pickup:confirm");
        } else {
            putBtn(40, Material.CHEST_MINECART, "&c收回此傢俱", List.of(
                    "&7將傢俱收回背包（保留自訂木種／配色）",
                    "&7展示格／花盆內物品將一併退還",
                    "",
                    "&e▸ 單擊一次進入確認狀態"
            ), "pickup:arm");
        }
        putBtn(49, Material.BARRIER, "&c關閉面板", List.of("&7點擊關閉"), "close");
    }

    private void renderWoodPage(FurnitureInstance inst, FurnitureDefinition def) {
        inventory.setItem(4, FurnitureWorkbenchMenu.guiItem(Material.OAK_PLANKS, "&6&l選擇木種（11 種）",
                List.of("&7目前：&f" + inst.woodType().displayName(),
                        manager.isVariantCostEnabled() ? "&e切換消耗 1 個對應木板（創造免費）" : "&a免費切換")));

        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22};
        FurnitureWoodType[] woods = FurnitureWoodType.values();
        boolean creative = viewer.getGameMode() == GameMode.CREATIVE;
        for (int i = 0; i < woods.length && i < slots.length; i++) {
            FurnitureWoodType w = woods[i];
            Material plank = FurnitureRenderer.resolveMaterialOrFallback(w.planksMaterial(), Material.OAK_PLANKS);
            boolean current = inst.woodType() == w;
            int have = creative ? 1 : manager.countIngredient(viewer.getInventory(),
                    FurnitureDefinition.RecipeIngredient.vanilla(w.planksMaterial(), w.displayName() + "木板", 1));
            List<String> lore = new ArrayList<>();
            if (current) {
                lore.add("&a✔ 目前使用中");
            } else if (!manager.isVariantCostEnabled() || creative) {
                lore.add("&a▸ 單擊立即切換（免費）");
            } else {
                lore.add(have >= 1 ? "&a✔ 背包有木板 (" + have + ")，單擊消耗 1 個切換" : "&c✖ 背包缺少對應木板");
            }
            putBtn(slots[i], plank, (current ? "&a&l✔ " : "&f") + w.displayName(), lore, "setwood:" + w.id());
        }
        putBtn(45, Material.ARROW, "&e返回編輯主頁", List.of("&7回到傢俱編輯主頁"), "page:main");
        putBtn(49, Material.BARRIER, "&c關閉面板", List.of(), "close");
    }

    private void renderDyePage(FurnitureInstance inst, FurnitureDefinition def) {
        inventory.setItem(4, FurnitureWorkbenchMenu.guiItem(Material.WHITE_DYE, "&d&l選擇配色（16 色）",
                List.of("&7目前：&f" + inst.dyeColor().displayName(),
                        manager.isVariantCostEnabled() ? "&e切換消耗 1 個對應染料（創造免費）" : "&a免費切換")));

        int[] slots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29
        };
        FurnitureDyeColor[] dyes = FurnitureDyeColor.values();
        boolean creative = viewer.getGameMode() == GameMode.CREATIVE;
        for (int i = 0; i < dyes.length && i < slots.length; i++) {
            FurnitureDyeColor d = dyes[i];
            Material dyeMat = FurnitureRenderer.resolveMaterialOrFallback(d.dyeMaterial(), Material.WHITE_DYE);
            boolean current = inst.dyeColor() == d;
            int have = creative ? 1 : manager.countIngredient(viewer.getInventory(),
                    FurnitureDefinition.RecipeIngredient.vanilla(d.dyeMaterial(), d.displayName() + "染料", 1));
            List<String> lore = new ArrayList<>();
            if (current) {
                lore.add("&a✔ 目前使用中");
            } else if (!manager.isVariantCostEnabled() || creative) {
                lore.add("&a▸ 單擊立即切換（免費）");
            } else {
                lore.add(have >= 1 ? "&a✔ 背包有染料 (" + have + ")，單擊消耗 1 個切換" : "&c✖ 背包缺少對應染料");
            }
            putBtn(slots[i], dyeMat, (current ? "&a&l✔ " : "&f") + d.displayName(), lore, "setdye:" + d.id());
        }
        putBtn(45, Material.ARROW, "&e返回編輯主頁", List.of("&7回到傢俱編輯主頁"), "page:main");
        putBtn(49, Material.BARRIER, "&c關閉面板", List.of(), "close");
    }

    private void renderMusicPage(FurnitureInstance inst, FurnitureDefinition def) {
        List<MusicModels.MusicTrack> tracks = manager.listAvailableMusicTracks();
        int perPage = 21;
        int totalPages = Math.max(1, (tracks.size() + perPage - 1) / perPage);
        if (musicPageIndex >= totalPages) {
            musicPageIndex = totalPages - 1;
        }
        if (musicPageIndex < 0) {
            musicPageIndex = 0;
        }

        inventory.setItem(4, FurnitureWorkbenchMenu.guiItem(Material.JUKEBOX, "&b&l復古留聲機 · 曲目控制", List.of(
                "&7狀態：" + (inst.active() ? "&a播放中" : "&7已暫停"),
                "&7目前曲目：&f" + (inst.musicTrackId() != null ? inst.musicTrackId() : "尚未選擇"),
                "&7播放半徑：&e" + inst.musicRadius() + " &7格（MusicModule 優先級 250）"
        )));

        putBtn(1, inst.active() ? Material.REDSTONE_BLOCK : Material.EMERALD_BLOCK,
                inst.active() ? "&c暫停播放" : "&a開始播放",
                List.of("&7單擊切換播放狀態"), "music:toggle");
        putBtn(2, Material.RED_DYE, "&e半徑 -4 格", List.of("&7目前：" + inst.musicRadius() + " 格"), "music:rad-");
        putBtn(6, Material.LIME_DYE, "&e半徑 +4 格", List.of("&7目前：" + inst.musicRadius() + " 格（上限 " + manager.getMusicMaxRadius() + "）"), "music:rad+");
        putBtn(7, Material.BARRIER, "&c清空並停止曲目", List.of("&7停止留聲機區域播放"), "music:stop");

        int[] trackSlots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34
        };
        if (tracks.isEmpty()) {
            inventory.setItem(22, FurnitureWorkbenchMenu.guiItem(Material.PAPER, "&e目前曲庫無可用曲目",
                    List.of("&7請確認 gameplay/music.yml 已啟用並載入曲目")));
        } else {
            int start = musicPageIndex * perPage;
            for (int i = 0; i < perPage && (start + i) < tracks.size(); i++) {
                MusicModels.MusicTrack track = tracks.get(start + i);
                boolean playing = track.id().equals(inst.musicTrackId()) && inst.active();
                putBtn(trackSlots[i], playing ? Material.MUSIC_DISC_PIGSTEP : Material.MUSIC_DISC_BLOCKS,
                        (playing ? "&a&l▶ " : "&f") + track.title(),
                        List.of(
                                "&7分類：&f" + track.category(),
                                "&7類型：&8" + track.type().name(),
                                "",
                                playing ? "&a✔ 正在播放中" : "&e▸ 單擊選擇並立即播放"
                        ),
                        "music:play:" + track.id());
            }
        }

        if (musicPageIndex > 0) {
            putBtn(47, Material.ARROW, "&e上一頁", List.of(), "music:prev");
        }
        if (musicPageIndex + 1 < totalPages) {
            putBtn(51, Material.ARROW, "&e下一頁", List.of(), "music:next");
        }
        putBtn(45, Material.ARROW, "&e返回編輯主頁", List.of(), "page:main");
        putBtn(49, Material.BARRIER, "&c關閉面板", List.of(), "close");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        ClickType ct = event.getClick();
        if (ct == ClickType.DROP || ct == ClickType.CONTROL_DROP || ct == ClickType.NUMBER_KEY
                || ct == ClickType.SWAP_OFFHAND || ct == ClickType.DOUBLE_CLICK) {
            return;
        }
        String action = slotActions.get(event.getRawSlot());
        if (action == null) {
            return;
        }
        FurnitureInstance inst = manager.getById(instanceId);
        if (inst == null) {
            viewer.closeInventory();
            return;
        }
        FurnitureDefinition def = manager.getRegistry().getById(inst.definitionId());
        if (def == null) {
            viewer.closeInventory();
            return;
        }

        if ("close".equals(action)) {
            viewer.closeInventory();
            return;
        }
        if ("page:main".equals(action)) {
            this.page = Page.MAIN;
            this.confirmPickup = false;
            playClickSound(viewer);
            open();
            return;
        }
        if ("page:wood".equals(action)) {
            this.page = Page.WOOD;
            this.confirmPickup = false;
            playClickSound(viewer);
            open();
            return;
        }
        if ("page:dye".equals(action)) {
            this.page = Page.DYE;
            this.confirmPickup = false;
            playClickSound(viewer);
            open();
            return;
        }
        if ("page:music".equals(action)) {
            this.page = Page.MUSIC;
            this.confirmPickup = false;
            playClickSound(viewer);
            open();
            return;
        }
        if ("open:display".equals(action)) {
            playClickSound(viewer);
            manager.openDisplaySlotUI(viewer, inst);
            return;
        }
        if ("action:sit".equals(action)) {
            viewer.closeInventory();
            manager.getSeatManager().sitPlayer(viewer, inst, def);
            return;
        }
        if ("pickup:arm".equals(action)) {
            this.confirmPickup = true;
            playClickSound(viewer);
            open();
            return;
        }
        if ("pickup:confirm".equals(action)) {
            viewer.closeInventory();
            ServiceResult res = manager.pickupFurniture(viewer, inst);
            FurnitureManager.sendResult(viewer, res);
            return;
        }

        // 其餘操作點擊時取消收回確認狀態
        this.confirmPickup = false;
        ServiceResult res = null;
        float rStep = manager.getRotateStepDegrees();
        float nStep = manager.getNudgeStep();

        if (action.equals("rot:-90")) {
            res = manager.rotateFurniture(viewer, inst, -90f);
        } else if (action.equals("rot:-step")) {
            res = manager.rotateFurniture(viewer, inst, -rStep);
        } else if (action.equals("rot:reset")) {
            res = manager.resetYaw(viewer, inst);
        } else if (action.equals("rot:+step")) {
            res = manager.rotateFurniture(viewer, inst, rStep);
        } else if (action.equals("rot:+90")) {
            res = manager.rotateFurniture(viewer, inst, 90f);
        } else if (action.equals("nudge:x-")) {
            res = manager.nudgeFurniture(viewer, inst, -nStep, 0f, 0f);
        } else if (action.equals("nudge:x+")) {
            res = manager.nudgeFurniture(viewer, inst, nStep, 0f, 0f);
        } else if (action.equals("nudge:y-")) {
            res = manager.nudgeFurniture(viewer, inst, 0f, -nStep, 0f);
        } else if (action.equals("nudge:y+")) {
            res = manager.nudgeFurniture(viewer, inst, 0f, nStep, 0f);
        } else if (action.equals("nudge:z-")) {
            res = manager.nudgeFurniture(viewer, inst, 0f, 0f, -nStep);
        } else if (action.equals("nudge:z+")) {
            res = manager.nudgeFurniture(viewer, inst, 0f, 0f, nStep);
        } else if (action.equals("nudge:reset")) {
            res = manager.resetOffset(viewer, inst);
        } else if (action.equals("toggle:active") || action.equals("music:toggle")) {
            res = manager.toggleActiveState(viewer, inst, def);
        } else if (action.equals("music:rad-")) {
            res = manager.adjustGramophoneRadius(viewer, inst, -4);
        } else if (action.equals("music:rad+")) {
            res = manager.adjustGramophoneRadius(viewer, inst, 4);
        } else if (action.equals("music:stop")) {
            res = manager.setGramophoneTrack(viewer, inst, null);
        } else if (action.equals("music:prev")) {
            musicPageIndex = Math.max(0, musicPageIndex - 1);
            playClickSound(viewer);
        } else if (action.equals("music:next")) {
            musicPageIndex++;
            playClickSound(viewer);
        } else if (action.startsWith("music:play:")) {
            res = manager.setGramophoneTrack(viewer, inst, action.substring("music:play:".length()));
        } else if (action.startsWith("setwood:")) {
            FurnitureWoodType wood = FurnitureWoodType.parseOrDefault(action.substring("setwood:".length()), null);
            if (wood != null) {
                res = manager.changeWoodType(viewer, inst, wood);
            }
        } else if (action.startsWith("setdye:")) {
            FurnitureDyeColor dye = FurnitureDyeColor.parseOrDefault(action.substring("setdye:".length()), null);
            if (dye != null) {
                res = manager.changeDyeColor(viewer, inst, dye);
            }
        }

        if (res != null) {
            FurnitureManager.sendResult(viewer, res);
            if (res.status() != ServiceResult.Status.SUCCESS) {
                playErrorSound(viewer);
            }
        }
        open();
    }

    private void putBtn(int slot, Material mat, String name, List<String> lore, String actionKey) {
        inventory.setItem(slot, FurnitureWorkbenchMenu.guiItem(mat, name, lore));
        slotActions.put(slot, actionKey);
    }

    private void fillBorder(Material pane) {
        var filler = FurnitureWorkbenchMenu.guiItem(pane, " ", List.of());
        for (int i = 0; i < 54; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) {
                inventory.setItem(i, filler);
            }
        }
    }
}
