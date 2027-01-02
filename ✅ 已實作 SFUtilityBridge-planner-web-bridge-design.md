# SFUtilityBridge 配方規劃器 × 網頁圖鑑連動設計文件（v2 修訂版）（✅ 已實作）

- **結案日期**：2027-01-02
- **端到端驗證結果**：
  - [x] **Java 單元測試**：`.\gradlew.bat test --tests "com.kubryan.sfutilitybridge.planner.*" --no-daemon` 通過（`PlannerWebExporterTest`、`PlannerAddonCompatTest`）
  - [x] **前端提取與建置**：`npm ci`＋`npm run build` 通過（258 項物品、227 可拆解配方、0 筆 `NaN`/`undefined`/佔位文案、`planner-web-catalog-ids.txt` 258/258 `git diff --exit-code == 0`）
  - [x] **跨語言編解碼＋舊 Safari 回退**：`v1.` 與 `z1.`（RFC 1950 zlib）於原生 `DecompressionStream` 與 `fflate.unzlibSync` 回退皆正確解碼，16 筆超限合併淘汰最舊紀錄驗證通過
  - [x] **實機 Chrome 瀏覽器 QA（0 console error）**：
    - 桌面 1280×800：空白 `localStorage` 直接無彈窗匯入、`#planner` Hash 自動清理、研究徽章與第三方擴充快照（`無盡錠`）材料表正常渲染、重整持久化無重彈
    - 15+2 超限合併：原生 `<dialog>` 準確預警將淘汰最舊項目 `舊紀錄_14`，點擊「合併加入」後精確保留 16 筆且新匯入置頂
    - 手機 375×812：`scrollWidth === innerWidth === 375`，零橫向捲動
  - [x] **設定備註**：現行 `gameplay/survival.yml` 之 `material-planner.web-url` 預設指向官方圖鑑站 `"https://kubryan.github.io/Slimefun-4-26.3/"`（改為空字串 `""` 即可停用網頁購物車與連結入口）

> **目標**：讓 Java 版與基岩版玩家在遊戲內透過「配方規劃器」挑選多個目標物品、設定數量與拆解模式後，按下「完成並產生網頁連結」，即可取得指向靜態圖鑑站的個人規劃連結；點開網頁後自動解讀、記錄（`localStorage`）並逐筆顯示玩家所要的物品、研究解鎖狀態與完整材料清單（包含第三方擴充插件物品）。

---

## 1. 系統總覽與核心設計決策

| 面向 | 決策 | 原因 |
| :--- | :--- | :--- |
| **支援端別** | **Java 版與基岩版（Floodgate / Geyser）雙端支援** | 遵守 SFUtilityBridge「基岩版／手機觸控完全友好」核心原則；Java 走聊天室可點連結＋箱子 GUI，基岩走原生 Form 表單＋預填可複製網址輸入框 |
| **預設啟用狀態** | `material-planner.web-url` **預設留空 `""`（預設關閉）** | 遵守大型聯動功能預設關閉原則；避免第三方服主安裝 SFU 後被強制導向作者個人 GitHub Pages，由各服主自行部署並填入網址啟用 |
| **資料傳輸架構** | **純靜態 GitHub Pages ＋ Hash 壓縮負載 (`#planner?p=...`)** | 零後端、免費、免開埠、免反代、不依賴伺服器上線即可查閱 |
| **雙端持久化** | 遊戲端存玩家 **PDC**（上限 12 項，重登不遺失）；網頁端存瀏覽器 **`localStorage`**（上限 16 筆） | 遊戲內按完成後仍保留購物車方便微調（可手動清空）；網頁重開也能保留紀錄 |
| **多物品呈現模式** | 逐筆匯入網頁左側 **「已儲存規劃」**，一次單獨計算目前選中品項（不跨品項合併材料） | 與遊戲內及現有網頁規劃器操作模型完全一致，互動直覺 |
| **第三方擴充相容** | **混合快照模式（Hybrid Snapshot）** | 網站已收錄的 233 項享完整互動配方樹與貼圖；未收錄的擴充物品由伺服器預算材料並壓縮帶入，絕不空白或報錯 |
| **網頁既有紀錄處理** | 瀏覽器已有紀錄時跳出原生 `<dialog>` 確認：**合併加入**（含明確 16 筆上限淘汰預警）或 **覆蓋取代** | 避免靜默蓋掉或靜默截斷玩家原本在網頁手動整理好的規劃清單 |
| **舊版瀏覽器相容** | Java 端短網址優先輸出無壓縮 `v1.`（`<= 1500` 字元）；網頁端對 `z1.` 偵測 `DecompressionStream` 並附輕量純 JS 回退（支援舊版 iOS Safari） | 確保舊 iPhone / iPad Safari（< 16.4）與所有現代桌面／行動瀏覽器皆可正常開啟 |

