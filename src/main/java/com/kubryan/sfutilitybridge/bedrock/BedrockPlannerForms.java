package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chop.TreeChopManager;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkRepository;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.harvest.RightClickHarvestManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.HomeMenu;
import com.kubryan.sfutilitybridge.gui.LandDetailMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.gui.QuestMenu;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.land.*;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import com.kubryan.sfutilitybridge.gui.ResearchMenu;
import com.kubryan.sfutilitybridge.gui.ScoreboardSettingsMenu;
import com.kubryan.sfutilitybridge.hud.ScoreboardModule;
import com.kubryan.sfutilitybridge.gui.AutoSortMenu;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.sort.SortCategory;
import com.kubryan.sfutilitybridge.gui.TeleportMenu;
import com.kubryan.sfutilitybridge.gui.TrashFilterMenu;
import com.kubryan.sfutilitybridge.gui.WarpMenu;
import com.kubryan.sfutilitybridge.gui.WaypointMenu;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import com.kubryan.sfutilitybridge.restock.AutoRestockManager;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.TeleportService;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.slimefun.MultiblockBatchListener;
import com.kubryan.sfutilitybridge.system.AutoRestartManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialModels;
import com.kubryan.sfutilitybridge.tutorial.TutorialProgressManager;
import com.kubryan.sfutilitybridge.planner.MaterialKey;
import com.kubryan.sfutilitybridge.planner.MaterialPlannerManager;
import com.kubryan.sfutilitybridge.planner.PlannerModels;
import com.kubryan.sfutilitybridge.planner.PlannerWebExporter;
import com.kubryan.sfutilitybridge.planner.RecipeCalculator;
import com.kubryan.sfutilitybridge.debugstick.DebugStickManager;
import com.kubryan.sfutilitybridge.debugstick.DebugStickProperty;
import com.kubryan.sfutilitybridge.backpack.BackpackQuickService;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * 材料規劃器原生表單（首頁、搜尋、歷史、分類、物品清單、已儲存計畫與結果頁）。
 */
