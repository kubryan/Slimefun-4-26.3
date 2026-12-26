package com.kubryan.sfutilitybridge.door;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.FlagResolver;
import com.kubryan.sfutilitybridge.land.FlagState;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Door;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 雙扇木門同步開關系統：
 * <ul>
 *     <li>僅針對可手動開關的木門（含緋紅／扭曲木門），排除鐵門、銅門、柵欄門與活板門。</li>
 *     <li>嚴格配對：相鄰、同材質、同朝向、鉸鏈一左一右；不做遞迴連鎖。</li>
 *     <li>同步方式為「將另一扇對齊至觸發門的最終開關狀態」，並以 {@code applyPhysics = false} 避免二次音效與紅石迴圈。</li>
 *     <li>支援玩家右鍵（蹲下繞過＋個人開關）、紅石訊號與村民開門（後兩者不受個人開關影響）。</li>
 *     <li>嚴格檢查另一扇門的領地開門權限（{@link LandFlag#DOOR}，未覆寫時回退 {@link LandFlag#USE}）。</li>
 * </ul>
 */
public final class DoubleDoorSyncManager implements BridgeModule, Listener {

    public record Offset(int dx, int dz) {
    }

    private record DoorPos(String world, int x, int y, int z) {
        static DoorPos of(Block block) {
            return new DoorPos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }
    }

    private final SFUtilityBridge plugin;
    private final NamespacedKey playerToggleKey;
    private final Set<DoorPos> syncingPositions = ConcurrentHashMap.newKeySet();
    private volatile boolean enabled = true;

    public DoubleDoorSyncManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.playerToggleKey = new NamespacedKey(plugin, "sfu_double_door_sync");
        reload();
    }

    @Override
    public String id() {
        return "double-door-sync";
    }

    @Override
    public String displayName() {
        return "雙扇木門同步";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("double-door-sync.enabled", true);
    }

    public boolean isEnabledFor(@Nullable Player player) {
        if (!enabled || player == null) {
            return false;
        }
        Byte val = player.getPersistentDataContainer().get(playerToggleKey, PersistentDataType.BYTE);
        return val == null || val == (byte) 1;
    }

    public boolean toggle(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        boolean next = !isEnabledFor(player);
        player.getPersistentDataContainer().set(playerToggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    // ==================== 純邏輯工具（可離線單元測試） ====================

    /**
     * 純字串判斷是否為可同步之木門材質（不含鐵門、所有階段銅門、柵欄門與活板門）。
     */
    public static boolean isWoodenDoorMaterialName(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return false;
        }
        String upper = materialName.trim().toUpperCase(Locale.ROOT);
        if (!upper.endsWith("_DOOR")) {
            return false;
        }
        if (upper.equals("IRON_DOOR")) {
            return false;
        }
        return !upper.endsWith("COPPER_DOOR");
    }

    public static boolean isWoodenDoor(@Nullable Material material) {
        if (material == null) {
            return false;
        }
        if (!isWoodenDoorMaterialName(material.name())) {
            return false;
        }
        return Tag.WOODEN_DOORS.isTagged(material);
    }

    /**
     * 依據面向 {@code facing}（限水平四向）與鉸鏈 {@code hinge}，計算配對雙扇門之水平偏移：
     * 面對門（面向 {@code facing}）時，{@code LEFT} 鉸鏈門的開合邊在右手邊（順時針），故配對門在右手邊且鉸鏈須為 {@code RIGHT}。
     */
    public static @Nullable Offset computePartnerOffset(@Nullable String facingName, @Nullable String hingeName) {
        if (facingName == null || hingeName == null) {
            return null;
        }
        boolean leftHinge;
        if ("LEFT".equals(hingeName)) {
            leftHinge = true;
        } else if ("RIGHT".equals(hingeName)) {
            leftHinge = false;
        } else {
            return null;
        }

        // clockwise(facing) = 面對 facing 的右側；counterClockwise(facing) = 左側
        return switch (facingName) {
            case "NORTH" -> leftHinge ? new Offset(1, 0) : new Offset(-1, 0);
            case "SOUTH" -> leftHinge ? new Offset(-1, 0) : new Offset(1, 0);
            case "EAST" -> leftHinge ? new Offset(0, 1) : new Offset(0, -1);
            case "WEST" -> leftHinge ? new Offset(0, -1) : new Offset(0, 1);
            default -> null;
        };
    }

    public static boolean isOppositeHinge(@Nullable String hingeA, @Nullable String hingeB) {
        return ("LEFT".equals(hingeA) && "RIGHT".equals(hingeB))
                || ("RIGHT".equals(hingeA) && "LEFT".equals(hingeB));
    }

    /**
     * 判斷兩扇門是否構成合法雙扇木門配對（純邏輯版本）。
     */
    public static boolean isMatchingPartner(
            @Nullable String matA,
            @Nullable String facingA,
            @Nullable String hingeA,
            @Nullable String matB,
            @Nullable String facingB,
            @Nullable String hingeB
    ) {
        if (matA == null || !matA.equals(matB) || !isWoodenDoorMaterialName(matA)) {
            return false;
        }
        if (facingA == null || !facingA.equals(facingB)) {
            return false;
        }
        return isOppositeHinge(hingeA, hingeB);
    }

    // ==================== 事件監聽 ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.useInteractedBlock() == Event.Result.DENY) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking() || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }
        if (!isEnabledFor(player)) {
            return;
        }

        Block clicked = event.getClickedBlock();
        if (clicked == null || !isWoodenDoor(clicked.getType())) {
            return;
        }
        Block bottom = normalizeToBottom(clicked);
        if (bottom == null) {
            return;
        }
        BlockData beforeData = bottom.getBlockData();
        if (!(beforeData instanceof Door beforeDoor)) {
            return;
        }
        boolean wasOpen = beforeDoor.isOpen();
        UUID playerUuid = player.getUniqueId();

        // 延遲 1 tick 讀取原版實際切換後的開關狀態（避免冒險模式／其他插件攔截時不同步）
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!enabled) {
                return;
            }
            Player livePlayer = Bukkit.getPlayer(playerUuid);
            if (livePlayer == null || !livePlayer.isOnline() || !isEnabledFor(livePlayer)) {
                return;
            }
            BlockData afterData = bottom.getBlockData();
            if (!(afterData instanceof Door sourceDoor) || !isWoodenDoor(bottom.getType())) {
                return;
            }
            boolean targetOpen = sourceDoor.isOpen();
            if (targetOpen == wasOpen) {
                return;
            }
            Block partnerBottom = findPartnerBottom(bottom, sourceDoor);
            if (partnerBottom == null) {
                return;
            }
            if (!(partnerBottom.getBlockData() instanceof Door partnerDoor)) {
                return;
            }
            // 避免玩家手動開關時與正在通電鎖定中的另一扇門反覆打架
            if (partnerDoor.isPowered() && !sourceDoor.isPowered()) {
                return;
            }
            if (!canPlayerOpenDoor(livePlayer, partnerBottom.getLocation())) {
                return;
            }
            applyOpenState(partnerBottom, targetOpen);
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockRedstone(BlockRedstoneEvent event) {
        if (!enabled) {
            return;
        }
        boolean wasPowered = event.getOldCurrent() > 0;
        boolean nowPowered = event.getNewCurrent() > 0;
        if (wasPowered == nowPowered) {
            return;
        }
        Block block = event.getBlock();
        if (!isWoodenDoor(block.getType())) {
            return;
        }
        Block bottom = normalizeToBottom(block);
        if (bottom == null) {
            return;
        }
        DoorPos pos = DoorPos.of(bottom);
        if (syncingPositions.contains(pos)) {
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!enabled || !isWoodenDoor(bottom.getType())) {
                return;
            }
            if (!(bottom.getBlockData() instanceof Door sourceDoor)) {
                return;
            }
            Block partnerBottom = findPartnerBottom(bottom, sourceDoor);
            if (partnerBottom == null) {
                return;
            }
            if (!canRedstoneSyncAcrossClaims(bottom.getLocation(), partnerBottom.getLocation())) {
                return;
            }
            applyOpenState(partnerBottom, sourceDoor.isOpen());
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityInteract(EntityInteractEvent event) {
        if (!enabled || !(event.getEntity() instanceof Villager)) {
            return;
        }
        Block block = event.getBlock();
        if (!isWoodenDoor(block.getType())) {
            return;
        }
        Block bottom = normalizeToBottom(block);
        if (bottom == null) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!enabled || !isWoodenDoor(bottom.getType())) {
                return;
            }
            if (!(bottom.getBlockData() instanceof Door sourceDoor)) {
                return;
            }
            Block partnerBottom = findPartnerBottom(bottom, sourceDoor);
            if (partnerBottom == null) {
                return;
            }
            if (!(partnerBottom.getBlockData() instanceof Door partnerDoor)) {
                return;
            }
            if (partnerDoor.isPowered() && !sourceDoor.isPowered()) {
                return;
            }
            if (!canRedstoneSyncAcrossClaims(bottom.getLocation(), partnerBottom.getLocation())) {
                return;
            }
            applyOpenState(partnerBottom, sourceDoor.isOpen());
        });
    }

    // ==================== 門配對與狀態同步 ====================

    private static @Nullable Block normalizeToBottom(Block block) {
        if (!(block.getBlockData() instanceof Door door)) {
            return null;
        }
        if (door.getHalf() == Bisected.Half.BOTTOM) {
            return block;
        }
        Block below = block.getRelative(BlockFace.DOWN);
        if (below.getType() == block.getType()
                && below.getBlockData() instanceof Door belowDoor
                && belowDoor.getHalf() == Bisected.Half.BOTTOM) {
            return below;
        }
        return null;
    }

    private static @Nullable Block findPartnerBottom(Block sourceBottom, Door sourceDoor) {
        Offset offset = computePartnerOffset(sourceDoor.getFacing().name(), sourceDoor.getHinge().name());
        if (offset == null) {
            return null;
        }
        Block candidate = sourceBottom.getRelative(offset.dx(), 0, offset.dz());
        if (candidate.getType() != sourceBottom.getType()) {
            return null;
        }
        if (!(candidate.getBlockData() instanceof Door candidateDoor)) {
            return null;
        }
        if (candidateDoor.getHalf() != Bisected.Half.BOTTOM) {
            return null;
        }
        if (!isMatchingPartner(
                sourceBottom.getType().name(),
                sourceDoor.getFacing().name(),
                sourceDoor.getHinge().name(),
                candidate.getType().name(),
                candidateDoor.getFacing().name(),
                candidateDoor.getHinge().name()
        )) {
            return null;
        }
        return candidate;
    }

    private void applyOpenState(Block partnerBottom, boolean targetOpen) {
        DoorPos pos = DoorPos.of(partnerBottom);
        if (!syncingPositions.add(pos)) {
            return;
        }
        try {
            if (partnerBottom.getBlockData() instanceof Door bottomDoor && bottomDoor.isOpen() != targetOpen) {
                bottomDoor.setOpen(targetOpen);
                partnerBottom.setBlockData(bottomDoor, false);
            }
            Block partnerTop = partnerBottom.getRelative(BlockFace.UP);
            if (partnerTop.getType() == partnerBottom.getType()
                    && partnerTop.getBlockData() instanceof Door topDoor
                    && topDoor.isOpen() != targetOpen) {
                topDoor.setOpen(targetOpen);
                partnerTop.setBlockData(topDoor, false);
            }
        } finally {
            syncingPositions.remove(pos);
        }
    }

    private boolean canPlayerOpenDoor(Player player, Location partnerLoc) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(partnerLoc);
        if (claim == null) {
            return true;
        }
        FlagResolver resolver = cm.flagResolver();
        if (resolver.isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        boolean hasSpecificOverride = claim.getPlayerFlag(uuid, LandFlag.DOOR) != FlagState.INHERIT
                || claim.getClaimFlag(LandFlag.DOOR) != FlagState.INHERIT;
        if (hasSpecificOverride) {
            return resolver.isAllowed(player, claim, LandFlag.DOOR);
        }
        return resolver.isAllowed(player, claim, LandFlag.USE)
                || resolver.isAllowed(player, claim, LandFlag.DOOR);
    }

    private boolean canRedstoneSyncAcrossClaims(Location sourceLoc, Location partnerLoc) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim partnerClaim = cm.getClaimAt(partnerLoc);
        if (partnerClaim == null) {
            return true;
        }
        Claim sourceClaim = cm.getClaimAt(sourceLoc);
        if (sourceClaim == null) {
            return false;
        }
        return sourceClaim.owner().equals(partnerClaim.owner());
    }
}