### 端到端資料流

```mermaid
flowchart LR
    A["Java PlannerResultMenu<br/>或 Bedrock openPlannerResultForm"] -->|"點「加入購物車」"| B["玩家 PDC 購物車<br/>(上限 12 項，同品覆蓋)"]
    B -->|"Java 購物車頁（含單擊移除模式）<br/>或 Bedrock 購物車原生表單"| C["檢視・微調・單擊移除・清空"]
    A -->|"點「完成並產生連結」"| D["PlannerWebExporter<br/>研究狀態 + 擴充快照 + v1/z1 編碼"]
    C -->|"點「完成並產生連結」"| D
    D -->|"Java 玩家"| E1["關閉 GUI + 聊天室卡片<br/>【開啟網頁】＋【複製連結】"]
    D -->|"基岩版玩家"| E2["CustomForm 預填網址框（一鍵全選複製）<br/>＋ 聊天室純文字備份"]
    E1 -->|"瀏覽器開啟 #planner?p=..."| F["web/ plannerBridge.js<br/>v1 / z1 解碼（含舊 Safari 回退）"]
    E2 -->|"手動貼上開啟 #planner?p=..."| F
    F -->|"已有 localStorage 紀錄?"| G{"確認彈窗<br/>合併加入（含超限預警）/ 覆蓋取代"}
    F -->|"尚無紀錄"| H["自動寫入 localStorage<br/>並選中第 1 項顯示"]
    G --> H
    H --> I["plannerView.js<br/>標示玩家名・研究解鎖狀態・互動配方/快照表"]
```

---

## 2. 遊戲內設計（Java 版＋基岩版雙端）

### 2.1 設定檔擴充 — `src/main/resources/gameplay/survival.yml`

在既有 `material-planner` 區塊下新增網址設定，**預設留空停用**：

```yaml
material-planner:
  enabled: true
  # 網頁版圖鑑與規劃器網址前綴（預設留空＝停用遊戲內購物車與網頁連結入口）
  # 伺服器主部署圖鑑站後請自行填入，例如："https://你的帳號.github.io/Slimefun-4-26.3/"
  web-url: ""
```

- 當 `web-url` 為空字串或空白時，`MaterialPlannerManager.isWebExportEnabled()` 回傳 `false`，Java 箱子選單與基岩原生表單皆**完全隱藏**購物車與產生連結按鈕，對未啟用網站的伺服器零干擾。

### 2.2 資料模型與 PDC 持久化

1. **`PlannerModels.java`** 新增不可變 record：
   ```java
   public record WebCartEntry(
           String targetId,
           int targetAmount,
           PlanMode mode,
           long addedAtMs
   ) {}
   ```
2. **`MaterialPlannerManager.java`** 擴充：
   - 新增常數 `public static final int MAX_WEB_CART_ITEMS = 12;`
   - 新增 PDC 鍵 `planner_web_cart`（格式沿用 `savedPlansKey` 的單行管線分隔：`targetId|amount|mode|addedAtMs\n...`，零額外序列化依賴）
   - 新增配置讀取 `private String webBaseUrl;`（於 `reload()` 讀取 `material-planner.web-url`，若非空則正規化結尾斜線並驗證 `http://` 或 `https://` 前綴）
   - 提供 Java 與基岩版共用方法：
     - `boolean isWebExportEnabled()`（`isFeatureEnabled()` 且 `webBaseUrl` 為有效 HTTP(S) 網址）
     - `String getWebBaseUrl()`
     - `List<PlannerModels.WebCartEntry> getWebCart(Player player)`
     - `Optional<PlannerModels.WebCartEntry> findWebCartEntry(Player player, String targetId)`
     - `AddCartResult upsertWebCartItem(Player player, String targetId, int amount, PlannerModels.PlanMode mode)`
       - 回傳列舉：`ADDED`、`UPDATED`、`FULL`、`INVALID`
       - 若購物車已有相同 `targetId`（不分大小寫），直接覆蓋更新為最新 `amount`、`mode` 與 `addedAtMs` 並移至最前
       - 若未存在且已達 12 項，回傳 `FULL`
     - `boolean removeWebCartItem(Player player, String targetId)`
     - `void clearWebCart(Player player)`

