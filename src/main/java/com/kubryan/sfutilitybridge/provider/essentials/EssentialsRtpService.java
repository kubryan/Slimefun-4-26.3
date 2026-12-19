package com.kubryan.sfutilitybridge.provider.essentials;

import com.earth2me.essentials.User;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

public class EssentialsRtpService extends EssentialsServiceSupport implements RtpService {

    private static final Set<Material> UNSAFE_BLOCKS = EnumSet.of(
            Material.LAVA,
            Material.WATER,
            Material.MAGMA_BLOCK,
            Material.CACTUS,
            Material.FIRE,
            Material.SOUL_FIRE,
            Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE,
            Material.SWEET_BERRY_BUSH,
            Material.POWDER_SNOW,
            Material.POINTED_DRIPSTONE,
            Material.WITHER_ROSE,
            Material.COBWEB
    );

    private boolean canUseRtp(Player player) {
        return player != null && (player.isOp()
                || player.hasPermission("sfutilitybridge.rtp")
                || player.hasPermission("sfutilitybridge.use")
                || player.hasPermission("essentials.tpr"));
    }

    private final NamespacedKey freeRtpUsedKey;
    private final ItemStack vanillaDiamond;
    private final Set<UUID> searchingPlayers = ConcurrentHashMap.newKeySet();

    public EssentialsRtpService(SFUtilityBridge plugin, Plugin essPlugin) {
        super(plugin, essPlugin);
        this.freeRtpUsedKey = new NamespacedKey(plugin, "rtp_free_used");
        this.vanillaDiamond = new ItemStack(Material.DIAMOND);
    }

    @Override
    public boolean isEnabled() {
        return true;
    }



    @Override
    public CompletableFuture<ServiceResult> randomTeleport(Player player) {
        CompletableFuture<ServiceResult> resultFuture = new CompletableFuture<>();

        Runnable startTask = () -> {
            if (!canUseRtp(player)) {
                resultFuture.complete(ServiceResult.noPermission());
                return;
            }
            if (!player.isOnline()) {
                resultFuture.complete(ServiceResult.fail("messages.internal-error", "&c玩家已離線，操作中止。"));
                return;
            }

            World world = player.getWorld();
            if (!isAllowedWorld(world)) {
                resultFuture.complete(ServiceResult.fail(
                        "messages.rtp-world-disabled",
                        "&c目前所在的世界無法使用隨機傳送。"
                ));
                return;
            }

            UUID uuid = player.getUniqueId();
            HomeTeleportAnimationManager animCheck = plugin.getHomeTeleportAnimationManager();
            if (animCheck != null && animCheck.isAnimating(player)) {
                resultFuture.complete(ServiceResult.fail(
                        "messages.home-teleport-in-progress",
                        "&e你目前正在進行傳送，請稍候。"
                ));
                return;
            }
            if (!searchingPlayers.add(uuid)) {
                resultFuture.complete(ServiceResult.fail(
                        "messages.rtp-already-searching",
                        "&e正在為你搜尋安全的傳送地點，請稍候..."
                ));
                return;
            }
            resultFuture.whenComplete((r, t) -> searchingPlayers.remove(uuid));

            int maxFreeUses = getMaxFreeUses();
            int diamondCost = getDiamondCost();
            int usedFree = getUsedFreeCount(player);

            // 載入區塊前先預檢鑽石是否足夠，避免白載區塊
            if (usedFree >= maxFreeUses) {
                int ownedDiamonds = countVanillaDiamonds(player);
                if (ownedDiamonds < diamondCost) {
                    resultFuture.complete(ServiceResult.fail(
                            "messages.rtp-not-enough-diamonds",
                            "&c免費隨機傳送已用完，需要 &b%cost% 顆原版鑽石&c（目前背包只有 &e%owned% &c顆，不含黏液科技或特殊物品）。",
                            Map.of(
                                    "%cost%", String.valueOf(diamondCost),
                                    "%owned%", String.valueOf(ownedDiamonds)
                            )
                    ));
                    return;
                }
            }

            int minRadius = Math.max(0, plugin.getConfig().getInt("rtp.min-radius", 500));
            int configuredMax = Math.max(minRadius + 100, plugin.getConfig().getInt("rtp.max-radius", 5000));
            int maxAttempts = Math.max(1, plugin.getConfig().getInt("rtp.max-attempts", 15));

            // 限制在世界邊界內，避免超出邊界
            WorldBorder border = world.getWorldBorder();
            int borderHalf = (int) Math.max(64, (border.getSize() / 2.0) - 16.0);
            int maxRadius = Math.min(configuredMax, borderHalf);
            int safeMinRadius = Math.min(minRadius, Math.max(0, maxRadius - 1));

            // 以當下使用指令的玩家座標為中心
            int centerX = player.getLocation().getBlockX();
            int centerZ = player.getLocation().getBlockZ();

            // 立即關閉選單並給予搜尋中提示，避免非同步載入區塊期間玩家以為沒有觸發
            player.closeInventory();
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.rtp-requested",
                    "&a正在搜尋安全的隨機傳送地點，請稍候..."
            );
            player.sendActionBar(BaseMenu.colorizeItemText("&b✦ 正在搜尋安全的隨機傳送地點..."));
            player.playSound(player.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.45f, 1.3f);

            attemptFindSafeLocation(
                    player, world, centerX, centerZ,
                    safeMinRadius, Math.max(safeMinRadius + 1, maxRadius),
                    1, maxAttempts, maxFreeUses, diamondCost, resultFuture
            );
        };

