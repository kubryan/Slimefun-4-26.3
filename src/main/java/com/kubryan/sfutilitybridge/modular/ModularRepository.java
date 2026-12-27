package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.modular.ModularModels.FluidType;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchTier;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineFacing;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineTheme;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.modular.ModularModels.ModularMachineRecord;
import com.kubryan.sfutilitybridge.modular.ModularModels.RecipeMemorySlot;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/**
 * 模塊化工業機械系統持久化層（共用 SQLite/MySQL {@code sfub_modular_machines} 與 {@code sfub_modular_hatches}，
 * 資料庫停用時降級原子寫入 {@code modular-machinery-data.yml}）。
 */
public final class ModularRepository extends AbstractRepository {

    public static final String MODULE_ID = "modular_machinery";

    private final SFUtilityBridge plugin;
    private final File fallbackFile;

    public record LoadedData(List<ModularMachineRecord> machines, List<ModularHatchRecord> hatches) {
    }

    public ModularRepository(SFUtilityBridge plugin, DatabaseManager db) {
        super(db, MODULE_ID);
        this.plugin = plugin;
        this.fallbackFile = new File(plugin.getDataFolder(), "modular-machinery-data.yml");
    }

    @Override
    protected List<DatabaseMigration> defineMigrations() {
        return List.of(
                new DatabaseMigration() {
                    @Override
                    public String moduleId() { return MODULE_ID; }

                    @Override
                    public int version() { return 1; }

                    @Override
                    public String description() { return "Create modular machines and hatches tables"; }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + context.table("modular_machines") + " ("
                                        + "block_key VARCHAR(128) PRIMARY KEY, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "x INT NOT NULL, "
                                        + "y INT NOT NULL, "
                                        + "z INT NOT NULL, "
                                        + "machine_type VARCHAR(32) NOT NULL, "
                                        + "facing VARCHAR(16) NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "owner_name VARCHAR(32) NOT NULL, "
                                        + "theme VARCHAR(24) NOT NULL, "
                                        + "enabled INT NOT NULL, "
                                        + "sound_enabled INT NOT NULL, "
                                        + "total_crafted BIGINT NOT NULL DEFAULT 0, "
                                        + "recipe_slots_raw TEXT, "
                                        + "active_recipe_id VARCHAR(128), "
                                        + "active_recipe_name VARCHAR(128), "
                                        + "active_parallel INT NOT NULL DEFAULT 0, "
                                        + "progress_seconds INT NOT NULL DEFAULT 0, "
                                        + "target_seconds INT NOT NULL DEFAULT 0, "
                                        + "active_color_rgb INT NOT NULL DEFAULT 4159204, "
                                        + "pending_outputs_b64 TEXT"
                                        + ")"
                        );
                        context.execute(
                                "CREATE TABLE IF NOT EXISTS " + context.table("modular_hatches") + " ("
                                        + "block_key VARCHAR(128) PRIMARY KEY, "
                                        + "world_name VARCHAR(64) NOT NULL, "
                                        + "x INT NOT NULL, "
                                        + "y INT NOT NULL, "
                                        + "z INT NOT NULL, "
                                        + "hatch_kind VARCHAR(24) NOT NULL, "
                                        + "hatch_tier VARCHAR(16) NOT NULL, "
                                        + "owner_uuid VARCHAR(36) NOT NULL, "
                                        + "owner_name VARCHAR(32) NOT NULL, "
                                        + "fluid_type VARCHAR(24) NOT NULL, "
                                        + "fluid_amount INT NOT NULL DEFAULT 0, "
                                        + "auto_transfer INT NOT NULL DEFAULT 1, "
                                        + "items_b64 TEXT"
                                        + ")"
                        );
                    }
                },
                new DatabaseMigration() {
                    @Override
                    public String moduleId() { return MODULE_ID; }

                    @Override
                    public int version() { return 2; }

                    @Override
                    public String description() { return "Add module_items_b64 and extra_flags columns for phase 2 modular machines"; }

                    @Override
                    public void migrate(MigrationContext context) throws SQLException {
                        addColumnIfMissing(context, "modular_machines", "module_items_b64", "TEXT");
                        addColumnIfMissing(context, "modular_machines", "extra_flags", "VARCHAR(128)");
                    }
                }
        );
    }

    private static void addColumnIfMissing(
            DatabaseMigration.MigrationContext context,
            String tableBase,
            String columnName,
            String columnDef
    ) throws SQLException {
        try {
            context.execute("ALTER TABLE " + context.table(tableBase) + " ADD COLUMN " + columnName + " " + columnDef);
        } catch (SQLException ex) {
            String msg = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase();
            if (!msg.contains("duplicate") && !msg.contains("already exists")) {
                throw ex;
            }
        }
    }

    public LoadedData loadAllSync() {
        if (isDatabaseAvailable()) {
            try {
                return db.withConnection(this::readAllFromDb);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[ModularMachinery] 讀取資料庫失敗，降級讀取 YAML。", ex);
            }
        }
        return loadFromYaml();
    }

    public void saveAllAsync(Collection<ModularMachineRecord> machines, Collection<ModularHatchRecord> hatches) {
        List<MachineRow> mRows = snapshotMachines(machines);
        List<HatchRow> hRows = snapshotHatches(hatches);
        if (isDatabaseAvailable() && db.isAsyncAvailable()) {
            db.serializedTransactionVoidAsync(MODULE_ID, conn -> replaceAllInDb(conn, mRows, hRows));
            return;
        }
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    replaceAllInDb(conn, mRows, hRows);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[ModularMachinery] 寫入資料庫失敗，降級寫入 YAML。", ex);
            }
        }
        saveToYaml(mRows, hRows);
    }

    public void saveAllSync(Collection<ModularMachineRecord> machines, Collection<ModularHatchRecord> hatches) {
        List<MachineRow> mRows = snapshotMachines(machines);
        List<HatchRow> hRows = snapshotHatches(hatches);
        if (isDatabaseAvailable()) {
            try {
                db.inTransaction(conn -> {
                    replaceAllInDb(conn, mRows, hRows);
                    return null;
                });
                return;
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[ModularMachinery] 同步寫入資料庫失敗，降級寫入 YAML。", ex);
            }
        }
        saveToYaml(mRows, hRows);
    }

    private LoadedData readAllFromDb(Connection conn) throws SQLException {
        List<ModularMachineRecord> machines = new ArrayList<>();
        String mSql = "SELECT block_key, world_name, x, y, z, machine_type, facing, owner_uuid, owner_name, "
                + "theme, enabled, sound_enabled, total_crafted, recipe_slots_raw, "
                + "active_recipe_id, active_recipe_name, active_parallel, progress_seconds, target_seconds, "
                + "active_color_rgb, pending_outputs_b64, module_items_b64, extra_flags FROM " + table("modular_machines");
        try (PreparedStatement ps = conn.prepareStatement(mSql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                MachineType type = MachineType.fromName(rs.getString("machine_type"));
                if (type == null) continue;
                UUID owner = parseUuid(rs.getString("owner_uuid"));
                ModularMachineRecord rec = new ModularMachineRecord(
                        rs.getString("world_name"),
                        rs.getInt("x"),
                        rs.getInt("y"),
                        rs.getInt("z"),
                        type,
                        MachineFacing.fromName(rs.getString("facing")),
                        owner,
                        rs.getString("owner_name")
                );
                rec.setTheme(MachineTheme.fromName(rs.getString("theme")));
                rec.setEnabled(rs.getInt("enabled") != 0);
                rec.setSoundEnabled(rs.getInt("sound_enabled") != 0);
                rec.setTotalCrafted(rs.getLong("total_crafted"));
                decodeRecipeSlots(rs.getString("recipe_slots_raw"), rec.recipeSlots());
                rec.restoreJobState(
                        rs.getString("active_recipe_id"),
                        rs.getString("active_recipe_name"),
                        rs.getInt("active_parallel"),
                        rs.getInt("progress_seconds"),
                        rs.getInt("target_seconds"),
                        rs.getInt("active_color_rgb")
                );
                decodeItemList(rs.getString("pending_outputs_b64"), rec.pendingOutputs());
                decodeArray(rs.getString("module_items_b64"), rec.moduleItems());
                rec.decodeExtraFlags(rs.getString("extra_flags"));
                rec.clearDirty();
                machines.add(rec);
            }
        }

        List<ModularHatchRecord> hatches = new ArrayList<>();
        String hSql = "SELECT block_key, world_name, x, y, z, hatch_kind, hatch_tier, owner_uuid, owner_name, "
                + "fluid_type, fluid_amount, auto_transfer, items_b64 FROM " + table("modular_hatches");
        try (PreparedStatement ps = conn.prepareStatement(hSql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                HatchKind kind = HatchKind.fromName(rs.getString("hatch_kind"));
                if (kind == null) continue;
                HatchTier tier = HatchTier.fromName(rs.getString("hatch_tier"));
                UUID owner = parseUuid(rs.getString("owner_uuid"));
                ModularHatchRecord h = new ModularHatchRecord(
                        rs.getString("world_name"),
                        rs.getInt("x"),
                        rs.getInt("y"),
                        rs.getInt("z"),
                        kind,
                        tier,
                        owner,
                        rs.getString("owner_name")
                );
                h.restoreFluid(FluidType.fromName(rs.getString("fluid_type")), rs.getInt("fluid_amount"));
                h.setAutoTransfer(rs.getInt("auto_transfer") != 0);
                decodeArray(rs.getString("items_b64"), h.itemSlots());
                h.clearDirty();
                hatches.add(h);
            }
        }

        return new LoadedData(machines, hatches);
    }

    private void replaceAllInDb(Connection conn, List<MachineRow> machines, List<HatchRow> hatches) throws SQLException {
        try (PreparedStatement delM = conn.prepareStatement("DELETE FROM " + table("modular_machines"))) {
            delM.executeUpdate();
        }
        if (!machines.isEmpty()) {
            String insM = "INSERT INTO " + table("modular_machines")
                    + " (block_key, world_name, x, y, z, machine_type, facing, owner_uuid, owner_name, "
                    + "theme, enabled, sound_enabled, total_crafted, recipe_slots_raw, "
                    + "active_recipe_id, active_recipe_name, active_parallel, progress_seconds, target_seconds, "
                    + "active_color_rgb, pending_outputs_b64, module_items_b64, extra_flags) "
                    + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
            try (PreparedStatement ps = conn.prepareStatement(insM)) {
                for (MachineRow r : machines) {
                    ps.setString(1, r.blockKey);
                    ps.setString(2, r.worldName);
                    ps.setInt(3, r.x);
                    ps.setInt(4, r.y);
                    ps.setInt(5, r.z);
                    ps.setString(6, r.machineType);
                    ps.setString(7, r.facing);
                    ps.setString(8, r.ownerUuid);
                    ps.setString(9, r.ownerName);
                    ps.setString(10, r.theme);
                    ps.setInt(11, r.enabled ? 1 : 0);
                    ps.setInt(12, r.soundEnabled ? 1 : 0);
                    ps.setLong(13, r.totalCrafted);
                    ps.setString(14, r.recipeSlotsRaw);
                    ps.setString(15, r.activeRecipeId);
                    ps.setString(16, r.activeRecipeName);
                    ps.setInt(17, r.activeParallel);
                    ps.setInt(18, r.progressSeconds);
                    ps.setInt(19, r.targetSeconds);
                    ps.setInt(20, r.activeColorRgb);
                    ps.setString(21, r.pendingOutputsB64);
                    ps.setString(22, r.moduleItemsB64);
                    ps.setString(23, r.extraFlags);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }

        try (PreparedStatement delH = conn.prepareStatement("DELETE FROM " + table("modular_hatches"))) {
            delH.executeUpdate();
        }
        if (!hatches.isEmpty()) {
            String insH = "INSERT INTO " + table("modular_hatches")
                    + " (block_key, world_name, x, y, z, hatch_kind, hatch_tier, owner_uuid, owner_name, "
                    + "fluid_type, fluid_amount, auto_transfer, items_b64) "
                    + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)";
            try (PreparedStatement ps = conn.prepareStatement(insH)) {
                for (HatchRow r : hatches) {
                    ps.setString(1, r.blockKey);
                    ps.setString(2, r.worldName);
                    ps.setInt(3, r.x);
                    ps.setInt(4, r.y);
                    ps.setInt(5, r.z);
                    ps.setString(6, r.hatchKind);
                    ps.setString(7, r.hatchTier);
                    ps.setString(8, r.ownerUuid);
                    ps.setString(9, r.ownerName);
                    ps.setString(10, r.fluidType);
                    ps.setInt(11, r.fluidAmount);
                    ps.setInt(12, r.autoTransfer ? 1 : 0);
                    ps.setString(13, r.itemsB64);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    private LoadedData loadFromYaml() {
        List<ModularMachineRecord> machines = new ArrayList<>();
        List<ModularHatchRecord> hatches = new ArrayList<>();
        if (!fallbackFile.exists()) {
            return new LoadedData(machines, hatches);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(fallbackFile);
        ConfigurationSection mSec = yaml.getConfigurationSection("machines");
        if (mSec != null) {
            for (String key : mSec.getKeys(false)) {
                ConfigurationSection c = mSec.getConfigurationSection(key);
                if (c == null) continue;
                MachineType type = MachineType.fromName(c.getString("machine-type"));
                if (type == null) continue;
                ModularMachineRecord rec = new ModularMachineRecord(
                        c.getString("world", "world"),
                        c.getInt("x"),
                        c.getInt("y"),
                        c.getInt("z"),
                        type,
                        MachineFacing.fromName(c.getString("facing")),
                        parseUuid(c.getString("owner-uuid")),
                        c.getString("owner-name", "Unknown")
                );
                rec.setTheme(MachineTheme.fromName(c.getString("theme")));
                rec.setEnabled(c.getBoolean("enabled", true));
                rec.setSoundEnabled(c.getBoolean("sound-enabled", true));
                rec.setTotalCrafted(c.getLong("total-crafted", 0L));
                decodeRecipeSlots(c.getString("recipe-slots"), rec.recipeSlots());
                rec.restoreJobState(
                        c.getString("active-recipe-id"),
                        c.getString("active-recipe-name"),
                        c.getInt("active-parallel", 0),
                        c.getInt("progress-seconds", 0),
                        c.getInt("target-seconds", 0),
                        c.getInt("active-color-rgb", 0x3F76E4)
                );
                decodeItemList(c.getString("pending-outputs"), rec.pendingOutputs());
                decodeArray(c.getString("module-items"), rec.moduleItems());
                rec.decodeExtraFlags(c.getString("extra-flags"));
                rec.clearDirty();
                machines.add(rec);
            }
        }
        ConfigurationSection hSec = yaml.getConfigurationSection("hatches");
        if (hSec != null) {
            for (String key : hSec.getKeys(false)) {
                ConfigurationSection c = hSec.getConfigurationSection(key);
                if (c == null) continue;
                HatchKind kind = HatchKind.fromName(c.getString("hatch-kind"));
                if (kind == null) continue;
                HatchTier tier = HatchTier.fromName(c.getString("hatch-tier"));
                ModularHatchRecord h = new ModularHatchRecord(
                        c.getString("world", "world"),
                        c.getInt("x"),
                        c.getInt("y"),
                        c.getInt("z"),
                        kind,
                        tier,
                        parseUuid(c.getString("owner-uuid")),
                        c.getString("owner-name", "Unknown")
                );
                h.restoreFluid(FluidType.fromName(c.getString("fluid-type")), c.getInt("fluid-amount", 0));
                h.setAutoTransfer(c.getBoolean("auto-transfer", true));
                decodeArray(c.getString("items"), h.itemSlots());
                h.clearDirty();
                hatches.add(h);
            }
        }
        return new LoadedData(machines, hatches);
    }

    private void saveToYaml(List<MachineRow> machines, List<HatchRow> hatches) {
        YamlConfiguration yaml = new YamlConfiguration();
        int idx = 0;
        for (MachineRow r : machines) {
            String p = "machines.m_" + (idx++);
            yaml.set(p + ".world", r.worldName);
            yaml.set(p + ".x", r.x);
            yaml.set(p + ".y", r.y);
            yaml.set(p + ".z", r.z);
            yaml.set(p + ".machine-type", r.machineType);
            yaml.set(p + ".facing", r.facing);
            yaml.set(p + ".owner-uuid", r.ownerUuid);
            yaml.set(p + ".owner-name", r.ownerName);
            yaml.set(p + ".theme", r.theme);
            yaml.set(p + ".enabled", r.enabled);
            yaml.set(p + ".sound-enabled", r.soundEnabled);
            yaml.set(p + ".total-crafted", r.totalCrafted);
            yaml.set(p + ".recipe-slots", r.recipeSlotsRaw);
            yaml.set(p + ".active-recipe-id", r.activeRecipeId);
            yaml.set(p + ".active-recipe-name", r.activeRecipeName);
            yaml.set(p + ".active-parallel", r.activeParallel);
            yaml.set(p + ".progress-seconds", r.progressSeconds);
            yaml.set(p + ".target-seconds", r.targetSeconds);
            yaml.set(p + ".active-color-rgb", r.activeColorRgb);
            yaml.set(p + ".pending-outputs", r.pendingOutputsB64);
            yaml.set(p + ".module-items", r.moduleItemsB64);
            yaml.set(p + ".extra-flags", r.extraFlags);
        }
        int hIdx = 0;
        for (HatchRow r : hatches) {
            String p = "hatches.h_" + (hIdx++);
            yaml.set(p + ".world", r.worldName);
            yaml.set(p + ".x", r.x);
            yaml.set(p + ".y", r.y);
            yaml.set(p + ".z", r.z);
            yaml.set(p + ".hatch-kind", r.hatchKind);
            yaml.set(p + ".hatch-tier", r.hatchTier);
            yaml.set(p + ".owner-uuid", r.ownerUuid);
            yaml.set(p + ".owner-name", r.ownerName);
            yaml.set(p + ".fluid-type", r.fluidType);
            yaml.set(p + ".fluid-amount", r.fluidAmount);
            yaml.set(p + ".auto-transfer", r.autoTransfer);
            yaml.set(p + ".items", r.itemsB64);
        }
        try {
            File parent = fallbackFile.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            File tmp = new File(parent, fallbackFile.getName() + ".tmp");
            Files.writeString(tmp.toPath(), yaml.saveToString(), StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), fallbackFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[ModularMachinery] 儲存 modular-machinery-data.yml 失敗。", ex);
        }
    }

    private record MachineRow(
            String blockKey, String worldName, int x, int y, int z,
            String machineType, String facing, String ownerUuid, String ownerName,
            String theme, boolean enabled, boolean soundEnabled, long totalCrafted,
            String recipeSlotsRaw, String activeRecipeId, String activeRecipeName,
            int activeParallel, int progressSeconds, int targetSeconds, int activeColorRgb,
            String pendingOutputsB64, String moduleItemsB64, String extraFlags
    ) {
    }

    private record HatchRow(
            String blockKey, String worldName, int x, int y, int z,
            String hatchKind, String hatchTier, String ownerUuid, String ownerName,
            String fluidType, int fluidAmount, boolean autoTransfer, String itemsB64
    ) {
    }

    private static List<MachineRow> snapshotMachines(Collection<ModularMachineRecord> records) {
        List<MachineRow> list = new ArrayList<>(records.size());
        for (ModularMachineRecord r : records) {
            list.add(new MachineRow(
                    r.blockKey(), r.worldName(), r.x(), r.y(), r.z(),
                    r.machineType().name(), r.facing().name(),
                    r.ownerUuid().toString(), r.ownerName(),
                    r.theme().name(), r.isEnabled(), r.isSoundEnabled(), r.totalCrafted(),
                    encodeRecipeSlots(r.recipeSlots()),
                    r.activeRecipeId(), r.activeRecipeName(),
                    r.activeParallel(), r.progressSeconds(), r.targetSeconds(), r.activeColorRgb(),
                    encodeItemList(r.pendingOutputs()),
                    encodeArray(r.moduleItems()),
                    r.encodeExtraFlags()
            ));
        }
        return list;
    }

    private static List<HatchRow> snapshotHatches(Collection<ModularHatchRecord> records) {
        List<HatchRow> list = new ArrayList<>(records.size());
        for (ModularHatchRecord h : records) {
            list.add(new HatchRow(
                    h.blockKey(), h.worldName(), h.x(), h.y(), h.z(),
                    h.kind().name(), h.tier().name(),
                    h.ownerUuid().toString(), h.ownerName(),
                    h.fluidType().name(), h.fluidAmountMb(), h.isAutoTransfer(),
                    encodeArray(h.itemSlots())
            ));
        }
        return list;
    }

    private static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (Throwable ignored) {
            return new UUID(0L, 0L);
        }
    }

    private static String encodeRecipeSlots(RecipeMemorySlot[] slots) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < slots.length; i++) {
            if (i > 0) sb.append('\n');
            RecipeMemorySlot s = slots[i];
            if (s == null) continue;
            sb.append(Base64.getEncoder().encodeToString(s.recipeId().getBytes(StandardCharsets.UTF_8))).append('|')
                    .append(Base64.getEncoder().encodeToString(s.displayName().getBytes(StandardCharsets.UTF_8))).append('|')
                    .append(Base64.getEncoder().encodeToString(s.outputToken().getBytes(StandardCharsets.UTF_8))).append('|')
                    .append(s.enabled() ? '1' : '0');
        }
        return sb.toString();
    }

    private static void decodeRecipeSlots(String raw, RecipeMemorySlot[] target) {
        if (raw == null || raw.isEmpty()) return;
        String[] lines = raw.split("\n", -1);
        for (int i = 0; i < Math.min(lines.length, target.length); i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                target[i] = null;
                continue;
            }
            String[] p = line.split("\\|", -1);
            if (p.length < 4) continue;
            try {
                String recipeId = new String(Base64.getDecoder().decode(p[0]), StandardCharsets.UTF_8);
                String name = new String(Base64.getDecoder().decode(p[1]), StandardCharsets.UTF_8);
                String outTok = new String(Base64.getDecoder().decode(p[2]), StandardCharsets.UTF_8);
                boolean en = "1".equals(p[3]);
                target[i] = new RecipeMemorySlot(recipeId, name, outTok, en);
            } catch (Throwable ignored) {
                target[i] = null;
            }
        }
    }

    private static String encodeItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) return "";
        return Base64.getEncoder().encodeToString(stack.serializeAsBytes());
    }

    private static ItemStack decodeItem(String b64) {
        if (b64 == null || b64.isBlank()) return null;
        try {
            return ItemStack.deserializeBytes(Base64.getDecoder().decode(b64.trim()));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String encodeArray(ItemStack[] items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.length; i++) {
            if (i > 0) sb.append(';');
            sb.append(encodeItem(items[i]));
        }
        return sb.toString();
    }

    private static void decodeArray(String raw, ItemStack[] target) {
        if (raw == null || raw.isEmpty()) return;
        String[] parts = raw.split(";", -1);
        for (int i = 0; i < Math.min(parts.length, target.length); i++) {
            target[i] = decodeItem(parts[i]);
        }
    }

    private static String encodeItemList(List<ItemStack> items) {
        if (items == null || items.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(';');
            sb.append(encodeItem(items.get(i)));
        }
        return sb.toString();
    }

    private static void decodeItemList(String raw, List<ItemStack> target) {
        target.clear();
        if (raw == null || raw.isEmpty()) return;
        String[] parts = raw.split(";", -1);
        for (String part : parts) {
            ItemStack item = decodeItem(part);
            if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
                target.add(item);
            }
        }
    }
}