### 2.3 Java 版箱子 GUI 改動（零格位衝突＋純左鍵友善）

#### A. 規劃器首頁 — `PlannerHomeMenu.java`

- 當 `isWebExportEnabled()` 為 `true` 時，將第 2 排 3 顆按鈕改為對稱 4 顆（`10, 12, 14, 16`）；停用時維持原位（`11, 13, 15`）。已保存規劃 16 格（`20, 24, 28..34, 37..43`）完全不動：

| Slot | 按鈕 | 說明 |
| :--- | :--- | :--- |
| `10` | 搜尋 Slimefun 物品 (`COMPASS`) | 原功能 |
| `12` | 依 Slimefun 分類瀏覽 (`BOOKSHELF`) | 原功能 |
| `14` | 搜尋歷史紀錄 (`CLOCK`) | 原功能 |
| `16` | **🛒 網頁規劃購物車 (`N/12`)** (`CHEST_MINECART`) | 僅在 `isWebExportEnabled()` 時顯示；Lore 預覽前 5 項品名與數量；點擊開啟 `PlannerWebCartMenu` |

#### B. 單品規劃結果頁 — `PlannerResultMenu.java`

於第 6 排兩側空位（slot `47`、`51`）新增兩顆按鈕（僅在 `isWebExportEnabled()` 時顯示），不影響翻頁（`45`/`53`）與返回（`48`/`50`）：

| Slot | 按鈕 | 行為 |
| :--- | :--- | :--- |
| `47` | **🛒 加入網頁購物車** / **🛒 更新購物車（已在車內）** (`CHEST_MINECART`，已在車內加附魔光澤) | 呼叫 `upsertWebCartItem(viewer, target.getId(), targetAmount, mode)`，播放提示音並刷新按鈕狀態 |
| `51` | **🌐 完成並產生網頁連結** (`FILLED_MAP`) | 若購物車已有品項 → 匯出整個購物車；若購物車為空 → 貼心自動將目前檢視品項加入購物車並匯出（一步完成）；若購物車非空但目前檢視品未在車內，Lore 明確提醒「不含當前項目，如需包含請先點左側加入」 |

#### C. 新增獨立購物車管理頁 — `PlannerWebCartMenu.java`（54 格，支援純單擊操作）

| 區域 / Slot | 內容 | 互動（完全相容單鍵／觸控） |
| :--- | :--- | :--- |
| Slot `4` | 購物車摘要 (`FILLED_MAP`) | 顯示 `N / 12` 項、目前點擊模式、說明「產生連結後清單會保留方便隨時增減」 |
| 中央 12 格 (`19..25`, `28..32`) | 已選品項圖示 | 顯示名稱、`×數量`、模式（`BASE`/`DIRECT`）、研究狀態、是否為擴充快照。<br/>• **編輯模式（預設）**：**單擊左鍵**開回 `PlannerResultMenu` 微調數量與模式（返回鍵回購物車）；Java 版仍支援**右鍵捷徑**直接移出<br/>• **單擊移除模式**：**單擊左鍵**直接將該品項移出購物車（完全不依賴右鍵！） |
| Slot `46` | **🛠 互動模式切換** (`LEVER` / `SHEARS`) | 在「點選微調」與「**單擊直接移出（觸控／單鍵友善）**」之間切換，移除模式啟用時亮附魔光澤與紅字標題 |
| Slot `47` | **🗑 清空購物車** (`RED_DYE`) | 清空玩家 PDC 購物車並刷新頁面 |
| Slot `49` | **🌐 完成並產生網頁連結** (`LIME_DYE`，非空加附魔光澤) | 呼叫 `PlannerWebExporter.sendWebLink(plugin, viewer, cart)` 並關閉選單 |
| Slot `51` | **⬅ 返回規劃器首頁** (`ARROW`) | 返回 `PlannerHomeMenu` |

### 2.4 基岩版原生表單路徑 — `BedrockPlannerForms.java`

