package com.kubryan.sfutilitybridge.atlas;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dynmap 風格高清實景圖磚渲染與本機儲存引擎：
 * <ul>
 *     <li>1 像素 = 1 方塊，每張 PNG 圖磚涵蓋 {@code 256×256} 格（{@code 16×16} 區塊）。</li>
 *     <li>全部像素著色、水深漸層、西北光照坡度陰影與 PNG 編碼均在單執行緒背景池完成，主執行緒僅快速擷取 {@link ChunkSnapshot}。</li>
 *     <li>追蹤變更中的圖磚（dirty set）與版本戳（{@code rev}），供發佈器做單一原子 Commit 增量推送至 {@code atlas-data} 分支。</li>
 * </ul>
 */
public final class LivingAtlasTileStore {

    public static final int TILE_SIZE_BLOCKS = 256;
    public static final int CHUNKS_PER_TILE = 16;

    private static final Pattern TILE_FILENAME_PATTERN = Pattern.compile("^(-?\\d+)_(-?\\d+)\\.png$");

    public record TileKey(String world, int tx, int tz) {
        public String relativePath() {
            return "tiles/" + sanitizeWorldFolder(world) + "/" + tx + "_" + tz + ".png";
        }
    }

    public record TileMeta(int tx, int tz, long rev) {
    }

    public record TileUpload(TileKey key, String relativePath, byte[] pngBytes) {
    }

    private final Path tilesRootDir;
    private final Logger logger;
    private final ExecutorService worker;

    private final Map<TileKey, Long> tileRevisions = new ConcurrentHashMap<>();
    private final Set<TileKey> dirtyTilesForPush = ConcurrentHashMap.newKeySet();
    private final Map<TileKey, Object> tileLocks = new ConcurrentHashMap<>();
    private final Set<String> inFlightChunks = ConcurrentHashMap.newKeySet();

