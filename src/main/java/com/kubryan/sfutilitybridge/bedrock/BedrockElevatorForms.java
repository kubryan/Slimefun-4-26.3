package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.elevator.ElevatorManager;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.CabinTheme;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorFloor;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorShaft;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ShaftSize;
import com.kubryan.sfutilitybridge.elevator.ElevatorMotionMath;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.music.MusicModels;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 平滑實體電梯（Smooth Entity Elevator）基岩版 Floodgate / Cumulus 原生表單介面：
 * 涵蓋總覽、樓層選擇、單擊解鎖切換主題、2×2 象限微調、音樂歌單設定與二次確認拆除。
 */
final class BedrockElevatorForms {

    private final BedrockFormSupport support;
    private final SFUtilityBridge plugin;

    BedrockElevatorForms(BedrockFormSupport support) {
        this.support = support;
        this.plugin = support.getPlugin();
    }

    boolean openOverviewForm(Player player) {
        if (!support.isAvailableFor(player)) return false;
        ElevatorManager mgr = plugin.getElevatorManager();
        if (mgr == null || !mgr.isFeatureEnabled()) return false;

        List<ElevatorShaft> shafts = mgr.getAccessibleShaftsFor(player);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (ElevatorShaft s : shafts) {
            boolean isMgr = mgr.canManageShaft(player, s);
            ElevatorFloor cur = s.getCurrentFloor();
            String sub = "§8" + s.shaftSize().displayName() + " · " + s.floors().size() + " 層"
                    + (cur != null ? " · 目前 " + cur.floorName() : "");
            buttons.add("§b§l" + s.name() + " §7[" + s.accessMode().displayName() + "]§r\n" + sub);
            actions.add(() -> {
                support.playClickSound(player);
                if (isMgr) {
                    openManageForm(player, s.shaftId(), cur != null ? cur.floorId() : null);
                } else {
                    openFloorForm(player, s.shaftId(), cur != null ? cur.floorId() : null);
                }
            });
        }

        buttons.add("§7關閉面板");
        actions.add(() -> support.playClickSound(player));

        String header = shafts.isEmpty()
                ? "§7目前尚無可存取的實體電梯。\n§8在井道頂部放置「電梯捲揚機主機」，再用「電梯調校扳手」點擊各層呼叫面板即可綁定！"
                : "§7共找到 §e" + shafts.size() + " §7部可存取的平滑實體電梯：";

        return support.sendSimpleForm(
                player,
                "§b§l平滑實體電梯總覽",
                header,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                },
                null
        );
    }

    boolean openFloorForm(Player player, UUID shaftId, @Nullable UUID playerFloorId) {
        if (!support.isAvailableFor(player)) return false;
        ElevatorManager mgr = plugin.getElevatorManager();
        if (mgr == null || !mgr.isFeatureEnabled()) return false;
        ElevatorShaft shaft = mgr.getShaft(shaftId);
        if (shaft == null) return false;

        ElevatorFloor cabinFloor = shaft.getCurrentFloor();
        ElevatorFloor sourceFloor = resolveSourceFloor(player, shaft, playerFloorId);
        int charge = mgr.getPulleyCharge(shaft);
        boolean powered = shaft.isOverclockEnabled() && charge >= mgr.getFluxEnergyPerSecond();
        double speed = powered ? mgr.getOverclockSpeed() : mgr.getBaseSpeed();

        String content = "§7電梯：§f" + shaft.name() + " §8(" + shaft.shaftSize().displayName() + ")"
                + "\n§7外觀：§d" + shaft.theme().displayName()
                + "\n§7目前位置：§a" + (cabinFloor != null ? cabinFloor.floorName() : "未知")
                + " §8｜ §7動力：" + (powered ? "§62× 超頻直達" : "§7基礎免電")
                + "\n§7佇列：§e" + shaft.runtime().callQueue().size() + " 筆";

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (ElevatorFloor floor : shaft.floors()) {
            boolean isCabinHere = cabinFloor != null && floor.floorId().equals(cabinFloor.floorId());
            boolean isPlayerHere = sourceFloor != null && floor.floorId().equals(sourceFloor.floorId());
            double dist = (sourceFloor != null) ? Math.abs(floor.floorY() - sourceFloor.floorY()) : 0.0;
            int eta = ElevatorMotionMath.estimateTripSeconds(dist, speed);

            String tag = (isCabinHere ? "§a● " : "§f▪ ") + "§l" + floor.floorName()
                    + (isPlayerHere ? " §e[本層]" : "");
            String sub = isPlayerHere
                    ? (isCabinHere ? "§8電梯已停靠於本層 (Y=" + floor.floorY() + ")" : "§8點擊呼叫空車前來本層 (Y=" + floor.floorY() + ")")
                    : "§8Y=" + floor.floorY() + " · 距離 " + (int) Math.round(dist) + " 格 · 約 " + eta + " 秒";
            buttons.add(tag + "§r\n" + sub);
            actions.add(() -> {
                ElevatorShaft fresh = mgr.getShaft(shaftId);
                if (fresh == null) return;
                ElevatorFloor src = resolveSourceFloor(player, fresh, playerFloorId);
                if (src == null) return;
                mgr.requestFloorTrip(player, fresh, src, isPlayerHere ? null : floor);
            });
        }

        if (sourceFloor != null) {
            buttons.add("§e§l[叫梯] 呼叫電梯到本層 (" + sourceFloor.floorName() + ")");
            actions.add(() -> {
                ElevatorShaft fresh = mgr.getShaft(shaftId);
                if (fresh == null) return;
                ElevatorFloor src = resolveSourceFloor(player, fresh, playerFloorId);
                if (src != null) mgr.requestFloorTrip(player, fresh, src, null);
            });
        }

        if (mgr.canManageShaft(player, shaft)) {
            buttons.add("§6§l[管理] 開啟電梯管理設定");
            actions.add(() -> {
                support.playClickSound(player);
                openManageForm(player, shaftId, playerFloorId);
            });
        }

        buttons.add("§7關閉面板");
        actions.add(() -> support.playClickSound(player));

        return support.sendSimpleForm(
                player,
                "§b§l" + shaft.name() + " §7| 選擇樓層",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                },
                null
        );
    }

    boolean openManageForm(Player player, UUID shaftId, @Nullable UUID focusFloorId) {
        if (!support.isAvailableFor(player)) return false;
        ElevatorManager mgr = plugin.getElevatorManager();
        if (mgr == null || !mgr.isFeatureEnabled()) return false;
        ElevatorShaft shaft = mgr.getShaft(shaftId);
        if (shaft == null || !mgr.canManageShaft(player, shaft)) return false;

        int charge = mgr.getPulleyCharge(shaft);
        ElevatorFloor focusFloor = resolveSourceFloor(player, shaft, focusFloorId);

        String content = "§7名稱：§f" + shaft.name()
                + "\n§7規格：§b" + shaft.shaftSize().displayName()
                + (shaft.shaftSize() == ShaftSize.COMPACT_2X2
                ? " §8[" + ElevatorMotionMath.describeQuadrant(shaft.shaftOffsetX(), shaft.shaftOffsetZ()) + "]" : "")
                + "\n§7主題：§d" + shaft.theme().displayName()
                + "\n§7樓層數：§e" + shaft.floors().size() + "/" + mgr.getMaxFloorsPerShaft()
                + " §8｜ §7儲電：§b" + String.format(Locale.ROOT, "%,d", charge) + " J";

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§b§l[搭乘] 切換回樓層選擇面板");
        actions.add(() -> {
            support.playClickSound(player);
            openFloorForm(player, shaftId, focusFloorId);
        });

        // 3 款主題切換／解鎖
        for (CabinTheme t : CabinTheme.values()) {
            boolean active = shaft.theme() == t;
            boolean unlocked = shaft.isThemeUnlocked(t) || !mgr.isConsumeCabinKitToUnlock() || mgr.isAdmin(player);
            String state = active ? "§a[使用中]" : (unlocked ? "§a[已解鎖]" : "§e[需 1 套件解鎖]");
            buttons.add("§d[主題] " + t.displayName() + " " + state);
            actions.add(() -> {
                ElevatorShaft fresh = mgr.getShaft(shaftId);
                if (fresh != null) mgr.switchTheme(player, fresh, t);
                openManageForm(player, shaftId, focusFloorId);
            });
        }

        // 井道規格與 2×2 象限微調
        buttons.add("§b[規格] 切換 3×3 / 2×2：§f" + shaft.shaftSize().displayName());
        actions.add(() -> {
            ElevatorShaft fresh = mgr.getShaft(shaftId);
            if (fresh != null) mgr.toggleShaftSize(player, fresh);
            openManageForm(player, shaftId, focusFloorId);
        });

        if (shaft.shaftSize() == ShaftSize.COMPACT_2X2) {
            buttons.add("§e[對齊] 2×2 象限微調：§f" + ElevatorMotionMath.describeQuadrant(shaft.shaftOffsetX(), shaft.shaftOffsetZ()));
            actions.add(() -> {
                ElevatorShaft fresh = mgr.getShaft(shaftId);
                if (fresh != null) mgr.cycleCompactQuadrant(player, fresh);
                openManageForm(player, shaftId, focusFloorId);
            });
        } else {
            buttons.add("§e[預覽] 投射井道粒子框線（3 秒）");
            actions.add(() -> {
                ElevatorShaft fresh = mgr.getShaft(shaftId);
                if (fresh != null) mgr.showShaftPreview(player, fresh);
            });
        }

        // 權限與電力超頻
        buttons.add("§a[權限] 搭乘權限：§f" + shaft.accessMode().displayName());
        actions.add(() -> {
            ElevatorShaft fresh = mgr.getShaft(shaftId);
            if (fresh != null && mgr.canManageShaft(player, fresh)) {
                fresh.setAccessMode(fresh.accessMode().next());
                mgr.saveAllAsync();
            }
            openManageForm(player, shaftId, focusFloorId);
        });

        buttons.add("§6[超頻] 2× 電力超頻：" + (shaft.isOverclockEnabled() ? "§a開啟" : "§7關閉"));
        actions.add(() -> {
            ElevatorShaft fresh = mgr.getShaft(shaftId);
            if (fresh != null && mgr.canManageShaft(player, fresh)) {
                fresh.setOverclockEnabled(!fresh.isOverclockEnabled());
                mgr.saveAllAsync();
            }
            openManageForm(player, shaftId, focusFloorId);
        });

        // 音樂設定
        buttons.add("§d[音樂] 電梯輕音樂：" + (shaft.isMusicEnabled() ? "§a開啟" : "§7關閉")
                + " §8(" + (shaft.musicPlaylist() != null ? shaft.musicPlaylist() : "未選") + " / ≥" + shaft.musicMinBlocks() + "格)");
        actions.add(() -> {
            ElevatorShaft fresh = mgr.getShaft(shaftId);
            if (fresh != null && mgr.canManageShaft(player, fresh)) {
                fresh.setMusicEnabled(!fresh.isMusicEnabled());
                mgr.saveAllAsync();
            }
            openManageForm(player, shaftId, focusFloorId);
        });

        buttons.add("§d[歌單] 切換電梯歌單／曲目");
        actions.add(() -> {
            ElevatorShaft fresh = mgr.getShaft(shaftId);
            if (fresh != null && mgr.canManageShaft(player, fresh)) {
                cycleMusicSelection(fresh);
                mgr.saveAllAsync();
            }
            openManageForm(player, shaftId, focusFloorId);
        });

        buttons.add("§d[門檻] 音樂觸發距離：§e" + shaft.musicMinBlocks() + " 格");
        actions.add(() -> {
            ElevatorShaft fresh = mgr.getShaft(shaftId);
            if (fresh != null && mgr.canManageShaft(player, fresh)) {
                int next = switch (fresh.musicMinBlocks()) {
                    case 0 -> 10;
                    case 10 -> 20;
                    case 20 -> 40;
                    default -> 0;
                };
                fresh.setMusicMinBlocks(next);
                mgr.saveAllAsync();
            }
            openManageForm(player, shaftId, focusFloorId);
        });

        // 更名電梯
        buttons.add("§e[改名] 修改電梯名稱");
        actions.add(() -> support.sendCustomInputForm(
                player,
                "§e§l修改電梯名稱",
                "請輸入新的電梯名稱（最長 24 字）：",
                shaft.name(),
                shaft.name(),
                input -> {
                    ElevatorShaft fresh = mgr.getShaft(shaftId);
                    if (fresh != null && mgr.canManageShaft(player, fresh) && input != null && !input.isBlank()) {
                        fresh.setName(input);
                        mgr.saveAllAsync();
                        player.sendMessage(BaseMenu.colorizeItemText("&a[電梯] 已更新電梯名稱為：&f" + fresh.name()));
                    }
                    openManageForm(player, shaftId, focusFloorId);
                },
                () -> openManageForm(player, shaftId, focusFloorId)
        ));

        // 焦點樓層管理
        if (focusFloor != null) {
            UUID fid = focusFloor.floorId();
            buttons.add("§e[樓層] 改名樓層：§f" + focusFloor.floorName());
            actions.add(() -> support.sendCustomInputForm(
                    player,
                    "§e§l修改樓層名稱",
                    "請輸入新的樓層名稱（如 1F、地下倉庫）：",
                    focusFloor.floorName(),
                    focusFloor.floorName(),
                    input -> {
                        ElevatorShaft fresh = mgr.getShaft(shaftId);
                        if (fresh != null && mgr.canManageShaft(player, fresh) && input != null && !input.isBlank()) {
                            ElevatorFloor f = fresh.findFloor(fid);
                            if (f != null) {
                                fresh.replaceFloor(f.withFloorName(input));
                                mgr.saveAllAsync();
                                player.sendMessage(BaseMenu.colorizeItemText("&a[電梯] 已更新樓層名稱為：&f" + input.trim()));
                            }
                        }
                        openManageForm(player, shaftId, fid);
                    },
                    () -> openManageForm(player, shaftId, fid)
            ));

            buttons.add("§a[出口] 重設「" + focusFloor.floorName() + "」出口為我目前位置");
            actions.add(() -> {
                ElevatorShaft fresh = mgr.getShaft(shaftId);
                if (fresh != null) {
                    ElevatorFloor f = fresh.findFloor(fid);
                    if (f != null) mgr.updateFloorExitToPlayer(player, fresh, f);
                }
                openManageForm(player, shaftId, fid);
            });

            buttons.add("§b[門向] 切換「" + focusFloor.floorName() + "」開門朝向：§f" + focusFloor.doorFacing().displayName());
            actions.add(() -> {
                ElevatorShaft fresh = mgr.getShaft(shaftId);
                if (fresh != null) {
                    ElevatorFloor f = fresh.findFloor(fid);
                    if (f != null) mgr.cycleFloorDoorFacing(player, fresh, f);
                }
                openManageForm(player, shaftId, fid);
            });

            buttons.add("§c[解綁] 解除「" + focusFloor.floorName() + "」樓層綁定");
            actions.add(() -> support.sendModalForm(
                    player,
                    "§c§l確認解除樓層綁定",
                    "§f確定要解除樓層 §e" + focusFloor.floorName() + " §f與本電梯的綁定嗎？\n§7牆上的呼叫面板方塊會保留不破壞。",
                    "§c§l[確認] 解除綁定",
                    "§7取消返回",
                    confirmed -> {
                        if (confirmed) {
                            ElevatorShaft fresh = mgr.getShaft(shaftId);
                            if (fresh != null) {
                                ElevatorFloor f = fresh.findFloor(fid);
                                if (f != null) mgr.unbindFloor(player, fresh, f);
                            }
                        }
                        openManageForm(player, shaftId, null);
                    },
                    () -> openManageForm(player, shaftId, fid)
            ));
        }

        // 安全拆除整部電梯
        buttons.add("§c[拆除] 安全拆除整部電梯");
        actions.add(() -> support.sendModalForm(
                player,
                "§c§l確認拆除實體電梯",
                "§f確定要拆除電梯 §e§l" + shaft.name() + " §r§f嗎？\n§a頂部捲揚機將退還至背包，並解除所有樓層面板綁定。",
                "§c§l[確認] 立即拆除",
                "§7取消返回",
                confirmed -> {
                    if (confirmed) {
                        ElevatorShaft fresh = mgr.getShaft(shaftId);
                        if (fresh != null && mgr.canManageShaft(player, fresh)) {
                            mgr.dismantleShaft(player, fresh);
                        }
                    } else {
                        openManageForm(player, shaftId, focusFloorId);
                    }
                },
                () -> openManageForm(player, shaftId, focusFloorId)
        ));

        buttons.add("§7返回總覽");
        actions.add(() -> openOverviewForm(player));

        return support.sendSimpleForm(
                player,
                "§6§l電梯管理 §7| " + shaft.name(),
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                },
                null
        );
    }

    private static @Nullable ElevatorFloor resolveSourceFloor(Player player, ElevatorShaft shaft, @Nullable UUID hintId) {
        ElevatorFloor f = shaft.findFloor(hintId);
        if (f != null) return f;
        if (player.getWorld().getName().equals(shaft.worldName())) {
            return shaft.findNearestFloor(player.getLocation().getY());
        }
        return shaft.getCurrentFloor();
    }

    private void cycleMusicSelection(ElevatorShaft shaft) {
        var music = plugin.getMusicModule();
        if (music == null || !music.isEnabled()) return;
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
        int idx = (shaft.musicPlaylist() != null) ? candidates.indexOf(shaft.musicPlaylist()) : -1;
        shaft.setMusicPlaylist(idx == candidates.size() - 1 ? null : candidates.get(idx + 1));
    }
}
