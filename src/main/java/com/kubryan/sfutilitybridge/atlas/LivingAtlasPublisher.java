package com.kubryan.sfutilitybridge.atlas;

import com.kubryan.sfutilitybridge.atlas.LivingAtlasTileStore.TileUpload;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 活體拓荒圖誌（Living Atlas）雙軌發佈器（零外部依賴）：
 * <ul>
 *     <li>本地原子寫檔：{@code plugins/SFUtilityBridge/atlas/atlas-snapshot.json}（圖磚由 {@link LivingAtlasTileStore} 落盤）。</li>
 *     <li>GitHub 獨立資料分支單一原子 Commit 推送（預設 {@code atlas-data}）：使用 Git Data API 一次合併推送
 *     {@code atlas-snapshot.json} 與所有變更中的高清 PNG 圖磚，首次自動建立純淨孤立分支，絕不觸動 {@code main}，Log 嚴禁印出 Token。</li>
 *     <li>選用唯讀 HTTP 端點：同時提供快照 JSON（{@code /api/atlas/snapshot}）與高清 PNG 圖磚（{@code /api/atlas/tiles/<world>/<tx>_<tz>.png}）。</li>
 * </ul>
 */
public final class LivingAtlasPublisher {

    private static final String GITHUB_API_BASE = "https://api.github.com";
    private static final Pattern JSON_SHA_PATTERN = Pattern.compile("\"sha\"\\s*:\\s*\"([0-9a-fA-F]{40})\"");
    private static final Pattern COMMIT_TREE_SHA_PATTERN = Pattern.compile("\"tree\"\\s*:\\s*\\{[^}]*\"sha\"\\s*:\\s*\"([0-9a-fA-F]{40})\"");
    private static final Pattern TILE_HTTP_PATH_PATTERN = Pattern.compile("^/([^/]+)/(-?\\d+)_(-?\\d+)\\.png$");

    public record PublishOutcome(
            boolean localWritten,
            @Nullable String localPath,
            boolean githubAttempted,
            boolean githubSucceeded,
            int uploadedTiles,
            String githubMessage,
            long timestampMs
    ) {
    }

    private record BlobEntry(String path, String sha) {
    }

    private final File dataFolder;
    private final Logger logger;
    private final @Nullable LivingAtlasTileStore tileStore;
    private final HttpClient httpClient;
    private final AtomicReference<byte[]> cachedJsonBytes = new AtomicReference<>("{}".getBytes(StandardCharsets.UTF_8));
    private final AtomicReference<PublishOutcome> lastOutcome = new AtomicReference<>(null);

    private volatile HttpServer httpServer;
    private volatile ExecutorService httpExecutor;

    public LivingAtlasPublisher(File dataFolder, Logger logger) {
        this(dataFolder, logger, null);
    }

