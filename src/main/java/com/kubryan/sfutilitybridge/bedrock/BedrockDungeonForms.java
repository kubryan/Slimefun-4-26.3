package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.dungeon.DungeonManager;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DifficultyDef;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * 基岩版（Geyser / Floodgate）虛空地牢原生選單表單。
 */
final class BedrockDungeonForms {

    private final BedrockFormSupport support;

    BedrockDungeonForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openDungeonForm(Player player) {
        DungeonManager mgr = support.getPlugin().getDungeonManager();
        if (mgr == null || !support.isAvailableFor(player)) {
            return false;
        }
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (mgr.getInstanceOfPlayer(player.getUniqueId()) != null) {
            buttons.add("§a§l重返進行中的地牢");
            actions.add(() -> mgr.returnToInstance(player));
            buttons.add("§c§l主動離開地牢");
            actions.add(() -> mgr.evacuatePlayer(player, "&e[地牢] 你已主動離開地牢。"));
        } else {
            for (DifficultyDef d : mgr.getConfig().getDifficulties().values()) {
                buttons.add("§e§l" + d.label() + "§r\n§8鑰匙：" + mgr.getConfig().getEntryKeyDisplayName() + " ×" + d.keyAmount()
                        + " · 血量 " + String.format("%.1f×", d.mobHealthMult()));
                actions.add(() -> mgr.startSoloRun(player, d.id()));
            }
        }
        return support.sendSimpleForm(
                player,
                "⚔ 虛空地牢實例",
                "死亡採假死保護不噴裝（回入口房），實例就緒後才扣除鑰匙：",
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }
}