遵守基岩版／手機觸控完全友好原則，當 `planner.isWebExportEnabled()` 為 `true` 時，同步在原生 Floodgate/Cumulus 表單提供完整體驗（無須任何右鍵或箱子 GUI）：

1. **`openPlannerHomeForm`**：於清單新增按鈕 `§b§l[網頁] 網頁規劃購物車 §7(N/12)§r\n§8管理已選品項並產生網頁連結`，點擊進入 `openPlannerWebCartForm`。
2. **`openPlannerResultForm`**：新增兩顆按鈕：
   - `§a§l[購物車] 加入／更新網頁購物車`（若已在車內顯示目前車內數量；點擊後寫入 PDC 並刷新結果表單）。
   - `§b§l[網頁] 完成並產生網頁連結`（規則與 Java 一致：車空則納入當前項並匯出，車非空則匯出全車）。
3. **新增 `openPlannerWebCartForm` & `openPlannerWebCartItemActionForm`**：
   - `SimpleForm` 列出購物車內全部品項（名稱、`×數量`、模式、研究狀態）。
   - 單擊任一品項開啟動作表單：`調整數量／模式`（跳回 `openPlannerResultForm`）、`移出購物車`、`返回購物車`。
   - 表單底部提供：`🌐 完成並產生網頁連結`、`🗑 清空購物車`、`返回規劃器首頁`。
4. **基岩版連結交付方式（解決基岩聊天室不支援點擊開網頁限制）**：
   - Minecraft 基岩版客戶端不支援 Java 的 `ClickEvent.openUrl`，因此呼叫既有 `BedrockFormSupport.sendCustomInputForm(...)` 彈出原生 `CustomForm`，將產生的完整網址**預填於輸入框 `defaultValue`**（標題提示「請全選複製下方網址並貼到瀏覽器開啟」），讓手機／平板／Windows 基岩玩家可直接全選複製；同時在聊天室輸出一份純文字網址與品項摘要作為備份。

### 2.5 Java 版完成後的聊天室卡片（Adventure Component）

按下「完成並產生網頁連結」後，立即 `viewer.closeInventory()`、播放成功音效，並送出僅該玩家可見的聊天室卡片：

```text
━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
🌐 SFUtilityBridge 網頁配方規劃連結（共 3 項）
  1. 區塊破壞核心 T5 ×2（基礎材料｜✔ 已解鎖）
  2. 無線合成終端 ×1（基礎材料｜✔ 已解鎖）
  3. 無盡錠 ×4（基礎材料｜✖ 未解鎖｜擴充快照）
  [🌐 點此開啟網頁規劃器]   [📋 複製連結]
━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
```

- `[🌐 點此開啟網頁規劃器]`：`ClickEvent.openUrl(url)` + `HoverEvent.showText("點擊於瀏覽器開啟並記錄此清單")`
- `[📋 複製連結]`：`ClickEvent.copyToClipboard(url)` + `HoverEvent.showText("點擊複製完整網址到剪貼簿")`
- 若觸發網址長度精簡降級，多附一行黃字提示說明部分擴充快照已精簡。

---

## 3. 連結編碼協定、混合快照與同步防呆

### 3.1 圖鑑 ID 清單同步與三層防呆機制

- 在 `web/scripts/extract-data.mjs` 建置圖鑑時，同步輸出排序且去重的純文字檔 `src/main/resources/planner-web-catalog-ids.txt`（每行一個大寫 Slimefun ID，目前 233 行、約 4 KB）。
- 新增 `PlannerWebExporter.java` 載入此清單至不可變 `Set<String>`：
  - **命中清單（圖鑑已收錄）**：僅送目標參數＋該配方 Slimefun 材料研究狀態表 `rm`，體積極小。
  - **未命中清單（第三方擴充或未收錄物品）**：伺服器端呼叫 `RecipeCalculator.calculate(sf, qty, mode, Map.of(), ...)`（**傳入空背包**，純算配方需求、不外洩個人庫存），將材料表壓縮進快照欄位 `s`。
  - **安全降級與前後相容**：即便清單暫時過期，漏列的新物品在執行期只會自動降級成「快照模式」照常顯示（不會報錯或消失）；網頁端一律優先查 `engine.getItem(id)`，一旦網站更新收錄，舊連結也會自動升級為完整互動配方樹。
