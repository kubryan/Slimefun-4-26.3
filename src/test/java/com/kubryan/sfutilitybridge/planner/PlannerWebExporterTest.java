package com.kubryan.sfutilitybridge.planner;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PlannerWebExporterTest {

    private static final String TEST_BASE_URL = "https://example.github.io/Slimefun-4-26.3/";

    @Test
    void survivalYmlWebUrlDefaultsToBuiltInCodexUrl() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/gameplay/survival.yml")) {
            assertNotNull(in, "gameplay/survival.yml must be present in resources");
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            assertEquals(MaterialPlannerManager.DEFAULT_WEB_BASE_URL,
                    yaml.getString("material-planner.web-url", ""));
        }
    }

    @Test
    void normalizeWebBaseUrlValidatesAndFormatsProperly() {
        assertEquals("", MaterialPlannerManager.normalizeWebBaseUrl(null));
        assertEquals("", MaterialPlannerManager.normalizeWebBaseUrl(""));
        assertEquals("", MaterialPlannerManager.normalizeWebBaseUrl("   "));
        assertEquals("", MaterialPlannerManager.normalizeWebBaseUrl("ftp://bad.example/"));
        assertEquals("", MaterialPlannerManager.normalizeWebBaseUrl("javascript:alert(1)"));
        assertEquals("https://kubryan.github.io/Slimefun-4-26.3/",
                MaterialPlannerManager.normalizeWebBaseUrl("https://kubryan.github.io/Slimefun-4-26.3"));
        assertEquals("https://kubryan.github.io/Slimefun-4-26.3/",
                MaterialPlannerManager.normalizeWebBaseUrl("https://kubryan.github.io/Slimefun-4-26.3/#planner?p=old"));
        assertEquals("http://localhost:4173/",
                MaterialPlannerManager.normalizeWebBaseUrl("http://localhost:4173/?foo=bar"));
    }

    @Test
    void webCartUpsertEnforcesMax12AndOverwritesDuplicates() {
        List<PlannerModels.WebCartEntry> cart = new ArrayList<>();
        for (int i = 1; i <= MaterialPlannerManager.MAX_WEB_CART_ITEMS; i++) {
            assertEquals(PlannerModels.CartUpsertResult.ADDED,
                    MaterialPlannerManager.applyWebCartUpsert(cart, "ITEM_" + i, i, PlannerModels.PlanMode.BASE, 1000L + i));
        }
        assertEquals(MaterialPlannerManager.MAX_WEB_CART_ITEMS, cart.size());

        // 第 13 項應被擋下回傳 FULL
        assertEquals(PlannerModels.CartUpsertResult.FULL,
                MaterialPlannerManager.applyWebCartUpsert(cart, "ITEM_13", 1, PlannerModels.PlanMode.BASE, 2000L));
        assertEquals(MaterialPlannerManager.MAX_WEB_CART_ITEMS, cart.size());

        // 已滿狀態下更新既有項目應成功覆蓋並置頂
        assertEquals(PlannerModels.CartUpsertResult.UPDATED,
                MaterialPlannerManager.applyWebCartUpsert(cart, "item_3", 64, PlannerModels.PlanMode.DIRECT, 3000L));
        assertEquals(MaterialPlannerManager.MAX_WEB_CART_ITEMS, cart.size());
        assertEquals("item_3", cart.get(0).targetId());
        assertEquals(64, cart.get(0).targetAmount());
        assertEquals(PlannerModels.PlanMode.DIRECT, cart.get(0).mode());

        // PDC 序列化往返一致
        String raw = MaterialPlannerManager.serializeWebCart(cart);
        List<PlannerModels.WebCartEntry> parsed = MaterialPlannerManager.parseWebCartRaw(raw);
        assertEquals(cart, parsed);
    }

    @Test
    void smallCatalogCartPrefersUncompressedV1ForOldSafariCompatibility() {
        Map<String, String> rm = new LinkedHashMap<>();
        rm.put("SF:REINFORCED_ALLOY_INGOT", "L");
        rm.put("SF:BLISTERING_INGOT_3", "U");

        PlannerWebExporter.ExportItem item = new PlannerWebExporter.ExportItem(
                "SFU_CHUNK_DESTROYER_T5",
                "區塊破壞核心 T5",
                "NETHERITE_BLOCK",
                2,
                PlannerModels.PlanMode.BASE,
                PlannerModels.ResearchStatus.UNLOCKED,
                true,
                rm,
                null,
                List.of(),
                false
        );

        PlannerWebExporter.ExportBundle bundle = PlannerWebExporter.buildExportBundle(
                TEST_BASE_URL, "Kubryan", 1735532000L, List.of(item)
        );

        assertEquals("v1", bundle.encodingPrefix(), "短網址（<= 1500 字元）應優先使用無壓縮 v1.");
        assertEquals(1, bundle.tierUsed());
        assertFalse(bundle.truncated());
        assertTrue(bundle.url().startsWith(TEST_BASE_URL + "#planner?p=v1."));
        assertTrue(bundle.url().length() <= PlannerWebExporter.V1_PREFERRED_MAX_URL_LENGTH);

        String decodedJson = PlannerWebExporter.decodePayloadToJson(bundle.payloadToken());
        JsonObject root = JsonParser.parseString(decodedJson).getAsJsonObject();
        assertEquals(1, root.get("v").getAsInt());
        assertEquals("Kubryan", root.get("p").getAsString());
        JsonObject first = root.getAsJsonArray("i").get(0).getAsJsonObject();
        assertEquals("SFU_CHUNK_DESTROYER_T5", first.get("id").getAsString());
        assertEquals(2, first.get("q").getAsInt());
        assertEquals("B", first.get("m").getAsString());
        assertEquals("U", first.get("r").getAsString());
        assertEquals("L", first.getAsJsonObject("rm").get("SF:REINFORCED_ALLOY_INGOT").getAsString());
        assertFalse(first.has("s"), "圖鑑收錄物品不應附帶多餘快照陣列");
    }

    @Test
    void largeAddonCartSwitchesToCompressedZ1AndDegradesSafelyUnderMaxUrlLength() {
        List<PlannerWebExporter.ExportItem> items = new ArrayList<>();
        for (int idx = 1; idx <= 6; idx++) {
            List<PlannerWebExporter.SnapshotMaterial> mats = new ArrayList<>();
            for (int m = 1; m <= 35; m++) {
                mats.add(new PlannerWebExporter.SnapshotMaterial(
                        "SF:ADDON_CUSTOM_COMPONENT_" + idx + "_" + m,
                        "第三方擴充自訂精密組件第 " + idx + "-" + m + " 號",
                        (long) (m * 17),
                        m % 3 == 0 ? "L" : "U",
                        m == 35 ? "地質開採機產物" : null
                ));
            }
            items.add(new PlannerWebExporter.ExportItem(
                    "ADDON_SUPER_MACHINE_" + idx,
                    "擴充終極反應爐 Mk." + idx,
                    "BEACON",
                    idx,
                    PlannerModels.PlanMode.BASE,
                    PlannerModels.ResearchStatus.LOCKED,
                    false,
                    Map.of(),
                    null,
                    mats,
                    false
            ));
        }

        PlannerWebExporter.ExportBundle bundle = PlannerWebExporter.buildExportBundle(
                TEST_BASE_URL, "BedrockPlayer", 1735532100L, items
        );

        assertEquals("z1", bundle.encodingPrefix(), "超過 1500 字元應自動壓縮為 z1.");
        assertTrue(bundle.url().length() <= PlannerWebExporter.MAX_URL_LENGTH,
                "降級後網址長度不得超過 4000 字元，實際：" + bundle.url().length());

        String decodedJson = PlannerWebExporter.decodePayloadToJson(bundle.payloadToken());
        JsonObject root = JsonParser.parseString(decodedJson).getAsJsonObject();
        assertEquals(6, root.getAsJsonArray("i").size());
        if (bundle.tierUsed() >= 2) {
            assertTrue(bundle.truncated());
        }
    }

    @Test
    void catalogIdsResourceExistsSortedAndMatchesWebCatalogJson() throws Exception {
        Set<String> resourceIds = PlannerWebExporter.getWebCatalogIds();
        assertFalse(resourceIds.isEmpty(), "planner-web-catalog-ids.txt 不得為空");
        assertTrue(resourceIds.contains("SFU_CHUNK_DESTROYER_T5"));
        assertTrue(resourceIds.contains("SFU_WIRELESS_CRAFTING_TERMINAL"));

        // 確認檔案排序且無重複
        Path resourceFile = Path.of("src/main/resources/planner-web-catalog-ids.txt");
        if (Files.exists(resourceFile)) {
            List<String> lines = Files.readAllLines(resourceFile, StandardCharsets.UTF_8).stream()
                    .map(String::trim)
                    .filter(s -> !s.isEmpty() && !s.startsWith("#"))
                    .toList();
            List<String> sortedDistinct = lines.stream().distinct().sorted().toList();
            assertEquals(sortedDistinct, lines, "planner-web-catalog-ids.txt 必須為排序且無重複的大寫 ID");
        }

        // 若工作區存在 web/src/data/catalog.json，比對兩邊 ID 集合 100% 同步（防呆檢查）
        Path catalogJsonPath = Path.of("web/src/data/catalog.json");
        if (Files.exists(catalogJsonPath)) {
            JsonObject catalog = JsonParser.parseString(Files.readString(catalogJsonPath, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            JsonArray items = catalog.getAsJsonArray("items");
            Set<String> webIds = new LinkedHashSet<>();
            for (JsonElement el : items) {
                webIds.add(el.getAsJsonObject().get("id").getAsString().trim().toUpperCase(Locale.ROOT));
            }
            assertEquals(webIds, resourceIds,
                    "planner-web-catalog-ids.txt 與 web/src/data/catalog.json 不同步！請執行 'cd web && npm run extract'");
        }
    }
}