    public LivingAtlasTileStore(File dataFolder, Logger logger) {
        this.tilesRootDir = dataFolder.toPath().toAbsolutePath().normalize().resolve("atlas").resolve("tiles");
        this.logger = logger;
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "SFU-Atlas-TileWorker");
            t.setDaemon(true);
            return t;
        });
        scanExistingDiskTiles();
    }

    public static int blockToTileCoord(int blockCoord) {
        return Math.floorDiv(blockCoord, TILE_SIZE_BLOCKS);
    }

    public static int chunkToTileCoord(int chunkCoord) {
        return Math.floorDiv(chunkCoord, CHUNKS_PER_TILE);
    }

    public static String sanitizeWorldFolder(String worldName) {
        if (worldName == null || worldName.isBlank()) {
            return "world";
        }
        return worldName.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /**
     * 將已擷取好的執行緒安全 {@link ChunkSnapshot} 排入背景執行緒渲染至對應 {@code 256×256} PNG 圖磚。
     */
    public void submitChunkSnapshot(ChunkSnapshot snapshot, World.Environment environment, int minHeight, int maxHeight) {
        if (snapshot == null || worker.isShutdown()) {
            return;
        }
        String chunkId = snapshot.getWorldName() + ":" + snapshot.getX() + ":" + snapshot.getZ();
        if (!inFlightChunks.add(chunkId)) {
            return;
        }
        worker.execute(() -> {
            try {
                renderChunkIntoTile(snapshot, environment, minHeight, maxHeight);
            } catch (Throwable t) {
                logger.warning("[LivingAtlas] 背景渲染圖磚失敗 (" + chunkId + ")：" + t.getMessage());
            } finally {
                inFlightChunks.remove(chunkId);
            }
        });
    }

    public List<TileMeta> listWorldTiles(String worldName) {
        List<TileMeta> list = new ArrayList<>();
        for (Map.Entry<TileKey, Long> e : tileRevisions.entrySet()) {
            if (worldName.equals(e.getKey().world())) {
                list.add(new TileMeta(e.getKey().tx(), e.getKey().tz(), e.getValue()));
            }
        }
        list.sort(Comparator.comparingInt(TileMeta::tx).thenComparingInt(TileMeta::tz));
        return list;
    }

    public int totalTileCount() {
        return tileRevisions.size();
    }

    public int dirtyTileCount() {
        return dirtyTilesForPush.size();
    }

    public void markAllExistingTilesDirty() {
        dirtyTilesForPush.addAll(tileRevisions.keySet());
    }

    /**
     * 取出最多 {@code maxBatch} 張待推送圖磚位元組；若推送失敗可呼叫 {@link #requeueDirtyTiles(List)} 還原重試。
     */
    public List<TileUpload> drainDirtyTilesForPush(int maxBatch) {
        if (dirtyTilesForPush.isEmpty()) {
            return List.of();
        }
        int limit = Math.max(1, maxBatch);
        List<TileKey> picked = new ArrayList<>(Math.min(limit, dirtyTilesForPush.size()));
        for (TileKey k : dirtyTilesForPush) {
            if (picked.size() >= limit) break;
            if (dirtyTilesForPush.remove(k)) {
                picked.add(k);
            }
        }
        List<TileUpload> uploads = new ArrayList<>(picked.size());
        for (TileKey k : picked) {
            byte[] bytes = readTileBytes(k.world(), k.tx(), k.tz());
            if (bytes != null && bytes.length > 0) {
                uploads.add(new TileUpload(k, k.relativePath(), bytes));
            }
        }
        return uploads;
    }

    public void requeueDirtyTiles(List<TileUpload> failed) {
        if (failed == null) return;
        for (TileUpload u : failed) {
            dirtyTilesForPush.add(u.key());
        }
    }

    public byte @Nullable [] readTileBytes(String worldName, int tx, int tz) {
        Path file = resolveTilePath(worldName, tx, tz);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        TileKey key = new TileKey(worldName, tx, tz);
        Object lock = tileLocks.computeIfAbsent(key, ignored -> new Object());
        synchronized (lock) {
            try {
                return Files.readAllBytes(file);
            } catch (IOException e) {
                return null;
            }
        }
    }

    public void deleteWorldTiles(String worldName) {
        tileRevisions.keySet().removeIf(k -> worldName.equals(k.world()));
        dirtyTilesForPush.removeIf(k -> worldName.equals(k.world()));
        Path worldDir = tilesRootDir.resolve(sanitizeWorldFolder(worldName)).normalize();
        if (!worldDir.startsWith(tilesRootDir) || !Files.isDirectory(worldDir)) {
            return;
        }
        try (var stream = Files.list(worldDir)) {
            stream.forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
            Files.deleteIfExists(worldDir);
        } catch (IOException ignored) {
        }
    }

    public void shutdown() {
        worker.shutdown();
        try {
            if (!worker.awaitTermination(5, TimeUnit.SECONDS)) {
                worker.shutdownNow();
            }
        } catch (InterruptedException e) {
            worker.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    // ==================== 背景核心渲染演算法 ====================

    private void renderChunkIntoTile(ChunkSnapshot snap, World.Environment env, int minY, int maxY) throws IOException {
        String world = snap.getWorldName();
        int chunkX = snap.getX();
        int chunkZ = snap.getZ();
        int tx = chunkToTileCoord(chunkX);
        int tz = chunkToTileCoord(chunkZ);
        int offsetX = Math.floorMod(chunkX, CHUNKS_PER_TILE) * 16;
        int offsetZ = Math.floorMod(chunkZ, CHUNKS_PER_TILE) * 16;

        int[][] baseRgb = new int[16][16];
        int[][] surfaceY = new int[16][16];
        boolean[][] hasPixel = new boolean[16][16];

        boolean isNether = (env == World.Environment.NETHER);
        int clampedMax = Math.max(minY + 1, maxY - 1);

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int y;
                if (isNether) {
                    y = findNetherSurfaceY(snap, lx, lz, minY, Math.min(122, clampedMax));
                } else {
                    y = Math.min(clampedMax, Math.max(minY, snap.getHighestBlockYAt(lx, lz)));
                }

                // 向下略過空氣與完全透明細物件，找真實地表或水面
                Material surfaceMat = null;
                int foundY = y;
                for (int cy = y; cy >= minY; cy--) {
                    Material m = snap.getBlockType(lx, cy, lz);
                    if (!AtlasBlockPalette.isTransparentForTopDown(m.name())) {
                        surfaceMat = m;
                        foundY = cy;
                        break;
                    }
                }
                if (surfaceMat == null) {
                    continue;
                }

                String biomeKey = LivingAtlasPolicy.normalizeBiomeKey(snap.getBiome(lx, foundY, lz).getKey().toString());
                int rgb;
                if (AtlasBlockPalette.isWaterMaterial(surfaceMat.name())) {
                    int depth = 1;
                    for (int cy = foundY - 1; cy >= minY && depth < 16; cy--) {
                        Material below = snap.getBlockType(lx, cy, lz);
                        if (AtlasBlockPalette.isWaterMaterial(below.name())) {
                            depth++;
                        } else {
                            break;
                        }
                    }
                    rgb = AtlasBlockPalette.resolveWaterRgb(depth, biomeKey);
                } else {
                    rgb = AtlasBlockPalette.resolveSurfaceRgb(surfaceMat.name(), biomeKey);
                }

                baseRgb[lx][lz] = rgb;
                surfaceY[lx][lz] = foundY;
                hasPixel[lx][lz] = true;
            }
        }

        // 套用西北光照坡度陰影（Hillshade）
        int[][] shadedArgb = new int[16][16];
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                if (!hasPixel[lx][lz]) {
                    shadedArgb[lx][lz] = 0x00000000;
                    continue;
                }
                int y = surfaceY[lx][lz];
                int yWest = (lx > 0 && hasPixel[lx - 1][lz]) ? surfaceY[lx - 1][lz] : y;
                int yNorth = (lz > 0 && hasPixel[lx][lz - 1]) ? surfaceY[lx][lz - 1] : y;
                int shaded = AtlasBlockPalette.applyHillshade(baseRgb[lx][lz], y - yWest, y - yNorth);
                shadedArgb[lx][lz] = 0xFF000000 | (shaded & 0x00FFFFFF);
            }
        }

        TileKey key = new TileKey(world, tx, tz);
        Path file = resolveTilePath(world, tx, tz);
        Object lock = tileLocks.computeIfAbsent(key, ignored -> new Object());

        synchronized (lock) {
            BufferedImage img = loadOrCreateTileImage(file);
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int argb = shadedArgb[lx][lz];
                    if ((argb >>> 24) != 0) {
                        img.setRGB(offsetX + lx, offsetZ + lz, argb);
                    }
                }
            }
            writeTileAtomically(file, img);
            tileRevisions.put(key, System.currentTimeMillis());
            dirtyTilesForPush.add(key);
        }
    }

    /**
     * 地獄專用地表切片掃描：避開 Y=127 基岩天花板，從 Y=122 往下尋找第一個開放空氣腔室下的地板或熔岩海。
     */
    private static int findNetherSurfaceY(ChunkSnapshot snap, int lx, int lz, int minY, int startY) {
        boolean sawAir = false;
        for (int cy = startY; cy >= minY; cy--) {
            Material m = snap.getBlockType(lx, cy, lz);
            boolean transparent = AtlasBlockPalette.isTransparentForTopDown(m.name());
            if (transparent) {
                sawAir = true;
            } else if (sawAir) {
                return cy;
            }
        }
        return Math.min(startY, Math.max(minY, 64));
    }

    private BufferedImage loadOrCreateTileImage(Path file) {
        if (Files.isRegularFile(file)) {
            try {
                BufferedImage existing = ImageIO.read(file.toFile());
                if (existing != null && existing.getWidth() == TILE_SIZE_BLOCKS && existing.getHeight() == TILE_SIZE_BLOCKS) {
                    if (existing.getType() == BufferedImage.TYPE_INT_ARGB) {
                        return existing;
                    }
                    BufferedImage copy = new BufferedImage(TILE_SIZE_BLOCKS, TILE_SIZE_BLOCKS, BufferedImage.TYPE_INT_ARGB);
                    copy.getGraphics().drawImage(existing, 0, 0, null);
                    return copy;
                }
            } catch (IOException ignored) {
            }
        }
        return new BufferedImage(TILE_SIZE_BLOCKS, TILE_SIZE_BLOCKS, BufferedImage.TYPE_INT_ARGB);
    }

    private void writeTileAtomically(Path file, BufferedImage img) throws IOException {
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream(8192);
        ImageIO.write(img, "png", baos);
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, baos.toByteArray());
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private Path resolveTilePath(String worldName, int tx, int tz) {
        Path worldDir = tilesRootDir.resolve(sanitizeWorldFolder(worldName)).normalize();
        if (!worldDir.startsWith(tilesRootDir)) {
            throw new IllegalArgumentException("Invalid world folder: " + worldName);
        }
        return worldDir.resolve(tx + "_" + tz + ".png");
    }

    private void scanExistingDiskTiles() {
        if (!Files.isDirectory(tilesRootDir)) {
            return;
        }
        try (var worlds = Files.list(tilesRootDir)) {
            worlds.filter(Files::isDirectory).forEach(worldDir -> {
                String worldName = worldDir.getFileName().toString();
                try (var files = Files.list(worldDir)) {
                    files.filter(Files::isRegularFile).forEach(f -> {
                        Matcher m = TILE_FILENAME_PATTERN.matcher(f.getFileName().toString());
                        if (m.matches()) {
                            int tx = Integer.parseInt(m.group(1));
                            int tz = Integer.parseInt(m.group(2));
                            long rev = f.toFile().lastModified();
                            tileRevisions.put(new TileKey(worldName, tx, tz), rev > 0 ? rev : System.currentTimeMillis());
                        }
                    });
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}
