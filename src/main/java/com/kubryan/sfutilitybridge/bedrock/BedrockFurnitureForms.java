package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.furniture.FurnitureCategory;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.DisplaySlotSpec;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.RecipeIngredient;
import com.kubryan.sfutilitybridge.furniture.FurnitureDyeColor;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.DisplaySlotEntry;
import com.kubryan.sfutilitybridge.furniture.FurnitureManager;
import com.kubryan.sfutilitybridge.furniture.FurnitureWoodType;
import com.kubryan.sfutilitybridge.music.MusicModels;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 傢俱系統基岩版原生表單（Floodgate / Cumulus SimpleForm）：
 * 全單擊按鈕操作，完整對齊 Java 版木工工作台／圖鑑、旋轉微調、11 木種／16 配色切換、展示格管理與留聲機選曲。
 */
final class BedrockFurnitureForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;

    BedrockFurnitureForms(BedrockFormSupport support) {
        this.plugin = support.getPlugin();
        this.support = support;
    }

    boolean openCatalogOrWorkbenchForm(Player player, FurnitureCategory category, boolean craftMode) {
        FurnitureManager mgr = plugin.getFurnitureManager();
        if (mgr == null || !mgr.isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        FurnitureCategory activeCat = category != null ? category : FurnitureCategory.LIVING_ROOM;
        boolean layoutOn = mgr.isLayoutMode(player);

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 1. 佈置模式快速開關
        buttons.add(layoutOn
                ? "§a§l[模式] 佈置模式：開啟中§r\n§8點擊關閉（恢復點擊傢俱日常互動）"
                : "§e§l[模式] 佈置模式：已關閉§r\n§8點擊開啟（點任何傢俱直接進入編輯）");
        actions.add(() -> {
            mgr.toggleLayoutMode(player);
            openCatalogOrWorkbenchForm(player, activeCat, craftMode);
        });

        // 2. 分類切換按鈕
        buttons.add("§b§l[分類] 切換主題分類§r\n§8目前：" + activeCat.plainName() + "（點此切換五大主題）");
        actions.add(() -> openCategoryPickerForm(player, craftMode));

        // 3. 該分類所有傢俱
        List<FurnitureDefinition> defs = mgr.getRegistry().catalogByCategory(activeCat);
        boolean creative = player.getGameMode() == GameMode.CREATIVE;
        for (FurnitureDefinition def : defs) {
            boolean enough = true;
            if (!creative) {
                for (RecipeIngredient ing : def.recipeIngredients()) {
                    if (mgr.countIngredient(player.getInventory(), ing) < ing.amount()) {
                        enough = false;
                        break;
                    }
                }
            }
            String badge = craftMode ? (enough ? "§a[可製作] " : "§c[缺料] ") : "§6[圖鑑] ";
            buttons.add(badge + "§l" + def.displayName() + "§r\n§8" + def.description());
            actions.add(() -> openDefinitionDetailForm(player, def, activeCat, craftMode));
        }

        buttons.add("§7關閉");
        actions.add(() -> {});

        String title = (craftMode ? "§6§l木工傢俱工作台" : "§6§l傢俱裝潢圖鑑") + " · " + activeCat.plainName();
        String content = "§7" + activeCat.description()
                + "\n§7共 §f" + defs.size() + " §7款傢俱"
                + (craftMode ? "（點擊品項查看材料並一鍵製作）" : "（於木工傢俱工作台消耗材料製作）");

        return support.sendSimpleForm(player, title, content, buttons, idx -> {
            if (idx >= 0 && idx < actions.size()) {
                actions.get(idx).run();
            }
        }, null);
    }

    private void openCategoryPickerForm(Player player, boolean craftMode) {
        FurnitureManager mgr = plugin.getFurnitureManager();
        if (mgr == null) return;

        List<String> buttons = new ArrayList<>();
        FurnitureCategory[] cats = FurnitureCategory.values();
        for (FurnitureCategory cat : cats) {
            int count = mgr.getRegistry().catalogByCategory(cat).size();
            buttons.add("§6§l" + cat.plainName() + " §7(" + count + " 款)§r\n§8" + cat.description());
        }
        buttons.add("§7返回");

        support.sendSimpleForm(player, "§6§l選擇傢俱主題分類", "§7請選擇要瀏覽的傢俱主題：", buttons, idx -> {
            if (idx >= 0 && idx < cats.length) {
                openCatalogOrWorkbenchForm(player, cats[idx], craftMode);
            } else {
                openCatalogOrWorkbenchForm(player, FurnitureCategory.LIVING_ROOM, craftMode);
            }
        }, null);
    }

    private void openDefinitionDetailForm(Player player, FurnitureDefinition def, FurnitureCategory backCat, boolean craftMode) {
        FurnitureManager mgr = plugin.getFurnitureManager();
        if (mgr == null) return;

        boolean creative = player.getGameMode() == GameMode.CREATIVE;
        StringBuilder sb = new StringBuilder();
        sb.append("§7").append(def.description()).append("\n\n§6所需材料：\n");
        for (RecipeIngredient ing : def.recipeIngredients()) {
            int have = creative ? ing.amount() : mgr.countIngredient(player.getInventory(), ing);
            boolean ok = creative || have >= ing.amount();
            sb.append(ok ? "§a✔ " : "§c✖ ")
                    .append("§f").append(ing.displayLabel())
                    .append(" §7×").append(ing.amount())
                    .append(creative ? " §8(創造)" : " §8(背包 " + have + ")")
                    .append("\n");
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (craftMode) {
            buttons.add("§a§l[製作] 立即製作 1 個「" + def.displayName() + "」");
            actions.add(() -> {
                ServiceResult res = mgr.craftFromWorkbench(player, def);
                FurnitureManager.sendResult(player, res);
                openDefinitionDetailForm(player, def, backCat, true);
            });
        }
        buttons.add("§e返回「" + backCat.plainName() + "」清單");
        actions.add(() -> openCatalogOrWorkbenchForm(player, backCat, craftMode));
        buttons.add("§7關閉");
        actions.add(() -> {});

        support.sendSimpleForm(player, "§6§l" + def.displayName(), sb.toString(), buttons, idx -> {
            if (idx >= 0 && idx < actions.size()) {
                actions.get(idx).run();
            }
        }, null);
    }

    // ==================== 單件傢俱編輯表單 ====================

    boolean openEditForm(Player player, UUID instanceId) {
        FurnitureManager mgr = plugin.getFurnitureManager();
        if (mgr == null || !mgr.isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        FurnitureInstance inst = mgr.getById(instanceId);
        if (inst == null) {
            return false;
        }
        FurnitureDefinition def = mgr.getRegistry().getById(inst.definitionId());
        if (def == null) {
            return false;
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        float rStep = mgr.getRotateStepDegrees();
        int stepDeg = Math.round(rStep);

        buttons.add("§e§l[旋轉] 順時針 +" + stepDeg + "°§r\n§8目前朝向 " + Math.round(inst.yawDegrees()) + "°");
        actions.add(() -> {
            FurnitureManager.sendResult(player, mgr.rotateFurniture(player, inst, rStep));
            openEditForm(player, instanceId);
        });

        buttons.add("§e§l[旋轉] 逆時針 -" + stepDeg + "°§r\n§8目前朝向 " + Math.round(inst.yawDegrees()) + "°");
        actions.add(() -> {
            FurnitureManager.sendResult(player, mgr.rotateFurniture(player, inst, -rStep));
            openEditForm(player, instanceId);
        });

        buttons.add("§e§l[旋轉] 順時針 +90° / 重設朝向§r\n§8快速調整基準四方向");
        actions.add(() -> {
            FurnitureManager.sendResult(player, mgr.rotateFurniture(player, inst, 90f));
            openEditForm(player, instanceId);
        });

        buttons.add("§b§l[微調] 三軸微調位置與格線對齊§r\n§8目前偏移 "
                + String.format("(%.3f, %.3f, %.3f)", inst.offsetX(), inst.offsetY(), inst.offsetZ()));
        actions.add(() -> openNudgeForm(player, instanceId));

        if (def.supportsWood()) {
            buttons.add("§6§l[木種] 切換木種（11 種）§r\n§8目前：" + inst.woodType().displayName()
                    + (mgr.isVariantCostEnabled() ? "（耗 1 對應木板）" : "（免費）"));
            actions.add(() -> openWoodPickerForm(player, instanceId));
        }
        if (def.supportsDye()) {
            buttons.add("§d§l[配色] 切換顏色（16 色）§r\n§8目前：" + inst.dyeColor().displayName()
                    + (mgr.isVariantCostEnabled() ? "（耗 1 對應染料）" : "（免費）"));
            actions.add(() -> openDyePickerForm(player, instanceId));
        }
        if (def.isLightToggleable() || def.fireplace()) {
            buttons.add((inst.active() ? "§e§l[開關] 目前已開啟" : "§7§l[開關] 目前已關閉") + "§r\n§8點擊切換真實光照／爐火");
            actions.add(() -> {
                FurnitureManager.sendResult(player, mgr.toggleActiveState(player, inst, def));
                openEditForm(player, instanceId);
            });
        }
        if (def.hasDisplaySlots()) {
            buttons.add("§a§l[展示] 管理" + (def.flowerPot() ? "花盆植栽" : "展示格")
                    + " (" + inst.displayItemsView().size() + "/" + def.displaySlots().size() + ")§r\n§8放上／取回物品與切換姿勢");
            actions.add(() -> openDisplaySlotForm(player, instanceId));
        }
        if (def.musicPlayer()) {
            buttons.add("§b§l[音樂] 留聲機選曲與半徑§r\n§8" + (inst.active() ? "播放中" : "已暫停") + " | 半徑 " + inst.musicRadius() + " 格");
            actions.add(() -> openMusicForm(player, instanceId));
        }
        if (def.isSeat()) {
            buttons.add("§a§l[入座] 立即坐上此傢俱");
            actions.add(() -> mgr.getSeatManager().sitPlayer(player, inst, def));
        }

        buttons.add("§c§l[收回] 收回此傢俱至背包§r\n§8保留自訂外觀並自動退還全部展示物品");
        actions.add(() -> openPickupConfirmForm(player, instanceId, def.displayName()));

        buttons.add("§7關閉");
        actions.add(() -> {});

        String content = "§7傢俱：§f" + def.displayName()
                + "\n§7朝向：§e" + Math.round(inst.yawDegrees()) + "°"
                + " §8| §7偏移：§f" + String.format("(%.3f, %.3f, %.3f)", inst.offsetX(), inst.offsetY(), inst.offsetZ());

        return support.sendSimpleForm(player, "§6§l傢俱編輯 · " + def.displayName(), content, buttons, idx -> {
            if (idx >= 0 && idx < actions.size()) {
                actions.get(idx).run();
            }
        }, null);
    }

    private void openNudgeForm(Player player, UUID instanceId) {
        FurnitureManager mgr = plugin.getFurnitureManager();
        if (mgr == null) return;
        FurnitureInstance inst = mgr.getById(instanceId);
        if (inst == null) return;
        float s = mgr.getNudgeStep();

        List<String> buttons = List.of(
                "§cX 軸 +（向東 +" + s + "）",
                "§cX 軸 -（向西 -" + s + "）",
                "§aY 軸 +（向上 +" + s + "）",
                "§aY 軸 -（向下 -" + s + "）",
                "§bZ 軸 +（向南 +" + s + "）",
                "§bZ 軸 -（向北 -" + s + "）",
                "§f格線對齊歸零 (0, 0, 0)",
                "§e返回編輯主頁"
        );
        String content = String.format("§7目前偏移：§f(%.3f, %.3f, %.3f)\n§7最大安全半徑：§f±%.3f 格",
                inst.offsetX(), inst.offsetY(), inst.offsetZ(), mgr.getMaxOffset());

        support.sendSimpleForm(player, "§b§l三軸微調位置", content, buttons, idx -> {
            switch (idx) {
                case 0 -> { FurnitureManager.sendResult(player, mgr.nudgeFurniture(player, inst, s, 0f, 0f)); openNudgeForm(player, instanceId); }
                case 1 -> { FurnitureManager.sendResult(player, mgr.nudgeFurniture(player, inst, -s, 0f, 0f)); openNudgeForm(player, instanceId); }
                case 2 -> { FurnitureManager.sendResult(player, mgr.nudgeFurniture(player, inst, 0f, s, 0f)); openNudgeForm(player, instanceId); }
                case 3 -> { FurnitureManager.sendResult(player, mgr.nudgeFurniture(player, inst, 0f, -s, 0f)); openNudgeForm(player, instanceId); }
                case 4 -> { FurnitureManager.sendResult(player, mgr.nudgeFurniture(player, inst, 0f, 0f, s)); openNudgeForm(player, instanceId); }
                case 5 -> { FurnitureManager.sendResult(player, mgr.nudgeFurniture(player, inst, 0f, 0f, -s)); openNudgeForm(player, instanceId); }
                case 6 -> { FurnitureManager.sendResult(player, mgr.resetOffset(player, inst)); openNudgeForm(player, instanceId); }
                default -> openEditForm(player, instanceId);
            }
        }, null);
    }

    private void openWoodPickerForm(Player player, UUID instanceId) {
        FurnitureManager mgr = plugin.getFurnitureManager();
        if (mgr == null) return;
        FurnitureInstance inst = mgr.getById(instanceId);
        if (inst == null) return;

        FurnitureWoodType[] woods = FurnitureWoodType.values();
        List<String> buttons = new ArrayList<>();
        for (FurnitureWoodType w : woods) {
            boolean cur = inst.woodType() == w;
            buttons.add((cur ? "§a§l✔ " : "§f") + w.displayName()
                    + (cur ? "§r\n§a目前使用中" : (mgr.isVariantCostEnabled() ? "§r\n§8需消耗 1 個對應木板" : "§r\n§8免費切換")));
        }
        buttons.add("§e返回編輯主頁");

        support.sendSimpleForm(player, "§6§l選擇木種（11 種）", "§7點擊木種立即套用外觀：", buttons, idx -> {
            if (idx >= 0 && idx < woods.length) {
                FurnitureManager.sendResult(player, mgr.changeWoodType(player, inst, woods[idx]));
                openWoodPickerForm(player, instanceId);
            } else {
                openEditForm(player, instanceId);
            }
        }, null);
    }

    private void openDyePickerForm(Player player, UUID instanceId) {
        FurnitureManager mgr = plugin.getFurnitureManager();
        if (mgr == null) return;
        FurnitureInstance inst = mgr.getById(instanceId);
        if (inst == null) return;

        FurnitureDyeColor[] dyes = FurnitureDyeColor.values();
        List<String> buttons = new ArrayList<>();
        for (FurnitureDyeColor d : dyes) {
            boolean cur = inst.dyeColor() == d;
            buttons.add((cur ? "§a§l✔ " : "§f") + d.displayName()
                    + (cur ? "§r\n§a目前使用中" : (mgr.isVariantCostEnabled() ? "§r\n§8需消耗 1 個對應染料" : "§r\n§8免費切換")));
        }
        buttons.add("§e返回編輯主頁");

        support.sendSimpleForm(player, "§d§l選擇配色（16 色）", "§7點擊顏色立即套用外觀：", buttons, idx -> {
            if (idx >= 0 && idx < dyes.length) {
                FurnitureManager.sendResult(player, mgr.changeDyeColor(player, inst, dyes[idx]));
                openDyePickerForm(player, instanceId);
            } else {
                openEditForm(player, instanceId);
            }
        }, null);
    }

    private void openPickupConfirmForm(Player player, UUID instanceId, String name) {
        FurnitureManager mgr = plugin.getFurnitureManager();
        if (mgr == null) return;
        List<String> buttons = List.of("§c§l確認收回「" + name + "」", "§e取消並返回編輯");
        support.sendSimpleForm(
                player,
                "§c§l確認收回傢俱",
                "§7收回「§f" + name + "§7」時：\n§8• 所有展示格／花盆內物品會退回背包\n§8• 自訂木種與配色會保留於傢俱物品中",
                buttons,
                idx -> {
                    if (idx == 0) {
                        FurnitureInstance inst = mgr.getById(instanceId);
                        if (inst != null) {
                            FurnitureManager.sendResult(player, mgr.pickupFurniture(player, inst));
                        }
                    } else {
                        openEditForm(player, instanceId);
                    }
                },
                null
        );
    }

    // ==================== 展示格／花盆管理表單 ====================

    boolean openDisplaySlotForm(Player player, UUID instanceId) {
        FurnitureManager mgr = plugin.getFurnitureManager();
        if (mgr == null || !mgr.isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        FurnitureInstance inst = mgr.getById(instanceId);
        if (inst == null) return false;
        FurnitureDefinition def = mgr.getRegistry().getById(inst.definitionId());
        if (def == null || !def.hasDisplaySlots()) return false;

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        List<DisplaySlotSpec> specs = def.displaySlots();

        for (int i = 0; i < specs.size(); i++) {
            final int slotIdx = i;
            DisplaySlotSpec spec = specs.get(i);
            DisplaySlotEntry entry = inst.getDisplayItem(i);
            if (entry == null) {
                buttons.add("§a§l[空位] " + spec.label() + "§r\n§8點擊放上 1 個主手物品");
                actions.add(() -> {
                    FurnitureManager.sendResult(player, mgr.putDisplayItemFromHand(player, inst, slotIdx));
                    openDisplaySlotForm(player, instanceId);
                });
            } else {
                buttons.add("§e§l[取回] " + spec.label() + "§r\n§8點擊將此格展示物取回背包");
                actions.add(() -> {
                    FurnitureManager.sendResult(player, mgr.takeDisplayItem(player, inst, slotIdx));
                    openDisplaySlotForm(player, instanceId);
                });
                if (!def.flowerPot()) {
                    buttons.add("§b§l[姿勢] " + spec.label() + "：" + (entry.flatPose() ? "平放" : "直立") + "§r\n§8點擊切換直立 ↔ 平放");
                    actions.add(() -> {
                        FurnitureManager.sendResult(player, mgr.toggleDisplaySlotPose(player, inst, slotIdx));
                        openDisplaySlotForm(player, instanceId);
                    });
                }
            }
        }

        buttons.add("§6進入傢俱編輯面板");
        actions.add(() -> openEditForm(player, instanceId));
        buttons.add("§7關閉");
        actions.add(() -> {});

        String content = def.flowerPot()
                ? "§7請將原版花朵、樹苗或蕨類拿在主手後點擊空位插花："
                : "§7點擊空位放上主手物品，點擊已有物品可取回或切換姿勢：";

        return support.sendSimpleForm(player, "§6§l" + def.displayName() + " · 展示管理", content, buttons, idx -> {
            if (idx >= 0 && idx < actions.size()) {
                actions.get(idx).run();
            }
        }, null);
    }

    // ==================== 留聲機選曲表單 ====================

    boolean openMusicForm(Player player, UUID instanceId) {
        FurnitureManager mgr = plugin.getFurnitureManager();
        if (mgr == null || !mgr.isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        FurnitureInstance inst = mgr.getById(instanceId);
        if (inst == null) return false;
        FurnitureDefinition def = mgr.getRegistry().getById(inst.definitionId());
        if (def == null || !def.musicPlayer()) return false;

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add(inst.active() ? "§c§l[暫停] 暫停留聲機播放" : "§a§l[播放] 開始留聲機播放");
        actions.add(() -> {
            FurnitureManager.sendResult(player, mgr.toggleActiveState(player, inst, def));
            openMusicForm(player, instanceId);
        });

        buttons.add("§e§l[半徑] 播放半徑 +4 格§r\n§8目前 " + inst.musicRadius() + " 格（上限 " + mgr.getMusicMaxRadius() + "）");
        actions.add(() -> {
            FurnitureManager.sendResult(player, mgr.adjustGramophoneRadius(player, inst, 4));
            openMusicForm(player, instanceId);
        });

        buttons.add("§e§l[半徑] 播放半徑 -4 格§r\n§8目前 " + inst.musicRadius() + " 格");
        actions.add(() -> {
            FurnitureManager.sendResult(player, mgr.adjustGramophoneRadius(player, inst, -4));
            openMusicForm(player, instanceId);
        });

        List<MusicModels.MusicTrack> tracks = mgr.listAvailableMusicTracks();
        for (MusicModels.MusicTrack track : tracks) {
            boolean cur = track.id().equals(inst.musicTrackId()) && inst.active();
            buttons.add((cur ? "§a§l▶ " : "§f") + track.title() + "§r\n§8" + track.category() + " | " + track.type().name());
            actions.add(() -> {
                FurnitureManager.sendResult(player, mgr.setGramophoneTrack(player, inst, track.id()));
                openMusicForm(player, instanceId);
            });
        }

        buttons.add("§6進入傢俱編輯面板");
        actions.add(() -> openEditForm(player, instanceId));
        buttons.add("§7關閉");
        actions.add(() -> {});

        String content = "§7狀態：" + (inst.active() ? "§a播放中" : "§7已暫停")
                + "\n§7曲目：§f" + (inst.musicTrackId() != null ? inst.musicTrackId() : "尚未選擇")
                + " §8| §7半徑：§e" + inst.musicRadius() + " 格";

        return support.sendSimpleForm(player, "§b§l復古留聲機 · 選曲面板", content, buttons, idx -> {
            if (idx >= 0 && idx < actions.size()) {
                actions.get(idx).run();
            }
        }, null);
    }
}