- **三層過期防呆**：
  1. **CI 強制比對（`.github/workflows/deploy-web.yml`）**：執行 `npm run build` 重新生成清單後，執行 `git diff --exit-code src/main/resources/planner-web-catalog-ids.txt`，若清單未同步立即在 CI 報錯提醒提交更新。
  2. **Gradle 單元測試比對（`PlannerWebExporterTest`）**：測試檢查 `planner-web-catalog-ids.txt` 存在、非空、已排序無重複，且當工作區存在 `web/src/data/catalog.json` 時，驗證兩邊 ID 集合 100% 一致（純改 Java 忘記同步網頁時 `./gradlew test` 立即抓出）。
  3. **伺服器啟動檢查（`PlannerWebExporter`）**：僅在 `isWebExportEnabled()` 為 `true` 且 Slimefun 載入完成後，比對所有由 `SFUtilityBridge` 註冊的 Slimefun 物品 ID 是否都在 `planner-web-catalog-ids.txt` 中；若有遺漏，輸出單行非致命 `WARNING` 日誌提醒服主／開發者重新執行 `web` 建置同步。

### 3.2 Payload JSON Schema（`v = 1`）

```json
{
  "v": 1,
  "p": "Kubryan",
  "t": 1735532000,
  "i": [
    {
      "id": "SFU_CHUNK_DESTROYER_T5",
      "q": 2,
      "m": "B",
      "r": "U",
      "rm": {
        "SF:REINFORCED_ALLOY_INGOT": "L",
        "SF:BLISTERING_INGOT_3": "U"
      }
    },
    {
      "id": "INFINITY_INGOT",
      "n": "無盡錠",
      "mat": "NETHERITE_INGOT",
      "q": 4,
      "m": "B",
      "r": "L",
      "s": [
        ["SF:VOID_INGOT", "虛空錠", 4, "L"],
        ["VANILLA:DIAMOND", "Diamond", 32, "N"]
      ]
    }
  ]
}
```

| 欄位 | 類型 | 說明 |
| :--- | :--- | :--- |
| `v` | `int` | 協定版本，固定 `1` |
| `p` | `string` | 玩家名稱（限長 32 字元） |
| `t` | `long` | 匯出時間（Unix 秒） |
| `i` | `array` | 購物車項目陣列（1～12 筆） |
| `i[].id` | `string` | Slimefun Item ID |
| `i[].q` | `int` | 目標數量（`1..10000`） |
| `i[].m` | `string` | `"B"` = `BASE`、`"D"` = `DIRECT` |
| `i[].r` | `string` | 目標研究狀態：`"U"` = 已解鎖、`"L"` = 未解鎖、`"N"` = 無研究需求 |
| `i[].rm` | `object?` | （圖鑑物品選填）子材料研究狀態表，僅記錄 `"U"` 與 `"L"`（省略 `"N"` 省空間） |
| `i[].n` | `string?` | （快照物品必填）去色碼顯示名稱 |
| `i[].mat` | `string?` | （快照物品選填）Bukkit `Material.name()`，供網頁套用對應原版外觀圖示 |
| `i[].ur` | `string?` | （目標無法拆解時選填）無法拆解原因 |
| `i[].s` | `array?` | （快照物品選填）伺服器預算材料列 `[token, plainName, required, researchCode, unresolvableReason?]` |
| `i[].tr` | `boolean?` | （網址超長降級時選填）標記快照材料列已截斷或略過 |

### 3.3 壓縮編碼、舊版 Safari 友善閾值與網址安全上限

- **格式**：`<web-url>#planner?p=<prefix>.<base64url>`
  - **`v1.<base64url>`（無壓縮 UTF-8 JSON）**：**優先使用條件** — 只要整條 `v1.` 網址長度 `<= 1500` 字元（幾乎涵蓋所有 1～12 項純圖鑑物品購物車），Java 端**直接輸出 `v1.`**，完全不依賴任何瀏覽器解壓 API，確保最老舊的手機瀏覽器也能零阻礙開啟。
  - **`z1.<base64url>`（RFC 1950 `zlib` 壓縮）**：僅當 `v1.` 網址超過 `1500` 字元（例如帶入多項大型第三方擴充快照）且 `Deflater(BEST_COMPRESSION)` 確實更短時切換為 `z1.`。
