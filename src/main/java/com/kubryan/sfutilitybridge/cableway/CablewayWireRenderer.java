package com.kubryan.sfutilitybridge.cableway;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.cableway.CablewaySplineMath.WireSegment;
import com.kubryan.sfutilitybridge.input.InputValidator;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 空中纜車 3D 實體鋼索渲染器：
 * <ul>
 *     <li>Java 端：沿懸鏈線／直線以極少量拉長 {@code BlockDisplay}（無 AI、無碰撞、{@code setPersistent(false)}）呈現真實 3D 鋼索。</li>
 *     <li>基岩端：對視距 48 格內的基岩玩家每 15 ticks 補發輕量鋼索導引粒子，避免過多 Display 實體影響手機 FPS。</li>
 * </ul>
 */
public final class CablewayWireRenderer {

    private static final float WIRE_THICKNESS = 0.09f;
    private static final double BEDROCK_WIRE_VIEW_RADIUS_SQ = 48.0 * 48.0;
    private static final Particle.DustOptions WIRE_DUST =
            new Particle.DustOptions(Color.fromRGB(45, 50, 58), 0.85f);

    private final SFUtilityBridge plugin;
    private final NamespacedKey entityTagKey;
    private final Map<UUID, WireState> lineWireStates = new ConcurrentHashMap<>();

    private static final class WireState {
        final List<WireSegment> segments;
        final BlockDisplay[] displays;

        WireState(List<WireSegment> segments) {
            this.segments = segments;
            this.displays = new BlockDisplay[segments.size()];
        }

        void removeAll() {
            for (int i = 0; i < displays.length; i++) {
                BlockDisplay bd = displays[i];
                if (bd != null && bd.isValid()) {
                    bd.remove();
                }
                displays[i] = null;
            }
        }
    }

    public CablewayWireRenderer(SFUtilityBridge plugin, NamespacedKey entityTagKey) {
        this.plugin = plugin;
        this.entityTagKey = entityTagKey;
    }

    /**
     * 重新建構指定路線的 3D 實體鋼索（於建線、切換懸鏈／筆直風格、或開服初始化時呼叫）。
     */
    public void rebuildWire(CablewayLine line) {
        clearWire(line.lineId());
        World world = Bukkit.getWorld(line.worldName());
        if (world == null || line.nodes().size() < 2) {
            return;
        }
        List<WireSegment> segments = CablewaySplineMath.buildWireSegments(line.nodes(), line.isLoop(), line.cableStyle());
        WireState state = new WireState(segments);
        lineWireStates.put(line.lineId(), state);
        syncLoadedSegments(world, state);
    }

    /**
     * 依各段鋼索所在區塊的實際載入狀態，逐段增量補齊新進入視距的鋼索並清理卸載段（支援超長跨山谷路線）。
     */
    public void ensureWiresForLoadedChunks(CablewayLine line) {
        World world = Bukkit.getWorld(line.worldName());
        if (world == null || line.nodes().size() < 2) {
            return;
        }
        WireState state = lineWireStates.get(line.lineId());
        if (state == null) {
            List<WireSegment> segments = CablewaySplineMath.buildWireSegments(line.nodes(), line.isLoop(), line.cableStyle());
            state = new WireState(segments);
            lineWireStates.put(line.lineId(), state);
        }
        syncLoadedSegments(world, state);
    }

    private void syncLoadedSegments(World world, WireState state) {
        for (int i = 0; i < state.segments.size(); i++) {
            WireSegment seg = state.segments.get(i);
            int cx = ((int) Math.floor(seg.x1())) >> 4;
            int cz = ((int) Math.floor(seg.z1())) >> 4;
            boolean loaded = world.isChunkLoaded(cx, cz);
            BlockDisplay existing = state.displays[i];

            if (loaded) {
                if (existing == null || !existing.isValid() || existing.isDead()) {
                    state.displays[i] = spawnWireSegment(world, seg);
                }
            } else if (existing != null) {
                if (existing.isValid()) {
                    existing.remove();
                }
                state.displays[i] = null;
            }
        }
    }

