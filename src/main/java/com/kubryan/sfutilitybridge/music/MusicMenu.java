package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Java 54 格音樂播放器選單：頂排顯示目前播放狀態與分類篩選，中央瀏覽曲庫，底排完整控制。
 */
public final class MusicMenu extends BaseMenu {

    private static final int SIZE = 54;
    private static final int[] TRACK_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final MusicModule module;
    private @Nullable String categoryFilter = null; // null = all, "__fav__" = favorites
    private final Map<Integer, java.util.function.Consumer<InventoryClickEvent>> actions = new HashMap<>();

    public MusicMenu(SFUtilityBridge plugin, Player viewer, MusicModule module) {
        super(plugin, viewer, "gui.music-menu", "&d&l♪ 音樂播放器", SIZE);
        this.module = module;
    }

    @Override
    protected void setupItems() {
        render();
    }

    private void render() {
        inventory.clear();
        actions.clear();
        fillBorder();

        var settings = module.getRepository().getSettings(viewer.getUniqueId());
        var pb = module.getCoordinator().getActivePlayback(viewer.getUniqueId());

        // 頂排：分類篩選與目前播放狀態
        placeItem(1, Material.NETHER_STAR, (categoryFilter == null ? "&a&l▶ " : "&f") + "全部",
                List.of("&7顯示所有曲庫曲目"), categoryFilter == null, e -> {
                    categoryFilter = null;
                    playClick();
                    render();
                });
        placeItem(2, Material.GOLD_INGOT, ("__fav__".equals(categoryFilter) ? "&e&l▶ " : "&f") + "我的收藏",
                List.of("&7目前收藏：&e" + settings.favorites().size() + " &7首"), "__fav__".equals(categoryFilter), e -> {
                    categoryFilter = "__fav__";
                    playClick();
                    render();
                });

        List<String> statusLore = new ArrayList<>();
        if (pb.isPlaying()) {
            statusLore.add("&7目前曲目：&f" + pb.effectiveTrack().title());
            statusLore.add("&7來源層：&b" + pb.layer().displayName() + (pb.fallbackUsed() ? " &8（已智慧降級）" : ""));
        } else {
            statusLore.add("&7目前曲目：&8無播放中");
        }
        statusLore.add("&7音量：&e" + (settings.muted() ? "靜音" : settings.volumePercent() + "%")
                + " &8| &7循環：&f" + settings.repeatMode().displayName());
        statusLore.add("&8※ 預設靜默無提示，可於此隨時查看曲名");
        placeItem(4, Material.JUKEBOX, "&d&l目前播放狀態", statusLore, pb.isPlaying(), null);

        List<String> cats = new ArrayList<>(module.getLibrary().categories());
        for (int i = 0; i < cats.size() && i < 3; i++) {
            String cat = cats.get(i);
            boolean active = cat.equalsIgnoreCase(categoryFilter);
            placeItem(6 + i, Material.MUSIC_DISC_STRAD, (active ? "&a&l▶ " : "&f") + cat,
                    List.of("&7篩選分類：&e" + cat), active, e -> {
                        categoryFilter = cat;
                        playClick();
                        render();
                    });
        }

        // 中央曲庫
        List<MusicModels.MusicTrack> tracks = "__fav__".equals(categoryFilter)
                ? module.getLibrary().all().stream().filter(t -> settings.favorites().contains(t.normalizedId())).toList()
                : module.getLibrary().byCategory(categoryFilter);

        for (int i = 0; i < tracks.size() && i < TRACK_SLOTS.length; i++) {
            MusicModels.MusicTrack t = tracks.get(i);
            boolean playing = pb.isPlaying() && pb.effectiveTrack().id().equalsIgnoreCase(t.id());
            boolean fav = settings.favorites().contains(t.normalizedId());
            List<String> lore = new ArrayList<>();
            if (t.artist() != null && !t.artist().isBlank()) {
                lore.add("&7作者：&f" + t.artist());
            }
            lore.add("&7分類：&b" + t.category() + " &8| &7類型：&7" + t.type());
            if (t.durationSeconds() > 0) {
                lore.add("&7長度：&f" + formatDuration(t.durationSeconds()));
            }
            lore.add(fav ? "&e★ 已收藏" : "&8☆ 未收藏");
            lore.add("");
            lore.add("&a▸ 左鍵：播放此曲");
            lore.add("&e▸ 右鍵：加入／移除收藏");
            placeItem(TRACK_SLOTS[i], t.icon(), (playing ? "&a♪ " : "") + t.title() + (fav ? " &e★" : ""), lore, playing, e -> {
                playClick();
                if (e.isRightClick()) {
                    module.toggleFavorite(viewer, t.id());
                    render();
                } else {
                    module.getCoordinator().playPersonal(viewer, t.id(), "__fav__".equals(categoryFilter) ? null : categoryFilter);
                    render();
                }
            });
        }
        if (tracks.isEmpty()) {
            placeItem(22, Material.PAPER, "&7目前分類沒有曲目", List.of("&8右鍵曲目即可加入收藏"), false, null);
        }

        // 底部控制列
        placeItem(45, Material.SPECTRAL_ARROW, "&e◀ 上一首", List.of(), false, e -> {
            playClick();
            module.getCoordinator().prevPersonal(viewer);
            render();
        });
        placeItem(46, Material.RED_CONCRETE, "&c■ 停止個人播放", List.of("&7回到區域 BGM 或全服廣播層"), false, e -> {
            playClick();
            module.getCoordinator().stopPersonal(viewer);
            render();
        });
        placeItem(47, Material.ARROW, "&e下一首 ▶", List.of(), false, e -> {
            playClick();
            module.getCoordinator().nextPersonal(viewer);
            render();
        });
        placeItem(48, Material.REPEATER, "&b循環：" + settings.repeatMode().displayName(),
                List.of("&e▸ 點擊切換：不循環 → 單曲 → 列表"), false, e -> {
                    playClick();
                    module.getRepository().updateSettings(settings.withRepeatMode(settings.repeatMode().next()));
                    module.getCoordinator().refreshPlayer(viewer, true);
                    render();
                });
        placeItem(49, settings.muted() ? Material.GRAY_DYE : Material.NOTE_BLOCK,
                settings.muted() ? "&c🔇 靜音中" : "&a🔊 音量：" + settings.volumePercent() + "%",
                List.of("&7左鍵：音量 -10% ｜ 右鍵：音量 +10%", "&eShift 點擊：切換靜音"), !settings.muted(), e -> {
                    playClick();
                    var cur = module.getRepository().getSettings(viewer.getUniqueId());
                    if (e.isShiftClick()) {
                        module.getRepository().updateSettings(cur.withMuted(!cur.muted()));
                    } else if (e.isRightClick()) {
                        int v = Math.min(100, cur.volumePercent() + 10);
                        module.getRepository().updateSettings(cur.withVolumePercent(v).withMuted(false));
                    } else {
                        int v = Math.max(0, cur.volumePercent() - 10);
                        module.getRepository().updateSettings(cur.withVolumePercent(v).withMuted(v == 0));
                    }
                    module.getCoordinator().refreshPlayerVolume(viewer);
                    render();
                });
        placeItem(50, settings.contextEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                "&b區域 BGM：" + (settings.contextEnabled() ? "&a開啟" : "&c關閉"),
                List.of("&e▸ 點擊切換是否接收世界／區域音樂"), settings.contextEnabled(), e -> {
                    playClick();
                    var cur = module.getRepository().getSettings(viewer.getUniqueId());
                    module.getRepository().updateSettings(cur.withContextEnabled(!cur.contextEnabled()));
                    module.getCoordinator().refreshPlayer(viewer, true);
                    render();
                });
        placeItem(51, settings.broadcastEnabled() ? Material.BELL : Material.GRAY_DYE,
                "&6全服廣播：" + (settings.broadcastEnabled() ? "&a接收" : "&c靜音"),
                List.of("&e▸ 點擊切換是否接收管理員全服廣播音樂"), settings.broadcastEnabled(), e -> {
                    playClick();
                    var cur = module.getRepository().getSettings(viewer.getUniqueId());
                    module.getRepository().updateSettings(cur.withBroadcastEnabled(!cur.broadcastEnabled()));
                    module.getCoordinator().refreshPlayer(viewer, true);
                    render();
                });
        placeItem(53, Material.OAK_DOOR, "&7◀ 返回主選單", List.of(), false, e -> {
            playClick();
            new MainMenu(plugin, viewer, MainMenu.Category.EXPLORATION).open();
        });
    }

    private void fillBorder() {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            pane.setItemMeta(meta);
        }
        for (int i = 0; i < SIZE; i++) {
            int r = i / 9;
            int c = i % 9;
            if (r == 0 || r == 5 || c == 0 || c == 8) {
                inventory.setItem(i, pane);
            }
        }
    }

    private void placeItem(int slot, Material mat, String name, List<String> loreLines, boolean glint,
                           @Nullable java.util.function.Consumer<InventoryClickEvent> handler) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) lore.add(colorizeItemText(line));
            meta.lore(lore);
            if (glint) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        if (handler != null) {
            actions.put(slot, handler);
        }
    }

    private static String formatDuration(int sec) {
        return (sec / 60) + ":" + String.format("%02d", sec % 60);
    }

    private void playClick() {
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.1f);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        var handler = actions.get(event.getRawSlot());
        if (handler != null) {
            handler.accept(event);
        }
    }
}
