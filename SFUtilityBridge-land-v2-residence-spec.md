# SFUtilityBridge 領地系統 2.0（Residence 等級完善）設計規格書與分階段任務清單

> 狀態：規劃完成（2026-12-19，已透過 `/grill-me` 對齊全部設計決策；尚未實作）
> 適用環境：Purpur / Paper 26.3、Java 25、Slimefun4 RC-37、純原生 API（零 NMS、零 Vault／金錢經濟）
> 核心原則：延續現有「遊玩時數換面積」無經濟設計，完整支援 Java GUI（`LandMenu`／`LandDetailMenu`）與基岩版表單（`BedrockLandForms`），所有新欄位皆透過 `MigrationRunner` 獨立升版並相容 YAML 降級模式。

---

## 1. 現況盤點與已確認缺口

- **已具備功能**：
  - 遊玩時數額度（`initial: 400`、`per-hour: 50`、`max: 10,000`）與掛機偵測（`PlaytimeManager`）。
  - 50 項 Residence 風格 Flags（玩家行為／領地環境／Slimefun 專用），逐一比對確認皆已接線（含 `PHANTOM_SPAWN` 於 `PhantomControlManager` 生效）。
  - 金鏟圈選、`/land expand`／`contract`（含面向自動判定與 `all`）、`/land info`、粒子邊界顯示、`LandProtectionListener`（拆分為 Block／Interact／Entity 三大監聽器共 47 個 `@EventHandler`）。
  - `ClaimDbRepository`（SQLite／MySQL）與 `ClaimRepository`（YAML 降級）雙後端。
- **盤點確認之實質缺口**：
  1. **`sfb_dungeon` 未硬性排除**：`gameplay/land.yml` 預設 `allowed-worlds: ["*"]`，`land/` 套件內尚無 `isDungeonWorld`／`sfb_dungeon` 檢查，存在地牢世界誤圈地風險。
  2. **缺少進出提示訊息（Greeting／Farewell）**。
  3. **缺少領地傳送點（`/land tp`）與公開領地逛街清單**。
  4. **缺少 Flag 快速範本**（新手不想手動點 50 個開關）。
  5. **缺少踢人與黑名單（`/land kick`、`/land ban`、`/land unban`）**。
  6. **缺少領地轉讓（`/land transfer`）與領地清單／搜尋 UI**。
  7. **缺少子領地（Subzone）**，大型公會基地無法切成獨立小區管理。

---

## 2. 已鎖定設計決策（`/grill-me` 共識）

| 項目 | 定案內容 |
| :--- | :--- |
| 推進策略 | 分兩階段實作：**Phase 1**（日常體感＋防護）→ **Phase 2**（轉讓＋公開逛街＋子領地） |
| 子領地（Subzone） | **1 層**（主領地 → 子領地）；**不重複扣除面積額度**；嚴格位於母領地邊界內、不可與同層子領地重疊；預設每主領地最多 `12` 個 |
| 領地傳送與公開清單 | **免費**（走現有 `TeleportWarmupManager` 與冷卻預設 `5` 秒）；嚴格檢查 `TP` flag 與黑名單；主人可設為**公開展示（含簡短介紹）**供全服瀏覽 |
| 進出訊息顯示 | 預設顯示於 **ActionBar**（不洗聊天室），每塊領地可切換 `ACTIONBAR` / `CHAT` / `TITLE` |
| 領地轉讓 | **雙方確認（60 秒）**；接收者須具備足夠剩餘面積額度與領地數量上限 |
| 經濟系統 | 零 Vault／金錢；全部維持免費＋遊玩時數額度制 |

---

## 3. 詳細功能規格

### 3.1 防護漏洞修補與硬封鎖（Phase 1）
- `LandSettings.isWorldAllowed(worldName)`（及 `ClaimManager` 圈地／擴充入口）新增硬封鎖：永遠拒絕 `sfb_dungeon`（及 `dungeon.world-name` 設定值），無視 `allowed-worlds: ["*"]`。
- 補充 `LandProtection` 邊界檢查：
  - 確認 `MOVE=false`、黑名單與 `TP=false` 同時攔截 `/home`、`/warp`、`/tpa`、`/land tp`、終界珍珠與歌萊果進入。
  - 若玩家因黑名單或 `/land kick` 被驅離，優先傳送至該領地邊界外最近安全點（無安全點時退回世界出生點）。