final class BedrockPlannerForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;
    private final BedrockFormManager manager;

    BedrockPlannerForms(BedrockFormSupport support, BedrockFormManager manager) {
        this.plugin = support.getPlugin();
        this.support = support;
        this.manager = manager;
    }

    boolean openPlannerHomeForm(Player player) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !pm.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        int savedCount = pm.getSavedPlans(player).size();
        int historyCount = pm.getSearchHistory(player).size();
        boolean webEnabled = pm.isWebExportEnabled();

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§b§l[搜尋] 搜尋 Slimefun 物品§r\n§8依名稱或 Slimefun ID 搜尋全部物品");
        actions.add(() -> openPlannerSearchForm(player));

        buttons.add("§a§l[分類] 依 Slimefun 分類瀏覽§r\n§8瀏覽伺服器全部 " + pm.getCategories().size() + " 個分類");
        actions.add(() -> openPlannerCategoriesForm(player, 0));

        buttons.add("§e§l[歷史] 搜尋歷史紀錄 §7(" + historyCount + "/" + MaterialPlannerManager.MAX_SEARCH_HISTORY + ")§r\n§8快速重查近期搜尋過的關鍵字");
        actions.add(() -> openPlannerHistoryForm(player));

        buttons.add("§6§l[清單] 已保存的材料規劃 §7(" + savedCount + "/" + MaterialPlannerManager.MAX_SAVED_PLANS + ")§r\n§8開啟後依目前背包即時重算缺料");
        actions.add(() -> openPlannerSavedPlansForm(player));

        if (webEnabled) {
            int cartCount = pm.getWebCart(player).size();
            buttons.add("§b§l[網頁] 網頁規劃購物車 §7(" + cartCount + "/" + MaterialPlannerManager.MAX_WEB_CART_ITEMS + ")§r\n§8管理多物品清單並取得可複製網頁連結");
            actions.add(() -> openPlannerWebCartForm(player));
        }

        buttons.add("§7返回分類選單");
        actions.add(() -> manager.openCategoryForm(player, MainMenu.Category.SLIMEFUN));

        return support.sendSimpleForm(
                player,
                "§6§l製作材料規劃器",
                "§7選擇 Slimefun 物品即可計算直接／基礎材料需求、背包已有、缺少數量與研究狀態：",
                buttons,
                idx -> {
                    support.playClickSound(player);
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> manager.openCategoryForm(player, MainMenu.Category.SLIMEFUN)
        );
    }

    boolean openPlannerSearchForm(Player player) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !support.isAvailableFor(player)) {
            return false;
        }
        return support.sendCustomInputForm(
                player,
                "§8§l搜尋 Slimefun 物品",
                "§f請輸入物品顯示名稱或 Slimefun ID：",
                "例如：太陽能、SOLAR_GENERATOR、電路",
                "",
                input -> {
                    String q = input == null ? "" : input.trim();
                    if (q.isEmpty()) {
                        openPlannerHomeForm(player);
                        return;
                    }
                    pm.recordSearchHistory(player, q);
                    List<MaterialPlannerManager.IndexedItem> found = pm.searchItems(q);
                    openPlannerItemListForm(player, "§b搜尋：" + q, found, 0, () -> openPlannerHomeForm(player));
                },
                () -> openPlannerHomeForm(player)
        );
    }

    boolean openPlannerHistoryForm(Player player) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !support.isAvailableFor(player)) {
            return false;
        }
        List<String> history = pm.getSearchHistory(player);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (String kw : history) {
            buttons.add("§b§l" + BedrockFormSupport.toBedrockSafeText(kw) + "§r\n§8點擊重新搜尋");
            actions.add(() -> {
                pm.recordSearchHistory(player, kw);
                support.playClickSound(player);
                List<MaterialPlannerManager.IndexedItem> found = pm.searchItems(kw);
                openPlannerItemListForm(player, "§b搜尋：" + kw, found, 0, () -> openPlannerHistoryForm(player));
            });
        }
        if (!history.isEmpty()) {
            buttons.add("§c§l[清空] 清空全部搜尋歷史");
            actions.add(() -> {
                pm.clearSearchHistory(player);
                support.playClickSound(player);
                openPlannerHistoryForm(player);
            });
        }
        buttons.add("§7返回規劃器首頁");
        actions.add(() -> {
            support.playClickSound(player);
            openPlannerHomeForm(player);
        });

        return support.sendSimpleForm(
                player,
                "§e§l搜尋歷史紀錄",
                history.isEmpty() ? "§7目前沒有搜尋歷史紀錄。" : "§7點擊下方關鍵字立即重新搜尋：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openPlannerHomeForm(player)
        );
    }

    boolean openPlannerCategoriesForm(Player player, int page) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !support.isAvailableFor(player)) {
            return false;
        }
        List<MaterialPlannerManager.CategoryEntry> cats = pm.getCategories();
        int pageSize = 15;
        int totalPages = Math.max(1, (int) Math.ceil(cats.size() / (double) pageSize));
        int safePage = Math.clamp(page, 0, totalPages - 1);
        int start = safePage * pageSize;
        int end = Math.min(start + pageSize, cats.size());

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (int i = start; i < end; i++) {
            MaterialPlannerManager.CategoryEntry cat = cats.get(i);
            String catName = cat.resolveDisplayNameFor(player);
            buttons.add("§a§l" + BedrockFormSupport.toBedrockSafeText(catName) + "§r\n§8共 " + cat.items().size() + " 項物品");
            actions.add(() -> {
                support.playClickSound(player);
                openPlannerItemListForm(player, "§a" + catName, cat.items(), 0,
                        () -> openPlannerCategoriesForm(player, safePage));
            });
        }
        if (safePage > 0) {
            buttons.add("§e◀ 上一頁");
            actions.add(() -> {
                support.playClickSound(player);
                openPlannerCategoriesForm(player, safePage - 1);
            });
        }
        if (safePage + 1 < totalPages) {
            buttons.add("§e下一頁 ▶");
            actions.add(() -> {
                support.playClickSound(player);
                openPlannerCategoriesForm(player, safePage + 1);
            });
        }
        buttons.add("§7返回規劃器首頁");
        actions.add(() -> {
            support.playClickSound(player);
            openPlannerHomeForm(player);
        });

        return support.sendSimpleForm(
                player,
                "§a§lSlimefun 分類 §7(" + (safePage + 1) + "/" + totalPages + ")",
                "§7請選擇要瀏覽的分類：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openPlannerHomeForm(player)
        );
    }

    boolean openPlannerItemListForm(
            Player player,
            String title,
            List<MaterialPlannerManager.IndexedItem> items,
            int page,
            Runnable onBack
    ) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !support.isAvailableFor(player)) {
            return false;
        }
        int pageSize = 15;
        int totalPages = Math.max(1, (int) Math.ceil(items.size() / (double) pageSize));
        int safePage = Math.clamp(page, 0, totalPages - 1);
        int start = safePage * pageSize;
        int end = Math.min(start + pageSize, items.size());

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (int i = start; i < end; i++) {
            MaterialPlannerManager.IndexedItem entry = items.get(i);
            PlannerModels.ResearchStatus rs = pm.resolveResearchStatus(player, entry.item());
            buttons.add("§f§l" + BedrockFormSupport.toBedrockSafeText(entry.displayName()) + "§r\n§8" + entry.id() + " · " + rs.bedrockBadge());
            actions.add(() -> {
                support.playClickSound(player);
                openPlannerResultForm(player, entry.item(), 1, PlannerModels.PlanMode.BASE,
                        () -> openPlannerItemListForm(player, title, items, safePage, onBack));
            });
        }
        if (safePage > 0) {
            buttons.add("§e◀ 上一頁");
            actions.add(() -> {
                support.playClickSound(player);
                openPlannerItemListForm(player, title, items, safePage - 1, onBack);
            });
        }
        if (safePage + 1 < totalPages) {
            buttons.add("§e下一頁 ▶");
            actions.add(() -> {
                support.playClickSound(player);
                openPlannerItemListForm(player, title, items, safePage + 1, onBack);
            });
        }
        buttons.add("§7返回上一頁");
        actions.add(() -> {
            support.playClickSound(player);
            if (onBack != null) onBack.run();
            else openPlannerHomeForm(player);
        });

        String content = items.isEmpty()
                ? "§7找不到符合條件的物品。"
                : "§7共 " + items.size() + " 項物品（第 " + (safePage + 1) + "/" + totalPages + " 頁）：";

        return support.sendSimpleForm(
                player,
                BedrockFormSupport.toBedrockSafeText(title),
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                onBack != null ? onBack : () -> openPlannerHomeForm(player)
        );
    }

    boolean openPlannerSavedPlansForm(Player player) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !support.isAvailableFor(player)) {
            return false;
        }
        List<PlannerModels.SavedPlan> plans = pm.getSavedPlans(player);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        String pinnedId = pm.getPinnedPlanId(player);
        for (PlannerModels.SavedPlan plan : plans) {
            SlimefunItem sf = SlimefunItem.getById(plan.targetId());
            boolean valid = sf != null && !sf.isDisabled();
            boolean pinned = plan.planId().equals(pinnedId);
            if (valid) {
                PlannerModels.ResearchStatus rs = pm.resolveResearchStatus(player, sf);
                String tag = pinned ? "§a§l[追蹤中] " : "§6§l";
                buttons.add(tag + BedrockFormSupport.toBedrockSafeText(MaterialKey.stripColors(sf.getItemName()))
                        + " §ex" + plan.targetAmount() + "§r\n§8" + plan.mode().label() + " · " + rs.bedrockBadge());
                actions.add(() -> {
                    support.playClickSound(player);
                    openPlannerSavedPlanActionForm(player, plan, sf);
                });
            } else {
                buttons.add("§c§l[已失效] §7" + plan.targetId() + "§r\n§8點擊刪除此失效規劃");
                actions.add(() -> {
                    pm.deleteSavedPlan(player, plan.planId());
                    support.playClickSound(player);
                    openPlannerSavedPlansForm(player);
                });
            }
        }
        buttons.add("§7返回規劃器首頁");
        actions.add(() -> {
            support.playClickSound(player);
            openPlannerHomeForm(player);
        });

        return support.sendSimpleForm(
                player,
                "§6§l已保存的材料規劃 §7(" + plans.size() + "/" + MaterialPlannerManager.MAX_SAVED_PLANS + ")",
                plans.isEmpty() ? "§7目前尚未保存任何規劃。" : "§7選擇規劃以依目前背包即時重算，或進行刪除：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openPlannerHomeForm(player)
        );
    }

    private void openPlannerSavedPlanActionForm(Player player, PlannerModels.SavedPlan plan, SlimefunItem sf) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        boolean pinned = plan.planId().equals(pm.getPinnedPlanId(player));
        support.sendSimpleForm(
                player,
                "§6§l規劃操作",
                "§7目標：§f" + BedrockFormSupport.toBedrockSafeText(MaterialKey.stripColors(sf.getItemName()))
                        + " §ex" + plan.targetAmount()
                        + "\n§7模式：§b" + plan.mode().label()
                        + "\n§7側邊欄追蹤：" + (pinned ? "§a進行中" : "§7未釘選"),
                List.of(
                        "§a§l開啟並依目前背包重算",
                        pinned ? "§e§l[取消] 取消側邊欄進度追蹤" : "§b§l[釘選] 追蹤此規劃至側邊欄",
                        "§c§l刪除此已保存規劃",
                        "§7返回清單"
                ),
                idx -> {
                    switch (idx) {
                        case 0 -> {
                            support.playClickSound(player);
                            openPlannerResultForm(player, sf, plan.targetAmount(), plan.mode(),
                                    () -> openPlannerSavedPlansForm(player));
                        }
                        case 1 -> {
                            if (pinned) {
                                pm.unpinPlan(player);
                                support.playToggleSound(player, false);
                                player.sendMessage(BaseMenu.colorizeItemText("&e已取消側邊欄材料進度追蹤。"));
                            } else {
                                pm.pinPlan(player, plan.planId());
                                support.playToggleSound(player, true);
                                player.sendMessage(BaseMenu.colorizeItemText("&a已釘選此規劃至側邊欄即時追蹤！"));
                            }
                            openPlannerSavedPlansForm(player);
                        }
                        case 2 -> {
                            pm.deleteSavedPlan(player, plan.planId());
                            support.playClickSound(player);
                            openPlannerSavedPlansForm(player);
                        }
                        default -> {
                            support.playClickSound(player);
                            openPlannerSavedPlansForm(player);
                        }
                    }
                },
                () -> openPlannerSavedPlansForm(player)
        );
    }

    boolean openPlannerResultForm(
            Player player,
            SlimefunItem target,
            int amount,
            PlannerModels.PlanMode mode,
            Runnable onBack
    ) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || target == null || !support.isAvailableFor(player)) {
            return false;
        }
        PlannerModels.PlanResult res = pm.calculatePlan(player, target, amount, mode);
        StringBuilder sb = new StringBuilder();
        sb.append("§7目標：§6§l").append(BedrockFormSupport.toBedrockSafeText(res.targetName())).append(" §e×").append(res.targetAmount()).append("\n");
        sb.append("§7ID：§f").append(res.targetId()).append(" §8| §7研究：").append(res.targetResearchStatus().bedrockBadge()).append("\n");
        sb.append("§7模式：§b").append(res.mode().label()).append("\n");

        if (res.mode() == PlannerModels.PlanMode.BASE && !res.deductedIntermediates().isEmpty()) {
            sb.append("§a已智慧扣除背包中間產物：§f").append(res.deductedIntermediates().size()).append(" 種\n");
        }
        sb.append("\n");

        if (res.targetUnresolvable()) {
            sb.append("§c⚠ 此目標物品無法拆解：§7").append(res.targetUnresolvableReason());
        } else if (res.materials().isEmpty()) {
            sb.append("§a✔ 背包已有材料已完全滿足製作需求！");
        } else {
            sb.append("§f§l■ 材料需求清單（需 / 有 / 缺）：\n");
            int limit = Math.min(res.materials().size(), 25);
            for (int i = 0; i < limit; i++) {
                PlannerModels.MaterialLine line = res.materials().get(i);
                String tag = line.unresolvable() ? "§e⚠ " : (line.missing() == 0 ? "§a✔ " : "§c✖ ");
                sb.append(tag).append("§f").append(BedrockFormSupport.toBedrockSafeText(line.key().getPlainDisplayName()))
                        .append(" §7(").append(line.required()).append("/")
                        .append("§a").append(line.owned()).append("§7/")
                        .append(line.missing() == 0 ? "§a0" : "§c" + line.missing()).append("§7)");
                if (line.key().isSlimefun()) {
                    sb.append(" ").append(line.researchStatus().bedrockBadge());
                }
                if (line.unresolvable()) {
                    sb.append(" §e[無法拆解]");
                }
                sb.append("\n");
            }
            if (res.materials().size() > limit) {
                sb.append("§8…另有 ").append(res.materials().size() - limit).append(" 項材料");
            }
        }

        PlannerModels.SavedPlan currentPinned = pm.getPinnedPlan(player);
        boolean thisPinned = currentPinned != null
                && currentPinned.targetId().equalsIgnoreCase(target.getId())
                && currentPinned.mode() == mode;
        boolean webEnabled = pm.isWebExportEnabled();

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§e§l[數量] 調整目標製作數量（目前 ×" + res.targetAmount() + "）");
        actions.add(() -> {
            support.playClickSound(player);
            support.sendCustomInputForm(
                    player,
                    "§8§l調整目標製作數量",
                    "§f請輸入目標製作數量（1 ~ " + RecipeCalculator.MAX_TARGET_AMOUNT + "）：",
                    "例如：16、64",
                    String.valueOf(res.targetAmount()),
                    raw -> {
                        int nextQty = res.targetAmount();
                        try {
                            nextQty = Math.clamp(Integer.parseInt(raw.trim()),
                                    RecipeCalculator.MIN_TARGET_AMOUNT, RecipeCalculator.MAX_TARGET_AMOUNT);
                        } catch (NumberFormatException ignored) {
                        }
                        openPlannerResultForm(player, target, nextQty, mode, onBack);
                    },
                    () -> openPlannerResultForm(player, target, res.targetAmount(), mode, onBack)
            );
        });

        buttons.add("§b§l[模式] 切換為「" + res.mode().toggle().label() + "」");
        actions.add(() -> {
            support.playToggleSound(player, mode.toggle() == PlannerModels.PlanMode.BASE);
            openPlannerResultForm(player, target, res.targetAmount(), mode.toggle(), onBack);
        });

        buttons.add(thisPinned ? "§e§l[取消] 取消側邊欄進度追蹤" : "§b§l[釘選] 保存並追蹤至側邊欄");
        actions.add(() -> {
            if (thisPinned) {
                pm.unpinPlan(player);
                support.playToggleSound(player, false);
                player.sendMessage(BaseMenu.colorizeItemText("&e已取消側邊欄材料進度追蹤。"));
            } else if (pm.saveAndPinPlan(player, target.getId(), res.targetAmount(), mode) != null) {
                support.playToggleSound(player, true);
                player.sendMessage(BaseMenu.colorizeItemText("&a已保存並釘選至側邊欄即時追蹤！"));
            } else {
                support.playErrorSound(player);
                player.sendMessage(BaseMenu.colorizeItemText("&c已保存規劃已達上限（" + MaterialPlannerManager.MAX_SAVED_PLANS + " 筆），請先刪除舊規劃。"));
            }
            openPlannerResultForm(player, target, res.targetAmount(), mode, onBack);
        });

        buttons.add("§a§l[保存] 僅手動保存此規劃至清單");
        actions.add(() -> {
            if (pm.savePlan(player, target.getId(), res.targetAmount(), mode)) {
                support.playSuccessSound(player);
                player.sendMessage(BaseMenu.colorizeItemText("&a已保存材料規劃「&f" + res.targetName() + " ×" + res.targetAmount() + "&a」。"));
            } else {
                support.playErrorSound(player);
                player.sendMessage(BaseMenu.colorizeItemText("&c已保存規劃已達上限（" + MaterialPlannerManager.MAX_SAVED_PLANS + " 筆），請先刪除舊規劃。"));
            }
            openPlannerResultForm(player, target, res.targetAmount(), mode, onBack);
        });

        if (webEnabled) {
            List<PlannerModels.WebCartEntry> cart = pm.getWebCart(player);
            PlannerModels.WebCartEntry existingInCart = pm.findWebCartEntry(player, target.getId()).orElse(null);
            buttons.add(existingInCart != null
                    ? "§a§l[購物車] 更新網頁購物車 §7(" + cart.size() + "/" + MaterialPlannerManager.MAX_WEB_CART_ITEMS + ")§r\n§8目前車內：×" + existingInCart.targetAmount() + " · " + existingInCart.mode().label()
                    : "§b§l[購物車] 加入網頁購物車 §7(" + cart.size() + "/" + MaterialPlannerManager.MAX_WEB_CART_ITEMS + ")§r\n§8累積多項物品後一次產生網頁連結");
            actions.add(() -> {
                PlannerModels.CartUpsertResult up = pm.upsertWebCartItem(player, target.getId(), res.targetAmount(), mode);
                switch (up) {
                    case ADDED -> {
                        support.playSuccessSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText("&a已將「&f" + res.targetName() + " ×" + res.targetAmount() + "&a」加入網頁規劃購物車！"));
                    }
                    case UPDATED -> {
                        support.playSuccessSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText("&b已更新網頁規劃購物車中的「&f" + res.targetName() + " ×" + res.targetAmount() + "&b」。"));
                    }
                    case FULL -> {
                        support.playErrorSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText("&c網頁規劃購物車已達上限（" + MaterialPlannerManager.MAX_WEB_CART_ITEMS + " 項），請先於購物車移出部分品項。"));
                    }
                    case INVALID -> support.playErrorSound(player);
                }
                openPlannerResultForm(player, target, res.targetAmount(), mode, onBack);
            });

            buttons.add("§a§l[網頁] 完成並產生網頁連結§r\n§8" + (cart.isEmpty()
                    ? "購物車為空，將自動納入本項並開啟網址複製框"
                    : "匯出購物車內 " + cart.size() + " 項物品至網址複製框"));
            actions.add(() -> {
                List<PlannerModels.WebCartEntry> exportCart = pm.getWebCart(player);
                if (exportCart.isEmpty()) {
                    pm.upsertWebCartItem(player, target.getId(), res.targetAmount(), mode);
                    exportCart = pm.getWebCart(player);
                }
                openPlannerWebLinkCopyForm(player, exportCart,
                        () -> openPlannerResultForm(player, target, res.targetAmount(), mode, onBack));
            });
        }

        buttons.add("§f§l[刷新] 重新掃描背包數量");
        actions.add(() -> {
            support.playClickSound(player);
            openPlannerResultForm(player, target, res.targetAmount(), mode, onBack);
        });

        buttons.add("§7返回上一頁");
        actions.add(() -> {
            support.playClickSound(player);
            if (onBack != null) onBack.run();
            else openPlannerHomeForm(player);
        });

        return support.sendSimpleForm(
                player,
                "§6§l材料規劃結果",
                sb.toString(),
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                onBack != null ? onBack : () -> openPlannerHomeForm(player)
        );
    }

    boolean openPlannerWebCartForm(Player player) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !pm.isWebExportEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        List<PlannerModels.WebCartEntry> cart = pm.getWebCart(player);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (!cart.isEmpty()) {
            buttons.add("§a§l[完成] 產生網頁規劃連結 §7(" + cart.size() + " 項)§r\n§8開啟預填網址輸入框方便全選複製");
            actions.add(() -> openPlannerWebLinkCopyForm(player, cart, () -> openPlannerWebCartForm(player)));
        }

        for (PlannerModels.WebCartEntry entry : cart) {
            SlimefunItem sf = SlimefunItem.getById(entry.targetId());
            boolean valid = sf != null && !sf.isDisabled();
            if (valid) {
                PlannerModels.ResearchStatus rs = pm.resolveResearchStatus(player, sf);
                String name = BedrockFormSupport.toBedrockSafeText(MaterialKey.stripColors(sf.getItemName()));
                buttons.add("§6§l" + name + " §e×" + entry.targetAmount()
                        + "§r\n§8" + entry.mode().label() + " · " + rs.bedrockBadge());
                actions.add(() -> {
                    support.playClickSound(player);
                    openPlannerWebCartItemActionForm(player, entry, sf);
                });
            } else {
                buttons.add("§c§l[已失效] §7" + entry.targetId() + "§r\n§8點擊移出此失效品項");
                actions.add(() -> {
                    pm.removeWebCartItem(player, entry.targetId());
                    support.playClickSound(player);
                    openPlannerWebCartForm(player);
                });
            }
        }

        if (!cart.isEmpty()) {
            buttons.add("§c§l[清空] 清空全部購物車品項");
            actions.add(() -> {
                pm.clearWebCart(player);
                support.playClickSound(player);
                player.sendMessage(BaseMenu.colorizeItemText("&e已清空網頁規劃購物車。"));
                openPlannerWebCartForm(player);
            });
        }

        buttons.add("§7返回規劃器首頁");
        actions.add(() -> {
            support.playClickSound(player);
            openPlannerHomeForm(player);
        });

        String content = cart.isEmpty()
                ? "§7目前購物車是空的。請先搜尋或瀏覽 Slimefun 物品，於結果頁點「加入網頁購物車」。"
                : "§7已選 §f" + cart.size() + "/" + MaterialPlannerManager.MAX_WEB_CART_ITEMS
                        + " §7項物品（產生連結後會保留清單方便微調，點任一品項可調整或移出）：";

        return support.sendSimpleForm(
                player,
                "§b§l網頁規劃購物車 §7(" + cart.size() + "/" + MaterialPlannerManager.MAX_WEB_CART_ITEMS + ")",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openPlannerHomeForm(player)
        );
    }

    private void openPlannerWebCartItemActionForm(
            Player player,
            PlannerModels.WebCartEntry entry,
            SlimefunItem sf
    ) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        String name = BedrockFormSupport.toBedrockSafeText(MaterialKey.stripColors(sf.getItemName()));
        PlannerModels.ResearchStatus rs = pm.resolveResearchStatus(player, sf);
        boolean inCatalog = PlannerWebExporter.isInWebCatalog(sf.getId());

        support.sendSimpleForm(
                player,
                "§b§l購物車品項操作",
                "§7物品：§6§l" + name + " §e×" + entry.targetAmount()
                        + "\n§7模式：§b" + entry.mode().label()
                        + "\n§7研究狀態：" + rs.bedrockBadge()
                        + "\n§7網頁模式：" + (inCatalog ? "§a完整互動配方樹" : "§d伺服器擴充快照"),
                List.of(
                        "§a§l調整數量與模式（開啟結果頁）",
                        "§c§l移出網頁購物車",
                        "§7返回購物車清單"
                ),
                idx -> {
                    switch (idx) {
                        case 0 -> {
                            support.playClickSound(player);
                            openPlannerResultForm(player, sf, entry.targetAmount(), entry.mode(),
                                    () -> openPlannerWebCartForm(player));
                        }
                        case 1 -> {
                            pm.removeWebCartItem(player, entry.targetId());
                            support.playClickSound(player);
                            player.sendMessage(BaseMenu.colorizeItemText("&e已將「&f" + name + "&e」移出網頁規劃購物車。"));
                            openPlannerWebCartForm(player);
                        }
                        default -> {
                            support.playClickSound(player);
                            openPlannerWebCartForm(player);
                        }
                    }
                },
                () -> openPlannerWebCartForm(player)
        );
    }

    private void openPlannerWebLinkCopyForm(
            Player player,
            List<PlannerModels.WebCartEntry> entries,
            Runnable onBack
    ) {
        PlannerWebExporter.ExportBundle bundle = PlannerWebExporter.exportForPlayer(plugin, player, entries);
        if (bundle == null) {
            support.playErrorSound(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[網頁規劃] 目前購物車內沒有可匯出的有效 Slimefun 物品。"));
            if (onBack != null) onBack.run();
            return;
        }

        support.playSuccessSound(player);
        PlannerWebExporter.sendBedrockChatBackup(player, bundle);

        StringBuilder label = new StringBuilder();
        label.append("§a已產生 §f").append(bundle.items().size()).append(" §a項物品的網頁規劃連結！");
        if (bundle.truncated()) {
            label.append("\n§e⚠ 部分第三方擴充快照已依網址長度上限精簡。");
        }
        label.append("\n§7請長按或全選複製下方網址，貼至手機／電腦瀏覽器開啟（聊天室也已同步留下純文字備份）：");

        support.sendCustomInputForm(
                player,
                "§b§l網頁規劃連結（可全選複製）",
                label.toString(),
                "https://...",
                bundle.url(),
                ignored -> {
                    support.playClickSound(player);
                    if (onBack != null) onBack.run();
                },
                () -> {
                    if (onBack != null) onBack.run();
                }
        );
    }
}