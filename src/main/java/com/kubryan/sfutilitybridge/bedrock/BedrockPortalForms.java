package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.portal.PortalColor;
import com.kubryan.sfutilitybridge.portal.PortalModels.BindTransition;
import com.kubryan.sfutilitybridge.portal.PortalModels.OpResult;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode;
import com.kubryan.sfutilitybridge.portal.PortalModule;
import com.kubryan.sfutilitybridge.portal.PortalRepository;
import com.kubryan.sfutilitybridge.portal.PortalVisibility;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 基岩版（Floodgate / Cumulus）科技傳送門原生表單：
 * <ul>
 *     <li>主選單採 {@code SimpleForm}（單擊切換頻率、選色、管理好友、刪除需二次確認 Modal）。</li>
 *     <li>新增頻率採單頁 {@code CustomForm}（名稱＋權限層級下拉＋16 色下拉）。</li>
 * </ul>
 */
final class BedrockPortalForms {

    private final BedrockFormSupport support;

    BedrockPortalForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openPortalForm(Player player, PortalNode node) {
        PortalModule module = support.getPlugin().getPortalModule();
        if (module == null || node == null || !support.isAvailableFor(player)) {
            return false;
        }
        PortalRepository repo = module.getRepository();
        boolean isAdmin = player.hasPermission(PortalModule.ADMIN_PERMISSION);
        Optional<PortalNode> freshOpt = repo.getNodeById(node.id());
        if (freshOpt.isEmpty()) {
            return false;
        }
        PortalNode fresh = freshOpt.get();
        Optional<PortalFrequency> boundOpt = fresh.isBound() ? repo.getFrequency(fresh.frequencyId()) : Optional.empty();

        StringBuilder content = new StringBuilder();
        content.append("§7尺寸：§f").append(fresh.innerWidth()).append("×").append(fresh.innerHeight())
                .append(" §8｜ §7軸向：§f").append(fresh.axis().name()).append("\n");
        if (boundOpt.isPresent()) {
            PortalFrequency f = boundOpt.get();
            int count = repo.getNodesByFrequency(f.id()).size();
            content.append("§7目前頻率：§b").append(f.name())
                    .append(" §7(").append(count >= 2 ? "§a" : "§e").append(count).append("/2§7)\n")
                    .append("§7權限：§e").append(f.visibility().getLabel())
                    .append(" §8｜ §7顏色：§f").append(f.color().getLabel());
        } else {
            content.append("§7目前頻率：§e尚未綁定");
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§a§l+ 新增頻率並綁定");
        actions.add(() -> openCreateForm(player, module, fresh));

        if (boundOpt.isPresent()) {
            PortalFrequency bound = boundOpt.get();
            if (bound.canManage(player.getUniqueId(), isAdmin)) {
                buttons.add("§b更換 16 色門膜（目前：" + bound.color().getLabel() + "）");
                actions.add(() -> openColorForm(player, module, fresh, bound));

                buttons.add("§e切換權限層級（目前：" + bound.visibility().getLabel() + "）");
                actions.add(() -> {
                    PortalVisibility next = switch (bound.visibility()) {
                        case PRIVATE -> PortalVisibility.TRUSTED;
                        case TRUSTED -> PortalVisibility.PUBLIC;
                        case PUBLIC -> PortalVisibility.PRIVATE;
                    };
                    OpResult<PortalFrequency> res = repo.updateVisibility(bound.id(), player.getUniqueId(), isAdmin, next);
                    player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
                    openPortalForm(player, fresh);
                });

                buttons.add("§d管理信任好友（" + bound.trustedUuids().size() + " 人）");
                actions.add(() -> openTrustedForm(player, module, fresh, bound));

                var sqModule = support.getPlugin().getSquadModule();
                if (sqModule != null && sqModule.getManager().isModuleIntegrationEnabled(
                        com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL)
                        && bound.isOwner(player.getUniqueId())) {
                    boolean sqLinked = sqModule.getManager().getOwnLinkGrantLevel(
                            com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL,
                            bound.id(), player.getUniqueId()).isPresent();
                    buttons.add("§b允許小隊成員使用：" + (sqLinked ? "§a開啟" : "§7關閉") + "\n§8需於 TRUSTED 權限層級生效");
                    actions.add(() -> {
                        var sqMgr = sqModule.getManager();
                        var res = sqLinked
                                ? sqMgr.unlinkResource(player.getUniqueId(),
                                        com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL, bound.id())
                                : sqMgr.bindResource(player.getUniqueId(),
                                        com.kubryan.sfutilitybridge.squad.SquadLinkModule.PORTAL, bound.id(),
                                        com.kubryan.sfutilitybridge.squad.SquadModels.GRANT_VIEW);
                        com.kubryan.sfutilitybridge.squad.SquadCommand.sendResult(player, res);
                        openPortalForm(player, fresh);
                    });
                }

                buttons.add("§c刪除此頻率");
                actions.add(() -> openDeleteConfirmForm(player, module, fresh, bound));
            }
            buttons.add("§7解除目前綁定");
            actions.add(() -> {
                OpResult<BindTransition> res = repo.unbindNode(fresh.id());
                if (res.success() && res.value() != null) {
                    module.notifyBindTransition(res.value());
                }
                player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&e" : "&c") + "[傳送門] " + res.message()));
                openPortalForm(player, fresh);
            });
        }

        List<PortalFrequency> visible = repo.listVisibleFrequencies(player.getUniqueId(), isAdmin);
        for (PortalFrequency f : visible) {
            int count = repo.getNodesByFrequency(f.id()).size();
            boolean current = f.id().equals(fresh.frequencyId());
            buttons.add((current ? "§a✔ " : "§f") + f.name()
                    + "§r\n§8" + f.visibility().getLabel() + " · " + f.color().getLabel() + " · " + count + "/2");
            actions.add(() -> {
                OpResult<BindTransition> res = repo.bindNodeToFrequency(fresh.id(), f.id(), player.getUniqueId(), isAdmin);
                if (res.success() && res.value() != null) {
                    module.notifyBindTransition(res.value());
                }
                player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
                openPortalForm(player, fresh);
            });
        }

        return support.sendSimpleForm(
                player,
                "§3科技傳送門管理",
                content.toString(),
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private void openCreateForm(Player player, PortalModule module, PortalNode node) {
        if (!support.hasCustomDropdownSupport()) {
            support.sendCustomInputForm(
                    player,
                    "新增傳送門頻率",
                    "頻率名稱（1～32 字元）",
                    "例如：主基地",
                    "",
                    raw -> handleCreateSubmit(player, module, node, raw, PortalVisibility.PRIVATE, module.getConfig().getDefaultColor()),
                    () -> openPortalForm(player, node)
            );
            return;
        }
        try {
            Object builder = support.newCustomFormBuilder("新增傳送門頻率");
            support.addCustomInput(builder, "頻率名稱（1～32 字元）", "例如：主基地", "");

            PortalVisibility[] visValues = PortalVisibility.values();
            List<String> visLabels = new ArrayList<>();
            for (PortalVisibility v : visValues) {
                visLabels.add(v.getLabel());
            }
            support.addCustomDropdown(builder, "權限層級", visLabels, 0);

            PortalColor[] colorValues = PortalColor.values();
            List<String> colorLabels = new ArrayList<>();
            int defaultColorIdx = PortalColor.CYAN.ordinal();
            for (int i = 0; i < colorValues.length; i++) {
                colorLabels.add(colorValues[i].getLabel());
                if (colorValues[i] == module.getConfig().getDefaultColor()) {
                    defaultColorIdx = i;
                }
            }
            support.addCustomDropdown(builder, "門膜顏色", colorLabels, defaultColorIdx);

            support.sendCustomForm(
                    player,
                    builder,
                    response -> {
                        try {
                            String name = support.readCustomInput(response, 0);
                            int visIdx = support.readCustomDropdown(response, 1);
                            int colIdx = support.readCustomDropdown(response, 2);
                            PortalVisibility vis = (visIdx >= 0 && visIdx < visValues.length) ? visValues[visIdx] : PortalVisibility.PRIVATE;
                            PortalColor col = (colIdx >= 0 && colIdx < colorValues.length) ? colorValues[colIdx] : module.getConfig().getDefaultColor();
                            Bukkit.getScheduler().runTask(support.getPlugin(), () -> {
                                if (player.isOnline()) {
                                    handleCreateSubmit(player, module, node, name, vis, col);
                                }
                            });
                        } catch (Throwable ignored) {
                        }
                    },
                    () -> Bukkit.getScheduler().runTask(support.getPlugin(), () -> {
                        if (player.isOnline()) {
                            openPortalForm(player, node);
                        }
                    })
            );
        } catch (Throwable ignored) {
            openPortalForm(player, node);
        }
    }

    private void handleCreateSubmit(Player player, PortalModule module, PortalNode node, String rawName, PortalVisibility vis, PortalColor col) {
        PortalRepository repo = module.getRepository();
        boolean isAdmin = player.hasPermission(PortalModule.ADMIN_PERMISSION);
        OpResult<PortalFrequency> res = repo.createFrequency(
                player.getUniqueId(), rawName, vis, col, module.getConfig().getMaxFrequenciesPerPlayer());
        player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
        if (res.success() && res.value() != null) {
            OpResult<BindTransition> bindRes = repo.bindNodeToFrequency(node.id(), res.value().id(), player.getUniqueId(), isAdmin);
            if (bindRes.success() && bindRes.value() != null) {
                module.notifyBindTransition(bindRes.value());
                player.sendMessage(BaseMenu.colorizeItemText("&a[傳送門] " + bindRes.message()));
            }
        }
        openPortalForm(player, node);
    }

    private void openColorForm(Player player, PortalModule module, PortalNode node, PortalFrequency freq) {
        PortalColor[] colors = PortalColor.values();
        List<String> buttons = new ArrayList<>();
        for (PortalColor c : colors) {
            buttons.add((c == freq.color() ? "§a✔ " : "§f") + c.getLabel());
        }
        support.sendSimpleForm(
                player,
                "選擇門膜顏色（16 色）",
                "變更後兩端傳送門會立即同步換色：",
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < colors.length) {
                        boolean isAdmin = player.hasPermission(PortalModule.ADMIN_PERMISSION);
                        OpResult<PortalFrequency> res = module.getRepository()
                                .updateColor(freq.id(), player.getUniqueId(), isAdmin, colors[idx]);
                        if (res.success()) {
                            module.notifyColorChanged(freq.id(), colors[idx]);
                        }
                        player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
                    }
                    openPortalForm(player, node);
                },
                () -> openPortalForm(player, node)
        );
    }

    private void openTrustedForm(Player player, PortalModule module, PortalNode node, PortalFrequency freq) {
        PortalRepository repo = module.getRepository();
        boolean isAdmin = player.hasPermission(PortalModule.ADMIN_PERMISSION);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§a§l+ 新增信任玩家");
        actions.add(() -> support.sendCustomInputForm(
                player,
                "新增信任玩家",
                "玩家 ID",
                "輸入好友的 Minecraft ID",
                "",
                raw -> {
                    if (raw != null && !raw.isBlank()) {
                        OfflinePlayer target = com.kubryan.sfutilitybridge.input.InputValidator.resolveCachedOfflinePlayer(raw);
                        if (target == null) {
                            player.sendMessage(BaseMenu.colorizeItemText("&c[傳送門] 找不到曾上線過的玩家：" + raw.trim()));
                        } else {
                            OpResult<PortalFrequency> res = repo.addTrusted(
                                    freq.id(), player.getUniqueId(), isAdmin,
                                    target.getUniqueId(), module.getConfig().getMaxTrustedPerFrequency());
                            player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
                        }
                    }
                    repo.getFrequency(freq.id()).ifPresent(updated -> openTrustedForm(player, module, node, updated));
                },
                () -> openTrustedForm(player, module, node, freq)
        ));

        for (UUID u : freq.trustedUuids()) {
            OfflinePlayer off = Bukkit.getOfflinePlayer(u);
            String name = (off.getName() != null && !off.getName().isBlank()) ? off.getName() : u.toString().substring(0, 8);
            buttons.add("§c移除：" + name);
            actions.add(() -> {
                OpResult<PortalFrequency> res = repo.removeTrusted(freq.id(), player.getUniqueId(), isAdmin, u);
                player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&e" : "&c") + "[傳送門] " + res.message()));
                repo.getFrequency(freq.id()).ifPresent(updated -> openTrustedForm(player, module, node, updated));
            });
        }

        buttons.add("§7← 返回主選單");
        actions.add(() -> openPortalForm(player, node));

        support.sendSimpleForm(
                player,
                "管理信任好友",
                "頻率「" + freq.name() + "」目前的信任名單：",
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openPortalForm(player, node)
        );
    }

    private void openDeleteConfirmForm(Player player, PortalModule module, PortalNode node, PortalFrequency freq) {
        support.sendModalForm(
                player,
                "確認刪除頻率",
                "確定要永久刪除頻率「" + freq.name() + "」嗎？\n所有綁定於此頻率的傳送門將解除綁定並熄滅。",
                "§c確認刪除",
                "§7取消",
                confirmed -> {
                    if (Boolean.TRUE.equals(confirmed)) {
                        boolean isAdmin = player.hasPermission(PortalModule.ADMIN_PERMISSION);
                        OpResult<List<PortalNode>> res = module.getRepository().deleteFrequency(freq.id(), player.getUniqueId(), isAdmin);
                        if (res.success() && res.value() != null) {
                            module.notifyNodesChanged(res.value());
                        }
                        player.sendMessage(BaseMenu.colorizeItemText((res.success() ? "&a" : "&c") + "[傳送門] " + res.message()));
                    }
                    openPortalForm(player, node);
                },
                () -> openPortalForm(player, node)
        );
    }
}