- **網址長度三級保護（`MAX_URL_LENGTH = 4000` 字元）**：
  1. **Tier 1（正常）**：完整攜帶所有圖鑑研究表 `rm` 與擴充快照 `s`。
  2. **Tier 2（超長精簡）**：若 `z1.` 仍超過 `4000` 字元，將擴充快照 `s` 依需求量降序裁切保留前 20 項並標記 `tr: true`。
  3. **Tier 3（極端保底）**：若仍超過 `4000` 字元，省略擴充快照 `s` 陣列，仍保留每項 `id` / `n` / `mat` / `q` / `m` / `r` 與 `tr: true`，並在遊戲內提示玩家。

---

## 4. 網頁端設計（`web/`）

### 4.1 解碼模組與舊版 Safari 回退 — `web/src/lib/plannerBridge.js`

- `async decodePlannerPayload(encoded)`：
  - 驗證前綴（`v1.` 或 `z1.`）與最大安全字元長度（`16384` 字元）。
  - `v1.`：標準 Base64URL → `TextDecoder('utf-8')` 直接解析，支援所有瀏覽器。
  - `z1.` 雙層解壓策略（解決舊 iOS Safari < 16.4 缺乏 `DecompressionStream` 問題）：
    1. 優先偵測 `typeof DecompressionStream === 'function'`，使用瀏覽器原生 `new DecompressionStream('deflate')`（零開銷）。
    2. 若不支援原生 `DecompressionStream`（如舊 iPhone Safari 15 / 16.0–16.3），自動回退至輕量純 JS zlib 解壓函式（引入 `fflate` 的 `unzlibSync`，gzipped 約 3 KB，相容至 Safari 12+），並設解壓上限（`512 KB`）防 zip bomb。
    3. 若因連結損毀或瀏覽器異常仍無法解碼，拋出可讀錯誤並於畫面顯示羊皮紙提示訊息（告知原因並建議縮減擴充物品數量或更新瀏覽器），絕不覆蓋或破壞既有 `localStorage`。
- `toSavedPlanEntry(item, playerName, exportedAtMs, index)`：轉換為相容 `sfu_saved_plans_v1` 的 `SavedPlan` 物件，擴充選填欄位 `source: 'game'`、`playerName`、`researchStatus`、`materialResearch`、`targetName`、`targetMaterial`、`snapshot`。

### 4.2 路由攔截與 Hash 清理 — `web/src/main.js`

- `applyHashRoute()` 支援 `#planner?p=<encoded>`（向下相容既有的 `#planner?item=...&qty=...`）。
- 解析成功後切至 `planner` 分頁並呼叫 `plannerCtrl.handleGameImport(decoded)`。
- 立即以 `history.replaceState(null, '', '#planner')` 清理 Hash 參數，避免重整（F5）時重複跳出匯入確認窗。

### 4.3 匯入確認彈窗、16 筆合併超限規則與逐筆顯示 — `web/src/views/plannerView.js`

1. **無既有紀錄（`state.savedPlans.length === 0`）**：
   - 不彈窗干擾，直接逐筆寫入 `localStorage`，自動選中第 1 項並 Toast 提示「已匯入來自 `<玩家名>` 的 N 項遊戲規劃」。
2. **已有既有紀錄（`state.savedPlans.length > 0`）**：
   - 開啟復古木質＋羊皮紙風格原生 `<dialog closedby="any">`（附 Safari 外部點擊關閉 fallback），顯示「收到來自遊戲玩家 `<玩家名>` 的 N 項規劃」與匯入項目預覽清單，提供三顆按鈕：
     - **合併加入**
     - **覆蓋取代**
     - **取消**
3. **「合併加入」超過 16 筆上限的明確淘汰與提示規則**：
   - **步驟 1（去重更新）**：先比對既有清單中 `(targetId.toUpperCase(), mode)` 相同者，原地更新數量、研究狀態、玩家名、快照與時間戳（不佔用額外名額）。
   - **步驟 2（優先排序）**：本次遊戲匯入／更新的項目置於最上方（依購物車順序；因購物車上限為 12 ≤ 16，**本次匯入的新項目保證永遠不會被丟棄**），其餘未變動的原有紀錄依原順序接續在後。
   - **步驟 3（超限淘汰對象）**：若合併後總數 `> 16`，固定淘汰**原有紀錄最尾端（最舊）的 `K = total - 16` 筆**。
   - **步驟 4（操作前預警＋操作後告知）**：
     - 在玩家點下「合併加入」**之前**，彈窗即即時試算並顯示琥珀色警告區塊，直接點名列出即將被移出的最舊 `K` 筆舊紀錄名稱（例：「⚠ 合併後共 19 筆，超過 16 筆上限；若選擇合併加入，將移除最舊的 3 筆舊紀錄：太陽能發電機 ×2、強化合金錠 ×16、…」）。
     - 按下確認後，Toast 再次明確回報：`已合併匯入 N 項規劃（超過 16 筆上限，已移除最舊的 K 筆舊紀錄）`。
