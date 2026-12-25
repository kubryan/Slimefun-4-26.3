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

    /**
     * 單次隨機傳送之扣款／扣次來源（優先順序：免費次數 → 預存次數 → 背包原版鑽石）。
     */
    public enum ChargeSource {
        FREE,
        STORED,
        DIRECT_DIAMOND,
        INSUFFICIENT
    }

    /**
     * 預存隨機傳送次數規劃結果狀態。
     */
    public enum DepositStatus {
        SUCCESS,
        FREE_RTP_NO_DEPOSIT,
        CAP_REACHED,
        NOT_ENOUGH_DIAMONDS
    }

    /**
     * 鑽石預存試算結果（純資料，便於 UI 預覽與離線測試）。
     */
    public record DepositPlan(
            DepositStatus status,
            int usesToAdd,
            int totalDiamondCost,
            int resultingStoredUses
    ) {
        public boolean isSuccess() {
            return status == DepositStatus.SUCCESS && usesToAdd > 0;
        }
    }

    private final NamespacedKey freeRtpUsedKey;
    private final NamespacedKey storedRtpUsesKey;
    private final ItemStack vanillaDiamond;
    private final Set<UUID> searchingPlayers = ConcurrentHashMap.newKeySet();

    public EssentialsRtpService(SFUtilityBridge plugin, Plugin essPlugin) {
        super(plugin, essPlugin);
        this.freeRtpUsedKey = new NamespacedKey(plugin, "rtp_free_used");
        this.storedRtpUsesKey = new NamespacedKey(plugin, "rtp_stored_uses");
        this.vanillaDiamond = new ItemStack(Material.DIAMOND);
    }

    /**
     * 純邏輯計算本次隨機傳送應使用的扣款來源。
     */
    public static ChargeSource resolveChargeSource(
            int remainingFree,
            int storedUses,
            int ownedDiamonds,
            int diamondCost
    ) {
        if (remainingFree > 0) {
            return ChargeSource.FREE;
        }
        if (storedUses > 0) {
            return ChargeSource.STORED;
        }
        if (diamondCost <= 0 || ownedDiamonds >= diamondCost) {
            return ChargeSource.DIRECT_DIAMOND;
        }
        return ChargeSource.INSUFFICIENT;
    }

    /**
     * 純邏輯試算以原版鑽石預存傳送次數的結果。
     *
     * @param requestedUses 欲預存次數；傳入 {@code <= 0} 表示「盡可能全部預存（Max）」。
     * @param currentStored 目前已預存次數
     * @param maxStored     預存上限（{@code <= 0} 表示無上限）
     * @param ownedDiamonds 背包原版鑽石總數
     * @param diamondCost   單次所需原版鑽石
     */
    public static DepositPlan planDeposit(
            int requestedUses,
            int currentStored,
            int maxStored,
            int ownedDiamonds,
            int diamondCost
    ) {
        int safeCurrent = Math.max(0, currentStored);
        int safeDiamonds = Math.max(0, ownedDiamonds);
        if (diamondCost <= 0) {
            return new DepositPlan(DepositStatus.FREE_RTP_NO_DEPOSIT, 0, 0, safeCurrent);
        }
        int remainingRoom = (maxStored > 0) ? Math.max(0, maxStored - safeCurrent) : Integer.MAX_VALUE;
        if (remainingRoom == 0) {
            return new DepositPlan(DepositStatus.CAP_REACHED, 0, 0, safeCurrent);
        }

        int maxAffordable = safeDiamonds / diamondCost;
        if (requestedUses <= 0) {
            if (maxAffordable <= 0) {
                return new DepositPlan(DepositStatus.NOT_ENOUGH_DIAMONDS, 0, diamondCost, safeCurrent);
            }
            int actualUses = Math.min(maxAffordable, remainingRoom);
            int totalCost = actualUses * diamondCost;
            return new DepositPlan(DepositStatus.SUCCESS, actualUses, totalCost, safeCurrent + actualUses);
        }

        int targetUses = Math.min(requestedUses, remainingRoom);
        long neededLong = (long) targetUses * diamondCost;
        if (neededLong > safeDiamonds || neededLong > Integer.MAX_VALUE) {
            int displayNeeded = (neededLong > Integer.MAX_VALUE) ? Integer.MAX_VALUE : (int) neededLong;
            return new DepositPlan(DepositStatus.NOT_ENOUGH_DIAMONDS, 0, displayNeeded, safeCurrent);
        }
        int totalCost = (int) neededLong;
        return new DepositPlan(DepositStatus.SUCCESS, targetUses, totalCost, safeCurrent + targetUses);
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
            int remainingFree = Math.max(0, maxFreeUses - getUsedFreeCount(player));
            int storedUses = getStoredUses(player);
            int ownedDiamonds = countVanillaDiamonds(player);

            // 載入區塊前先預檢次數／鑽石是否足夠，避免白載區塊
            if (resolveChargeSource(remainingFree, storedUses, ownedDiamonds, diamondCost) == ChargeSource.INSUFFICIENT) {
                resultFuture.complete(ServiceResult.fail(
                        "messages.rtp-not-enough-diamonds",
                        "&c免費與預存隨機傳送次數皆已用完，需要 &b%cost% 顆原版鑽石&c（目前背包只有 &e%owned% &c顆）；也可在隨機傳送面板預先用鑽石存入次數。",
                        Map.of(
                                "%cost%", String.valueOf(diamondCost),
                                "%owned%", String.valueOf(ownedDiamonds)
                        )
                ));
                return;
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
        int remainingFree = Math.max(0, maxFreeUses - usedFree);
        int storedUses = getStoredUses(player);
        int ownedDiamonds = countVanillaDiamonds(player);
        ChargeSource chargeSource = resolveChargeSource(remainingFree, storedUses, ownedDiamonds, diamondCost);

        if (chargeSource == ChargeSource.INSUFFICIENT) {
            resultFuture.complete(ServiceResult.fail(
                    "messages.rtp-not-enough-diamonds",
                    "&c免費與預存隨機傳送次數皆已用完，需要 &b%cost% 顆原版鑽石&c（目前背包只有 &e%owned% &c顆）；也可在隨機傳送面板預先用鑽石存入次數。",
                    Map.of(
                            "%cost%", String.valueOf(diamondCost),
                            "%owned%", String.valueOf(ownedDiamonds)
                    )
            ));
            return;
        }

        int storedAfter = storedUses;
        switch (chargeSource) {
            case FREE -> player.getPersistentDataContainer().set(freeRtpUsedKey, PersistentDataType.INTEGER, usedFree + 1);
            case STORED -> {
                storedAfter = Math.max(0, storedUses - 1);
                setStoredUses(player, storedAfter);
            }
            case DIRECT_DIAMOND -> {
                if (diamondCost > 0) {
                    deductVanillaDiamonds(player, diamondCost);
                }
            }
            case INSUFFICIENT -> {
                return;
            }
        }
        final int finalStoredAfter = storedAfter;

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
                        // 等待期間取消或斷線／動畫中止時，於主執行緒立即退還對應費用或次數
                        refundCharge(player, chargeSource, diamondCost);
                        resultFuture.complete((animResult != null)
                                ? animResult
                                : ServiceResult.fail("messages.rtp-failed", "&c隨機傳送失敗或被取消，已退還費用與次數。"));
                        return;
                    }
                    completeRtpSuccess(resultFuture, chargeSource, maxFreeUses, usedFree, finalStoredAfter, diamondCost, xStr, yStr, zStr);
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
                        // 傳送失敗或被其他插件取消時，完整退還對應費用或次數
                        refundCharge(player, chargeSource, diamondCost);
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

                    completeRtpSuccess(resultFuture, chargeSource, maxFreeUses, usedFree, finalStoredAfter, diamondCost, xStr, yStr, zStr);
                })
        );
    }

    private void refundCharge(Player player, ChargeSource chargeSource, int diamondCost) {
        switch (chargeSource) {
            case FREE -> {
                int currentUsed = getUsedFreeCount(player);
                player.getPersistentDataContainer().set(freeRtpUsedKey, PersistentDataType.INTEGER, Math.max(0, currentUsed - 1));
            }
            case STORED -> setStoredUses(player, getStoredUses(player) + 1);
            case DIRECT_DIAMOND -> {
                if (diamondCost > 0) {
                    refundVanillaDiamonds(player, diamondCost);
                }
            }
            case INSUFFICIENT -> {
                // no-op
            }
        }
    }

    private void completeRtpSuccess(
            CompletableFuture<ServiceResult> resultFuture,
            ChargeSource chargeSource,
            int maxFreeUses,
            int usedFreeBefore,
            int storedRemainingAfter,
            int diamondCost,
            String xStr,
            String yStr,
            String zStr
    ) {
        switch (chargeSource) {
            case FREE -> {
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
            }
            case STORED -> resultFuture.complete(ServiceResult.ok(
                    "messages.rtp-requested-stored",
                    "&a已消耗 &e1 次預存次數&a，隨機傳送至 &f(%x%, %y%, %z%) &7（預存剩餘 &b%stored% &7次）",
                    Map.of(
                            "%x%", xStr,
                            "%y%", yStr,
                            "%z%", zStr,
                            "%stored%", String.valueOf(storedRemainingAfter)
                    )
            ));
            case DIRECT_DIAMOND, INSUFFICIENT -> resultFuture.complete(ServiceResult.ok(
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

    private void setStoredUses(Player player, int value) {
        player.getPersistentDataContainer().set(storedRtpUsesKey, PersistentDataType.INTEGER, Math.max(0, value));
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

    @Override
    public int getStoredUses(Player player) {
        if (player == null) {
            return 0;
        }
        return Math.max(0, player.getPersistentDataContainer().getOrDefault(storedRtpUsesKey, PersistentDataType.INTEGER, 0));
    }

    @Override
    public int getMaxStoredUses() {
        return Math.max(0, plugin.getConfig().getInt("rtp.max-stored-uses", 50));
    }

    @Override
    public int countAvailableDiamonds(Player player) {
        if (player == null) {
            return 0;
        }
        return countVanillaDiamonds(player);
    }

    @Override
    public ServiceResult depositUses(Player player, int usesToBuy) {
        if (!canUseRtp(player)) {
            return ServiceResult.noPermission();
        }
        if (!player.isOnline()) {
            return ServiceResult.fail("messages.internal-error", "&c玩家已離線，操作中止。");
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return ServiceResult.fail("messages.soul-action-blocked", "&e靈魂出竅期間無法操作背包或預存次數，請先回魂！");
        }

        int requested = Math.max(1, usesToBuy);
        return executeDeposit(player, requested);
    }

    @Override
    public ServiceResult depositMaxUses(Player player) {
        if (!canUseRtp(player)) {
            return ServiceResult.noPermission();
        }
        if (!player.isOnline()) {
            return ServiceResult.fail("messages.internal-error", "&c玩家已離線，操作中止。");
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return ServiceResult.fail("messages.soul-action-blocked", "&e靈魂出竅期間無法操作背包或預存次數，請先回魂！");
        }

        return executeDeposit(player, 0);
    }

    private ServiceResult executeDeposit(Player player, int requestedUses) {
        int currentStored = getStoredUses(player);
        int maxStored = getMaxStoredUses();
        int ownedDiamonds = countVanillaDiamonds(player);
        int diamondCost = getDiamondCost();

        DepositPlan plan = planDeposit(requestedUses, currentStored, maxStored, ownedDiamonds, diamondCost);
        return switch (plan.status()) {
            case FREE_RTP_NO_DEPOSIT -> ServiceResult.fail(
                    "messages.rtp-deposit-not-needed",
                    "&e目前隨機傳送不需消耗鑽石，無須額外預存次數。"
            );
            case CAP_REACHED -> ServiceResult.fail(
                    "messages.rtp-deposit-cap-reached",
                    "&e你的預存隨機傳送次數已達上限（&b%max% &e次），請先使用後再預存。",
                    Map.of("%max%", String.valueOf(maxStored))
            );
            case NOT_ENOUGH_DIAMONDS -> ServiceResult.fail(
                    "messages.rtp-deposit-not-enough-diamonds",
                    "&c背包原版鑽石不足！預存需要 &b%cost% 顆原版鑽石&c（目前僅 &e%owned% &c顆，不含黏液科技或特殊物品）。",
                    Map.of(
                            "%cost%", String.valueOf(plan.totalDiamondCost()),
                            "%owned%", String.valueOf(ownedDiamonds)
                    )
            );
            case SUCCESS -> {
                deductVanillaDiamonds(player, plan.totalDiamondCost());
                setStoredUses(player, plan.resultingStoredUses());
                yield ServiceResult.ok(
                        "messages.rtp-deposit-success",
                        "&a已消耗 &b%cost% 顆原版鑽石&a，成功預存 &e+%added% 次&a隨機傳送額度！（目前預存：&b%stored% &7次）",
                        Map.of(
                                "%cost%", String.valueOf(plan.totalDiamondCost()),
                                "%added%", String.valueOf(plan.usesToAdd()),
                                "%stored%", String.valueOf(plan.resultingStoredUses())
                        )
                );
            }
        };
    }
}