- 檢查 `LandFlag` 說明文字與 `LandDetailMenu` 預設狀態是否與 `gameplay/land.yml` 一致，並將未列於 `land.yml default-flags` 的旗標補齊預設註解。

### 3.2 進出歡迎／離開訊息（Greeting／Farewell）（Phase 1）
- 新增欄位（主領地與子領地皆支援）：
  - `enterMessage`（預設 `null`，上限 64 字元，支援 `&` 色碼與 `%player%`、`%claim%`、`%owner%` 佔位符）
  - `leaveMessage`（預設 `null`，同上）
  - `messageChannel`（`ACTIONBAR`／`CHAT`／`TITLE`，預設 `ACTIONBAR`）
- 新增 `LandMovementListener`（輕量檢查跨格位移 `fromBlock != toBlock`，避免無意義運算，並追蹤玩家前一次所在領地 ID）：
  - 跨越領地邊界時，依 `messageChannel` 播放離開訊息與進入訊息。
  - 同時檢查 `bannedUuids` 與 `MOVE=false`：非法闖入者立即彈回前一個合法位置並提示原因（防刷頻冷卻 `1.5` 秒）。
- 指令：
  - `/land setmsg enter <訊息|clear>`
  - `/land setmsg leave <訊息|clear>`
  - `/land setmsg channel <actionbar|chat|title>`

### 3.3 領地傳送點（`/land tp`）與公開展示（Phase 1 建 TP、Phase 2 建公開清單）
- 新增欄位：
  - `spawnWorld`, `spawnX`, `spawnY`, `spawnZ`, `spawnYaw`, `spawnPitch`（可為 `null`）
  - `isPublic`（預設 `false`）
  - `description`（預設 `""`，上限 48 字元，公開展示簡介）
- 行為規則：
  - `/land setspawn`（或 GUI 按鈕）：將目前腳下安全位置設為領地傳送點（須位於該領地邊界內，具 `OWNER`／`ADMIN` 權限）。
  - `/land tp <領地名稱>`（或 `[擁有者:]<領地名稱>`，支援 `子領地` `母領地.子領地`）：
    - 檢查冷卻（`cooldowns.land-tp: 5`）、預熱（`TeleportWarmupManager`）、靈魂出竅自動回魂。
    - 檢查 `isPublic`／`OWNER`／`TRUSTED`／`TP` flag 與黑名單；若未設定自訂傳送點，自動計算領地中心上方安全落腳點。
    - 支援 `LandMenu` 與 `BedrockLandForms` 一鍵傳送。

### 3.4 領地 Flag 快速範本（Phase 1）
於 `LandFlagPreset` 列舉內建 4 組一鍵套用範本（套用前附二次確認，僅覆寫**領地全域環境／預設行為**，不清空個別信任好友名單）：

| 範本 ID | 顯示名稱 | 關鍵設定摘要 |
| :--- | :--- | :--- |
| `PRIVATE_HOME` | 純保護家園 | 禁破壞／放置／箱子／機關／PvP／爆炸／火蔓／流體／活塞／踩田；開 `MOVE`／`TP`／`TRADE`／`PHANTOM_SPAWN=false` |
| `PUBLIC_SHOP` | 公開商店／市集 | 開 `MOVE`／`TP`／`DOOR`／`BUTTON`／`TRADE`／`USE`；禁破壞／放置／箱子／PvP／爆炸／偷動物／Slimefun 拆改 |
| `COOP_BASE` | 好友合住基地 | 以 `PRIVATE_HOME` 為底，開放 `MOVE`／`TP`／`DOOR`／`BUTTON`／`LEVER`／`BED`／`TRADE` 方便訪客進出，同時保留防炸防偷 |
| `AFK_SAFE_ZONE` | 安全掛機房 | 禁 `PVP`／`DAMAGE`／`FALL_DAMAGE`／`HUNGER`／`MONSTER_SPAWN`／`PHANTOM_SPAWN`／`MOB_GRIEF`，開 `KEEP_INVENTORY`／`KEEP_EXP` |

- 指令：`/land preset <home|shop|coop|afk>`
- UI：`LandDetailMenu` 與 `BedrockLandForms` 新增「套用權限範本」按鈕。