4. **左側清單與右側工作區顯示升級**：
   - 左側卡片支援顯示圖鑑外名稱（`p.targetName || p.targetId`），來源為遊戲者顯示 `🎮 <playerName>`、目標研究狀態標籤（`✔ 已解鎖` / `✖ 未解鎖`），第三方擴充快照另標 `擴充快照`。
   - 右側工作區標題列顯示「來自遊戲玩家：`<玩家名>`」與目標研究狀態徽章；材料總表針對每一列 Slimefun 材料顯示研究解鎖標記（未解鎖以紅／琥珀色醒目標註）。
   - **第三方擴充快照渲染**：當 `!engine.getItem(targetId)` 且具 `snapshot` 時，套用 `targetMaterial` 原版外觀圖示，渲染伺服器拆解材料表（仍支援網頁內模擬「已有」扣除與複製 Markdown），並附羊皮紙提示條說明快照限制（線上調整數量／模式與配方拆解樹僅支援圖鑑收錄物品；若 `tr === true` 明確標示快照已精簡）。

---

## 5. 預計修改／新增檔案清單

### Java 外掛端
- `[修改]` `src/main/resources/gameplay/survival.yml` — 新增 `material-planner.web-url: ""`（預設留空停用）
- `[新增]` `src/main/resources/planner-web-catalog-ids.txt` — 由 `extract-data.mjs` 自動同步的圖鑑 ID 清單
- `[修改]` `src/main/java/com/kubryan/sfutilitybridge/planner/PlannerModels.java` — 新增 `WebCartEntry`
- `[修改]` `src/main/java/com/kubryan/sfutilitybridge/planner/MaterialPlannerManager.java` — 新增 `planner_web_cart` PDC 存取（上限 12）與 `web-url` 讀取／驗證
- `[新增]` `src/main/java/com/kubryan/sfutilitybridge/planner/PlannerWebExporter.java` — 混合快照建置、`v1.`/`z1.` 編碼、長度三級降級、啟動清單漂移警告、Java 聊天室卡片與基岩版表單／聊天室交付
- `[新增]` `src/main/java/com/kubryan/sfutilitybridge/planner/PlannerWebCartMenu.java` — 54 格購物車管理選單（含「單擊移除模式」切換鈕，純左鍵可操作）
- `[修改]` `src/main/java/com/kubryan/sfutilitybridge/planner/PlannerHomeMenu.java` — 啟用時第 2 排顯示「🛒 網頁規劃購物車 (N/12)」入口
- `[修改]` `src/main/java/com/kubryan/sfutilitybridge/planner/PlannerResultMenu.java` — 啟用時第 6 排顯示「🛒 加入購物車」與「🌐 完成並產生連結」
- `[修改]` `src/main/java/com/kubryan/sfutilitybridge/bedrock/BedrockPlannerForms.java` — 新增基岩版購物車首頁入口、結果頁加入／產生連結按鈕、購物車管理原生表單，以及預填網址的 `CustomForm` 複製視窗
- `[新增]` `src/test/java/com/kubryan/sfutilitybridge/planner/PlannerWebExporterTest.java` — 編碼、`v1.`/`z1.` 切換閾值、12 項上限、重複覆蓋、三級長度降級與 `planner-web-catalog-ids.txt` 同步防呆單元測試

