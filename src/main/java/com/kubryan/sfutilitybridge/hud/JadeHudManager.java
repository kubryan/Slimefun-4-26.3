package com.kubryan.sfutilitybridge.hud;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.multiblocks.MultiBlock;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.block.Beehive;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.BrewingStand;
import org.bukkit.block.Container;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.block.Furnace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.AnaloguePowerable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Powerable;
import org.bukkit.block.data.type.Comparator;
import org.bukkit.block.data.type.Repeater;
import org.bukkit.block.data.type.RespawnAnchor;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun4.core.attributes.MachineProcessHolder;
import io.github.thebusybiscuit.slimefun4.core.machines.MachineOperation;
import io.github.thebusybiscuit.slimefun4.core.machines.MachineProcessor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageAbortEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class JadeHudManager implements Listener {

    private static final LegacyComponentSerializer SECTION_SERIALIZER =
            LegacyComponentSerializer.legacySection();

    private final SFUtilityBridge plugin;
    private final NamespacedKey hudEnabledKey;
    private final SlimeHudSuppressor slimeHudSuppressor;
    private static final int HIDE_GRACE_POLLS = 2;
    private final Map<UUID, BossBar> activeBars = new ConcurrentHashMap<>();
    private final Map<UUID, HudSnapshot> lastSnapshots = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> missCounts = new ConcurrentHashMap<>();
    private final Map<UUID, MiningSession> miningSessions = new ConcurrentHashMap<>();
    private BukkitTask pollTask;
    private Method cacheHasBlockMethod;
    private Method cacheGetSfItemMethod;
    private Method cacheGetBlockMethod;
    private Method blockDataGetSfIdMethod;
    private Method blockStorageHasInfoMethod;
    private Method blockStorageCheckMethod;
    private Method blockStorageCheckIdMethod;
    private boolean sfReflectionInitialized = false;
    private int cachedMultiBlockCount = -1;
    private Map<Material, List<MultiBlock>> multiBlocksByMaterial = Map.of();

    public JadeHudManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.hudEnabledKey = new NamespacedKey(plugin, "jade_hud_enabled");
        this.slimeHudSuppressor = new SlimeHudSuppressor(plugin.getLogger());
    }

    public void start() {
        stop();
        if (!isFeatureEnabled()) {
            return;
        }
        long intervalTicks = Math.max(1L, plugin.getConfig().getLong("hud.update-interval-ticks", 2L));
        this.pollTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllPlayers, intervalTicks, intervalTicks);
    }

    public void reload() {
        clearAllBars();
        miningSessions.clear();
        start();
    }

    public void shutdown() {
        stop();
        clearAllBars();
        miningSessions.clear();
    }

    private void stop() {
        if (this.pollTask != null) {
            this.pollTask.cancel();
            this.pollTask = null;
        }
    }

    public boolean isFeatureEnabled() {
        return plugin.getConfig().getBoolean("hud.enabled", true);
    }

    public boolean isSlimeHudInstalled() {
        return Bukkit.getPluginManager().isPluginEnabled("SlimeHUD");
    }

    public boolean isHudEnabledFor(Player player) {
        if (player == null || !isFeatureEnabled()) {
            return false;
        }
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        Byte stored = pdc.get(hudEnabledKey, PersistentDataType.BYTE);
        if (stored == null) {
            return plugin.getConfig().getBoolean("hud.default-enabled", true);
        }
        return stored == (byte) 1;
    }

    public boolean toggleHud(Player player) {
        boolean nextState = !isHudEnabledFor(player);
        player.getPersistentDataContainer().set(
                hudEnabledKey,
                PersistentDataType.BYTE,
                nextState ? (byte) 1 : (byte) 0
        );
        if (!nextState) {
            miningSessions.remove(player.getUniqueId());
            hideBar(player);
        }
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return nextState;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockDamage(BlockDamageEvent event) {
        if (!isFeatureEnabled() || !plugin.getConfig().getBoolean("hud.show-mining-progress", true)) {
            return;
        }
        Player player = event.getPlayer();
        if (!isHudEnabledFor(player) || event.getInstaBreak()) {
            return;
        }

        Block block = event.getBlock();
        // 每次重新開始挖掘都以 0.0f 覆寫，避免中斷後重挖沿用舊進度
        miningSessions.put(player.getUniqueId(), new MiningSession(
                block.getWorld().getUID(),
                block.getX(),
                block.getY(),
                block.getZ(),
                Bukkit.getCurrentTick(),
                0.0f
        ));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemHeldChange(PlayerItemHeldEvent event) {
        miningSessions.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onBlockDamageAbort(BlockDamageAbortEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        MiningSession session = miningSessions.get(uuid);
        if (session != null && session.matches(event.getBlock())) {
            miningSessions.remove(uuid);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        MiningSession session = miningSessions.get(uuid);
        if (session != null && session.matches(event.getBlock())) {
            miningSessions.remove(uuid);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        miningSessions.remove(uuid);
        slimeHudSuppressor.clearPlayer(uuid);
        hideBar(event.getPlayer());
    }

    private void clearAllBars() {
        for (Player online : Bukkit.getOnlinePlayers()) {
            hideBar(online);
        }
        slimeHudSuppressor.restoreAll(Bukkit.getOnlinePlayers());
        activeBars.clear();
        lastSnapshots.clear();
        missCounts.clear();
    }

    private void hideBar(Player player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        lastSnapshots.remove(uuid);
        missCounts.remove(uuid);
        BossBar bar = activeBars.remove(uuid);
        if (bar != null) {
            player.hideBossBar(bar);
        }
        slimeHudSuppressor.restore(player);
    }

    private void tickAllPlayers() {
        if (!isFeatureEnabled()) {
            clearAllBars();
            return;
        }

        double maxDistance = Math.max(2.0, Math.min(10.0, plugin.getConfig().getDouble("hud.max-distance", 5.0)));
        boolean yieldToSlimeHud = plugin.getConfig().getBoolean("hud.yield-to-slimehud", true) && isSlimeHudInstalled();

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            if (!player.isOnline() || !isHudEnabledFor(player)) {
                miningSessions.remove(uuid);
                hideBar(player);
                continue;
            }

            InspectOutcome outcome = inspectTarget(player, maxDistance, yieldToSlimeHud);
            if (outcome.status() == InspectStatus.YIELD_TO_SLIMEHUD) {
                hideBar(player);
                continue;
            }
            if (outcome.status() != InspectStatus.SHOW || outcome.snapshot() == null) {
                if (activeBars.containsKey(uuid)) {
                    int misses = missCounts.getOrDefault(uuid, 0) + 1;
                    if (misses < HIDE_GRACE_POLLS) {
                        missCounts.put(uuid, misses);
                        continue;
                    }
                }
                hideBar(player);
                continue;
            }

            missCounts.remove(uuid);
            showOrUpdateBar(player, outcome.snapshot());
        }
    }

    private void showOrUpdateBar(Player player, HudSnapshot snapshot) {
        slimeHudSuppressor.suppress(player);

        UUID uuid = player.getUniqueId();
        float clampedProgress = Math.max(0.0f, Math.min(1.0f, snapshot.progress()));
        HudSnapshot normalized = new HudSnapshot(snapshot.title(), clampedProgress, snapshot.color());

        BossBar existing = activeBars.get(uuid);
        if (existing == null) {
            BossBar created = BossBar.bossBar(
                    normalized.title(),
                    normalized.progress(),
                    normalized.color(),
                    BossBar.Overlay.PROGRESS
            );
            activeBars.put(uuid, created);
            lastSnapshots.put(uuid, normalized);
            player.showBossBar(created);
            return;
        }

        HudSnapshot prev = lastSnapshots.get(uuid);
        if (prev != null
                && prev.color() == normalized.color()
                && Math.abs(prev.progress() - normalized.progress()) < 0.005f
                && Objects.equals(prev.title(), normalized.title())) {
            return;
        }

        lastSnapshots.put(uuid, normalized);
        existing.name(normalized.title());
        existing.progress(normalized.progress());
        existing.color(normalized.color());
    }

    private InspectOutcome inspectTarget(Player player, double maxDistance, boolean yieldToSlimeHud) {
        boolean showItems = plugin.getConfig().getBoolean("hud.show-dropped-items", true);
        boolean showEntities = plugin.getConfig().getBoolean("hud.show-entities", true);

        RayTraceResult result = player.getWorld().rayTrace(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                maxDistance,
                FluidCollisionMode.NEVER,
                false,
                0.15,
                entity -> !entity.getUniqueId().equals(player.getUniqueId())
                        && !(entity instanceof ArmorStand)
                        && ((showItems && entity instanceof Item) || (showEntities && entity instanceof LivingEntity))
                        && (!(entity instanceof Player targetPlayer) || player.canSee(targetPlayer))
        );

        if (result == null) {
            miningSessions.remove(player.getUniqueId());
            return InspectOutcome.NONE;
        }

        Entity hitEntity = result.getHitEntity();
        if (hitEntity != null) {
            miningSessions.remove(player.getUniqueId());
            if (hitEntity instanceof Item droppedItem && showItems) {
                return InspectOutcome.show(buildDroppedItemSnapshot(droppedItem));
            }
            if (hitEntity instanceof LivingEntity living && showEntities) {
                return InspectOutcome.show(buildLivingEntitySnapshot(living));
            }
        }

        Block hitBlock = result.getHitBlock();
        if (hitBlock != null && !hitBlock.getType().isAir() && plugin.getConfig().getBoolean("hud.show-blocks", true)) {
            SlimefunItem sfBlock = resolveSlimefunItem(hitBlock.getLocation());
            if (sfBlock != null || isSlimefunBlock(hitBlock.getLocation())) {
                // 1. SFU 自家高階機器（通量／鑄魂／區塊加載／粉碎磨坊／動能工坊／區塊破壞器／農牧機）
                //    SlimeHUD 無法呈現其專屬狀態，故始終由 SFU 優先顯示 BossBar 進階 HUD（並同步抑制 SlimeHUD 防重疊）
                if (sfBlock != null && plugin.getConfig().getBoolean("hud.show-sfu-module-details", true)) {
                    HudSnapshot sfuSnap = tryBuildSfuModuleSnapshot(hitBlock, sfBlock);
                    if (sfuSnap != null) {
                        return InspectOutcome.show(sfuSnap);
                    }
                }

                // 2. 黏液擴充儲物（蓬鬆桶／無盡儲存／網路量子儲存／黏液多格箱）與電動刷怪籠進階 HUD
                boolean showAddonDetails = plugin.getConfig().getBoolean("hud.show-addon-storage-details", true);
                boolean addonOverrideSlimeHud = plugin.getConfig().getBoolean("hud.addon-details-override-slimehud", true);
                if (sfBlock != null && showAddonDetails && (!yieldToSlimeHud || addonOverrideSlimeHud)) {
                    HudSnapshot addonSnap = tryBuildSlimefunAddonSnapshot(hitBlock, sfBlock);
                    if (addonSnap != null) {
                        return InspectOutcome.show(addonSnap);
                    }
                }

                // 3. 一般第三方黏液方塊：依設定禮讓 SlimeHUD，避免雙重重複顯示
                if (yieldToSlimeHud) {
                    miningSessions.remove(player.getUniqueId());
                    return InspectOutcome.YIELD;
                }
                if (sfBlock != null) {
                    return InspectOutcome.show(buildSlimefunBlockSnapshot(player, hitBlock, sfBlock));
                }
            }
            SlimefunItem multiBlockItem = resolveMultiBlock(hitBlock);
            if (multiBlockItem != null) {
                return InspectOutcome.show(buildMultiBlockSnapshot(player, hitBlock, multiBlockItem));
            }
            return InspectOutcome.show(buildBlockSnapshot(player, hitBlock));
        }

        miningSessions.remove(player.getUniqueId());
        return InspectOutcome.NONE;
    }

    private Float resolveMiningProgress(Player player, Block block) {
        UUID uuid = player.getUniqueId();
        MiningSession session = miningSessions.get(uuid);
        if (session == null) {
            return null;
        }
        if (!session.matches(block)) {
            miningSessions.remove(uuid);
            return null;
        }

        int currentTick = Bukkit.getCurrentTick();
        int deltaTicks = Math.max(0, currentTick - session.lastTick());
        float speedPerTick = Math.max(0.0f, block.getBreakSpeed(player));
        float updatedProgress = Math.min(1.0f, session.progress() + (deltaTicks * speedPerTick));

        miningSessions.put(uuid, new MiningSession(
                session.worldId(),
                session.x(),
                session.y(),
                session.z(),
                currentTick,
                updatedProgress
        ));
        return updatedProgress;
    }

    private HudSnapshot buildDroppedItemSnapshot(Item droppedItem) {
        ItemStack stack = droppedItem.getItemStack();
        if (stack.getType().isAir()) {
            return null;
        }

        Component itemName;
        BossBar.Color color;
        SlimefunItem sfItem = SlimefunItem.getByItem(stack);
        if (sfItem != null) {
            itemName = SECTION_SERIALIZER.deserialize(sfItem.getItemName());
            color = BossBar.Color.PURPLE;
        } else {
            itemName = Component.translatable(stack.translationKey()).color(NamedTextColor.AQUA);
            color = BossBar.Color.BLUE;
        }

        Component title = itemName
                .append(BaseMenu.colorizeItemText(" &7×&f" + stack.getAmount()))
                .append(BaseMenu.colorizeItemText(" &8| &7掉落物"));

        return new HudSnapshot(title, 1.0f, color);
    }

    private HudSnapshot buildLivingEntitySnapshot(LivingEntity entity) {
        AttributeInstance maxHpAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        double maxHealth = (maxHpAttr != null && maxHpAttr.getValue() > 0) ? maxHpAttr.getValue() : 20.0;
        double currentHealth = Math.max(0.0, Math.min(maxHealth, entity.getHealth()));
        float healthRatio = (float) Math.max(0.0, Math.min(1.0, currentHealth / maxHealth));

        Component nameComponent;
        if (entity instanceof Player targetPlayer) {
            nameComponent = Component.text(targetPlayer.getName(), NamedTextColor.WHITE);
        } else if (entity.customName() != null) {
            nameComponent = entity.customName();
        } else {
            nameComponent = Component.translatable(entity.getType().translationKey(), NamedTextColor.WHITE);
        }

        String healthText = String.format(" §8| §c❤ %.1f§7/§c%.1f", currentHealth, maxHealth);
        Component title = nameComponent.append(Component.text(healthText));

        if (plugin.getConfig().getBoolean("hud.show-animal-breeding", true)) {
            String statusSuffix = buildAnimalStatusSuffix(entity);
            if (!statusSuffix.isEmpty()) {
                title = title.append(Component.text(statusSuffix));
            }
        }

        if (entity instanceof org.bukkit.entity.AbstractHorse horse
                && plugin.getConfig().getBoolean("hud.show-horse-stats", true)) {
            String horseSuffix = buildHorseStatsSuffix(horse);
            if (!horseSuffix.isEmpty()) {
                title = title.append(Component.text(horseSuffix));
            }
        } else if (entity instanceof org.bukkit.entity.Villager villager
                && plugin.getConfig().getBoolean("hud.show-villager-trades", true)) {
            String villagerSuffix = buildVillagerTradeSuffix(villager);
            if (!villagerSuffix.isEmpty()) {
                title = title.append(Component.text(villagerSuffix));
            }
        }

        BossBar.Color color;
        if (healthRatio > 0.5f) {
            color = BossBar.Color.GREEN;
        } else if (healthRatio > 0.25f) {
            color = BossBar.Color.YELLOW;
        } else {
            color = BossBar.Color.RED;
        }

        return new HudSnapshot(title, healthRatio, color);
    }

    private String buildAnimalStatusSuffix(LivingEntity entity) {
        StringBuilder sb = new StringBuilder();

        if (entity instanceof Animals animals) {
            if (animals.getAge() < 0) {
                int growSeconds = Math.max(1, Math.abs(animals.getAge()) / 20);
                sb.append(" §8| §e🍼 幼年成長: §f").append(formatDurationSeconds(growSeconds));
            } else if (animals.isLoveMode()) {
                sb.append(" §8| §d💕 求偶繁殖中");
            } else if (animals.getAge() > 0) {
                int cooldownSeconds = Math.max(1, animals.getAge() / 20);
                sb.append(" §8| §6⏳ 繁殖冷卻: §e").append(formatDurationSeconds(cooldownSeconds));
            } else if (animals.canBreed()) {
                sb.append(" §8| §a❤ 可繁殖");
            }
        } else if (entity instanceof org.bukkit.entity.Ageable ageable && ageable.getAge() < 0) {
            int growSeconds = Math.max(1, Math.abs(ageable.getAge()) / 20);
            sb.append(" §8| §e🍼 幼年成長: §f").append(formatDurationSeconds(growSeconds));
        }

        if (entity instanceof Tameable tameable && tameable.isTamed()) {
            sb.append(" §8| §b🐾 已馴服");
        }

        return sb.toString();
    }

    private String buildHorseStatsSuffix(org.bukkit.entity.AbstractHorse horse) {
        StringBuilder sb = new StringBuilder();
        AttributeInstance speedAttr = horse.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speedAttr != null && speedAttr.getValue() > 0) {
            double blocksPerSec = speedAttr.getValue() * 42.157787584;
            sb.append(String.format(java.util.Locale.ROOT, " §8| §b⚡ %.1f格/秒", blocksPerSec));
        }
        AttributeInstance jumpAttr = horse.getAttribute(Attribute.JUMP_STRENGTH);
        if (jumpAttr != null && jumpAttr.getValue() > 0) {
            double j = jumpAttr.getValue();
            double jumpBlocks = Math.max(0.5, -0.1817584952 * j * j * j + 3.689713992 * j * j + 2.128599134 * j - 0.343930367);
            sb.append(String.format(java.util.Locale.ROOT, " §8| §a⬆ %.1f格", jumpBlocks));
        }
        return sb.toString();
    }

    private String buildVillagerTradeSuffix(org.bukkit.entity.Villager villager) {
        org.bukkit.entity.Villager.Profession prof = villager.getProfession();
        if (prof == org.bukkit.entity.Villager.Profession.NONE || prof == org.bukkit.entity.Villager.Profession.NITWIT) {
            return prof == org.bukkit.entity.Villager.Profession.NITWIT ? " §8| §7傻子村民" : "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(" §8| §e").append(formatVillagerProfession(prof)).append(" Lv.").append(villager.getVillagerLevel());

        List<org.bukkit.inventory.MerchantRecipe> recipes = villager.getRecipes();
        if (!recipes.isEmpty()) {
            List<String> previews = new ArrayList<>();
            // 優先顯示附魔書交易（找經驗修補等神級村民最方便）
            for (org.bukkit.inventory.MerchantRecipe r : recipes) {
                ItemStack res = r.getResult();
                if (res.getType() == Material.ENCHANTED_BOOK
                        && res.getItemMeta() instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta em
                        && !em.getStoredEnchants().isEmpty()) {
                    var entry = em.getStoredEnchants().entrySet().iterator().next();
                    String enchKey = entry.getKey().getKey().getKey();
                    int cost = countEmeraldCost(r.getIngredients());
                    String label = enchKey + " " + switch (entry.getValue()) {
                        case 1 -> "I";
                        case 2 -> "II";
                        case 3 -> "III";
                        case 4 -> "IV";
                        case 5 -> "V";
                        default -> String.valueOf(entry.getValue());
                    };
                    previews.add(cost > 0 ? label + "(" + cost + "綠)" : label);
                    if (previews.size() >= 2) break;
                }
            }
            if (previews.isEmpty()) {
                for (org.bukkit.inventory.MerchantRecipe r : recipes) {
                    ItemStack res = r.getResult();
                    if (res.getType().isAir()) continue;
                    int cost = countEmeraldCost(r.getIngredients());
                    String resName = com.kubryan.sfutilitybridge.storage.StorageNetworkManager.resolvePlainDisplayName(res);
                    if (resName.length() > 14) resName = resName.substring(0, 14);
                    previews.add(cost > 0 ? resName + "(" + cost + "綠)" : resName);
                    if (previews.size() >= 2) break;
                }
            }
            if (!previews.isEmpty()) {
                sb.append(" §8| §a交易: §f").append(String.join(", ", previews));
            }
        }
        return sb.toString();
    }

    private static int countEmeraldCost(List<ItemStack> ingredients) {
        int total = 0;
        for (ItemStack s : ingredients) {
            if (s != null && s.getType() == Material.EMERALD) {
                total += s.getAmount();
            }
        }
        return total;
    }

    private static String formatVillagerProfession(org.bukkit.entity.Villager.Profession prof) {
        String key = prof.getKey().getKey();
        return switch (key) {
            case "armorer" -> "盔甲匠";
            case "butcher" -> "屠夫";
            case "cartographer" -> "製圖師";
            case "cleric" -> "牧師";
            case "farmer" -> "農夫";
            case "fisherman" -> "漁夫";
            case "fletcher" -> "製箭師";
            case "leatherworker" -> "皮匠";
            case "librarian" -> "圖書管理員";
            case "mason" -> "石匠";
            case "shepherd" -> "牧羊人";
            case "toolsmith" -> "工具匠";
            case "weaponsmith" -> "武器匠";
            default -> key;
        };
    }

    private String formatDurationSeconds(int totalSeconds) {
        if (totalSeconds < 60) {
            return totalSeconds + "秒";
        }
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return (seconds == 0) ? (minutes + "分") : (minutes + "分" + seconds + "秒");
    }



    private HudSnapshot buildBlockSnapshot(Player player, Block block) {
        Material type = block.getType();
        BlockData data = block.getBlockData();

        Component title = Component.translatable(block.translationKey()).color(NamedTextColor.WHITE);
        float progress = 1.0f;
        BossBar.Color color = BossBar.Color.GREEN;

        // 0. 留存工作檯材料摘要
        if (type == Material.CRAFTING_TABLE && plugin.getPersistentWorkbenchManager() != null) {
            var wb = plugin.getPersistentWorkbenchManager().inspectTable(block);
            if (wb != null) {
                if (wb.activeUserName() != null) {
                    title = title.append(BaseMenu.colorizeItemText(
                            " &8| &e使用中: &b" + wb.activeUserName()
                                    + " &8| &7材料 &f" + wb.occupiedSlots() + "&7/9 格"));
                    color = BossBar.Color.YELLOW;
                } else {
                    title = title.append(BaseMenu.colorizeItemText(
                            " &8| &a留存材料: &f" + wb.occupiedSlots() + "&7/9 格 &8(共 " + wb.totalItems() + " 個)"));
                    color = BossBar.Color.GREEN;
                }
                progress = Math.clamp(wb.occupiedSlots() / 9.0f, 0.0f, 1.0f);
            }
        }
        // 0b. 附魔台青金石留存摘要
        else if (type == Material.ENCHANTING_TABLE && plugin.getPersistentEnchantingManager() != null) {
            var enc = plugin.getPersistentEnchantingManager().inspectTable(block);
            if (enc != null) {
                if (enc.activeUserName() != null) {
                    title = title.append(BaseMenu.colorizeItemText(
                            " &8| &e使用中: &b" + enc.activeUserName()
                                    + " &8| &9青金石 &f" + enc.lapisAmount() + "&7/" + enc.maxLapis()));
                    color = BossBar.Color.YELLOW;
                } else {
                    title = title.append(BaseMenu.colorizeItemText(
                            " &8| &9留存青金石: &f" + enc.lapisAmount() + "&7/" + enc.maxLapis()));
                    color = BossBar.Color.BLUE;
                }
                progress = Math.clamp(enc.lapisAmount() / (float) Math.max(1, enc.maxLapis()), 0.0f, 1.0f);
            }
        }
        // 1. 農作物與可成長方塊進度
        else if (data instanceof Ageable ageable && isGrowableCrop(type)) {
            int age = ageable.getAge();
            int maxAge = Math.max(1, ageable.getMaximumAge());
            progress = (float) age / maxAge;
            if (age >= maxAge) {
                title = title.append(BaseMenu.colorizeItemText(" &8| &a✔ 已成熟"));
                color = BossBar.Color.GREEN;
            } else {
                int percent = Math.round(progress * 100f);
                title = title.append(BaseMenu.colorizeItemText(" &8| &7生長進度: &e" + percent + "%"));
                color = BossBar.Color.YELLOW;
            }
        }
        // 2. 門／活板門／柵欄門（優先判斷 Openable 實際開闔狀態，同時標註紅石供電）
        else if (data instanceof org.bukkit.block.data.type.Door
                || data instanceof org.bukkit.block.data.type.TrapDoor
                || data instanceof org.bukkit.block.data.type.Gate) {
            boolean open = ((org.bukkit.block.data.Openable) data).isOpen();
            boolean powered = (data instanceof Powerable p) && p.isPowered();
            String status = open ? "&a開啟" : "&7關閉";
            if (powered) {
                status += " &8| &c紅石供電";
            }
            title = title.append(BaseMenu.colorizeItemText(" &8| &7狀態: " + status));
            color = open ? BossBar.Color.GREEN : (powered ? BossBar.Color.RED : BossBar.Color.WHITE);
        }
        // 3. 紅石元件狀態（中繼器、比較器、紅石線／感壓板、紅石燈／火把／銅燈、活塞、拉桿／按鈕等）
        else if (data instanceof Repeater repeater) {
            title = title.append(BaseMenu.colorizeItemText(
                    " &8| &7延遲: &e" + repeater.getDelay() + " 檔 &8| " + (repeater.isPowered() ? "&c開啟" : "&7關閉")
            ));
            color = repeater.isPowered() ? BossBar.Color.RED : BossBar.Color.WHITE;
        } else if (data instanceof Comparator comparator) {
            String mode = (comparator.getMode() == Comparator.Mode.SUBTRACT) ? "&d減法" : "&b比較";
            title = title.append(BaseMenu.colorizeItemText(
                    " &8| &7模式: " + mode + " &8| " + (comparator.isPowered() ? "&c開啟" : "&7關閉")
            ));
            color = comparator.isPowered() ? BossBar.Color.RED : BossBar.Color.WHITE;
        } else if (data instanceof AnaloguePowerable analogue) {
            int power = analogue.getPower();
            int maxPower = Math.max(1, analogue.getMaximumPower());
            progress = (float) power / maxPower;
            title = title.append(BaseMenu.colorizeItemText(" &8| &c訊號強度: &f" + power + "&7/" + maxPower));
            color = power > 0 ? BossBar.Color.RED : BossBar.Color.WHITE;
        } else if (data instanceof org.bukkit.block.data.type.Piston piston) {
            boolean extended = piston.isExtended();
            title = title.append(BaseMenu.colorizeItemText(" &8| &7狀態: " + (extended ? "&a伸出" : "&7縮回")));
            color = extended ? BossBar.Color.GREEN : BossBar.Color.WHITE;
        } else if (data instanceof org.bukkit.block.data.Lightable lightable && isRedstoneLightable(type)) {
            boolean lit = lightable.isLit();
            title = title.append(BaseMenu.colorizeItemText(" &8| &7狀態: " + (lit ? "&c亮起" : "&7熄滅")));
            color = lit ? BossBar.Color.RED : BossBar.Color.WHITE;
        } else if (data instanceof Powerable powerable) {
            boolean powered = powerable.isPowered();
            title = title.append(BaseMenu.colorizeItemText(" &8| &7狀態: " + (powered ? "&a開啟" : "&7關閉")));
            color = powered ? BossBar.Color.GREEN : BossBar.Color.WHITE;
        }
        // 4. 重生錨 / 堆肥桶 / 鍋釜 / 蜂箱
        else if (data instanceof RespawnAnchor anchor) {
            int charges = anchor.getCharges();
            int maxCharges = Math.max(1, anchor.getMaximumCharges());
            progress = (float) charges / maxCharges;
            title = title.append(BaseMenu.colorizeItemText(" &8| &d充能: &f" + charges + "&7/" + maxCharges));
            color = BossBar.Color.PURPLE;
        } else if (type == Material.COMPOSTER && data instanceof Levelled levelled) {
            int level = levelled.getLevel();
            int maxLevel = Math.max(1, levelled.getMaximumLevel());
            progress = (float) level / maxLevel;
            title = title.append(BaseMenu.colorizeItemText(" &8| &7堆肥層數: &e" + level + "&7/" + maxLevel));
            color = BossBar.Color.YELLOW;
        } else if ((type == Material.WATER_CAULDRON || type == Material.POWDER_SNOW_CAULDRON) && data instanceof Levelled levelled) {
            int level = levelled.getLevel();
            int maxLevel = Math.max(1, levelled.getMaximumLevel());
            progress = (float) level / maxLevel;
            title = title.append(BaseMenu.colorizeItemText(" &8| &b容量: &f" + level + "&7/" + maxLevel));
            color = BossBar.Color.BLUE;
        } else if (data instanceof org.bukkit.block.data.type.Beehive hiveData) {
            int honey = hiveData.getHoneyLevel();
            int maxHoney = Math.max(1, hiveData.getMaximumHoneyLevel());
            progress = (float) honey / maxHoney;
            BlockState rawState = block.getState(false);
            if (rawState instanceof Beehive beehiveState) {
                title = title.append(BaseMenu.colorizeItemText(
                        " &8| &6蜂蜜: &f" + honey + "&7/" + maxHoney
                                + " &8| &e蜜蜂: &f" + beehiveState.getEntityCount() + "&7/" + beehiveState.getMaxEntities()
                ));
            } else {
                title = title.append(BaseMenu.colorizeItemText(" &8| &6蜂蜜: &f" + honey + "&7/" + maxHoney));
            }
            color = BossBar.Color.YELLOW;
        }
        // 5. 儲存容器、熔爐、釀造台、生怪磚
        else {
            BlockState state = block.getState(false);
            if (state instanceof Furnace furnace) {
                int cookTime = furnace.getCookTime();
                int cookTotal = furnace.getCookTimeTotal();
                if (furnace.getBurnTime() > 0 && cookTotal > 0) {
                    progress = (float) cookTime / cookTotal;
                    int percent = Math.min(100, Math.round(progress * 100f));
                    title = title.append(BaseMenu.colorizeItemText(" &8| &6冶煉進度: &f" + percent + "%"));
                    color = BossBar.Color.YELLOW;
                } else {
                    title = title.append(BaseMenu.colorizeItemText(" &8| &7閒置中"));
                    color = BossBar.Color.WHITE;
                }
            } else if (state instanceof Container container) {
                Inventory inv = container.getInventory();
                int totalSlots = inv.getSize();
                int usedSlots = 0;
                for (int i = 0; i < totalSlots; i++) {
                    ItemStack item = inv.getItem(i);
                    if (item != null && !item.getType().isAir()) {
                        usedSlots++;
                    }
                }
                progress = totalSlots > 0 ? (float) usedSlots / totalSlots : 0.0f;
                title = title.append(BaseMenu.colorizeItemText(" &8| &7容量: &e" + usedSlots + "&7/" + totalSlots + " 格"));
                color = BossBar.Color.BLUE;
                if (data instanceof org.bukkit.block.data.type.Hopper hopper && !hopper.isEnabled()) {
                    title = title.append(BaseMenu.colorizeItemText(" &8| &c紅石鎖定"));
                    color = BossBar.Color.RED;
                }
                if (plugin.getConfig().getBoolean("hud.show-sfu-module-details", true)) {
                    var filterMgr = plugin.getHopperFilterManager();
                    if (filterMgr != null && filterMgr.isFeatureEnabled()) {
                        var filterData = filterMgr.getCachedFilter(block.getLocation());
                        if (filterData != null) {
                            title = title.append(BaseMenu.colorizeItemText(formatHopperFilterHudSuffix(
                                    filterData.mode(),
                                    filterData.matchMode(),
                                    filterData.sampleCount(),
                                    filterData.unlockedSlots(),
                                    filterData.blockPush()
                            )));
                        }
                    }
                    if (type == Material.HOPPER) {
                        var counterMgr = plugin.getHopperCounterManager();
                        if (counterMgr != null && counterMgr.isFeatureEnabled()) {
                            var counterData = counterMgr.getCachedCounter(block.getLocation());
                            if (counterData != null && counterData.isEverStarted()) {
                                long nowMs = System.currentTimeMillis();
                                title = title.append(BaseMenu.colorizeItemText(formatHopperCounterHudSuffix(
                                        counterData.isActive(),
                                        counterData.totalCount(),
                                        counterData.ratePerHour(nowMs)
                                )));
                            }
                        }
                    }
                }
            } else if (state instanceof BrewingStand stand) {
                title = title.append(BaseMenu.colorizeItemText(
                        " &8| &7燃料: &e" + stand.getFuelLevel()
                                + " &8| " + (stand.getBrewingTime() > 0 ? "&d釀造中" : "&7閒置")
                ));
                color = BossBar.Color.PURPLE;
            } else if (state instanceof CreatureSpawner spawner && spawner.getSpawnedType() != null) {
                title = title
                        .append(BaseMenu.colorizeItemText(" &8| &7生成: &e"))
                        .append(Component.translatable(spawner.getSpawnedType().translationKey()).color(NamedTextColor.YELLOW));
                color = BossBar.Color.PURPLE;
            } else if (plugin.getConfig().getBoolean("hud.show-sfu-module-details", true)
                    && com.kubryan.sfutilitybridge.decor.GlassDisplayManager.isEncasableGlass(type)
                    && plugin.getGlassDisplayManager() != null) {
                ItemStack encased = plugin.getGlassDisplayManager().getEncasedItem(block);
                if (encased != null && !encased.getType().isAir()) {
                    Component itemComp = resolveItemDisplayComponent(encased);
                    title = title
                            .append(BaseMenu.colorizeItemText(" &8| &d封裝: "))
                            .append(itemComp);
                    color = BossBar.Color.PURPLE;
                }
            }
        }

        // 6. 採集工具與可破壞提示
        if (plugin.getConfig().getBoolean("hud.show-harvest-info", true)) {
            String harvestSuffix = resolveHarvestSuffix(player.getInventory().getItemInMainHand(), block);
            if (!harvestSuffix.isEmpty()) {
                title = title.append(BaseMenu.colorizeItemText(harvestSuffix));
            }
        }

        // 7. 挖掘中即時時間條覆蓋（優先顯示挖掘進度）
        if (plugin.getConfig().getBoolean("hud.show-mining-progress", true)) {
            Float miningProgress = resolveMiningProgress(player, block);
            if (miningProgress != null) {
                progress = miningProgress;
                int percent = Math.min(100, Math.round(miningProgress * 100f));
                title = title.append(BaseMenu.colorizeItemText(" &8| &6⛏ 挖掘: &f" + percent + "%"));
                color = miningProgress >= 0.8f ? BossBar.Color.GREEN : BossBar.Color.YELLOW;
            }
        }

        return new HudSnapshot(title, progress, color);
    }

    private static boolean isRedstoneLightable(Material type) {
        return type == Material.REDSTONE_LAMP
                || type == Material.REDSTONE_TORCH
                || type == Material.REDSTONE_WALL_TORCH
                || type.name().endsWith("COPPER_BULB");
    }

    private HudSnapshot buildSlimefunBlockSnapshot(Player player, Block block, SlimefunItem sfItem) {
        // 優先分派 SFU 自家高階機器（修復 FluxPlug / FluxPoint / SoulForgeCore 等因實作 EnergyNetComponent
        // 而被舊版 else-if 吞掉的死碼 Bug）
        if (plugin.getConfig().getBoolean("hud.show-sfu-module-details", true)) {
            HudSnapshot sfuSnap = tryBuildSfuModuleSnapshot(block, sfItem);
            if (sfuSnap != null) {
                return sfuSnap;
            }
        }
        if (plugin.getConfig().getBoolean("hud.show-addon-storage-details", true)) {
            HudSnapshot addonSnap = tryBuildSlimefunAddonSnapshot(block, sfItem);
            if (addonSnap != null) {
                return addonSnap;
            }
        }

        Component title = LegacyComponentSerializer.legacySection().deserialize(sfItem.getItemName());
        float barProgress = 1.0f;
        BossBar.Color barColor = BossBar.Color.PURPLE;

        // 1. 讀取黏液科技機器加工進度
        boolean showMachineProgress = plugin.getConfig().getBoolean("hud.show-machine-progress", true);
        boolean isProcessing = false;
        if (showMachineProgress && sfItem instanceof MachineProcessHolder<?> holder) {
            MachineProcessor<?> processor = holder.getMachineProcessor();
            if (processor != null) {
                MachineOperation operation = processor.getOperation(block);
                if (operation != null && !operation.isFinished() && operation.getTotalTicks() > 0) {
                    isProcessing = true;
                    float ratio = Math.max(0.0f, Math.min(1.0f,
                            (float) operation.getProgress() / (float) operation.getTotalTicks()));
                    int percent = Math.round(ratio * 100.0f);
                    barProgress = ratio;
                    barColor = (percent >= 80) ? BossBar.Color.GREEN : BossBar.Color.BLUE;
                    title = title.append(Component.text(" §8| §b⚙ 加工中: §e" + percent + "%"));
                } else {
                    title = title.append(Component.text(" §8| §7💤 待命中"));
                }
            }
        }

        // 2. 讀取黏液科技機器／電容儲電量
        if (sfItem instanceof EnergyNetComponent energyComp) {
            int capacity = energyComp.getCapacity();
            if (capacity > 0) {
                int charge = Math.max(0, energyComp.getCharge(block.getLocation()));
                float energyRatio = Math.max(0.0f, Math.min(1.0f, (float) charge / (float) capacity));
                title = title.append(Component.text(
                        " §8| §e⚡ " + formatEnergy(charge) + " §7/ §e" + formatEnergy(capacity) + " J"
                ));
                if (!isProcessing) {
                    barProgress = energyRatio;
                    if (energyRatio > 0.5f) {
                        barColor = BossBar.Color.GREEN;
                    } else if (energyRatio > 0.15f) {
                        barColor = BossBar.Color.YELLOW;
                    } else {
                        barColor = BossBar.Color.RED;
                    }
                }
            }
        } else if (!isProcessing && !(sfItem instanceof MachineProcessHolder<?>)) {
            title = title.append(Component.text(" §8[Slimefun]", NamedTextColor.LIGHT_PURPLE));
        }

        return new HudSnapshot(title, barProgress, barColor);
    }

    /**
     * 優先建構 SFU 自家核心機器專屬進階 HUD（不受 {@code EnergyNetComponent} 或 {@code yield-to-slimehud} 吞吃）。
     */
    private HudSnapshot tryBuildSfuModuleSnapshot(Block block, SlimefunItem sfItem) {
        String id = sfItem.getId();
        Component title = LegacyComponentSerializer.legacySection().deserialize(sfItem.getItemName());

        // 1. 通量無線電力（控制器／插頭／接收點）
        if ((com.kubryan.sfutilitybridge.flux.FluxModels.CONTROLLER_ID.equals(id)
                || com.kubryan.sfutilitybridge.flux.FluxModels.PLUG_ID.equals(id)
                || com.kubryan.sfutilitybridge.flux.FluxModels.POINT_ID.equals(id))
                && plugin.getFluxEnergyManager() != null) {
            var flux = plugin.getFluxEnergyManager();
            var node = flux.getNodeAt(block.getLocation());
            if (node != null) {
                var net = (node.getNetworkId() != null) ? flux.getNetwork(node.getNetworkId()) : null;
                var state = (net != null) ? flux.evaluateRuntimeState(net) : null;
                title = title.append(BaseMenu.colorizeItemText(
                        formatFluxHudSuffix(node, net, state, flux.getNetworkBufferCapacity())
                ));
                float barProgress = 1.0f;
                if (net != null && flux.getNetworkBufferCapacity() > 0L) {
                    barProgress = (float) Math.max(0.0, Math.min(1.0,
                            (double) net.getBufferEnergy() / flux.getNetworkBufferCapacity()));
                }
                BossBar.Color barColor;
                if (node.isLoopWarning() || net == null || state == null || !state.isOperational()) {
                    barColor = BossBar.Color.RED;
                } else if (!node.isEnabled()) {
                    barColor = BossBar.Color.WHITE;
                } else {
                    barColor = switch (node.getNodeType()) {
                        case CONTROLLER -> BossBar.Color.PURPLE;
                        case PLUG -> BossBar.Color.GREEN;
                        case POINT -> BossBar.Color.BLUE;
                    };
                }
                return new HudSnapshot(title, barProgress, barColor);
            }
        }

        // 2. 鑄魂銘刻台核心
        if (com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.FORGE_CORE_ID.equals(id)
                && plugin.getSoulInscriptionManager() != null) {
            var sim = plugin.getSoulInscriptionManager();
            var session = sim.getSession(com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.makeBlockKey(block.getLocation()));
            int charge = (session != null) ? sim.getCoreStoredEnergy(session) : 0;
            int cap = sim.getCoreCapacity();
            float barProgress;
            BossBar.Color barColor;
            if (session != null && session.getOutputItem() != null) {
                title = title.append(BaseMenu.colorizeItemText(" &8| &a✔ 鑄魂完成，點擊領取"));
                barProgress = 1.0f;
                barColor = BossBar.Color.GREEN;
            } else if (session != null && session.isRunning()) {
                int pct = (int) Math.round(session.progressRatio() * 100.0);
                title = title.append(BaseMenu.colorizeItemText(
                        session.isPausedNoPower()
                                ? (" &8| &c⚡ 電力不足暫停 &f" + pct + "%")
                                : (" &8| &3✦ 鑄魂中 &b" + pct + "% &8| &b" + formatEnergy(charge) + " J")
                ));
                barProgress = (float) session.progressRatio();
                barColor = session.isPausedNoPower() ? BossBar.Color.RED : BossBar.Color.BLUE;
            } else {
                boolean intact = sim.isStructureComplete(block);
                title = title.append(BaseMenu.colorizeItemText(
                        intact ? (" &8| &a結構就緒 &8| &b" + formatEnergy(charge) + "&8/&f" + formatEnergy(cap) + " J")
                               : " &8| &e祭壇結構未完成（3×3×2）"
                ));
                barProgress = cap > 0 ? Math.min(1.0f, (float) charge / cap) : 0.0f;
                barColor = intact ? BossBar.Color.BLUE : BossBar.Color.YELLOW;
            }
            return new HudSnapshot(title, barProgress, barColor);
        }

        // 3. 區塊加載器
        if ((com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager.BASIC_LOADER_ID.equals(id)
                || com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager.ADVANCED_LOADER_ID.equals(id))
                && plugin.getChunkLoaderManager() != null) {
            var clm = plugin.getChunkLoaderManager();
            var rec = clm.getLoaderAt(block);
            if (rec != null) {
                var runtimeState = clm.getRuntimeState(rec);
                double remainReal = clm.computeTotalEffectiveRealSeconds(rec);
                int side = rec.getRadius() * 2 + 1;
                String rangeShort = side + "×" + side;
                title = title.append(BaseMenu.colorizeItemText(
                        formatChunkLoaderHudSuffix(runtimeState, rangeShort, remainReal)
                ));
                double burn = Math.max(0.1, clm.getBurnMultiplier(rec.getRadius()));
                double maxReal = Math.max(1.0, clm.getMaxFuelSeconds() / burn);
                float barProgress = (float) Math.max(0.0, Math.min(1.0, remainReal / maxReal));
                BossBar.Color barColor = switch (runtimeState) {
                    case ACTIVE -> (remainReal <= 1800.0 ? BossBar.Color.YELLOW : BossBar.Color.GREEN);
                    case OUT_OF_FUEL -> BossBar.Color.RED;
                    case OWNER_OFFLINE -> BossBar.Color.YELLOW;
                    case PAUSED -> BossBar.Color.WHITE;
                };
                return new HudSnapshot(title, barProgress, barColor);
            }
        }

        // 4. 巨型雙齒輪粉碎磨坊
        if (plugin.getCrushingMillManager() != null) {
            var mill = plugin.getCrushingMillManager().getMillAt(block);
            if (mill != null) {
                String queuePart = mill.pendingCobbleQueue() > 0
                        ? (" &8| &6佇列: &f" + SlimefunHudBridgeHelper.formatCompactCount(mill.pendingCobbleQueue()))
                        : "";
                String energyPart = "";
                float barProgress = 1.0f;
                if (sfItem instanceof EnergyNetComponent energyComp && energyComp.getCapacity() > 0) {
                    int charge = Math.max(0, energyComp.getCharge(block.getLocation()));
                    int cap = energyComp.getCapacity();
                    energyPart = " &8| &e⚡ " + formatEnergy(charge) + "&7/&e" + formatEnergy(cap) + " J";
                    barProgress = Math.max(0.0f, Math.min(1.0f, (float) charge / cap));
                }
                title = title.append(BaseMenu.colorizeItemText(
                        " &8| " + mill.status().badge()
                                + " &8| &b" + mill.mode().displayName()
                                + queuePart
                                + energyPart
                ));
                BossBar.Color barColor = switch (mill.status()) {
                    case CRUSHING -> BossBar.Color.GREEN;
                    case IDLE -> BossBar.Color.BLUE;
                    case OUTPUT_FULL -> BossBar.Color.YELLOW;
                    case NO_POWER, INVALID_RIG -> BossBar.Color.RED;
                    case DISABLED -> BossBar.Color.WHITE;
                };
                return new HudSnapshot(title, barProgress, barColor);
            }
        }

        // 4B. 模塊化工業機械控制器與通用倉室
        if (plugin.getModularMachineryManager() != null) {
            var mm = plugin.getModularMachineryManager();
            String mmKey = com.kubryan.sfutilitybridge.modular.ModularModels.blockKey(
                    block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
            var ctrl = mm.getMachine(mmKey);
            if (ctrl != null) {
                String jobPart = ctrl.hasActiveJob()
                        ? (" &8| &f" + ctrl.activeRecipeName() + " &a" + ctrl.progressSeconds() + "/" + ctrl.targetSeconds() + "s")
                        : "";
                String boostPart = (ctrl.machineType() == com.kubryan.sfutilitybridge.modular.ModularModels.MachineType.BLAST_FURNACE
                        && ctrl.isActiveLavaBoosted()) ? " &8| &6🔥1.5×助燃" : "";
                title = title.append(BaseMenu.colorizeItemText(
                        " &8| " + ctrl.status().badge()
                                + " &8| &d" + ctrl.cachedParallelMultiplier() + "×"
                                + boostPart
                                + " &8| &e⚡ " + formatEnergy(ctrl.cachedEnergyStored()) + "&7/&e" + formatEnergy(ctrl.cachedEnergyCapacity()) + " J"
                                + jobPart
                ));
                float bar = ctrl.hasActiveJob() && ctrl.targetSeconds() > 0
                        ? Math.clamp((float) ctrl.progressSeconds() / ctrl.targetSeconds(), 0.0f, 1.0f)
                        : (ctrl.cachedEnergyCapacity() > 0
                        ? Math.clamp((float) ctrl.cachedEnergyStored() / ctrl.cachedEnergyCapacity(), 0.0f, 1.0f) : 1.0f);
                BossBar.Color color = switch (ctrl.status()) {
                    case RUNNING -> BossBar.Color.GREEN;
                    case IDLE, NO_RECIPE -> BossBar.Color.BLUE;
                    case OUTPUT_FULL, MISSING_FLUID -> BossBar.Color.YELLOW;
                    case NO_POWER, INVALID_STRUCTURE, HATCH_CONFLICT -> BossBar.Color.RED;
                    case DISABLED -> BossBar.Color.WHITE;
                };
                return new HudSnapshot(title, bar, color);
            }
            var hatch = mm.getHatch(mmKey);
            if (hatch != null) {
                String detail;
                float bar = 1.0f;
                if (hatch.kind() == com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind.ENERGY_HATCH) {
                    int charge = mm.getEnergyHatchCharge(hatch);
                    int cap = hatch.tier().energyCapacity();
                    detail = " &8| &e⚡ " + formatEnergy(charge) + "&7/&e" + formatEnergy(cap) + " J";
                    bar = cap > 0 ? Math.clamp((float) charge / cap, 0.0f, 1.0f) : 0.0f;
                } else if (hatch.kind() == com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind.FLUID_HATCH) {
                    int amt = hatch.fluidAmountMb();
                    int cap = Math.max(1, hatch.fluidCapacityMb());
                    detail = " &8| &9💧 " + hatch.fluidType().displayName() + " &f" + amt + "&7/" + cap + " mB";
                    bar = Math.clamp((float) amt / cap, 0.0f, 1.0f);
                } else if (hatch.kind() == com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind.PARALLEL_HATCH) {
                    detail = " &8| &d並行 " + hatch.tier().parallelMultiplier() + "× &8(×" + hatch.tier().parallelEnergyFactor() + "電)";
                } else {
                    int used = 0;
                    for (ItemStack s : hatch.itemSlots()) {
                        if (s != null && !s.getType().isAir()) used++;
                    }
                    detail = " &8| &7槽位 &f" + used + "&7/" + hatch.itemSlots().length;
                    bar = hatch.itemSlots().length > 0 ? (float) used / hatch.itemSlots().length : 0.0f;
                }
                String bindBadge = hatch.boundControllerKey() != null ? " &8| &a已綁定" : " &8| &7未綁定";
                title = title.append(BaseMenu.colorizeItemText(detail + bindBadge));
                return new HudSnapshot(title, bar, hatch.boundControllerKey() != null ? BossBar.Color.GREEN : BossBar.Color.BLUE);
            }
        }

        // 5. 動能綠能工坊（大型風車／水車發電廠）
        if (plugin.getKineticEnergyManager() != null) {
            var gen = plugin.getKineticEnergyManager().getGeneratorAt(block);
            if (gen != null) {
                title = title.append(BaseMenu.colorizeItemText(
                        " &8| " + gen.status().badge()
                                + " &8| &a+" + formatEnergy(gen.currentOutputPerSec()) + " J/s"
                                + " &8| &7葉片 &f" + gen.rotorCount() + "/3"
                ));
                float barProgress = Math.max(0.0f, Math.min(1.0f, gen.rotorCount() / 3.0f));
                BossBar.Color barColor = switch (gen.status()) {
                    case RUNNING -> BossBar.Color.GREEN;
                    case NO_ROTOR -> BossBar.Color.YELLOW;
                    case PAUSED -> BossBar.Color.WHITE;
                    case INVALID_RIG, BLOCKED, NO_WATER -> BossBar.Color.RED;
                };
                return new HudSnapshot(title, barProgress, barColor);
            }
        }

        // 6. 區塊破壞器
        if (plugin.getChunkDestroyerManager() != null) {
            var dm = plugin.getChunkDestroyerManager().getMachineAt(block);
            if (dm != null) {
                double pct = Math.max(0.0, Math.min(100.0, dm.progressPercent()));
                title = title.append(BaseMenu.colorizeItemText(
                        " &8| " + dm.status().badge()
                                + " &8| &e" + String.format(Locale.ROOT, "%.1f%%", pct)
                                + " &8| &7Y=&f" + dm.cursor().y()
                                + " &8| &7已挖 &f" + SlimefunHudBridgeHelper.formatCompactCount(dm.totalMined())
                ));
                float barProgress = (float) (pct / 100.0);
                BossBar.Color barColor = switch (dm.status()) {
                    case RUNNING -> BossBar.Color.GREEN;
                    case COMPLETED -> BossBar.Color.BLUE;
                    case PAUSED_OUTPUT_FULL, PAUSED_LIMIT -> BossBar.Color.YELLOW;
                    case PAUSED_LOW_POWER, PAUSED_INVALID_RIG -> BossBar.Color.RED;
                    case IDLE -> BossBar.Color.WHITE;
                };
                return new HudSnapshot(title, barProgress, barColor);
            }
        }

        // 7. 農場管理器
        if (com.kubryan.sfutilitybridge.farm.FarmManagerService.FARM_MANAGER_ID.equals(id)
                && plugin.getFarmManagerService() != null) {
            var rec = plugin.getFarmManagerService().getFarmAt(block);
            if (rec != null) {
                title = title.append(Component.text(" §8| " + (rec.isEnabled() ? "§a運作中" : "§7暫停")
                        + " §8| §e經驗: §f" + rec.getStoredExp()));
                return new HudSnapshot(title, 1.0f, rec.isEnabled() ? BossBar.Color.GREEN : BossBar.Color.WHITE);
            }
        }

        // 8. 農牧機（林業／農田／畜牧／育種）
        if (plugin.getAgroMachineService() != null) {
            var rec = plugin.getAgroMachineService().getMachineAt(block);
            if (rec != null) {
                String extra = rec.getType().hasExpTank() ? (" §8| §e經驗: §f" + rec.getStoredExp()) : "";
                title = title.append(Component.text(" §8| " + (rec.isEnabled() ? "§a運作中" : "§7暫停") + extra));
                return new HudSnapshot(title, 1.0f, rec.isEnabled() ? BossBar.Color.GREEN : BossBar.Color.WHITE);
            }
        }

        return null;
    }

    /**
     * 建構黏液擴充儲物方塊（蓬鬆木桶／無盡儲存單元／Networks 量子儲存／黏液多格箱）與電動刷怪籠（ElectricSpawners）之進階 HUD。
     */
    private HudSnapshot tryBuildSlimefunAddonSnapshot(Block block, SlimefunItem sfItem) {
        Component title = LegacyComponentSerializer.legacySection().deserialize(sfItem.getItemName());

        // 1. 黏液擴充儲物（直接複用 StorageNetworkManager 的 SlimefunAddonStorageAdapter，零重複邏輯）
        var storageMgr = plugin.getStorageNetworkManager();
        if (storageMgr != null && storageMgr.getSlimefunAddonAdapter() != null) {
            var adapter = storageMgr.getSlimefunAddonAdapter();
            if (adapter.supports(block)) {
                var endpoints = adapter.getEndpoints(block);
                if (!endpoints.isEmpty()) {
                    var ep = endpoints.get(0);
                    Map<ItemStack, Long> totals = new LinkedHashMap<>();
                    ep.collectItems(totals);
                    if (ep.kind() == com.kubryan.sfutilitybridge.storage.StorageEndpoint.EndpointKind.BULK_BARREL) {
                        long stored = 0L;
                        String itemPlain = null;
                        for (Map.Entry<ItemStack, Long> entry : totals.entrySet()) {
                            if (entry.getValue() != null && entry.getValue() > 0L) {
                                stored = entry.getValue();
                                itemPlain = PlainTextComponentSerializer.plainText()
                                        .serialize(resolveItemDisplayComponent(entry.getKey()));
                                break;
                            }
                        }
                        long cap = ep.bulkCapacity();
                        String suffix = SlimefunHudBridgeHelper.formatBulkStorageHudSuffix(
                                ep.displaySource(), itemPlain, stored, cap);
                        float ratio = (cap > 0L)
                                ? (float) Math.max(0.0, Math.min(1.0, (double) stored / (double) cap))
                                : (stored > 0L ? 1.0f : 0.0f);
                        BossBar.Color color = stored <= 0L
                                ? BossBar.Color.WHITE
                                : (ratio >= 0.9f ? BossBar.Color.RED : (ratio >= 0.65f ? BossBar.Color.YELLOW : BossBar.Color.GREEN));
                        return new HudSnapshot(title.append(BaseMenu.colorizeItemText(suffix)), ratio, color);
                    }
                    if (ep.kind() == com.kubryan.sfutilitybridge.storage.StorageEndpoint.EndpointKind.SLIMEFUN_CHEST) {
                        long totalItems = 0L;
                        for (Long cnt : totals.values()) {
                            if (cnt != null && cnt > 0L) {
                                totalItems += cnt;
                            }
                        }
                        int used = ep.usedSlots();
                        int total = Math.max(1, ep.totalSlots());
                        String suffix = SlimefunHudBridgeHelper.formatMultiChestHudSuffix(
                                ep.displaySource(), used, total, totalItems);
                        float ratio = Math.max(0.0f, Math.min(1.0f, (float) used / (float) total));
                        BossBar.Color color = ratio >= 0.9f ? BossBar.Color.RED : (ratio >= 0.65f ? BossBar.Color.YELLOW : BossBar.Color.BLUE);
                        return new HudSnapshot(title.append(BaseMenu.colorizeItemText(suffix)), ratio, color);
                    }
                }
            }
        }

        // 2. ElectricSpawners（電動刷怪籠）
        if (SlimefunHudBridgeHelper.isElectricSpawnerItem(sfItem.getId(), sfItem.getClass().getName())) {
            String mobLabel = SlimefunHudBridgeHelper.extractElectricSpawnerMobLabel(sfItem.getId());
            StringBuilder suffix = new StringBuilder();
            if (mobLabel != null && !mobLabel.isBlank()) {
                suffix.append(" &8| &d刷怪: &f").append(mobLabel);
            }
            float barProgress = 1.0f;
            BossBar.Color barColor = BossBar.Color.PURPLE;
            if (sfItem instanceof EnergyNetComponent energyComp && energyComp.getCapacity() > 0) {
                int charge = Math.max(0, energyComp.getCharge(block.getLocation()));
                int cap = energyComp.getCapacity();
                barProgress = Math.max(0.0f, Math.min(1.0f, (float) charge / cap));
                suffix.append(" &8| &e⚡ ").append(formatEnergy(charge)).append("&7/&e").append(formatEnergy(cap)).append(" J");
                barColor = barProgress > 0.5f ? BossBar.Color.GREEN : (barProgress > 0.15f ? BossBar.Color.YELLOW : BossBar.Color.RED);
            }
            return new HudSnapshot(title.append(BaseMenu.colorizeItemText(suffix.toString())), barProgress, barColor);
        }

        return null;
    }

    private HudSnapshot buildMultiBlockSnapshot(Player player, Block block, SlimefunItem sfItem) {
        Component title = SECTION_SERIALIZER.deserialize(sfItem.getItemName())
                .append(BaseMenu.colorizeItemText(" &8| &d多方塊結構"));
        float progress = 1.0f;
        BossBar.Color color = BossBar.Color.PURPLE;

        if (block.getState(false) instanceof Container container) {
            Inventory inv = container.getInventory();
            int totalSlots = inv.getSize();
            int usedSlots = 0;
            for (int i = 0; i < totalSlots; i++) {
                ItemStack item = inv.getItem(i);
                if (item != null && !item.getType().isAir()) {
                    usedSlots++;
                }
            }
            progress = totalSlots > 0 ? (float) usedSlots / totalSlots : 1.0f;
            title = title.append(BaseMenu.colorizeItemText(" &8| &7容量: &e" + usedSlots + "&7/" + totalSlots + " 格"));
        }

        if (plugin.getConfig().getBoolean("hud.show-mining-progress", true)) {
            Float miningProgress = resolveMiningProgress(player, block);
            if (miningProgress != null) {
                progress = miningProgress;
                int percent = Math.min(100, Math.round(miningProgress * 100f));
                title = title.append(BaseMenu.colorizeItemText(" &8| &6⛏ 挖掘: &f" + percent + "%"));
                color = miningProgress >= 0.8f ? BossBar.Color.GREEN : BossBar.Color.YELLOW;
            }
        }

        return new HudSnapshot(title, progress, color);
    }

    private SlimefunItem resolveMultiBlock(Block hitBlock) {
        if (hitBlock == null || !Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return null;
        }
        ensureMultiBlockIndex();
        List<MultiBlock> candidates = multiBlocksByMaterial.get(hitBlock.getType());
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }

        SlimefunItem bestItem = null;
        int bestScore = -1;

        for (MultiBlock mb : candidates) {
            SlimefunItem sfItem = mb.getSlimefunItem();
            if (sfItem == null || sfItem.isDisabledIn(hitBlock.getWorld())) {
                continue;
            }
            Material[] structure = mb.getStructure();
            if (structure == null || structure.length != 9) {
                continue;
            }
            int nonNullCount = 0;
            for (Material m : structure) {
                if (m != null) {
                    nonNullCount++;
                }
            }
            int triggerIndex = resolveTriggerIndex(mb.getTriggerBlock());
            int matchedSlot = matchMultiBlockAt(hitBlock, structure, mb.isSymmetric());
            if (matchedSlot >= 0) {
                int score = nonNullCount * 10 + (matchedSlot == triggerIndex ? 1 : 0);
                if (score > bestScore) {
                    bestScore = score;
                    bestItem = sfItem;
                }
            }
        }
        return bestItem;
    }

    private void ensureMultiBlockIndex() {
        List<MultiBlock> all = Slimefun.getRegistry().getMultiBlocks();
        if (all == null) {
            return;
        }
        if (all.size() == cachedMultiBlockCount) {
            return;
        }
        Map<Material, List<MultiBlock>> index = new EnumMap<>(Material.class);
        Set<Tag<Material>> supportedTags = MultiBlock.getSupportedTags();

        for (MultiBlock mb : all) {
            if (mb == null || mb.getStructure() == null || mb.getStructure().length != 9) {
                continue;
            }
            Set<Material> matchedMaterials = EnumSet.noneOf(Material.class);
            for (Material expected : mb.getStructure()) {
                if (expected == null) {
                    continue;
                }
                matchedMaterials.add(expected);
                for (Tag<Material> tag : supportedTags) {
                    if (tag.isTagged(expected)) {
                        matchedMaterials.addAll(tag.getValues());
                    }
                }
            }
            for (Material mat : matchedMaterials) {
                index.computeIfAbsent(mat, ignored -> new ArrayList<>()).add(mb);
            }
        }
        this.multiBlocksByMaterial = index;
        this.cachedMultiBlockCount = all.size();
    }

    private static int resolveTriggerIndex(BlockFace triggerFace) {
        if (triggerFace == BlockFace.UP) {
            return 1;
        }
        if (triggerFace == BlockFace.DOWN) {
            return 7;
        }
        return 4;
    }

    private static int matchMultiBlockAt(Block hitBlock, Material[] structure, boolean symmetric) {
        Material hitType = hitBlock.getType();
        int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        for (int k = 0; k < 9; k++) {
            Material expectedAtHit = structure[k];
            if (expectedAtHit == null || !matchesMultiBlockMaterial(expectedAtHit, hitType)) {
                continue;
            }
            int dyHit = 1 - (k / 3);
            int dhHit = (k % 3) - 1;

            int dirLimit = (symmetric && dhHit == 0) ? 2 : 4;
            int[][] activeDirs = (dirLimit == 2) ? new int[][]{{1, 0}, {0, 1}} : directions;

            for (int[] dir : activeDirs) {
                int dx = dir[0];
                int dz = dir[1];
                Block center = hitBlock.getRelative(-dhHit * dx, -dyHit, -dhHit * dz);
                if (matchesFullStructure(center, structure, dx, dz)) {
                    return k;
                }
            }
        }
        return -1;
    }

    private static boolean matchesFullStructure(Block center, Material[] structure, int dx, int dz) {
        for (int i = 0; i < 9; i++) {
            Material expected = structure[i];
            if (expected == null) {
                continue;
            }
            int dy = 1 - (i / 3);
            int dh = (i % 3) - 1;
            Block actual = center.getRelative(dh * dx, dy, dh * dz);
            if (!matchesMultiBlockMaterial(expected, actual.getType())) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesMultiBlockMaterial(Material expected, Material actual) {
        if (expected == actual) {
            return true;
        }
        for (Tag<Material> tag : MultiBlock.getSupportedTags()) {
            if (tag.isTagged(expected) && tag.isTagged(actual)) {
                return true;
            }
        }
        return false;
    }

    private SlimefunItem resolveSlimefunItem(Location location) {
        if (location == null) {
            return null;
        }
        initSlimefunReflection();
        try {
            if (cacheGetSfItemMethod != null) {
                Object result = cacheGetSfItemMethod.invoke(null, location);
                if (result instanceof SlimefunItem sfItem) {
                    return sfItem;
                }
            }
            if (cacheGetBlockMethod != null && blockDataGetSfIdMethod != null) {
                Object blockData = cacheGetBlockMethod.invoke(null, location);
                if (blockData != null) {
                    Object rawId = blockDataGetSfIdMethod.invoke(blockData);
                    if (rawId instanceof String sfId && !sfId.isBlank()) {
                        SlimefunItem sfItem = SlimefunItem.getById(sfId);
                        if (sfItem != null) {
                            return sfItem;
                        }
                    }
                }
            }
            if (blockStorageCheckMethod != null) {
                Object result = blockStorageCheckMethod.invoke(null, location);
                if (result instanceof SlimefunItem sfItem) {
                    return sfItem;
                }
            }
            if (blockStorageCheckIdMethod != null) {
                Object rawId = blockStorageCheckIdMethod.invoke(null, location);
                if (rawId instanceof String sfId && !sfId.isBlank()) {
                    SlimefunItem sfItem = SlimefunItem.getById(sfId);
                    if (sfItem != null) {
                        return sfItem;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private String formatEnergy(int energy) {
        if (energy >= 1_000_000) {
            return String.format("%.2fM", energy / 1_000_000.0);
        }
        if (energy >= 10_000) {
            return String.format("%.1fK", energy / 1_000.0);
        }
        return String.format("%,d", energy);
    }

    private Component resolveItemDisplayComponent(ItemStack stack) {
        try {
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            if (sf != null) {
                return SECTION_SERIALIZER.deserialize(sf.getItemName());
            }
        } catch (Throwable ignored) {
        }
        if (stack.hasItemMeta() && stack.getItemMeta() != null && stack.getItemMeta().hasDisplayName()
                && stack.getItemMeta().displayName() != null) {
            return stack.getItemMeta().displayName();
        }
        return Component.translatable(stack.translationKey()).color(NamedTextColor.AQUA);
    }

    // ==================== SFU 模組深度串接純邏輯格式化（供離線測試驗證） ====================

    public static String formatHopperFilterHudSuffix(
            com.kubryan.sfutilitybridge.logistics.HopperFilterData.FilterMode mode,
            com.kubryan.sfutilitybridge.logistics.HopperFilterData.MatchMode matchMode,
            int sampleCount,
            int unlockedSlots,
            boolean blockPush
    ) {
        String modeTag = (mode == com.kubryan.sfutilitybridge.logistics.HopperFilterData.FilterMode.BLACKLIST)
                ? "&c黑名單"
                : "&a白名單";
        String matchTag = switch (matchMode) {
            case MATERIAL_ONLY -> "&7·&d模糊";
            case SLIMEFUN_ID -> "&7·&aSF-ID";
            default -> "";
        };
        String pushTag = blockPush ? "" : " &8(放推入)";
        return " &8| &b過濾: " + modeTag + matchTag + " &f" + sampleCount + "&7/" + unlockedSlots + pushTag;
    }

    public static String formatHopperCounterHudSuffix(boolean active, long totalCount, double ratePerHour) {
        String stateIcon = active ? "&a▶" : "&e⏸";
        String totalStr = String.format(Locale.ROOT, "%,d", Math.max(0L, totalCount));
        long rateRounded = Math.max(0L, Math.round(ratePerHour));
        String rateStr = String.format(Locale.ROOT, "%,d", rateRounded);
        return " &8| &6計數: " + stateIcon + " &f" + totalStr + " &7(" + rateStr + "/hr)";
    }

    public static String formatChunkLoaderHudSuffix(
            com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager.RuntimeState state,
            String rangeShort,
            double remainRealSeconds
    ) {
        String stateText = switch (state) {
            case ACTIVE -> "&a運作中";
            case PAUSED -> "&7暫停";
            case OWNER_OFFLINE -> "&e離線休眠";
            case OUT_OF_FUEL -> "&c無燃料";
        };
        String remainStr = (remainRealSeconds <= 0.0)
                ? "&c0秒"
                : "&f" + com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager.formatDuration(remainRealSeconds);
        return " &8| " + stateText + " &8| &b" + rangeShort + " &8| &7餘 " + remainStr;
    }

    /**
     * 純邏輯格式化通量無線電力方塊之 Jade HUD 狀態後綴（便於離線測試）。
     */
    public static String formatFluxHudSuffix(
            com.kubryan.sfutilitybridge.flux.FluxModels.FluxNode node,
            com.kubryan.sfutilitybridge.flux.FluxModels.FluxNetwork net,
            com.kubryan.sfutilitybridge.flux.FluxModels.NetworkRuntimeState state,
            long bufferCapacity
    ) {
        if (node == null) {
            return "";
        }
        if (net == null) {
            return " &8| &c尚未綁定網路";
        }
        if (node.isLoopWarning()) {
            return " &8| &7網:" + net.getColoredName() + " &8| &c⚠ 同網迴路暫停";
        }
        String netTag = " &8| &7網:" + net.getColoredName();
        if (node.getNodeType() == com.kubryan.sfutilitybridge.flux.FluxModels.FluxNodeType.CONTROLLER) {
            String stateStr = (state != null) ? state.badge() : "&c未知";
            return netTag
                    + " &8| " + stateStr
                    + " &8| &b" + com.kubryan.sfutilitybridge.flux.FluxModels.formatEnergy(net.getBufferEnergy())
                    + "&8/&f" + com.kubryan.sfutilitybridge.flux.FluxModels.formatEnergy(bufferCapacity)
                    + " &8| &a+" + com.kubryan.sfutilitybridge.flux.FluxModels.formatRate(net.getInputJPerSec())
                    + " &c-" + com.kubryan.sfutilitybridge.flux.FluxModels.formatRate(net.getOutputJPerSec());
        }
        if (state != null && !state.isOperational()) {
            return netTag + " &8| " + state.badge();
        }
        if (!node.isEnabled()) {
            return netTag + " &8| &7節點已停用";
        }
        if (node.getNodeType() == com.kubryan.sfutilitybridge.flux.FluxModels.FluxNodeType.PLUG) {
            String pullTag = node.isDirectChargeMode() ? " &8(&b直抽&8)" : "";
            return netTag
                    + " &8| &a輸入 +" + com.kubryan.sfutilitybridge.flux.FluxModels.formatRate(node.getTransferJPerSec())
                    + pullTag
                    + " &8| &7優先 &e" + node.getPriority();
        }
        String modeTag = node.isDirectChargeMode() ? " &8(&b直充&8)" : "";
        return netTag
                + " &8| &b輸出 -" + com.kubryan.sfutilitybridge.flux.FluxModels.formatRate(node.getTransferJPerSec())
                + modeTag
                + " &8| &7優先 &e" + node.getPriority();
    }

    private String resolveHarvestSuffix(ItemStack tool, Block block) {
        Material type = block.getType();
        if (type.getHardness() < 0.0f) {
            return " &8| &c✖ 無法破壞";
        }

        String preferredToolName = resolvePreferredToolLabel(type);
        boolean canDrop = !block.getDrops(tool).isEmpty();
        boolean isPreferred = block.isPreferredTool(tool);

        if (canDrop) {
            if (preferredToolName != null && !isPreferred) {
                return " &8| &a✔ 可採集 &7(建議: &e" + preferredToolName + "&7)";
            }
            return " &8| &a✔ 可採集";
        } else {
            if (preferredToolName != null) {
                return " &8| &c✘ 無法採集 &7(需要: &e" + preferredToolName + "&7)";
            }
            return " &8| &c✘ 無法採集";
        }
    }

    private String resolvePreferredToolLabel(Material type) {
        if (Tag.MINEABLE_PICKAXE.isTagged(type)) {
            return "鎬";
        }
        if (Tag.MINEABLE_AXE.isTagged(type)) {
            return "斧";
        }
        if (Tag.MINEABLE_SHOVEL.isTagged(type)) {
            return "鏟";
        }
        if (Tag.MINEABLE_HOE.isTagged(type)) {
            return "鋤";
        }
        if (Tag.LEAVES.isTagged(type) || Tag.WOOL.isTagged(type) || type == Material.COBWEB) {
            return "剪刀";
        }
        return null;
    }

    private boolean isGrowableCrop(Material type) {
        return switch (type) {
            case WHEAT, CARROTS, POTATOES, BEETROOTS, NETHER_WART,
                 COCOA, SWEET_BERRY_BUSH, TORCHFLOWER_CROP, PITCHER_CROP,
                 MELON_STEM, PUMPKIN_STEM -> true;
            default -> Tag.SAPLINGS.isTagged(type);
        };
    }

    private boolean isSlimefunBlock(Location location) {
        if (location == null) {
            return false;
        }
        if (resolveSlimefunItem(location) != null) {
            return true;
        }
        initSlimefunReflection();
        try {
            if (cacheHasBlockMethod != null) {
                Object result = cacheHasBlockMethod.invoke(null, location);
                if (Boolean.TRUE.equals(result)) {
                    return true;
                }
            }
            if (blockStorageHasInfoMethod != null) {
                Object result = blockStorageHasInfoMethod.invoke(null, location);
                if (Boolean.TRUE.equals(result)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void initSlimefunReflection() {
        if (sfReflectionInitialized) {
            return;
        }
        sfReflectionInitialized = true;
        try {
            Class<?> cacheUtils = Class.forName("com.xzavier0722.mc.plugin.slimefun4.storage.util.StorageCacheUtils");
            cacheHasBlockMethod = cacheUtils.getMethod("hasBlock", Location.class);
            try {
                cacheGetSfItemMethod = cacheUtils.getMethod("getSfItem", Location.class);
            } catch (Throwable ignored) {
            }
            try {
                cacheGetBlockMethod = cacheUtils.getMethod("getBlock", Location.class);
                blockDataGetSfIdMethod = cacheGetBlockMethod.getReturnType().getMethod("getSfId");
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> blockStorage = Class.forName("me.mrCookieSlime.Slimefun.api.BlockStorage");
            blockStorageHasInfoMethod = blockStorage.getMethod("hasBlockInfo", Location.class);
            try {
                blockStorageCheckMethod = blockStorage.getMethod("check", Location.class);
            } catch (Throwable ignored) {
            }
            try {
                blockStorageCheckIdMethod = blockStorage.getMethod("checkID", Location.class);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    private record MiningSession(UUID worldId, int x, int y, int z, int lastTick, float progress) {
        boolean matches(Block block) {
            return block != null
                    && block.getWorld().getUID().equals(worldId)
                    && block.getX() == x
                    && block.getY() == y
                    && block.getZ() == z;
        }
    }

    private enum InspectStatus {
        SHOW,
        YIELD_TO_SLIMEHUD,
        NONE
    }

    private record InspectOutcome(InspectStatus status, HudSnapshot snapshot) {
        private static final InspectOutcome NONE = new InspectOutcome(InspectStatus.NONE, null);
        private static final InspectOutcome YIELD = new InspectOutcome(InspectStatus.YIELD_TO_SLIMEHUD, null);

        private static InspectOutcome show(HudSnapshot snapshot) {
            return snapshot != null ? new InspectOutcome(InspectStatus.SHOW, snapshot) : NONE;
        }
    }

    private record HudSnapshot(Component title, float progress, BossBar.Color color) {
    }
}