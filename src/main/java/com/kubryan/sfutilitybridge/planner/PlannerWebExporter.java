package com.kubryan.sfutilitybridge.planner;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * 配方規劃器網頁連結編碼與交付服務（Java 版聊天室卡片 + 基岩版表單／純文字備份）：
 * - 讀取 {@code planner-web-catalog-ids.txt} 區分圖鑑已收錄物品與第三方擴充快照物品
 * - 短網址優先輸出無壓縮 {@code v1.}（<= 1500 字元，相容所有舊版瀏覽器與舊 iOS Safari）
 * - 較長連結自動以 RFC 1950 zlib 壓縮輸出 {@code z1.}，並提供 4000 字元三級安全降級
 */
public final class PlannerWebExporter {

    public static final int PROTOCOL_VERSION = 1;
    public static final int V1_PREFERRED_MAX_URL_LENGTH = 1500;
    public static final int MAX_URL_LENGTH = 4000;
    public static final int TIER2_MAX_SNAPSHOT_MATERIALS = 20;
    public static final String CATALOG_IDS_RESOURCE = "/planner-web-catalog-ids.txt";

    private static final int MAX_PLAYER_NAME_LEN = 32;
    private static final Set<String> WEB_CATALOG_IDS = loadCatalogIds();

    private PlannerWebExporter() {
    }

    public record SnapshotMaterial(
            String token,
            String name,
            long required,
            String researchCode,
            @Nullable String unresolvableReason
    ) {}

    public record ExportItem(
            String id,
            String displayName,
            @Nullable String materialName,
            int amount,
            PlannerModels.PlanMode mode,
            PlannerModels.ResearchStatus researchStatus,
            boolean inCatalog,
            Map<String, String> materialResearch,
            @Nullable String unresolvableReason,
            List<SnapshotMaterial> snapshotMaterials,
            boolean truncated
    ) {
        public ExportItem withSnapshot(List<SnapshotMaterial> nextMaterials, boolean nextTruncated) {
            return new ExportItem(
                    id, displayName, materialName, amount, mode, researchStatus,
                    inCatalog, materialResearch, unresolvableReason, nextMaterials, nextTruncated
            );
        }
    }

    public record ExportBundle(
            String url,
            String payloadToken,
            String encodingPrefix,
            int tierUsed,
            boolean truncated,
            List<ExportItem> items
    ) {}

    public static Set<String> getWebCatalogIds() {
        return WEB_CATALOG_IDS;
    }

    public static boolean isInWebCatalog(@Nullable String slimefunId) {
        if (slimefunId == null || slimefunId.isBlank()) {
            return false;
        }
        return WEB_CATALOG_IDS.contains(slimefunId.trim().toUpperCase(Locale.ROOT));
    }

    /**
     * 啟動時比對由本插件註冊的 Slimefun 物品是否都已同步進 {@code planner-web-catalog-ids.txt}，
     * 有遺漏時輸出非致命警告（執行期仍會自動安全降級為快照模式）。
     */
    public static int warnIfCatalogIdsDrifted(
            SFUtilityBridge plugin,
            List<MaterialPlannerManager.IndexedItem> indexedItems
    ) {
        if (plugin == null || indexedItems == null || indexedItems.isEmpty()) {
            return 0;
        }
        List<String> missing = new ArrayList<>();
        for (MaterialPlannerManager.IndexedItem entry : indexedItems) {
            if (entry == null || entry.item() == null) {
                continue;
            }
            boolean ownedBySfu = false;
            try {
                if (entry.item().getAddon() != null && entry.item().getAddon().getJavaPlugin() == plugin) {
                    ownedBySfu = true;
                }
            } catch (Throwable ignored) {
            }
            if (!ownedBySfu && entry.id().toUpperCase(Locale.ROOT).startsWith("SFU_")) {
                ownedBySfu = true;
            }
            if (ownedBySfu && !isInWebCatalog(entry.id())) {
                missing.add(entry.id());
            }
        }
        if (!missing.isEmpty()) {
            String sample = String.join(", ", missing.subList(0, Math.min(8, missing.size())));
            if (missing.size() > 8) {
                sample += " ...等共 " + missing.size() + " 項";
            }
            plugin.getLogger().warning(
                    "[MaterialPlanner] 偵測到 " + missing.size()
                            + " 項 SFUtilityBridge 物品尚未列入 planner-web-catalog-ids.txt（將自動以快照模式匯出）："
                            + sample + "。請執行 'cd web && npm run extract' 同步資源檔。"
            );
        }
        return missing.size();
    }