### 網頁端（`web/`）與 CI
- `[修改]` `web/package.json` — 新增輕量 `fflate`（僅按需引入 `unzlibSync` 作為舊版 Safari < 16.4 回退）
- `[修改]` `web/scripts/extract-data.mjs` — 建置時同步輸出 `src/main/resources/planner-web-catalog-ids.txt`
- `[新增]` `web/src/lib/plannerBridge.js` — `v1.` / `z1.` 解碼（原生 `DecompressionStream` ＋ `fflate` 舊 Safari 回退）、Schema 驗證與合併超限計算
- `[修改]` `web/src/main.js` — 解析 `#planner?p=...`、觸發匯入並清理 URL Hash
- `[修改]` `web/src/views/plannerView.js` — 匯入確認彈窗（含 16 筆超限淘汰清單預警）、玩家與研究徽章顯示、擴充快照相容渲染
- `[修改]` `web/src/styles/index.css` — 復古木質／羊皮紙風格匯入彈窗、超限預警區塊與研究狀態徽章樣式
- `[修改]` `.github/workflows/deploy-web.yml` — 新增 `planner-web-catalog-ids.txt` 同步差異防呆檢查

---

## 6. 測試與部署驗證計畫

1. **Java 單元測試與編譯**：執行 `./gradlew test compileJava`，驗證 `PlannerWebExporter` 編解碼、`v1.`（<= 1500 字元）與 `z1.` 切換、12 項上限、重複覆蓋、4,000 字元三級降級、`web-url` 預設留空停用，以及 `planner-web-catalog-ids.txt` 與 `catalog.json` 一致性測試。
2. **跨語言與舊版瀏覽器相容驗證**：以 Java 產出真實 `v1.` 與 `z1.` 連結（含圖鑑物品＋虛擬擴充快照），驗證網頁端原生 `DecompressionStream` 路徑與模擬移除 `DecompressionStream`（舊 iOS Safari 回退）路徑皆能正確解碼。
3. **網頁端實機瀏覽器 QA（桌面 1280px ＋ 手機 375px）**：
   - 空狀態直接匯入 → 自動寫入 `localStorage` 並顯示第 1 項與研究徽章。
   - 已有紀錄（含模擬超過 16 筆情境）匯入 → 確認彈窗正確預警將淘汰的最舊項目，分別驗證「合併加入」與「覆蓋取代」，並驗證重整後不再重彈。
   - 第三方擴充物品快照 → 正確渲染原版回退圖示、材料清單與研究標記，零 console error。
4. **交付與部署流程**：**全部測試與驗證通過後，先整理完整驗證輸出與截圖回報作者，待作者確認批准後再執行 `git commit` 與 `git push` 至 `origin/main`**，推送後再追蹤 GitHub Actions 部署並複驗線上站。

---

## 7. 附錄：圖鑑站既有問題盤點狀態（審查第 8～12 項）

以下五項圖鑑站問題已於先前提交 **`eef9475`** 與 **`cc9eb7c`** 完成修復並部署至線上 GitHub Pages，本次核對現行 `web/src/data/catalog.json` 狀態如下：

| 審查項 | 問題摘要 | 現行狀態與驗證證據 |
| :--- | :--- | :--- |
| **第 8 項** | T1–T5 區塊破壞核心 `NaN J`、全站掃 NaN／undefined／PH | **已修復（`eef9475`）**：數值已正常顯示 `120 / 200 / 320 / 500 / 800 J` 與電容 `16,384 ～ 262,144 J`；現行 `catalog.json` 掃描 `NaN`、`undefined`、`PH` 皆為 **0 筆**。 |
| **第 9 項** | 首頁 `198` 與規劃器 `197` 可拆解配方數不一致 | **已修復（`eef9475`、`cc9eb7c`）**：首頁與規劃器統一讀取 `engine.getCraftableItems().length`，現行補齊 5 台自動農牧機器後兩處一致顯示 **`202`**。 |
| **第 10 項** | 「點擊檢視完整配方與材料樹」佔位說明 | **已修復（`eef9475`）**：已改由 Java 原始碼提取實機 Lore（含 `HopperFilterData` 與 `DecorToolManager`），全站 `emptyLore: []`、`hasGeneric: false`。 |
| **第 11 項** | 手機版頂部導覽列截斷（第四分頁需橫滑） | **已修復（`eef9475`）**：820px 以下改為 2×2 網格完整顯示四分頁且搜尋框提示不截斷（實測 375px 零橫向捲動）。 |
| **第 12 項** | 視覺去 AI 味、復古木質／黃銅／羊皮紙、新手引導、白話分類名 | **已修復（`eef9475`）**：已套用深胡桃木＋古銅金＋暖羊皮紙淺色預設主題、首頁三步驟新手引導動線，並將 14 個分類全部改為白話名稱（如「大型模塊化機器」「風車與水車發電」「區塊自動採礦」等）。 |
