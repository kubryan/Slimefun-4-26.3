package com.kubryan.sfutilitybridge.elevator;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.CabinTheme;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorFloor;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorShaft;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ShaftSize;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import com.kubryan.sfutilitybridge.music.MusicModels;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 平滑實體電梯 Java 54 格雙視圖選單（總覽／樓層選擇／管理設定）：
 * 全部操作皆為單擊按鈕（嚴禁右鍵專屬操作），並過濾 Q／數字鍵／F 誤觸。
 */
public final class ElevatorMenu extends BaseMenu {

    public enum ViewMode {
        OVERVIEW,
        FLOOR_SELECT,
        MANAGE
    }

    private static final int[] FLOOR_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38
    };

    private static final int[] OVERVIEW_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final ElevatorManager manager;
    private @Nullable UUID shaftId;
    private @Nullable UUID focusFloorId;
    private ViewMode mode;
    private boolean confirmDismantleShaft = false;
    private boolean confirmUnbindFloor = false;

    private final Map<Integer, Runnable> slotHandlers = new HashMap<>();

    public ElevatorMenu(
            SFUtilityBridge plugin,
            ElevatorManager manager,
            Player viewer,
            @Nullable UUID shaftId,
            @Nullable UUID focusFloorId,
            ViewMode mode
    ) {
        super(
                plugin,
                viewer,
                "gui.elevator-menu",
                resolveTitle(manager, shaftId, mode),
                54
        );
        this.manager = manager;
        this.shaftId = shaftId;
        this.focusFloorId = focusFloorId;
        this.mode = mode;
    }

    private static String resolveTitle(ElevatorManager mgr, @Nullable UUID shaftId, ViewMode mode) {
        if (mode == ViewMode.OVERVIEW || shaftId == null) {
            return "&8&lSFU 終端 &7| &b&l平滑實體電梯總覽";
        }
        ElevatorShaft shaft = mgr.getShaft(shaftId);
        if (shaft == null) {
            return "&8&lSFU 終端 &7| &b&l平滑實體電梯";
        }
        return mode == ViewMode.MANAGE
                ? "&8&lSFU 終端 &7| &6&l電梯管理 &7· &f&l" + shaft.name()
                : "&8&lSFU 終端 &7| &b&l選擇樓層 &7· &f&l" + shaft.name();
    }

    @Override
    protected void setupItems() {
        slotHandlers.clear();
        GuiTheme guiTheme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = guiTheme.createBezelPane();
        ItemStack divider = guiTheme.createTopDividerPane(Material.LIGHT_BLUE_STAINED_GLASS_PANE);
        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, bezel);
        }
        for (int i = 9; i <= 17; i++) {
            inventory.setItem(i, divider);
        }

        if (mode == ViewMode.OVERVIEW || shaftId == null) {
            renderOverview();
            return;
        }
        ElevatorShaft shaft = manager.getShaft(shaftId);
        if (shaft == null) {
            inventory.setItem(22, buildIcon(Material.BARRIER, "&c此電梯已不存在", List.of("&7該電梯捲揚機已被拆除"), false));
            setButton(49, Material.ARROW, "&e返回電梯總覽", List.of(), false, () -> switchView(ViewMode.OVERVIEW, null, null));
            return;
        }
        if (mode == ViewMode.MANAGE) {
            renderManage(shaft);
        } else {
            renderFloorSelect(shaft);
        }
    }

    // ==================== 1. 個人電梯總覽 ====================

    private void renderOverview() {
        List<ElevatorShaft> shafts = manager.getAccessibleShaftsFor(viewer);
        inventory.setItem(4, buildIcon(
                Material.IRON_BLOCK,
                "&b&l平滑實體電梯總覽",
                List.of(
                        "&7顯示你擁有或具備搭乘權限的所有實體電梯",
                        "&7目前可存取：&e" + shafts.size() + " &7部",
                        "",
                        "&8合成位置：黏液指南「空中交通工坊」",
                        "&8使用「電梯調校扳手」綁定捲揚機與樓層面板"
                ),
                true
        ));

        if (shafts.isEmpty()) {
            inventory.setItem(31, buildIcon(
                    Material.PAPER,
                    "&7尚無可存取的實體電梯",
                    List.of(
                            "&7放置「&b電梯捲揚機主機&7」於井道頂部，",
                            "&7再以「&a電梯調校扳手&7」綁定各樓層呼叫面板即可開始使用！"
                    ),
                    false
            ));
        } else {
            int limit = Math.min(shafts.size(), OVERVIEW_SLOTS.length);
            for (int i = 0; i < limit; i++) {
                ElevatorShaft s = shafts.get(i);
                boolean isMgr = manager.canManageShaft(viewer, s);
                int charge = manager.getPulleyCharge(s);
                ElevatorFloor cur = s.getCurrentFloor();
                List<String> lore = new ArrayList<>();
                lore.add("&7位置：&f" + s.worldName() + " (" + s.pulleyX() + ", " + s.pulleyY() + ", " + s.pulleyZ() + ")");
                lore.add("&7規格：&f" + s.shaftSize().displayName() + " &8｜ &7樓層：&e" + s.floors().size() + " 層");
                lore.add("&7主題：&d" + s.theme().displayName());
                lore.add("&7狀態：" + s.runtime().state().badge()
                        + (cur != null ? " &7(" + cur.floorName() + ")" : ""));
                lore.add("&7權限：&a" + s.accessMode().displayName()
                        + " &8｜ &7儲電：&b" + String.format(Locale.ROOT, "%,d", charge) + " J");
                lore.add("");
                lore.add(isMgr ? "&e▸ 點擊開啟管理與樓層面板" : "&e▸ 點擊開啟樓層選擇面板");

                Material iconMat = switch (s.theme()) {
                    case WALNUT_BRASS -> Material.DARK_OAK_DOOR;
                    case PANORAMA_GLASS -> Material.GLASS;
                    case COPPER_FREIGHT -> Material.WAXED_CUT_COPPER;
                };
                setButton(OVERVIEW_SLOTS[i], iconMat, "&b&l" + s.name(), lore, isMgr, () -> {
                    playClickSound(viewer);
                    switchView(isMgr ? ViewMode.MANAGE : ViewMode.FLOOR_SELECT, s.shaftId(),
                            cur != null ? cur.floorId() : null);
                });
            }
        }

        setButton(49, Material.BARRIER, "&c關閉選單", List.of(), false, viewer::closeInventory);
    }

    // ==================== 2. 樓層選擇介面 ====================

    private void renderFloorSelect(ElevatorShaft shaft) {
        ElevatorFloor currentCabinFloor = shaft.getCurrentFloor();
        ElevatorFloor playerFloor = resolvePlayerFloor(shaft);
        int charge = manager.getPulleyCharge(shaft);
        boolean powered = shaft.isOverclockEnabled() && charge >= manager.getFluxEnergyPerSecond();
        double activeSpeed = powered ? manager.getOverclockSpeed() : manager.getBaseSpeed();

        inventory.setItem(4, buildIcon(
                Material.COMPASS,
                "&b&l" + shaft.name() + " &7[" + shaft.shaftSize().displayName() + "]",
                List.of(
                        "&7目前狀態：" + shaft.runtime().state().badge()
                                + (currentCabinFloor != null ? " &f(" + currentCabinFloor.floorName() + ")" : ""),
                        "&7主題外觀：&d" + shaft.theme().displayName(),
                        "&7動力狀態：" + (powered ? "&6⚡ 2× 超頻直達 (" + activeSpeed + " 格/秒)" : "&7基礎模式 (" + activeSpeed + " 格/秒)"),
                        "&7排隊呼叫：&e" + shaft.runtime().callQueue().size() + " &7筆"
                ),
                powered
        ));

        List<ElevatorFloor> floors = shaft.floors(); // 已依 floorY 由高到低排序
        if (floors.isEmpty()) {
            inventory.setItem(31, buildIcon(
                    Material.PAPER,
                    "&e尚未綁定任何樓層",
                    List.of("&7請使用「電梯調校扳手」點擊各樓層呼叫面板完成綁定。"),
                    false
            ));
        } else {
            int limit = Math.min(floors.size(), FLOOR_SLOTS.length);
            for (int i = 0; i < limit; i++) {
                ElevatorFloor floor = floors.get(i);
                boolean isCabinHere = currentCabinFloor != null && floor.floorId().equals(currentCabinFloor.floorId());
                boolean isPlayerHere = playerFloor != null && floor.floorId().equals(playerFloor.floorId());

                double dist = (playerFloor != null) ? Math.abs(floor.floorY() - playerFloor.floorY()) : 0.0;
                int eta = ElevatorMotionMath.estimateTripSeconds(dist, activeSpeed);

                Material mat = isCabinHere ? Material.EMERALD_BLOCK
                        : (isPlayerHere ? Material.GOLD_BLOCK : Material.IRON_INGOT);
                String prefix = isCabinHere ? "&a● " : (isPlayerHere ? "&e★ " : "&f▪ ");
                List<String> lore = new ArrayList<>();
                lore.add("&7樓層高度：&fY = " + floor.floorY() + " &8｜ &7開門面：&f" + floor.doorFacing().displayName());
                if (isCabinHere) lore.add("&a✔ 電梯轎廂目前停靠於此層");
                if (isPlayerHere) lore.add("&e★ 你目前位於此樓層");
                if (!isPlayerHere && playerFloor != null) {
                    lore.add("&7行程距離：&b" + (int) Math.round(dist) + " 格 &8｜ &7預計約 &f" + eta + " 秒");
                }
                lore.add("");
                if (isPlayerHere && !isCabinHere) {
                    lore.add("&e▸ 單擊：呼叫電梯空車前來本層");
                } else if (isPlayerHere) {
                    lore.add("&7電梯已在本層，請選擇欲前往的目標樓層");
                } else {
                    lore.add("&e▸ 單擊：前往「" + floor.floorName() + "」（若梯在他層會自動叫車接送）");
                }

                ElevatorFloor effectiveSource = (playerFloor != null) ? playerFloor : currentCabinFloor;
                setButton(FLOOR_SLOTS[i], mat, prefix + "&l" + floor.floorName(), lore, isCabinHere, () -> {
                    if (effectiveSource == null) return;
                    playClickSound(viewer);
                    viewer.closeInventory();
                    ElevatorFloor dest = isPlayerHere ? null : floor;
                    manager.requestFloorTrip(viewer, shaft, effectiveSource, dest);
                });
            }
        }

        // 底部工具列
        if (playerFloor != null) {
            setButton(45, Material.BELL, "&e&l呼叫電梯到本層", List.of(
                    "&7將電梯呼叫至「&f" + playerFloor.floorName() + "&7」並自動開門"
            ), false, () -> {
                playClickSound(viewer);
                viewer.closeInventory();
                manager.requestFloorTrip(viewer, shaft, playerFloor, null);
            });
        }

        if (manager.canManageShaft(viewer, shaft)) {
            setButton(47, Material.ANVIL, "&6&l開啟電梯管理面板", List.of(
                    "&7切換 3 款主題轎廂、井道規格／2×2 象限、",
                    "&7權限、音樂歌單、超頻與重設本層出口點"
            ), false, () -> {
                playClickSound(viewer);
                switchView(ViewMode.MANAGE, shaft.shaftId(), focusFloorId);
            });
        }

        setButton(49, Material.ARROW, "&7返回電梯總覽", List.of(), false, () -> {
            playClickSound(viewer);
            switchView(ViewMode.OVERVIEW, null, null);
        });
        setButton(53, Material.BARRIER, "&c關閉選單", List.of(), false, viewer::closeInventory);
    }

    // ==================== 3. 電梯管理面板 ====================

    private void renderManage(ElevatorShaft shaft) {
        if (!manager.canManageShaft(viewer, shaft)) {
            switchView(ViewMode.FLOOR_SELECT, shaft.shaftId(), focusFloorId);
            return;
        }
        int charge = manager.getPulleyCharge(shaft);
        ElevatorFloor focusFloor = resolvePlayerFloor(shaft);

        inventory.setItem(4, buildIcon(
                Material.CRAFTER,
                "&6&l電梯管理 &7· &f" + shaft.name(),
                List.of(
                        "&7捲揚機座標：&f" + shaft.worldName() + " (" + shaft.pulleyX() + ", " + shaft.pulleyY() + ", " + shaft.pulleyZ() + ")",
                        "&7目前規格：&b" + shaft.shaftSize().displayName()
                                + (shaft.shaftSize() == ShaftSize.COMPACT_2X2
                                ? " &7[" + ElevatorMotionMath.describeQuadrant(shaft.shaftOffsetX(), shaft.shaftOffsetZ()) + "]" : ""),
                        "&7已綁樓層：&e" + shaft.floors().size() + " / " + manager.getMaxFloorsPerShaft(),
                        "&7捲揚機儲電：&b" + String.format(Locale.ROOT, "%,d", charge) + " J &8（相鄰放通量點自動充電）"
                ),
                true
        ));

        // 排 1（19, 20, 21）：3 款主題轎廂單擊解鎖／切換
        CabinTheme[] themes = CabinTheme.values();
        Material[] themeIcons = {Material.DARK_OAK_PLANKS, Material.LIGHT_BLUE_STAINED_GLASS, Material.WAXED_CUT_COPPER};
        for (int i = 0; i < themes.length; i++) {
            CabinTheme t = themes[i];
            boolean active = (shaft.theme() == t);
            boolean unlocked = shaft.isThemeUnlocked(t) || !manager.isConsumeCabinKitToUnlock() || manager.isAdmin(viewer);
            List<String> lore = new ArrayList<>();
            lore.add(active ? "&a✔ 目前使用中" : (unlocked ? "&a✔ 已解鎖（免費切換）" : "&e🔒 首次解鎖需消耗 1 個「轎廂主題套件」"));
            lore.add("&8解鎖後此電梯可永久免費切換此主題");
            lore.add("");
            lore.add(active ? "&7（目前主題）" : "&e▸ 單擊立即套用此主題");
            setButton(19 + i, themeIcons[i], "&d&l" + t.displayName(), lore, active, () -> {
                if (manager.switchTheme(viewer, shaft, t)) {
                    playSuccessSound(viewer);
                } else {
                    playErrorSound(viewer);
                }
                open();
            });
        }

        // 23: 井道規格（3×3 / 2×2）
        setButton(23, Material.SCAFFOLDING, "&b&l井道規格：&f" + shaft.shaftSize().displayName(), List.of(
                "&73×3 標準寬敞型：最多 4 人，以捲揚機為正中心",
                "&72×2 緊湊家用型：最多 2 人，可調整 4 個象限對齊",
                "",
                "&e▸ 單擊切換規格並顯示粒子框線"
        ), false, () -> {
            playClickSound(viewer);
            manager.toggleShaftSize(viewer, shaft);
            open();
        });

        // 24: 2×2 象限微調（或粒子框線預覽）
        if (shaft.shaftSize() == ShaftSize.COMPACT_2X2) {
            setButton(24, Material.COMPASS, "&e&l2×2 象限微調", List.of(
                    "&7目前對齊：&f" + ElevatorMotionMath.describeQuadrant(shaft.shaftOffsetX(), shaft.shaftOffsetZ()),
                    "&7點擊依序切換四個象限並投射 3 秒粒子框線",
                    "",
                    "&e▸ 單擊切換下一個象限"
            ), true, () -> {
                playClickSound(viewer);
                manager.cycleCompactQuadrant(viewer, shaft);
                open();
            });
        } else {
            setButton(24, Material.END_ROD, "&e&l檢視井道粒子框線", List.of(
                    "&7投射 3 秒 3×3 井道淨空框線粒子，方便檢查阻擋方塊",
                    "",
                    "&e▸ 單擊投射粒子預覽"
            ), false, () -> {
                playClickSound(viewer);
                manager.showShaftPreview(viewer, shaft);
                viewer.closeInventory();
            });
        }

        // 25: 電梯更名
        setButton(25, Material.NAME_TAG, "&e&l修改電梯名稱", List.of(
                "&7目前名稱：&f" + shaft.name(),
                "",
                "&e▸ 單擊於聊天室輸入新名稱"
        ), false, () -> {
            playClickSound(viewer);
            plugin.getChatInputManager().requestInput(
                    viewer,
                    "messages.elevator-rename-prompt",
                    "&e[電梯] 請在聊天室輸入新的電梯名稱（最長 24 字，輸入「取消」退出）：",
                    input -> {
                        ElevatorShaft fresh = manager.getShaft(shaft.shaftId());
                        if (fresh != null && manager.canManageShaft(viewer, fresh)) {
                            fresh.setName(input);
                            manager.saveAllAsync();
                            viewer.sendMessage(BaseMenu.colorizeItemText("&a[電梯] 已更新電梯名稱為：&f" + fresh.name()));
                        }
                        new ElevatorMenu(plugin, manager, viewer, shaft.shaftId(), focusFloorId, ViewMode.MANAGE).open();
                    },
                    () -> new ElevatorMenu(plugin, manager, viewer, shaft.shaftId(), focusFloorId, ViewMode.MANAGE).open()
            );
        });

        // 排 2（28..34）：權限、電力超頻、電梯音樂
        // 28: 搭乘權限
        setButton(28, Material.IRON_DOOR, "&a&l搭乘權限：&f" + shaft.accessMode().displayName(), List.of(
                "&7PRIVATE：僅限擁有者／管理員",
                "&7SQUAD：同小隊成員免授權共乘",
                "&7PUBLIC：開放全服訪客免費搭乘（自動放行領地保護）",
                "",
                "&e▸ 單擊循環切換權限"
        ), false, () -> {
            shaft.setAccessMode(shaft.accessMode().next());
            manager.saveAllAsync();
            playToggleSound(viewer, true);
            open();
        });

        // 29: 2× 電力超頻開關
        setButton(29, Material.REDSTONE_TORCH,
                "&6&l2× 超頻直達：" + (shaft.isOverclockEnabled() ? "&a開啟" : "&7關閉"),
                List.of(
                        "&7目前捲揚機儲電：&b" + String.format(Locale.ROOT, "%,d", charge) + " J",
                        "&7基礎免電速度：&f" + manager.getBaseSpeed() + " 格/秒",
                        "&7接電超頻速度：&6" + manager.getOverclockSpeed() + " 格/秒 &8（耗電 " + manager.getFluxEnergyPerSecond() + " J/秒）",
                        "&8斷電時平滑降回基礎速，絕不卡在半空",
                        "",
                        "&e▸ 單擊切換超頻開關"
                ),
                shaft.isOverclockEnabled(),
                () -> {
                    shaft.setOverclockEnabled(!shaft.isOverclockEnabled());
                    manager.saveAllAsync();
                    playToggleSound(viewer, shaft.isOverclockEnabled());
                    open();
                }
        );

        // 31: 電梯音樂開關
        setButton(31, Material.JUKEBOX,
                "&d&l電梯輕音樂：" + (shaft.isMusicEnabled() ? "&a開啟" : "&7關閉"),
                List.of(
                        "&7優先級：&f" + manager.getMusicPriority() + " &8（纜車 300 > 電梯 > 留聲機 250 > 領地 200）",
                        "&7目前歌單／曲目：&f" + (shaft.musicPlaylist() != null ? shaft.musicPlaylist() : "尚未指定"),
                        "&7觸發行程門檻：&e" + shaft.musicMinBlocks() + " 格",
                        "",
                        "&e▸ 單擊開關電梯音樂"
                ),
                shaft.isMusicEnabled(),
                () -> {
                    shaft.setMusicEnabled(!shaft.isMusicEnabled());
                    manager.saveAllAsync();
                    playToggleSound(viewer, shaft.isMusicEnabled());
                    open();
                }
        );

        // 32: 切換電梯歌單／曲目
        setButton(32, Material.MUSIC_DISC_CAT, "&d&l指定電梯歌單／曲目", List.of(
                "&7目前設定：&f" + (shaft.musicPlaylist() != null ? shaft.musicPlaylist() : "無"),
                "&7支援 music/ 歌單（playlist:<id>）與單曲循環切換",
                "",
                "&e▸ 單擊切換下一組歌單／曲目"
        ), false, () -> {
            cycleElevatorMusicSelection(shaft);
            manager.saveAllAsync();
            playClickSound(viewer);
            open();
        });

        // 33: 音樂行程門檻
        setButton(33, Material.NOTE_BLOCK, "&d&l音樂觸發門檻：&e" + shaft.musicMinBlocks() + " 格", List.of(
                "&7單趟垂直移動達此格數以上才切換電梯音樂，",
                "&7避免短程上下 1 層頻繁打斷領地原本 BGM",
                "",
                "&e▸ 單擊循環切換（0 / 10 / 20 / 40 格）"
        ), false, () -> {
            int next = switch (shaft.musicMinBlocks()) {
                case 0 -> 10;
                case 10 -> 20;
                case 20 -> 40;
                default -> 0;
            };
            shaft.setMusicMinBlocks(next);
            manager.saveAllAsync();
            playClickSound(viewer);
            open();
        });

        // 排 3（37..43）：目前焦點樓層快速設定
        if (focusFloor != null) {
            setButton(37, Material.OAK_SIGN, "&e&l改名樓層：&f" + focusFloor.floorName(), List.of(
                    "&7修改本層樓名稱（如 1F、B2 倉儲、頂樓花園）",
                    "",
                    "&e▸ 單擊於聊天室輸入新樓層名"
            ), false, () -> {
                playClickSound(viewer);
                UUID fid = focusFloor.floorId();
                plugin.getChatInputManager().requestInput(
                        viewer,
                        "messages.elevator-floor-rename-prompt",
                        "&e[電梯] 請在聊天室輸入「" + focusFloor.floorName() + "」的新名稱（最長 24 字，輸入「取消」退出）：",
                        input -> {
                            ElevatorShaft fresh = manager.getShaft(shaft.shaftId());
                            if (fresh != null && manager.canManageShaft(viewer, fresh)) {
                                ElevatorFloor f = fresh.findFloor(fid);
                                if (f != null) {
                                    fresh.replaceFloor(f.withFloorName(input));
                                    manager.saveAllAsync();
                                    viewer.sendMessage(BaseMenu.colorizeItemText("&a[電梯] 已更新樓層名稱為：&f" + input.trim()));
                                }
                            }
                            new ElevatorMenu(plugin, manager, viewer, shaft.shaftId(), fid, ViewMode.MANAGE).open();
                        },
                        () -> new ElevatorMenu(plugin, manager, viewer, shaft.shaftId(), fid, ViewMode.MANAGE).open()
                );
            });

            setButton(38, Material.ENDER_PEARL, "&a&l重設本層出口落腳點", List.of(
                    "&7將「&f" + focusFloor.floorName() + "&7」抵達後的下車位置，",
                    "&7重設為你目前站立的精確座標與視角",
                    "",
                    "&e▸ 站到理想門口後單擊套用"
            ), false, () -> {
                playSuccessSound(viewer);
                manager.updateFloorExitToPlayer(viewer, shaft, focusFloor);
                open();
            });

            setButton(39, Material.COMPASS, "&b&l調整本層開門朝向：&f" + focusFloor.doorFacing().displayName(), List.of(
                    "&7微調「&f" + focusFloor.floorName() + "&7」內外雙滑門的開啟方向",
                    "",
                    "&e▸ 單擊順時針旋轉 90°"
            ), false, () -> {
                playClickSound(viewer);
                manager.cycleFloorDoorFacing(viewer, shaft, focusFloor);
                open();
            });

            setButton(41, confirmUnbindFloor ? Material.RED_CONCRETE : Material.SHEARS,
                    confirmUnbindFloor ? "&c&l[再次單擊確認] 解除本層綁定" : "&c&l解除本層樓綁定",
                    List.of(
                            "&7解除樓層「&f" + focusFloor.floorName() + "&7」與本電梯之關聯",
                            "&8牆上呼叫面板方塊將保留不破壞",
                            "",
                            confirmUnbindFloor ? "&c▸ 再次單擊立即解除！" : "&e▸ 單擊進入二次確認"
                    ),
                    confirmUnbindFloor,
                    () -> {
                        if (!confirmUnbindFloor) {
                            confirmUnbindFloor = true;
                            playClickSound(viewer);
                            open();
                            return;
                        }
                        confirmUnbindFloor = false;
                        manager.unbindFloor(viewer, shaft, focusFloor);
                        this.focusFloorId = shaft.currentFloorId();
                        open();
                    }
            );
        }

        // 43: 安全拆除整部電梯（二次確認）
        setButton(43, confirmDismantleShaft ? Material.REDSTONE_BLOCK : Material.TNT,
                confirmDismantleShaft ? "&c&l[再次單擊確認] 拆除整部電梯" : "&c&l安全拆除整部電梯",
                List.of(
                        "&7將退還頂部捲揚機主機並解除所有 " + shaft.floors().size() + " 層綁定",
                        "&8各樓層呼叫面板方塊會保留在牆上",
                        "",
                        confirmDismantleShaft ? "&c▸ 再次單擊立即執行拆除！" : "&e▸ 單擊進入二次確認"
                ),
                confirmDismantleShaft,
                () -> {
                    if (!confirmDismantleShaft) {
                        confirmDismantleShaft = true;
                        playClickSound(viewer);
                        open();
                        return;
                    }
                    viewer.closeInventory();
                    manager.dismantleShaft(viewer, shaft);
                }
        );

        // 底部導航
        setButton(45, Material.BELL, "&b&l切換回樓層選擇介面", List.of(), false, () -> {
            playClickSound(viewer);
            switchView(ViewMode.FLOOR_SELECT, shaft.shaftId(), focusFloorId);
        });
        setButton(49, Material.ARROW, "&7返回電梯總覽", List.of(), false, () -> {
            playClickSound(viewer);
            switchView(ViewMode.OVERVIEW, null, null);
        });
        setButton(53, Material.BARRIER, "&c關閉選單", List.of(), false, viewer::closeInventory);
    }

    // ==================== 點擊處理與工具 ====================

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        ClickType click = event.getClick();
        if (click == ClickType.DROP || click == ClickType.CONTROL_DROP
                || click == ClickType.NUMBER_KEY || click == ClickType.SWAP_OFFHAND) {
            return;
        }
        if (event.getRawSlot() < 0 || event.getRawSlot() >= 54) {
            return;
        }
        Runnable handler = slotHandlers.get(event.getRawSlot());
        if (handler != null) {
            handler.run();
        }
    }

    private void switchView(ViewMode nextMode, @Nullable UUID nextShaftId, @Nullable UUID nextFloorId) {
        new ElevatorMenu(plugin, manager, viewer, nextShaftId, nextFloorId, nextMode).open();
    }

    private @Nullable ElevatorFloor resolvePlayerFloor(ElevatorShaft shaft) {
        ElevatorFloor f = shaft.findFloor(focusFloorId);
        if (f != null) return f;
        if (viewer.getWorld().getName().equals(shaft.worldName())) {
            return shaft.findNearestFloor(viewer.getLocation().getY());
        }
        return shaft.getCurrentFloor();
    }

    private void cycleElevatorMusicSelection(ElevatorShaft shaft) {
        var music = plugin.getMusicModule();
        if (music == null || !music.isEnabled()) {
            viewer.sendMessage(BaseMenu.colorizeItemText("&e[電梯] 伺服器音樂模組目前未啟用。"));
            return;
        }
        List<String> candidates = new ArrayList<>();
        for (MusicModels.MusicPlaylist pl : music.config().playlists().values()) {
            candidates.add("playlist:" + pl.id());
        }
        for (MusicModels.MusicTrack tr : music.getLibrary().all()) {
            candidates.add(tr.id());
        }
        if (candidates.isEmpty()) {
            shaft.setMusicPlaylist(null);
            return;
        }
        int curIdx = (shaft.musicPlaylist() != null) ? candidates.indexOf(shaft.musicPlaylist()) : -1;
        if (curIdx == candidates.size() - 1) {
            shaft.setMusicPlaylist(null);
        } else {
            shaft.setMusicPlaylist(candidates.get(curIdx + 1));
        }
    }

    private void setButton(int slot, Material mat, String name, List<String> lore, boolean glint, Runnable onClick) {
        inventory.setItem(slot, buildIcon(mat, name, lore, glint));
        slotHandlers.put(slot, onClick);
    }

    private static ItemStack buildIcon(Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(BaseMenu.colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(BaseMenu.colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
