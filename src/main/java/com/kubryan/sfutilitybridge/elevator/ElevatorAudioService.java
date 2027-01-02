package com.kubryan.sfutilitybridge.elevator;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * 平滑實體電梯原版機械音效合成服務（零額外 {@code .ogg} 檔案體積）。
 */
public final class ElevatorAudioService {

    private final SFUtilityBridge plugin;
    private volatile boolean soundsEnabled = true;

    public ElevatorAudioService(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public void setSoundsEnabled(boolean enabled) {
        this.soundsEnabled = enabled;
    }

    public boolean isSoundsEnabled() {
        return soundsEnabled;
    }

    /** 雙開滑門開啟音效 */
    public void playDoorOpen(Location loc) {
        if (!soundsEnabled || loc == null || loc.getWorld() == null) return;
        World w = loc.getWorld();
        w.playSound(loc, Sound.BLOCK_IRON_DOOR_OPEN, SoundCategory.BLOCKS, 0.55f, 1.35f);
        w.playSound(loc, Sound.BLOCK_PISTON_EXTEND, SoundCategory.BLOCKS, 0.22f, 1.65f);
    }

    /** 雙開滑門關閉音效 */
    public void playDoorClose(Location loc) {
        if (!soundsEnabled || loc == null || loc.getWorld() == null) return;
        World w = loc.getWorld();
        w.playSound(loc, Sound.BLOCK_IRON_DOOR_CLOSE, SoundCategory.BLOCKS, 0.55f, 1.25f);
        w.playSound(loc, Sound.BLOCK_PISTON_CONTRACT, SoundCategory.BLOCKS, 0.22f, 1.55f);
    }

    /** 抵達目標樓層「叮咚」雙音提示 */
    public void playArrivalDing(Location loc) {
        if (!soundsEnabled || loc == null || loc.getWorld() == null) return;
        Location copy = loc.clone();
        World w = copy.getWorld();
        if (w == null) return;
        // F#5 -> D#5 經典電梯到站雙音
        w.playSound(copy, Sound.BLOCK_NOTE_BLOCK_BELL, SoundCategory.BLOCKS, 0.90f, 1.498f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (soundsEnabled && copy.getWorld() != null) {
                copy.getWorld().playSound(copy, Sound.BLOCK_NOTE_BLOCK_BELL, SoundCategory.BLOCKS, 0.80f, 1.189f);
            }
        }, 4L);
    }

    /** 捲揚機啟動音效 */
    public void playMotorStart(Location loc, boolean overclocked) {
        if (!soundsEnabled || loc == null || loc.getWorld() == null) return;
        World w = loc.getWorld();
        w.playSound(loc, Sound.BLOCK_GRINDSTONE_USE, SoundCategory.BLOCKS, 0.35f, overclocked ? 1.35f : 0.95f);
        if (overclocked) {
            w.playSound(loc, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.BLOCKS, 0.35f, 1.55f);
        }
    }

    /** 運行期間滑輪低鳴（每 12 ticks 節流觸發） */
    public void playMotorHum(Location loc, boolean overclocked) {
        if (!soundsEnabled || loc == null || loc.getWorld() == null) return;
        loc.getWorld().playSound(loc, Sound.BLOCK_CHAIN_STEP, SoundCategory.BLOCKS, 0.25f, overclocked ? 1.45f : 0.90f);
    }

    /** 經過中間樓層時的輕脆過層微音 */
    public void playFloorPassChime(Location loc) {
        if (!soundsEnabled || loc == null || loc.getWorld() == null) return;
        loc.getWorld().playSound(loc, Sound.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.BLOCKS, 0.35f, 1.68f);
    }

    /** 登車倒數提示音 */
    public void playBoardingTick(Location loc, int secondsLeft) {
        if (!soundsEnabled || loc == null || loc.getWorld() == null) return;
        float pitch = (secondsLeft <= 1) ? 1.40f : 1.15f;
        loc.getWorld().playSound(loc, Sound.BLOCK_NOTE_BLOCK_PLING, SoundCategory.BLOCKS, 0.40f, pitch);
    }

    /** 阻擋／權限不足警示音 */
    public void playError(Player player) {
        if (!soundsEnabled || player == null || !player.isOnline()) return;
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.MASTER, 0.75f, 0.65f);
    }
}
