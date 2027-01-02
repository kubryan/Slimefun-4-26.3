package com.kubryan.sfutilitybridge.atlas;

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
import java.util.Base64;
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
 *     <li>本地原子寫檔：{@code plugins/SFUtilityBridge/atlas/atlas-snapshot.json}</li>
 *     <li>GitHub 獨立資料分支推送（預設 {@code atlas-data}）：使用 {@link HttpClient} 非同步推送，首次自動建立孤立分支，絕不觸動 {@code main}，Log 嚴禁印出 Token。</li>
 *     <li>選用唯讀 HTTP 端點：使用 JDK 內建 {@link HttpServer}（預設關閉），開啟後直接提供記憶體快取快照 JSON。</li>
 * </ul>
 */
public final class LivingAtlasPublisher {

    private static final String GITHUB_API_BASE = "https://api.github.com";
    private static final Pattern JSON_SHA_PATTERN = Pattern.compile("\"sha\"\\s*:\\s*\"([0-9a-fA-F]{40})\"");

    public record PublishOutcome(
            boolean localWritten,
            @Nullable String localPath,
            boolean githubAttempted,
            boolean githubSucceeded,
            String githubMessage,
            long timestampMs
    ) {
    }

    private final File dataFolder;
    private final Logger logger;
    private final HttpClient httpClient;
    private final AtomicReference<byte[]> cachedJsonBytes = new AtomicReference<>("{}".getBytes(StandardCharsets.UTF_8));
    private final AtomicReference<PublishOutcome> lastOutcome = new AtomicReference<>(null);

    private volatile HttpServer httpServer;
    private volatile ExecutorService httpExecutor;

