package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 玩家個人終端底部捷徑持久化儲存器（保存於 {@code content/terminal-shortcuts.yml}）。
 */
public final class TerminalShortcutStore {

    private final SFUtilityBridge plugin;
    private final File file;
    private final Map<UUID, TerminalShortcut[]> layouts = new ConcurrentHashMap<>();
    private volatile boolean dirty = false;

    public TerminalShortcutStore(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "content/terminal-shortcuts.yml");
        load();
    }

    public void load() {
        layouts.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = yml.getConfigurationSection("players");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                layouts.put(uuid, TerminalShortcut.decode(sec.getString(key)));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public synchronized void save() {
        if (!dirty && file.exists()) {
            return;
        }
        // 先重設 dirty 再序列化寫盤；若寫入期間主執行緒有新修改會重新設為 true，不致被舊存檔蓋回 false
        dirty = false;
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        YamlConfiguration yml = new YamlConfiguration();
        for (Map.Entry<UUID, TerminalShortcut[]> entry : layouts.entrySet()) {
            yml.set("players." + entry.getKey(), TerminalShortcut.encode(entry.getValue()));
        }
        try {
            File tmp = new File(parent, file.getName() + ".tmp");
            yml.save(tmp);
            java.nio.file.Files.move(
                    tmp.toPath(),
                    file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
            );
        } catch (IOException ex) {
            dirty = true;
            plugin.getLogger().warning("儲存終端個人捷徑失敗：" + ex.getMessage());
        }
    }

    public void shutdown() {
        save();
    }

    public TerminalShortcut[] getLayout(UUID playerId) {
        if (playerId == null) {
            return TerminalShortcut.copyDefaultLayout();
        }
        TerminalShortcut[] stored = layouts.get(playerId);
        return stored != null ? Arrays.copyOf(stored, TerminalShortcut.SLOT_COUNT) : TerminalShortcut.copyDefaultLayout();
    }

    /**
     * 指派指定槽位捷徑（若已在別格則自動互換），並非同步寫盤。
     *
     * @return 若發生互換回傳原所在槽位索引，否則回傳 -1。
     */
    public int assign(UUID playerId, int slotIndex, TerminalShortcut chosen) {
        TerminalShortcut[] current = getLayout(playerId);
        int swappedFrom = TerminalShortcut.assignWithSwap(current, slotIndex, chosen);
        layouts.put(playerId, current);
        dirty = true;
        saveAsync();
        return swappedFrom;
    }

    public void reset(UUID playerId) {
        if (playerId == null) {
            return;
        }
        layouts.remove(playerId);
        dirty = true;
        saveAsync();
    }

    private void saveAsync() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, this::save);
    }
}
