package com.kubryan.sfutilitybridge.signwaypoint;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * 快捷路牌（Sign Waypoint）TileState PDC 雙面獨立儲存存取器（正面 FRONT 與背面 BACK 各自獨立）。
 */
public final class SignWaypointStorage {

    private final NamespacedKey frontAction;
    private final NamespacedKey frontArg;
    private final NamespacedKey frontTitle;
    private final NamespacedKey frontMsg;
    private final NamespacedKey frontNotes;
    private final NamespacedKey frontCreator;
    private final NamespacedKey frontHelp;

    private final NamespacedKey backAction;
    private final NamespacedKey backArg;
    private final NamespacedKey backTitle;
    private final NamespacedKey backMsg;
    private final NamespacedKey backNotes;
    private final NamespacedKey backCreator;
    private final NamespacedKey backHelp;

    public SignWaypointStorage(SFUtilityBridge plugin) {
        this.frontAction = new NamespacedKey(plugin, "signwp_front_action");
        this.frontArg = new NamespacedKey(plugin, "signwp_front_arg");
        this.frontTitle = new NamespacedKey(plugin, "signwp_front_title");
        this.frontMsg = new NamespacedKey(plugin, "signwp_front_msg");
        this.frontNotes = new NamespacedKey(plugin, "signwp_front_notes");
        this.frontCreator = new NamespacedKey(plugin, "signwp_front_creator");
        this.frontHelp = new NamespacedKey(plugin, "signwp_front_help");

        this.backAction = new NamespacedKey(plugin, "signwp_back_action");
        this.backArg = new NamespacedKey(plugin, "signwp_back_arg");
        this.backTitle = new NamespacedKey(plugin, "signwp_back_title");
        this.backMsg = new NamespacedKey(plugin, "signwp_back_msg");
        this.backNotes = new NamespacedKey(plugin, "signwp_back_notes");
        this.backCreator = new NamespacedKey(plugin, "signwp_back_creator");
        this.backHelp = new NamespacedKey(plugin, "signwp_back_help");
    }

    public @Nullable SignWaypointParser.SignWaypointData readWaypoint(Sign sign, Side side) {
        if (sign == null || side == null) {
            return null;
        }
        PersistentDataContainer pdc = sign.getPersistentDataContainer();
        String actionKey = pdc.get(actionKey(side), PersistentDataType.STRING);
        SignWaypointAction action = SignWaypointAction.fromConfigKey(actionKey);
        if (action == null) {
            return null;
        }
        String arg = pdc.getOrDefault(argKey(side), PersistentDataType.STRING, "");
        String title = pdc.get(titleKey(side), PersistentDataType.STRING);
        String msg = pdc.get(msgKey(side), PersistentDataType.STRING);
        String rawNotes = pdc.get(notesKey(side), PersistentDataType.STRING);
        List<String> notes = (rawNotes == null || rawNotes.isEmpty())
                ? List.of()
                : Arrays.stream(rawNotes.split("\n")).filter(s -> !s.isBlank()).toList();
        UUID creator = parseUuid(pdc.get(creatorKey(side), PersistentDataType.STRING));
        return new SignWaypointParser.SignWaypointData(action, arg, title, msg, notes, creator);
    }

    public boolean hasWaypoint(Sign sign, Side side) {
        if (sign == null || side == null) {
            return false;
        }
        return sign.getPersistentDataContainer().has(actionKey(side), PersistentDataType.STRING);
    }

    public boolean hasAnyWaypoint(Sign sign) {
        return hasWaypoint(sign, Side.FRONT) || hasWaypoint(sign, Side.BACK);
    }

    public void writeWaypoint(Sign sign, Side side, SignWaypointParser.SignWaypointData data) {
        PersistentDataContainer pdc = sign.getPersistentDataContainer();
        pdc.remove(helpKey(side));
        pdc.set(actionKey(side), PersistentDataType.STRING, data.action().configKey());
        if (!data.argument().isEmpty()) {
            pdc.set(argKey(side), PersistentDataType.STRING, data.argument());
        } else {
            pdc.remove(argKey(side));
        }
        if (data.customTitle() != null) {
            pdc.set(titleKey(side), PersistentDataType.STRING, data.customTitle());
        } else {
            pdc.remove(titleKey(side));
        }
        if (data.customMsg() != null) {
            pdc.set(msgKey(side), PersistentDataType.STRING, data.customMsg());
        } else {
            pdc.remove(msgKey(side));
        }
        if (!data.extraNotes().isEmpty()) {
            pdc.set(notesKey(side), PersistentDataType.STRING, String.join("\n", data.extraNotes()));
        } else {
            pdc.remove(notesKey(side));
        }
        if (data.creatorUuid() != null) {
            pdc.set(creatorKey(side), PersistentDataType.STRING, data.creatorUuid().toString());
        } else {
            pdc.remove(creatorKey(side));
        }
    }

    public boolean isHelpSign(Sign sign, Side side) {
        if (sign == null || side == null) {
            return false;
        }
        return sign.getPersistentDataContainer().has(helpKey(side), PersistentDataType.INTEGER);
    }

    public boolean isAnyHelpSign(Sign sign) {
        return isHelpSign(sign, Side.FRONT) || isHelpSign(sign, Side.BACK);
    }

    public int getHelpIndex(Sign sign, Side side) {
        if (sign == null || side == null) {
            return -1;
        }
        Integer idx = sign.getPersistentDataContainer().get(helpKey(side), PersistentDataType.INTEGER);
        return (idx != null) ? idx : -1;
    }

    public @Nullable UUID getCreator(Sign sign, Side side) {
        if (sign == null || side == null) {
            return null;
        }
        return parseUuid(sign.getPersistentDataContainer().get(creatorKey(side), PersistentDataType.STRING));
    }

    public void setHelpSign(Sign sign, Side side, int exampleIndex, @Nullable UUID creatorUuid) {
        clearSide(sign, side);
        PersistentDataContainer pdc = sign.getPersistentDataContainer();
        pdc.set(helpKey(side), PersistentDataType.INTEGER, exampleIndex);
        if (creatorUuid != null) {
            pdc.set(creatorKey(side), PersistentDataType.STRING, creatorUuid.toString());
        }
    }

    public void clearSide(Sign sign, Side side) {
        PersistentDataContainer pdc = sign.getPersistentDataContainer();
        pdc.remove(actionKey(side));
        pdc.remove(argKey(side));
        pdc.remove(titleKey(side));
        pdc.remove(msgKey(side));
        pdc.remove(notesKey(side));
        pdc.remove(creatorKey(side));
        pdc.remove(helpKey(side));
    }

    private NamespacedKey actionKey(Side side) {
        return side == Side.BACK ? backAction : frontAction;
    }

    private NamespacedKey argKey(Side side) {
        return side == Side.BACK ? backArg : frontArg;
    }

    private NamespacedKey titleKey(Side side) {
        return side == Side.BACK ? backTitle : frontTitle;
    }

    private NamespacedKey msgKey(Side side) {
        return side == Side.BACK ? backMsg : frontMsg;
    }

    private NamespacedKey notesKey(Side side) {
        return side == Side.BACK ? backNotes : frontNotes;
    }

    private NamespacedKey creatorKey(Side side) {
        return side == Side.BACK ? backCreator : frontCreator;
    }

    private NamespacedKey helpKey(Side side) {
        return side == Side.BACK ? backHelp : frontHelp;
    }

    private static @Nullable UUID parseUuid(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