    /**
     * 為 48 格內的基岩版玩家發送輕量鋼索導引粒子（Java 玩家已可清楚看到 3D 實體鋼索，免發粒子）。
     */
    public void renderBedrockWireParticles(CablewayLine line) {
        World world = Bukkit.getWorld(line.worldName());
        if (world == null || line.nodes().size() < 2) {
            return;
        }
        List<Player> nearbyBedrock = new ArrayList<>();
        for (Player p : world.getPlayers()) {
            if (!InputValidator.isBedrockPlayer(p)) {
                continue;
            }
            Location pl = p.getLocation();
            int segCount = line.isLoop() ? line.nodes().size() : (line.nodes().size() - 1);
            for (int i = 0; i < segCount; i++) {
                var a = line.nodes().get(i);
                var b = line.nodes().get((i + 1) % line.nodes().size());
                if (pointToSegmentDistSq(
                        pl.getX(), pl.getY(), pl.getZ(),
                        a.x() + 0.5, a.y() + 0.5, a.z() + 0.5,
                        b.x() + 0.5, b.y() + 0.5, b.z() + 0.5
                ) <= BEDROCK_WIRE_VIEW_RADIUS_SQ) {
                    nearbyBedrock.add(p);
                    break;
                }
            }
        }
        if (nearbyBedrock.isEmpty()) {
            return;
        }

        double total = line.totalArcLength();
        double step = Math.max(2.5, total / 40.0);
        for (double d = 0.0; d <= total; d += step) {
            var sample = CablewaySplineMath.sampleAlongLine(line.nodes(), line.isLoop(), line.cableStyle(), d, 1);
            for (Player bp : nearbyBedrock) {
                Location pl = bp.getLocation();
                double dx = pl.getX() - sample.x();
                double dy = pl.getY() - sample.y();
                double dz = pl.getZ() - sample.z();
                if (dx * dx + dy * dy + dz * dz <= BEDROCK_WIRE_VIEW_RADIUS_SQ) {
                    bp.spawnParticle(Particle.DUST, sample.x(), sample.y(), sample.z(), 1, 0, 0, 0, 0, WIRE_DUST);
                }
            }
        }
    }

    public void clearWire(UUID lineId) {
        WireState state = lineWireStates.remove(lineId);
        if (state != null) {
            state.removeAll();
        }
    }

    public void clearAll() {
        for (UUID id : new ArrayList<>(lineWireStates.keySet())) {
            clearWire(id);
        }
        lineWireStates.clear();
    }

    public int sweepTaggedEntitiesInAllWorlds() {
        int removed = 0;
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE)) {
                    e.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    private BlockDisplay spawnWireSegment(World world, WireSegment seg) {
        Location origin = new Location(world, seg.x1(), seg.y1(), seg.z1());
        Vector3f dir = new Vector3f(
                (float) (seg.x2() - seg.x1()),
                (float) (seg.y2() - seg.y1()),
                (float) (seg.z2() - seg.z1())
        );
        float len = dir.length();
        if (len < 0.05f) {
            return null;
        }
        dir.normalize();
        Quaternionf rot = new Quaternionf().rotationTo(new Vector3f(0f, 0f, 1f), dir);
        // 讓鋼索繞自身中心軸線對齊起點到終點
        Vector3f localOffset = new Vector3f(-WIRE_THICKNESS * 0.5f, -WIRE_THICKNESS * 0.5f, 0f);
        rot.transform(localOffset);

        Transformation transform = new Transformation(
                localOffset,
                rot,
                new Vector3f(WIRE_THICKNESS, WIRE_THICKNESS, len + 0.04f),
                new Quaternionf()
        );

        return world.spawn(origin, BlockDisplay.class, bd -> {
            bd.setBlock(Material.BLACK_CONCRETE.createBlockData());
            bd.setTransformation(transform);
            bd.setPersistent(false);
            bd.setInvulnerable(true);
            bd.setViewRange(1.5f);
            bd.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
            // 對線上基岩玩家隱藏超細 Display 鋼索（改由粒子清楚提示）
            for (Player p : world.getPlayers()) {
                if (InputValidator.isBedrockPlayer(p)) {
                    p.hideEntity(plugin, bd);
                }
            }
        });
    }

    public void hideWiresFromBedrockPlayer(Player bedrockPlayer) {
        if (bedrockPlayer == null || !InputValidator.isBedrockPlayer(bedrockPlayer)) {
            return;
        }
        for (WireState state : lineWireStates.values()) {
            for (BlockDisplay bd : state.displays) {
                if (bd != null && bd.isValid() && bd.getWorld().equals(bedrockPlayer.getWorld())) {
                    bedrockPlayer.hideEntity(plugin, bd);
                }
            }
        }
    }

    private static double pointToSegmentDistSq(
            double px, double py, double pz,
            double ax, double ay, double az,
            double bx, double by, double bz
    ) {
        double abx = bx - ax, aby = by - ay, abz = bz - az;
        double lenSq = abx * abx + aby * aby + abz * abz;
        if (lenSq <= 1e-9) {
            double dx = px - ax, dy = py - ay, dz = pz - az;
            return dx * dx + dy * dy + dz * dz;
        }
        double t = ((px - ax) * abx + (py - ay) * aby + (pz - az) * abz) / lenSq;
        t = Math.clamp(t, 0.0, 1.0);
        double cx = ax + abx * t;
        double cy = ay + aby * t;
        double cz = az + abz * t;
        double dx = px - cx, dy = py - cy, dz = pz - cz;
        return dx * dx + dy * dy + dz * dz;
    }
}