    /**
     * 依玩家目前的購物車項目計算研究解鎖狀態與必要之擴充快照，產出可交付之 {@link ExportBundle}。
     */
    @Nullable
    public static ExportBundle exportForPlayer(
            SFUtilityBridge plugin,
            Player player,
            List<PlannerModels.WebCartEntry> entries
    ) {
        MaterialPlannerManager planner = plugin.getMaterialPlannerManager();
        if (planner == null || !planner.isWebExportEnabled() || player == null || entries == null || entries.isEmpty()) {
            return null;
        }

        List<ExportItem> exportItems = new ArrayList<>();
        for (PlannerModels.WebCartEntry entry : entries) {
            if (exportItems.size() >= MaterialPlannerManager.MAX_WEB_CART_ITEMS) {
                break;
            }
            SlimefunItem sf = SlimefunItem.getById(entry.targetId());
            if (sf == null || sf.isDisabled()) {
                continue;
            }
            String sfId = sf.getId();
            String plainName = MaterialKey.stripColors(sf.getItemName());
            if (plainName.isEmpty()) {
                plainName = sfId;
            }
            Material mat = sf.getItem() != null ? sf.getItem().getType() : null;
            String matName = (mat != null && !mat.isAir()) ? mat.name() : null;

            PlannerModels.PlanResult purePlan = RecipeCalculator.calculate(
                    sf,
                    entry.targetAmount(),
                    entry.mode(),
                    Map.of(),
                    item -> planner.resolveResearchStatus(player, item),
                    planner::resolveEquivalentKeys
            );

            boolean inCatalog = isInWebCatalog(sfId);
            Map<String, String> materialResearch = new LinkedHashMap<>();
            List<SnapshotMaterial> snapshotMaterials = new ArrayList<>();

            if (inCatalog) {
                for (PlannerModels.MaterialLine line : purePlan.materials()) {
                    if (line.key().isSlimefun()) {
                        String code = toResearchCode(line.researchStatus());
                        if (!"N".equals(code)) {
                            materialResearch.put("SF:" + line.key().getSlimefunId(), code);
                        }
                    }
                }
            } else {
                for (PlannerModels.MaterialLine line : purePlan.materials()) {
                    String token = line.key().isSlimefun()
                            ? "SF:" + line.key().getSlimefunId()
                            : "VANILLA:" + (line.key().getVanillaMaterial() != null
                                    ? line.key().getVanillaMaterial().name()
                                    : "STONE");
                    snapshotMaterials.add(new SnapshotMaterial(
                            token,
                            line.key().getPlainDisplayName(),
                            line.required(),
                            toResearchCode(line.researchStatus()),
                            line.unresolvable() ? line.unresolvableReason() : null
                    ));
                }
            }

            exportItems.add(new ExportItem(
                    sfId,
                    plainName,
                    matName,
                    entry.targetAmount(),
                    entry.mode(),
                    purePlan.targetResearchStatus(),
                    inCatalog,
                    Collections.unmodifiableMap(materialResearch),
                    purePlan.targetUnresolvable() ? purePlan.targetUnresolvableReason() : null,
                    Collections.unmodifiableList(snapshotMaterials),
                    false
            ));
        }

        if (exportItems.isEmpty()) {
            return null;
        }

        return buildExportBundle(
                planner.getWebBaseUrl(),
                player.getName(),
                Instant.now().getEpochSecond(),
                exportItems
        );
    }