### 3.5 踢人與黑名單（Kick／Ban）（Phase 1）
- 新增 `bannedUuids: Set<UUID>` 欄位（主領地與子領地皆支援）。
- 指令：
  - `/land kick <玩家>`：立即將站在領地內的指定玩家彈至領地邊界外安全點（`OWNER`／`ADMIN` 權限，不可踢領地主人或管理員 bypass）。
  - `/land ban <玩家>`：加入黑名單，若該玩家目前在領地內立即驅離（`OWNER`／`ADMIN` 權限，上限預設 `30` 人）。
  - `/land unban <玩家>`：移出黑名單。
  - `/land banlist`：檢視目前黑名單。
- 攔截範圍：`LandMovementListener`（步行進出）、`/home`／`/warp`／`/tpa`／`/land tp`、終界珍珠／歌萊果。
- UI：`LandDetailMenu` 與 `BedrockLandForms` 新增「黑名單管理」子頁面（檢視／移除／新增玩家）。

### 3.6 領地轉讓、清單與公開逛街（Phase 2）
- **雙向確認轉讓**：
  - `/land transfer <玩家>`：向目標玩家發送轉讓邀請（`60` 秒有效，附 Java 可點擊訊息／基岩版 `ModalForm` 或提示指令）。
  - `/land transfer accept`／`deny`：
    - 接受當下即時檢查：目標玩家**剩餘面積額度 ≥ 領地實際面積**且**持有領地數 < `max-claims-per-player`**（OP `sfutilitybridge.land.admin` 可繞過）。
    - 成功後轉移 `owner`、同步更新 `PlayerLandProfile` 雙方已用面積，並清空前任個人轉讓鎖定。
    - 既有子領地隨主領地一併轉移（若需保留子領地租戶可維持原樣，預設提示提醒）。
- **領地清單與搜尋**：
  - `/land list [mine|public|all]`（支援關鍵字篩選 `/land list public <關鍵字>`）。
  - `LandMenu` 新增分頁切換：「我的領地」／「我被信任的」／「公開領地逛街」（支援聊天欄關鍵字搜尋與一鍵 `/land tp`）。

### 3.7 1 層子領地（Subzone）（Phase 2）
- 資料結構（沿用 `Claim` 模型擴充 `parentClaimId: @Nullable UUID`）：
  - `parentClaimId == null`：主領地（佔用面積額度與 `max-claims-per-player`）。
  - `parentClaimId != null`：子領地（**不扣額度**、嚴格位於母領地 `[minX..maxX, minZ..maxZ]` 內、不可與同母領地其他子領地重疊、每母領地預設上限 `max-subzones-per-claim: 12`）。
- 權限繼承與解析（`FlagResolver` 升級）：
  - 查詢座標所屬領地時，優先回傳**子領地**（`getEffectiveClaimAt(loc)`）；若子領地未覆寫某 Flag，**自動繼承母領地對應設定**！
  - `ClaimManager.getClaimAt(loc)` 預設改回傳最內層有效領地（並新增 `getTopLevelClaimAt(loc)` 供擴充／縮減主領地與刪除檢查使用）。
  - 母領地縮減（`contract`）時，若會裁切到任一子領地則安全拒絕並提示。
  - 母領地刪除時，附二次確認並級聯刪除旗下所有子領地。
- 指令：
  - `/land subzone create <名稱>`（使用與主領地同一把金鏟選區，自動驗證位於母領地內且不重疊）
  - `/land subzone delete <名稱>`
  - `/land subzone list`

---

## 4. 資料庫遷移與設定檔擴充

### 4.1 `ClaimDbRepository` 遷移（`moduleId = "land"`, `version = 2`）
於 `claims` 資料表新增可為 `NULL` 或具預設值之欄位（相容 SQLite 與 MySQL，舊資料零遺失）：
- `parent_claim_id VARCHAR(36) NULL`
- `enter_message VARCHAR(128) NULL`
- `leave_message VARCHAR(128) NULL`
- `message_channel VARCHAR(16) NOT NULL DEFAULT 'ACTIONBAR'`
- `spawn_world VARCHAR(64) NULL`
- `spawn_x DOUBLE NULL`, `spawn_y DOUBLE NULL`, `spawn_z DOUBLE NULL`, `spawn_yaw FLOAT NULL`, `spawn_pitch FLOAT NULL`
- `is_public TINYINT(1) NOT NULL DEFAULT 0`
- `description VARCHAR(128) NOT NULL DEFAULT ''`
- `banned_uuids TEXT NULL`（JSON 或逗號分隔 UUID 清單，與既有 `contributedAreas` 序列化風格一致）

*(同步更新 `ClaimRepository` YAML 讀寫欄位，確保無 DB 時 100% 功能等價。)*