        if (Bukkit.isPrimaryThread()) {
            startTask.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, startTask);
        }
        return resultFuture;
    }

    private void attemptFindSafeLocation(
            Player player,
            World world,
            int centerX,
            int centerZ,
            int minRadius,
            int maxRadius,
            int attempt,
            int maxAttempts,
            int maxFreeUses,
            int diamondCost,
            CompletableFuture<ServiceResult> resultFuture
    ) {
        if (!player.isOnline() || player.isDead() || !player.getWorld().equals(world)) {
            resultFuture.complete(ServiceResult.fail("messages.internal-error", "&c玩家已離線、死亡或切換世界，隨機傳送已中止。"));
            return;
        }
        if (attempt > maxAttempts) {
            resultFuture.complete(ServiceResult.fail(
                    "messages.rtp-no-safe-location",
                    "&c暫時找不到安全的隨機傳送地點，請稍後再試（未扣除任何費用與次數）。"
            ));
            return;
        }

        if (attempt > 1) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&b✦ 正在掃描安全落點（第 &e" + attempt + "&b/&e" + maxAttempts + " &b次嘗試）..."
            ));
        }

        double angle = ThreadLocalRandom.current().nextDouble(0.0, Math.PI * 2.0);
        double distance = ThreadLocalRandom.current().nextDouble(minRadius, maxRadius);
        int targetX = centerX + (int) Math.round(Math.cos(angle) * distance);
        int targetZ = centerZ + (int) Math.round(Math.sin(angle) * distance);

        if (!world.getWorldBorder().isInside(new Location(world, targetX + 0.5, 64.0, targetZ + 0.5))) {
            attemptFindSafeLocation(
                    player, world, centerX, centerZ, minRadius, maxRadius,
                    attempt + 1, maxAttempts, maxFreeUses, diamondCost, resultFuture
            );
            return;
        }

        world.getChunkAtAsync(targetX >> 4, targetZ >> 4, true).whenComplete((chunk, throwable) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (throwable != null || chunk == null) {
                        attemptFindSafeLocation(
                                player, world, centerX, centerZ, minRadius, maxRadius,
                                attempt + 1, maxAttempts, maxFreeUses, diamondCost, resultFuture
                        );
                        return;
                    }

                    Location safeLocation = findSafeLocation(world, targetX, targetZ, player.getLocation().getYaw());
                    if (safeLocation == null) {
                        attemptFindSafeLocation(
                                player, world, centerX, centerZ, minRadius, maxRadius,
                                attempt + 1, maxAttempts, maxFreeUses, diamondCost, resultFuture
                        );
                        return;
                    }

                    finalizeTeleport(player, safeLocation, maxFreeUses, diamondCost, resultFuture);
                })
        );
    }

    private void finalizeTeleport(
            Player player,
            Location targetLocation,
            int maxFreeUses,
            int diamondCost,
            CompletableFuture<ServiceResult> resultFuture
    ) {
        if (!player.isOnline() || player.isDead()
                || (targetLocation.getWorld() != null && !player.getWorld().equals(targetLocation.getWorld()))) {
            resultFuture.complete(ServiceResult.fail("messages.internal-error", "&c玩家狀態已變更（離線／死亡／切換世界），隨機傳送已中止。"));
            return;
        }

        int usedFree = getUsedFreeCount(player);
        boolean useFree = usedFree < maxFreeUses;

        if (useFree) {
            player.getPersistentDataContainer().set(freeRtpUsedKey, PersistentDataType.INTEGER, usedFree + 1);
        } else {
            int ownedDiamonds = countVanillaDiamonds(player);
            if (ownedDiamonds < diamondCost) {
                resultFuture.complete(ServiceResult.fail(
                        "messages.rtp-not-enough-diamonds",
                        "&c免費隨機傳送已用完，需要 &b%cost% 顆原版鑽石&c（目前背包只有 &e%owned% &c顆，不含黏液科技或特殊物品）。",
                        Map.of(
                                "%cost%", String.valueOf(diamondCost),
                                "%owned%", String.valueOf(ownedDiamonds)
                        )
                ));
                return;
            }
            if (diamondCost > 0) {
                deductVanillaDiamonds(player, diamondCost);
            }
        }

        String xStr = String.valueOf(targetLocation.getBlockX());
        String yStr = String.valueOf(targetLocation.getBlockY());
        String zStr = String.valueOf(targetLocation.getBlockZ());

        if (plugin.getSoulProjectionManager() != null) {
            plugin.getSoulProjectionManager().forceReturnBeforeTeleport(player);
        }

        HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
        if (animManager != null && animManager.isAnimationEnabledFor(player)) {
            Location origin = player.getLocation().clone();
            String coordLabel = xStr + ", " + yStr + ", " + zStr;
            animManager.startTeleport(
                    player,
                    HomeTeleportAnimationSession.TeleportKind.RTP,
                    coordLabel,
                    targetLocation,
                    () -> recordRtpBackLocation(player, origin)
            ).whenComplete((animResult, ex) -> {
                Runnable handleCompletion = () -> {
                    if (ex != null || animResult == null || animResult.status() != ServiceResult.Status.SUCCESS) {
                        // 等待期間取消或斷線／動畫中止時，於主執行緒立即退還免費次數或原版鑽石（確保斷線前即落盤）
                        if (useFree) {
                            player.getPersistentDataContainer().set(freeRtpUsedKey, PersistentDataType.INTEGER, usedFree);
                        } else if (diamondCost > 0) {
                            refundVanillaDiamonds(player, diamondCost);
                        }
                        resultFuture.complete((animResult != null)
                                ? animResult
                                : ServiceResult.fail("messages.rtp-failed", "&c隨機傳送失敗或被取消，已退還費用與次數。"));
                        return;
                    }
                    completeRtpSuccess(resultFuture, useFree, maxFreeUses, usedFree, diamondCost, xStr, yStr, zStr);
                };
                if (Bukkit.isPrimaryThread()) {
                    handleCompletion.run();
                } else {
                    Bukkit.getScheduler().runTask(plugin, handleCompletion);
                }
            });
            return;
        }

        player.teleportAsync(targetLocation, PlayerTeleportEvent.TeleportCause.COMMAND).whenComplete((success, ex) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (ex != null || !Boolean.TRUE.equals(success)) {
                        // 傳送失敗或被其他插件取消時，完整退還免費次數或原版鑽石
                        if (useFree) {
                            player.getPersistentDataContainer().set(freeRtpUsedKey, PersistentDataType.INTEGER, usedFree);
                        } else if (diamondCost > 0) {
                            refundVanillaDiamonds(player, diamondCost);
                        }
                        resultFuture.complete(ServiceResult.fail(
                                "messages.rtp-failed",
                                "&c隨機傳送失敗或被取消，已退還費用與次數。"
                        ));
                        return;
                    }

                    player.showTitle(Title.title(
                            BaseMenu.colorizeItemText("&a&l隨機傳送完成"),
                            BaseMenu.colorizeItemText("&7已抵達安全座標 &f(" + xStr + ", " + yStr + ", " + zStr + ")"),
                            Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1600), Duration.ofMillis(400))
                    ));
                    player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.15f);

                    completeRtpSuccess(resultFuture, useFree, maxFreeUses, usedFree, diamondCost, xStr, yStr, zStr);
                })
        );
    }

    private void completeRtpSuccess(
            CompletableFuture<ServiceResult> resultFuture,
            boolean useFree,
            int maxFreeUses,
            int usedFreeBefore,
            int diamondCost,
            String xStr,
            String yStr,
            String zStr
    ) {
        if (useFree) {
            int remainingFree = Math.max(0, maxFreeUses - (usedFreeBefore + 1));
            resultFuture.complete(ServiceResult.ok(
                    "messages.rtp-requested-free",
                    "&a已隨機傳送至 &f(%x%, %y%, %z%) &7（免費次數剩餘 &e%remaining%&7/&e%max% &7次）",
                    Map.of(
                            "%x%", xStr,
                            "%y%", yStr,
                            "%z%", zStr,
                            "%remaining%", String.valueOf(remainingFree),
                            "%max%", String.valueOf(maxFreeUses)
                    )
            ));
        } else {
            resultFuture.complete(ServiceResult.ok(
                    "messages.rtp-requested-paid",
                    "&a已消耗 &b%cost% 顆原版鑽石&a，隨機傳送至 &f(%x%, %y%, %z%)",
                    Map.of(
                            "%cost%", String.valueOf(diamondCost),
                            "%x%", xStr,
                            "%y%", yStr,
                            "%z%", zStr
                    )
            ));
        }
    }

    private void recordRtpBackLocation(Player player, Location origin) {
        if (player == null || origin == null || origin.getWorld() == null) {
            return;
        }
        try {
            User user = ess.getUser(player);
            if (user != null) {
                if (user.isAuthorized("essentials.back.onteleport")) {
                    user.setLastLocation(origin);
                }
                user.setLastTeleportTimestamp(System.currentTimeMillis());
                user.enableInvulnerabilityAfterTeleport();
            }
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "同步 Essentials 隨機傳送抵達狀態時發生錯誤", ex);
        }
    }

    private boolean isAllowedWorld(World world) {
        if (plugin.getDungeonManager() != null && plugin.getDungeonManager().isDungeonWorld(world)) {
            return false;
        }
        List<String> allowedWorlds = plugin.getConfig().getStringList("rtp.allowed-worlds");
        if (allowedWorlds.isEmpty()) {
            return world.getEnvironment() == World.Environment.NORMAL;
        }
        for (String name : allowedWorlds) {
            if (world.getName().equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private Location findSafeLocation(World world, int x, int z, float yaw) {
        int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        if (y <= world.getMinHeight() || y >= world.getMaxHeight() - 2) {
            return null;
        }

        Block ground = world.getBlockAt(x, y, z);
        Block feet = world.getBlockAt(x, y + 1, z);
        Block head = world.getBlockAt(x, y + 2, z);

        if (!isSafeGround(ground) || !isSafeAirSpace(feet) || !isSafeAirSpace(head)) {
            return null;
        }
        return new Location(world, x + 0.5, y + 1.0, z + 0.5, yaw, 0.0f);
    }

    private boolean isSafeGround(Block block) {
        Material type = block.getType();
        return block.isSolid() && !block.isLiquid() && !UNSAFE_BLOCKS.contains(type);
    }

    private boolean isSafeAirSpace(Block block) {
        Material type = block.getType();
        return block.isPassable() && !block.isLiquid() && !UNSAFE_BLOCKS.contains(type);
    }

    private int getUsedFreeCount(Player player) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        return Math.max(0, pdc.getOrDefault(freeRtpUsedKey, PersistentDataType.INTEGER, 0));
    }

    private boolean isPureVanillaDiamond(ItemStack item) {
        if (item == null || item.getType() != Material.DIAMOND || item.getAmount() <= 0) {
            return false;
        }
        if (SlimefunItem.getByItem(item) != null) {
            return false;
        }
        if (item.hasItemMeta()) {
            ItemMeta meta = item.getItemMeta();
            if (meta != null && !meta.getPersistentDataContainer().isEmpty()) {
                return false;
            }
        }
        return item.isSimilar(vanillaDiamond);
    }

    private int countVanillaDiamonds(Player player) {
        int total = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (isPureVanillaDiamond(item)) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private void deductVanillaDiamonds(Player player, int requiredAmount) {
        PlayerInventory inv = player.getInventory();
        ItemStack[] contents = inv.getStorageContents();
        int remaining = requiredAmount;

        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (!isPureVanillaDiamond(item)) {
                continue;
            }
            int stackAmount = item.getAmount();
            if (stackAmount <= remaining) {
                remaining -= stackAmount;
                contents[i] = null;
            } else {
                item.setAmount(stackAmount - remaining);
                remaining = 0;
            }
        }

        inv.setStorageContents(contents);
    }

    private void refundVanillaDiamonds(Player player, int amount) {
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(new ItemStack(Material.DIAMOND, amount));
        for (ItemStack leftover : leftovers.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }

    @Override
    public int getRemainingFreeUses(Player player) {
        if (player == null) {
            return 0;
        }
        return Math.max(0, getMaxFreeUses() - getUsedFreeCount(player));
    }

    @Override
    public int getMaxFreeUses() {
        return Math.max(0, plugin.getConfig().getInt("rtp.free-uses", 3));
    }

    @Override
    public int getDiamondCost() {
        return Math.max(0, plugin.getConfig().getInt("rtp.diamond-cost", 5));
    }
}