    /**
     * 純資料編碼入口（含三級長度安全降級，不依賴 Bukkit 執行環境，便於單元測試）。
     */
    public static ExportBundle buildExportBundle(
            String webBaseUrl,
            String playerName,
            long epochSeconds,
            List<ExportItem> rawItems
    ) {
        String normalizedBase = MaterialPlannerManager.normalizeWebBaseUrl(webBaseUrl);
        if (normalizedBase.isEmpty()) {
            throw new IllegalArgumentException("Invalid webBaseUrl: " + webBaseUrl);
        }
        if (rawItems == null || rawItems.isEmpty()) {
            throw new IllegalArgumentException("rawItems must not be empty");
        }

        String safePlayer = sanitizePlayerName(playerName);
        List<ExportItem> capped = rawItems.size() > MaterialPlannerManager.MAX_WEB_CART_ITEMS
                ? rawItems.subList(0, MaterialPlannerManager.MAX_WEB_CART_ITEMS)
                : rawItems;

        // Tier 1：完整匯出（圖鑑研究狀態 + 擴充快照全明細）
        EncodedResult tier1 = encodeItems(normalizedBase, safePlayer, epochSeconds, capped);
        if (tier1.url().length() <= MAX_URL_LENGTH) {
            return new ExportBundle(tier1.url(), tier1.token(), tier1.prefix(), 1, false, List.copyOf(capped));
        }

        // Tier 2：擴充快照裁切為需求量前 20 項
        List<ExportItem> tier2Items = new ArrayList<>(capped.size());
        for (ExportItem item : capped) {
            if (!item.inCatalog() && item.snapshotMaterials().size() > TIER2_MAX_SNAPSHOT_MATERIALS) {
                List<SnapshotMaterial> sorted = new ArrayList<>(item.snapshotMaterials());
                sorted.sort(Comparator.comparingLong(SnapshotMaterial::required).reversed()
                        .thenComparing(SnapshotMaterial::name, String.CASE_INSENSITIVE_ORDER));
                tier2Items.add(item.withSnapshot(
                        Collections.unmodifiableList(new ArrayList<>(sorted.subList(0, TIER2_MAX_SNAPSHOT_MATERIALS))),
                        true
                ));
            } else {
                tier2Items.add(item);
            }
        }
        EncodedResult tier2 = encodeItems(normalizedBase, safePlayer, epochSeconds, tier2Items);
        if (tier2.url().length() <= MAX_URL_LENGTH) {
            boolean anyTruncated = tier2Items.stream().anyMatch(ExportItem::truncated);
            return new ExportBundle(tier2.url(), tier2.token(), tier2.prefix(), 2, anyTruncated, Collections.unmodifiableList(tier2Items));
        }

        // Tier 3：省略擴充快照材料明細，保留品項摘要與研究狀態
        List<ExportItem> tier3Items = new ArrayList<>(capped.size());
        for (ExportItem item : capped) {
            if (!item.inCatalog() && !item.snapshotMaterials().isEmpty()) {
                tier3Items.add(item.withSnapshot(List.of(), true));
            } else {
                tier3Items.add(item);
            }
        }
        EncodedResult tier3 = encodeItems(normalizedBase, safePlayer, epochSeconds, tier3Items);
        return new ExportBundle(tier3.url(), tier3.token(), tier3.prefix(), 3, true, Collections.unmodifiableList(tier3Items));
    }