### 4.2 `gameplay/land.yml` 新增設定項
```yaml
limits:
  max-claims-per-player: 5
  max-subzones-per-claim: 12
  max-banned-per-claim: 30
  minimum-width: 5
  minimum-depth: 5
  minimum-subzone-width: 3
  minimum-subzone-depth: 3

transfer:
  timeout-seconds: 60

messages-channel:
  default-channel: ACTIONBAR # ACTIONBAR / CHAT / TITLE

blocked-worlds:
  - sfb_dungeon

teleport:
  cooldown-seconds: 5
```

---

## 5. 分階段實作任務清單

### Phase 1：防護修補＋進出訊息＋領地 TP＋Flag 範本＋踢人／黑名單（✅ 2026-12-19 已完成並通過建置與單元測試）
- [x] **P1-1**：`LandSettings` / `ClaimManager` 硬封鎖 `sfb_dungeon`（無視 `allowed-worlds: ["*"]`），補齊 `land.yml` 新欄位預設值。
- [x] **P1-2**：`Claim`、`ClaimDbRepository`、`ClaimRepository`（透過共用 `ClaimMetadataCodec` 寫入 `flags_payload` 與 YAML，免破壞性 `ALTER TABLE`）新增 `enter/leaveMessage`、`messageChannel`、`spawn*`、`isPublic`、`description`、`bannedUuids`（`parent_claim_id` 原已存在）。
- [x] **P1-3**：新增 `LandFlagPreset`（4 組範本）與 `/land preset <id>` 指令。
- [x] **P1-4**：於既有 `LandEntityProtectionListener` 整合 ActionBar／Chat／Title 進出訊息、`MOVE=false` 與黑名單阻擋彈回，新增 `/land setmsg` 指令。
- [x] **P1-5**：實作 `/land kick`、`/land ban`、`/land unban`、`/land banlist`，並串接傳送／終界珍珠／歌萊果黑名單檢查。
- [x] **P1-6**：實作 `/land setspawn` 與 `/land tp <名稱>`（免費、串接 `HomeTeleportAnimationManager` 動畫與 5 秒冷卻、尊重 `TP` flag 與黑名單）。
- [x] **P1-7**：更新 `LandDetailMenu` 與 `BedrockLandForms`（新增範本、進出訊息、傳送點、公開展示／黑名單管理按鈕）。
- [x] **P1-8**：新增 JUnit 5 單元測試 `LandV2Phase1Test`（`3/3` 通過），`.\gradlew.bat build --no-daemon` 為 `BUILD SUCCESSFUL in 15s`。

### Phase 2：領地轉讓＋公開逛街＋1 層子領地
- [ ] **P2-1**：實作 `LandTransferManager`（60 秒雙向確認、面積與數量額度檢查、雙方 `PlayerLandProfile` 同步更新）與 `/land transfer`。
- [ ] **P2-2**：擴充 `/land list [mine|public|all] [關鍵字]` 與 `LandMenu`／`BedrockLandForms` 公開領地逛街＋搜尋分頁。
- [ ] **P2-3**：升級 `ClaimManager` 與 `FlagResolver` 支援 1 層子領地（邊界包含檢查、同層重疊檢查、Flag 繼承母領地、母領地縮減防裁切、刪除級聯清除）。
- [ ] **P2-4**：新增 `/land subzone create|delete|list` 與 `LandDetailMenu`／`BedrockLandForms` 子領地管理入口。
- [ ] **P2-5**：新增 JUnit 5 單元測試（子領地繼承與越界拒絕、母領地縮減阻擋、轉讓額度檢查），通過 `.\gradlew.bat build --no-daemon`。

---

## 6. 驗收清單（完工後逐項勾選）
- [ ] `.\gradlew.bat build --no-daemon` 全綠（零新增警告、無 Mockito 依賴）。
- [ ] 實機驗證 `sfb_dungeon` 無法圈地／擴充；舊版 SQLite 資料庫升級至 v2 後既有領地零遺失。
- [ ] 實機驗證 ActionBar 進出訊息、`/land kick` & `/land ban` 彈回安全點、`/land tp` 與 4 組 Flag 範本。
- [ ] 實機驗證 60 秒雙向轉讓、公開領地逛街與 1 層子領地獨立權限繼承。
- [ ] Java 版 GUI 與基岩版（Geyser）原生表單皆能順暢操作所有新增功能。