    public LivingAtlasPublisher(File dataFolder, Logger logger) {
        this.dataFolder = dataFolder;
        this.logger = logger;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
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
            HttpServer server = HttpServer.create(addr, 16);
            String endpointPath = config.httpPath();
            String corsOrigin = config.httpCorsOrigin();

            server.createContext(endpointPath, exchange -> handleHttpSnapshot(exchange, corsOrigin));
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
                    + config.httpBindHost() + ":" + config.httpPort() + endpointPath);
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
        updateCachedSnapshot(json);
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
                        ghMsg = pushToGithubBranch(json, config);
                        ghOk = true;
                    } catch (Exception e) {
                        // 嚴禁輸出 Token，僅記錄安全錯誤摘要
                        ghMsg = "推送失敗：" + sanitizeErrorMessage(e.getMessage(), config.githubToken());
                        logger.warning("[LivingAtlas] GitHub 分支推送失敗：" + ghMsg);
                    }
                }
            }

            PublishOutcome outcome = new PublishOutcome(localOk, localPathStr, ghAttempted, ghOk, ghMsg, now);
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
     * 推送快照 JSON 至 GitHub 獨立資料分支（預設 {@code atlas-data}）：
     * 若分支不存在，會透過 Git Data API 建立純淨孤立分支（僅含快照檔，不複製任何原始碼與不觸發 {@code main} CI）。
     */
    private String pushToGithubBranch(String json, LivingAtlasConfig config) throws IOException, InterruptedException {
        String repo = config.githubRepo().trim();
        String branch = config.githubBranch().trim();
        String filePath = trimLeadingSlash(config.githubPath().trim());
        String token = config.githubToken();

        String encodedBranch = URLEncoder.encode(branch, StandardCharsets.UTF_8);
        String refUrl = GITHUB_API_BASE + "/repos/" + repo + "/git/ref/heads/" + encodedBranch;
        HttpResponse<String> refRes = sendGithubRequest("GET", refUrl, token, null);

        if (refRes.statusCode() == 404) {
            bootstrapOrphanBranch(repo, branch, filePath, json, token);
            return "已建立獨立資料分支 " + branch + " 並推送 " + filePath;
        }
        if (refRes.statusCode() < 200 || refRes.statusCode() >= 300) {
            throw new IOException("查詢分支 " + branch + " 回傳 HTTP " + refRes.statusCode());
        }

        String contentsUrl = GITHUB_API_BASE + "/repos/" + repo + "/contents/" + encodePathSegments(filePath);
        HttpResponse<String> existingRes = sendGithubRequest("GET", contentsUrl + "?ref=" + encodedBranch, token, null);
        String existingSha = null;
        if (existingRes.statusCode() == 200) {
            existingSha = extractJsonSha(existingRes.body());
        } else if (existingRes.statusCode() != 404) {
            throw new IOException("查詢既有快照回傳 HTTP " + existingRes.statusCode());
        }

        String contentB64 = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        String commitMsg = "chore(atlas): update living atlas snapshot (" + Instant.now().toString() + ")";

        AtlasModels.JsonBuilder body = new AtlasModels.JsonBuilder();
        body.beginObject()
                .key("message").stringValue(commitMsg).comma()
                .key("content").stringValue(contentB64).comma()
                .key("branch").stringValue(branch);
        if (existingSha != null) {
            body.comma().key("sha").stringValue(existingSha);
        }
        body.endObject();

        HttpResponse<String> putRes = sendGithubRequest("PUT", contentsUrl, token, body.toString());
        if (putRes.statusCode() < 200 || putRes.statusCode() >= 300) {
            throw new IOException("更新快照回傳 HTTP " + putRes.statusCode());
        }
        return "已推送至 " + repo + "@" + branch + "/" + filePath;
    }

    private void bootstrapOrphanBranch(
            String repo,
            String branch,
            String filePath,
            String json,
            String token
    ) throws IOException, InterruptedException {
        String contentB64 = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));

        // 1. 建立 Blob
        String blobBody = new AtlasModels.JsonBuilder()
                .beginObject()
                .key("content").stringValue(contentB64).comma()
                .key("encoding").stringValue("base64")
                .endObject()
                .toString();
        HttpResponse<String> blobRes = sendGithubRequest("POST", GITHUB_API_BASE + "/repos/" + repo + "/git/blobs", token, blobBody);
        if (blobRes.statusCode() != 201) {
            throw new IOException("建立 Git Blob 失敗（HTTP " + blobRes.statusCode() + "）");
        }
        String blobSha = extractJsonSha(blobRes.body());
        if (blobSha == null) {
            throw new IOException("建立 Git Blob 回應缺少 sha");
        }

        // 2. 建立僅含快照檔的 Tree
        String treeBody = new AtlasModels.JsonBuilder()
                .beginObject()
                .key("tree").beginArray()
                .beginObject()
                .key("path").stringValue(filePath).comma()
                .key("mode").stringValue("100644").comma()
                .key("type").stringValue("blob").comma()
                .key("sha").stringValue(blobSha)
                .endObject()
                .endArray()
                .endObject()
                .toString();
        HttpResponse<String> treeRes = sendGithubRequest("POST", GITHUB_API_BASE + "/repos/" + repo + "/git/trees", token, treeBody);
        if (treeRes.statusCode() != 201) {
            throw new IOException("建立 Git Tree 失敗（HTTP " + treeRes.statusCode() + "）");
        }
        String treeSha = extractJsonSha(treeRes.body());
        if (treeSha == null) {
            throw new IOException("建立 Git Tree 回應缺少 sha");
        }

        // 3. 建立無父提交的孤立 Commit
        String commitBody = new AtlasModels.JsonBuilder()
                .beginObject()
                .key("message").stringValue("chore(atlas): initialize living atlas data branch").comma()
                .key("tree").stringValue(treeSha).comma()
                .key("parents").beginArray().endArray()
                .endObject()
                .toString();
        HttpResponse<String> commitRes = sendGithubRequest("POST", GITHUB_API_BASE + "/repos/" + repo + "/git/commits", token, commitBody);
        if (commitRes.statusCode() != 201) {
            throw new IOException("建立初始 Commit 失敗（HTTP " + commitRes.statusCode() + "）");
        }
        String commitSha = extractJsonSha(commitRes.body());
        if (commitSha == null) {
            throw new IOException("建立初始 Commit 回應缺少 sha");
        }

        // 4. 建立分支 Ref
        String refBody = new AtlasModels.JsonBuilder()
                .beginObject()
                .key("ref").stringValue("refs/heads/" + branch).comma()
                .key("sha").stringValue(commitSha)
                .endObject()
                .toString();
        HttpResponse<String> refRes = sendGithubRequest("POST", GITHUB_API_BASE + "/repos/" + repo + "/git/refs", token, refBody);
        if (refRes.statusCode() != 201) {
            throw new IOException("建立資料分支 refs/heads/" + branch + " 失敗（HTTP " + refRes.statusCode() + "）");
        }
    }

    private HttpResponse<String> sendGithubRequest(
            String method,
            String url,
            String token,
            @Nullable String jsonBody
    ) throws IOException, InterruptedException {
        HttpRequest.Builder req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(15))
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
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", corsOrigin);
            exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, OPTIONS");
            exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");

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

    static @Nullable String extractJsonSha(@Nullable String jsonBody) {
        if (jsonBody == null || jsonBody.isEmpty()) {
            return null;
        }
        Matcher m = JSON_SHA_PATTERN.matcher(jsonBody);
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

    private static String encodePathSegments(String path) {
        String[] parts = path.split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('/');
            sb.append(URLEncoder.encode(parts[i], StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return sb.toString();
    }
}