    /**
     * Java 版交付：關閉選單並發送含【點此開啟】與【複製連結】按鈕的聊天室卡片。
     */
    public static boolean sendJavaWebLink(
            SFUtilityBridge plugin,
            Player player,
            List<PlannerModels.WebCartEntry> entries
    ) {
        ExportBundle bundle = exportForPlayer(plugin, player, entries);
        if (bundle == null) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.75f);
            player.sendMessage(BaseMenu.colorizeItemText("&c[網頁規劃] 目前購物車內沒有可匯出的有效 Slimefun 物品。"));
            return false;
        }

        player.closeInventory();
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75f, 1.25f);

        Component bar = Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GOLD);
        player.sendMessage(bar);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&6&l🌐 SFUtilityBridge 網頁配方規劃連結 &7（共 &f" + bundle.items().size() + " &7項）"
        ));

        int idx = 1;
        for (ExportItem item : bundle.items()) {
            String snapshotTag = item.inCatalog() ? "" : " &8| &d擴充快照";
            player.sendMessage(BaseMenu.colorizeItemText(
                    "  &e" + idx++ + ". &f" + item.displayName()
                            + " &e×" + item.amount()
                            + " &8（&b" + item.mode().label()
                            + " &8| " + item.researchStatus().javaBadge()
                            + snapshotTag + "&8）"
            ));
        }

        Component openBtn = Component.text("  [🌐 點此開啟網頁規劃器]", NamedTextColor.GREEN, TextDecoration.BOLD)
                .clickEvent(ClickEvent.openUrl(bundle.url()))
                .hoverEvent(HoverEvent.showText(Component.text("點擊於瀏覽器開啟並記錄此清單（將自動儲存至網頁側欄）", NamedTextColor.YELLOW)));

        Component copyBtn = Component.text("   [📋 複製連結]", NamedTextColor.AQUA, TextDecoration.BOLD)
                .clickEvent(ClickEvent.copyToClipboard(bundle.url()))
                .hoverEvent(HoverEvent.showText(Component.text("點擊複製完整網址到剪貼簿", NamedTextColor.GRAY)));

        player.sendMessage(Component.empty().append(openBtn).append(copyBtn));

        if (bundle.truncated()) {
            String note = bundle.tierUsed() >= 3
                    ? "&e⚠ 因擴充物品材料過多，為符合網址安全上限已略過部分擴充快照明細（仍保留品項名稱、數量與研究狀態）。"
                    : "&e⚠ 因擴充物品材料較多，部分擴充快照已自動精簡為需求量前 " + TIER2_MAX_SNAPSHOT_MATERIALS + " 項材料。";
            player.sendMessage(BaseMenu.colorizeItemText(note));
        }

        player.sendMessage(bar);
        return true;
    }

    /**
     * 基岩版交付用純文字備份訊息（搭配 BedrockPlannerForms 的預填 CustomForm 複製框一起使用）。
     */
    public static void sendBedrockChatBackup(Player player, ExportBundle bundle) {
        if (player == null || bundle == null) {
            return;
        }
        player.sendMessage(BaseMenu.colorizeItemText("&6&l🌐 [網頁配方規劃] &7共 &f" + bundle.items().size() + " &7項物品（已同步開啟複製視窗）："));
        int idx = 1;
        for (ExportItem item : bundle.items()) {
            String snapshotTag = item.inCatalog() ? "" : " &8| &d擴充快照";
            player.sendMessage(BaseMenu.colorizeItemText(
                    "  &e" + idx++ + ". &f" + item.displayName()
                            + " &e×" + item.amount()
                            + " &8（&b" + item.mode().label()
                            + " &8| " + item.researchStatus().javaBadge()
                            + snapshotTag + "&8）"
            ));
        }
        if (bundle.truncated()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e⚠ 部分第三方擴充快照已依網址長度上限自動精簡。"));
        }
        player.sendMessage(Component.text(bundle.url(), NamedTextColor.AQUA));
    }

    private record EncodedResult(String url, String token, String prefix) {}

    private static EncodedResult encodeItems(
            String normalizedBase,
            String safePlayer,
            long epochSeconds,
            List<ExportItem> items
    ) {
        JsonObject root = new JsonObject();
        root.addProperty("v", PROTOCOL_VERSION);
        root.addProperty("p", safePlayer);
        root.addProperty("t", epochSeconds);

        JsonArray arr = new JsonArray();
        for (ExportItem item : items) {
            JsonObject obj = new JsonObject();
            obj.addProperty("id", item.id());
            obj.addProperty("q", item.amount());
            obj.addProperty("m", item.mode() == PlannerModels.PlanMode.DIRECT ? "D" : "B");
            obj.addProperty("r", toResearchCode(item.researchStatus()));

            if (item.inCatalog()) {
                if (item.materialResearch() != null && !item.materialResearch().isEmpty()) {
                    JsonObject rm = new JsonObject();
                    for (Map.Entry<String, String> e : item.materialResearch().entrySet()) {
                        if (!"N".equals(e.getValue())) {
                            rm.addProperty(e.getKey(), e.getValue());
                        }
                    }
                    if (!rm.isEmpty()) {
                        obj.add("rm", rm);
                    }
                }
            } else {
                obj.addProperty("n", item.displayName());
                if (item.materialName() != null && !item.materialName().isBlank()) {
                    obj.addProperty("mat", item.materialName());
                }
                if (item.unresolvableReason() != null && !item.unresolvableReason().isBlank()) {
                    obj.addProperty("ur", item.unresolvableReason());
                }
                if (item.snapshotMaterials() != null && !item.snapshotMaterials().isEmpty()) {
                    JsonArray snapArr = new JsonArray();
                    for (SnapshotMaterial sm : item.snapshotMaterials()) {
                        JsonArray row = new JsonArray();
                        row.add(sm.token());
                        row.add(sm.name());
                        row.add(sm.required());
                        row.add(sm.researchCode());
                        if (sm.unresolvableReason() != null && !sm.unresolvableReason().isBlank()) {
                            row.add(sm.unresolvableReason());
                        }
                        snapArr.add(row);
                    }
                    obj.add("s", snapArr);
                }
                if (item.truncated()) {
                    obj.addProperty("tr", true);
                }
            }
            arr.add(obj);
        }
        root.add("i", arr);

        byte[] utf8 = root.toString().getBytes(StandardCharsets.UTF_8);
        String v1Token = "v1." + Base64.getUrlEncoder().withoutPadding().encodeToString(utf8);
        String v1Url = normalizedBase + "#planner?p=" + v1Token;

        // 短網址（<= 1500 字元）一律優先輸出無壓縮 v1.，確保所有舊版瀏覽器與舊 iOS Safari 零門檻開啟
        if (v1Url.length() <= V1_PREFERRED_MAX_URL_LENGTH) {
            return new EncodedResult(v1Url, v1Token, "v1");
        }

        byte[] compressed = zlibCompress(utf8);
        String z1Token = "z1." + Base64.getUrlEncoder().withoutPadding().encodeToString(compressed);
        String z1Url = normalizedBase + "#planner?p=" + z1Token;

        if (z1Url.length() < v1Url.length()) {
            return new EncodedResult(z1Url, z1Token, "z1");
        }
        return new EncodedResult(v1Url, v1Token, "v1");
    }

    static byte[] zlibCompress(byte[] input) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            deflater.setInput(input);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, input.length / 2));
            byte[] buf = new byte[1024];
            while (!deflater.finished()) {
                int count = deflater.deflate(buf);
                if (count > 0) {
                    out.write(buf, 0, count);
                } else if (deflater.needsInput()) {
                    break;
                }
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    /** 供單元測試驗證 v1./z1. 編碼往返正確性 */
    static String decodePayloadToJson(String token) {
        if (token == null || token.length() < 4) {
            throw new IllegalArgumentException("Invalid payload token");
        }
        String prefix = token.substring(0, 3);
        byte[] raw = Base64.getUrlDecoder().decode(token.substring(3));
        if ("v1.".equals(prefix)) {
            return new String(raw, StandardCharsets.UTF_8);
        }
        if ("z1.".equals(prefix)) {
            Inflater inflater = new Inflater();
            try {
                inflater.setInput(raw);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                while (!inflater.finished()) {
                    int count = inflater.inflate(buf);
                    if (count > 0) {
                        out.write(buf, 0, count);
                    } else if (inflater.needsInput() || inflater.needsDictionary()) {
                        break;
                    }
                }
                return out.toString(StandardCharsets.UTF_8);
            } catch (DataFormatException ex) {
                throw new IllegalArgumentException("Failed to inflate z1 payload", ex);
            } finally {
                inflater.end();
            }
        }
        throw new IllegalArgumentException("Unsupported payload prefix: " + prefix);
    }

    public static String toResearchCode(@Nullable PlannerModels.ResearchStatus status) {
        if (status == null) {
            return "N";
        }
        return switch (status) {
            case UNLOCKED -> "U";
            case LOCKED -> "L";
            case NONE -> "N";
        };
    }

    private static String sanitizePlayerName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return "Player";
        }
        String cleaned = MaterialKey.stripColors(raw).replaceAll("[\\r\\n\\t]", "").trim();
        if (cleaned.isEmpty()) {
            return "Player";
        }
        return cleaned.length() > MAX_PLAYER_NAME_LEN ? cleaned.substring(0, MAX_PLAYER_NAME_LEN) : cleaned;
    }

    private static Set<String> loadCatalogIds() {
        Set<String> ids = new LinkedHashSet<>();
        try (InputStream in = PlannerWebExporter.class.getResourceAsStream(CATALOG_IDS_RESOURCE)) {
            if (in == null) {
                return Set.of();
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                        ids.add(trimmed.toUpperCase(Locale.ROOT));
                    }
                }
            }
        } catch (IOException ignored) {
            return Set.of();
        }
        return Collections.unmodifiableSet(ids);
    }
}