    public LivingAtlasPublisher(File dataFolder, Logger logger, @Nullable LivingAtlasTileStore tileStore) {
        this.dataFolder = dataFolder;
        this.logger = logger;
        this.tileStore = tileStore;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(12))
                .build();
    }

    public byte[] getCachedJsonBytes() {
        return cachedJsonBytes.get();
    }

    public @Nullable PublishOutcome getLastOutcome() {
        return lastOutcome.get();
    }

    public boolean isHttpRunning() {
        return httpServer != null;
    }

    public void updateCachedSnapshot(String json) {
        if (json != null && !json.isBlank()) {
            cachedJsonBytes.set(json.getBytes(StandardCharsets.UTF_8));
        }
    }

    public synchronized void reconfigureHttpServer(LivingAtlasConfig config) {
        stopHttpServer();
        if (!config.enabled() || !config.httpEnabled()) {
            return;
        }
        try {
            InetSocketAddress addr = new InetSocketAddress(config.httpBindHost(), config.httpPort());
            HttpServer server = HttpServer.create(addr, 32);
            String endpointPath = config.httpPath();
            String corsOrigin = config.httpCorsOrigin();

            server.createContext(endpointPath, exchange -> handleHttpSnapshot(exchange, corsOrigin));

            String tilesPrefix = deriveHttpTilesPrefix(endpointPath);
            server.createContext(tilesPrefix, exchange -> handleHttpTile(exchange, tilesPrefix, corsOrigin));

            ExecutorService exec = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "SFU-LivingAtlas-HTTP");
                t.setDaemon(true);
                return t;
            });
            server.setExecutor(exec);
            server.start();
            this.httpServer = server;
            this.httpExecutor = exec;
            logger.info("[LivingAtlas] 唯讀 HTTP 端點已啟動：http://"
                    + config.httpBindHost() + ":" + config.httpPort() + endpointPath
                    + "（圖磚前綴：" + tilesPrefix + "）");
        } catch (Exception e) {
            logger.warning("[LivingAtlas] 無法啟動選用 HTTP 端點（" + config.httpBindHost() + ":" + config.httpPort()
                    + "）：" + e.getMessage());
            stopHttpServer();
        }
    }

    public synchronized void stopHttpServer() {
        HttpServer srv = this.httpServer;
        this.httpServer = null;
        if (srv != null) {
            try {
                srv.stop(0);
            } catch (Throwable ignored) {
            }
        }
        ExecutorService exec = this.httpExecutor;
        this.httpExecutor = null;
        if (exec != null) {
            exec.shutdownNow();
        }
    }

    public CompletableFuture<PublishOutcome> publishAsync(String json, LivingAtlasConfig config, boolean pushGithub) {
        return publishAsync(json, List.of(), config, pushGithub);
    }

    public CompletableFuture<PublishOutcome> publishAsync(
            String json,
            List<TileUpload> dirtyTiles,
            LivingAtlasConfig config,
            boolean pushGithub
    ) {
        updateCachedSnapshot(json);
        List<TileUpload> tilesCopy = dirtyTiles != null ? List.copyOf(dirtyTiles) : List.of();

        return CompletableFuture.supplyAsync(() -> {
            long now = System.currentTimeMillis();
            boolean localOk = false;
            String localPathStr = null;

            if (config.localExportEnabled()) {
                try {
                    Path outPath = writeLocalAtomically(json, config.localExportFile());
                    localOk = true;
                    localPathStr = outPath.toString();
                } catch (Exception e) {
                    logger.warning("[LivingAtlas] 寫入本地快照失敗：" + e.getMessage());
                }
            }

            boolean ghAttempted = false;
            boolean ghOk = false;
            int uploadedTiles = 0;
            String ghMsg = "未啟用 GitHub 推送";

            if (pushGithub) {
                if (!config.githubEnabled()) {
                    ghMsg = "設定中 github-push.enabled 為 false";
                } else if (!config.hasGithubToken()) {
                    ghMsg = "未設定 GitHub Token（可填寫於 living-atlas.yml 或環境變數 " + LivingAtlasConfig.ENV_GITHUB_TOKEN + "）";
                } else if (!config.githubRepo().contains("/")) {
                    ghMsg = "github-push.repo 格式無效（需為 owner/repo）";
                } else {
                    ghAttempted = true;
                    try {
                        ghMsg = pushAtomicToGithubBranch(json, tilesCopy, config);
                        ghOk = true;
                        uploadedTiles = tilesCopy.size();
                    } catch (Exception e) {
                        if (tileStore != null && !tilesCopy.isEmpty()) {
                            tileStore.requeueDirtyTiles(tilesCopy);
                        }
                        ghMsg = "推送失敗：" + sanitizeErrorMessage(e.getMessage(), config.githubToken());
                        logger.warning("[LivingAtlas] GitHub 分支推送失敗：" + ghMsg);
                    }
                }
            }

            PublishOutcome outcome = new PublishOutcome(localOk, localPathStr, ghAttempted, ghOk, uploadedTiles, ghMsg, now);
            lastOutcome.set(outcome);
            return outcome;
        });
    }

    private Path writeLocalAtomically(String json, String relativeFile) throws IOException {
        Path baseDir = dataFolder.toPath().toAbsolutePath().normalize();
        Path target = baseDir.resolve(relativeFile).normalize();
        if (!target.startsWith(baseDir)) {
            throw new IOException("非法匯出路徑（超出插件資料夾範圍）：" + relativeFile);
        }
        Path parent = target.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, json, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return target;
    }

    /**
     * 使用 GitHub Git Data API 以「單一原子 Commit」同步更新 {@code atlas-snapshot.json} 與所有變更 PNG 圖磚：
     * 分支不存在時自動建立純淨孤立分支；已存在時沿用 {@code base_tree} 只覆寫有變動的檔案。
     */
    private String pushAtomicToGithubBranch(
            String json,
            List<TileUpload> dirtyTiles,
            LivingAtlasConfig config
    ) throws IOException, InterruptedException {
        String repo = config.githubRepo().trim();
        String branch = config.githubBranch().trim();
        String snapshotPath = trimLeadingSlash(config.githubPath().trim());
        String token = config.githubToken();

        String encodedBranch = URLEncoder.encode(branch, StandardCharsets.UTF_8);
        String refUrl = GITHUB_API_BASE + "/repos/" + repo + "/git/ref/heads/" + encodedBranch;
        HttpResponse<String> refRes = sendGithubRequest("GET", refUrl, token, null);

        String parentCommitSha = null;
        String baseTreeSha = null;
        boolean branchExists;

        if (refRes.statusCode() == 404) {
            branchExists = false;
        } else if (refRes.statusCode() >= 200 && refRes.statusCode() < 300) {
            branchExists = true;
            parentCommitSha = extractJsonSha(refRes.body());
            if (parentCommitSha == null) {
                throw new IOException("查詢分支 " + branch + " 回應缺少 commit sha");
            }
            HttpResponse<String> commitGet = sendGithubRequest(
                    "GET", GITHUB_API_BASE + "/repos/" + repo + "/git/commits/" + parentCommitSha, token, null);
            if (commitGet.statusCode() < 200 || commitGet.statusCode() >= 300) {
                throw new IOException("查詢分支頭端 commit 回傳 HTTP " + commitGet.statusCode());
            }
            baseTreeSha = extractTreeShaFromCommitJson(commitGet.body());
        } else {
            throw new IOException("查詢分支 " + branch + " 回傳 HTTP " + refRes.statusCode());
        }

        // 1. 建立所有檔案 Blobs（atlas-snapshot.json + dirty PNG tiles）
        List<BlobEntry> blobs = new ArrayList<>(1 + dirtyTiles.size());
        blobs.add(new BlobEntry(snapshotPath, createGitBlob(repo, token, json.getBytes(StandardCharsets.UTF_8))));
        for (TileUpload tile : dirtyTiles) {
            blobs.add(new BlobEntry(tile.relativePath(), createGitBlob(repo, token, tile.pngBytes())));
        }

        // 2. 建立單一 Tree（分支已存在時掛載 base_tree 保留其餘未變動圖磚）
        AtlasModels.JsonBuilder treeBody = new AtlasModels.JsonBuilder().beginObject();
        if (baseTreeSha != null) {
            treeBody.key("base_tree").stringValue(baseTreeSha).comma();
        }
        treeBody.key("tree").beginArray();
        for (int i = 0; i < blobs.size(); i++) {
            if (i > 0) treeBody.comma();
            BlobEntry b = blobs.get(i);
            treeBody.beginObject()
                    .key("path").stringValue(b.path()).comma()
                    .key("mode").stringValue("100644").comma()
                    .key("type").stringValue("blob").comma()
                    .key("sha").stringValue(b.sha())
                    .endObject();
        }
        treeBody.endArray().endObject();

        HttpResponse<String> treeRes = sendGithubRequest(
                "POST", GITHUB_API_BASE + "/repos/" + repo + "/git/trees", token, treeBody.toString());
        if (treeRes.statusCode() != 201) {
            throw new IOException("建立 Git Tree 失敗（HTTP " + treeRes.statusCode() + "）");
        }
        String newTreeSha = extractJsonSha(treeRes.body());
        if (newTreeSha == null) {
            throw new IOException("建立 Git Tree 回應缺少 sha");
        }

        // 3. 建立單一 Commit
        String commitMessage = branchExists
                ? "chore(atlas): update snapshot & " + dirtyTiles.size() + " HD tiles (" + Instant.now() + ")"
                : "chore(atlas): initialize living atlas data branch (" + dirtyTiles.size() + " HD tiles)";

        AtlasModels.JsonBuilder commitBody = new AtlasModels.JsonBuilder()
                .beginObject()
                .key("message").stringValue(commitMessage).comma()
                .key("tree").stringValue(newTreeSha).comma()
                .key("parents").beginArray();
        if (parentCommitSha != null) {
            commitBody.stringValue(parentCommitSha);
        }
        commitBody.endArray().endObject();

        HttpResponse<String> commitRes = sendGithubRequest(
                "POST", GITHUB_API_BASE + "/repos/" + repo + "/git/commits", token, commitBody.toString());
        if (commitRes.statusCode() != 201) {
            throw new IOException("建立 Git Commit 失敗（HTTP " + commitRes.statusCode() + "）");
        }
        String newCommitSha = extractJsonSha(commitRes.body());
        if (newCommitSha == null) {
            throw new IOException("建立 Git Commit 回應缺少 sha");
        }

        // 4. 建立或推進分支 Ref
        if (!branchExists) {
            String createRefBody = new AtlasModels.JsonBuilder()
                    .beginObject()
                    .key("ref").stringValue("refs/heads/" + branch).comma()
                    .key("sha").stringValue(newCommitSha)
                    .endObject()
                    .toString();
            HttpResponse<String> createRefRes = sendGithubRequest(
                    "POST", GITHUB_API_BASE + "/repos/" + repo + "/git/refs", token, createRefBody);
            if (createRefRes.statusCode() != 201) {
                throw new IOException("建立資料分支 refs/heads/" + branch + " 失敗（HTTP " + createRefRes.statusCode() + "）");
            }
            return "已建立獨立資料分支 " + branch + " 並推送快照與 " + dirtyTiles.size() + " 張高清圖磚";
        } else {
            String patchRefBody = new AtlasModels.JsonBuilder()
                    .beginObject()
                    .key("sha").stringValue(newCommitSha).comma()
                    .key("force").boolValue(false)
                    .endObject()
                    .toString();
            HttpResponse<String> patchRes = sendGithubRequest(
                    "PATCH", GITHUB_API_BASE + "/repos/" + repo + "/git/refs/heads/" + encodedBranch, token, patchRefBody);
            if (patchRes.statusCode() < 200 || patchRes.statusCode() >= 300) {
                throw new IOException("推進分支 " + branch + " 失敗（HTTP " + patchRes.statusCode() + "）");
            }
            return "已單筆原子推送至 " + repo + "@" + branch + "（含 " + dirtyTiles.size() + " 張更新圖磚）";
        }
    }

    private String createGitBlob(String repo, String token, byte[] bytes) throws IOException, InterruptedException {
        String contentB64 = Base64.getEncoder().encodeToString(bytes);
        String blobBody = new AtlasModels.JsonBuilder()
                .beginObject()
                .key("content").stringValue(contentB64).comma()
                .key("encoding").stringValue("base64")
                .endObject()
                .toString();
        HttpResponse<String> blobRes = sendGithubRequest(
                "POST", GITHUB_API_BASE + "/repos/" + repo + "/git/blobs", token, blobBody);
        if (blobRes.statusCode() != 201) {
            throw new IOException("建立 Git Blob 失敗（HTTP " + blobRes.statusCode() + "）");
        }
        String sha = extractJsonSha(blobRes.body());
        if (sha == null) {
            throw new IOException("建立 Git Blob 回應缺少 sha");
        }
        return sha;
    }

    private HttpResponse<String> sendGithubRequest(
            String method,
            String url,
            String token,
            @Nullable String jsonBody
    ) throws IOException, InterruptedException {
        HttpRequest.Builder req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + token)
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "SFUtilityBridge-LivingAtlas");

        if ("GET".equals(method)) {
            req.GET();
        } else {
            req.header("Content-Type", "application/json; charset=utf-8");
            req.method(method, HttpRequest.BodyPublishers.ofString(jsonBody != null ? jsonBody : "", StandardCharsets.UTF_8));
        }
        return httpClient.send(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private void handleHttpSnapshot(HttpExchange exchange, String corsOrigin) throws IOException {
        try {
            applyCorsHeaders(exchange, corsOrigin);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            byte[] payload = cachedJsonBytes.get();
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.getResponseHeaders().set("Cache-Control", "public, max-age=60");
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(payload);
            }
        } finally {
            exchange.close();
        }
    }

    private void handleHttpTile(HttpExchange exchange, String prefix, String corsOrigin) throws IOException {
        try {
            applyCorsHeaders(exchange, corsOrigin);
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod()) || tileStore == null) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            String reqPath = exchange.getRequestURI().getPath();
            String sub = reqPath.startsWith(prefix) ? "/" + reqPath.substring(prefix.length()) : "";
            Matcher m = TILE_HTTP_PATH_PATTERN.matcher(sub);
            if (!m.matches()) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            String world = m.group(1);
            int tx = Integer.parseInt(m.group(2));
            int tz = Integer.parseInt(m.group(3));
            byte[] png = tileStore.readTileBytes(world, tx, tz);
            if (png == null) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            exchange.getResponseHeaders().set("Content-Type", "image/png");
            exchange.getResponseHeaders().set("Cache-Control", "public, max-age=300");
            exchange.sendResponseHeaders(200, png.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(png);
            }
        } finally {
            exchange.close();
        }
    }

    private static void applyCorsHeaders(HttpExchange exchange, String corsOrigin) {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", corsOrigin);
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
    }

    static String deriveHttpTilesPrefix(String snapshotPath) {
        int lastSlash = snapshotPath.lastIndexOf('/');
        String parent = lastSlash > 0 ? snapshotPath.substring(0, lastSlash) : "";
        return parent + "/tiles/";
    }

    static @Nullable String extractJsonSha(@Nullable String jsonBody) {
        if (jsonBody == null || jsonBody.isEmpty()) {
            return null;
        }
        Matcher m = JSON_SHA_PATTERN.matcher(jsonBody);
        return m.find() ? m.group(1) : null;
    }

    static @Nullable String extractTreeShaFromCommitJson(@Nullable String commitJson) {
        if (commitJson == null || commitJson.isEmpty()) {
            return null;
        }
        Matcher m = COMMIT_TREE_SHA_PATTERN.matcher(commitJson);
        return m.find() ? m.group(1) : null;
    }

    static String sanitizeErrorMessage(@Nullable String msg, @Nullable String token) {
        if (msg == null || msg.isBlank()) {
            return "未知錯誤";
        }
        if (token != null && !token.isBlank()) {
            return msg.replace(token, "***");
        }
        return msg;
    }

    private static String trimLeadingSlash(String path) {
        String s = path;
        while (s.startsWith("/")) {
            s = s.substring(1);
        }
        return s.isEmpty() ? LivingAtlasConfig.DEFAULT_GITHUB_PATH : s;
    }
}
