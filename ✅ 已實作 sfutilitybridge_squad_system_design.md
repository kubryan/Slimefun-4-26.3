# SFUtilityBridge 統一小隊／共居群組系統（Co-op Squad）設計規格書（✅ 已實作）

> **狀態**：Phase 1 + Phase 2 已實作並通過建置與單元測試（Phase 3 選配待後續）
> **建立日期**：2026-12-19
> **完成日期**：2026-12-19（`.\gradlew.bat build --no-daemon` 通過）
> **適用環境**：Purpur 26.3 / Java 25 / Paper API `26.3.build.+` / Slimefun4 `RC-37` / Geyser & Floodgate
> **目標套件**：`com.kubryan.sfutilitybridge.squad`
> **設定檔**：`gameplay/squad.yml`（依實作前確認改為預設 `enabled: true`）
> **相依原則**：無 Vault／金錢經濟、無 PlaceholderAPI、雙端（Java GUI + 基岩 Floodgate/Cumulus 表單）單擊友善、資料庫版本化 Migration（更新 `.jar` 不遺失資料）

---

## 1. 系統定位與設計原則

目前 `SFUtilityBridge` 內多個模組各自維護一份信任／分享名單：
- **`land/`**：個人信任名單與合作領地（`LandFlagPreset`、`Claim`）
- **`waypoint/`**：單人私密路徑點分享（`WaypointManager`）
- **`portal/`**：頻率三層權限（`PortalVisibility.TRUSTED` + `PortalModels.trustedUuids`）
- **`dungeon/`**：Phase 1 為單人副本，Phase 2 需導入組隊機制

本系統目標是建立一層輕量級的**統一小隊／共居群組中樞（Co-op Squad）**，並嚴守以下原則：

1. **顯式授權、絕不預設全開**：加入小隊不等於自動獲得隊友的領地拆方塊權、路徑點或傳送門使用權；每項資源是否開放給小隊，一律由該資源擁有者手動勾選授權。
2. **保留既有個人名單與資料相容性**：不移除、不覆蓋既有的 `ClaimRepository` / `ClaimDbRepository`、`WaypointRepository`、`PortalRepository` 個人信任欄位，小隊權限僅作為額外的一層疊加判定。
3. **統一撤銷（Single Source of Truth）**：所有模組綁定關係集中存於 `squad_links` 資料表。當玩家退隊、被踢出或小隊解散時，清除關聯並失效快取，跨模組權限即時同步收回。
4. **預設關閉與可逆部署**：`gameplay/squad.yml` 預設 `enabled: false`；關閉時所有既有模組維持原行為，不影響線上伺服器運作。
5. **基岩版與觸控單擊友善**：嚴禁將右鍵或 Shift+左鍵作為唯一操作方式；所有刪除、踢出、退隊、解散、解除綁定操作均須透過單擊按鈕進入二次確認頁面／表單。

---

## 2. 套件結構規劃

```text
src/main/java/com/kubryan/sfutilitybridge/squad/
├── SquadRole.java                 # OWNER / OFFICER / MEMBER enum
├── SquadLinkModule.java           # LAND / WAYPOINT / PORTAL enum
├── SquadLandGrantLevel.java       # TRUST / COOP enum（對齊 LandFlagPreset）
├── SquadModels.java               # Squad, SquadMember, SquadInvite, SquadLink record
├── SquadConfig.java               # 對應 gameplay/squad.yml
├── SquadRepository.java           # 繼承 AbstractRepository，封裝 CRUD 與交易
├── SquadAccessService.java        # 供 land / waypoint / portal / dungeon 呼叫的唯讀授權介面
├── SquadManager.java              # 核心業務邏輯（建立、邀請、進出、職位、綁定、快取、回傳 ServiceResult）
├── SquadCommand.java              # /squad (/sq) 指令入口與 Tab 補完
├── SquadMenu.java                 # Java 版箱子 GUI（主頁、成員頁、綁定頁、確認頁）
├── BedrockSquadForms.java         # 基岩版 Floodgate/Cumulus 原生表單
└── SquadModule.java               # 實作 BridgeModule 支援分模組熱重載
```

---

## 3. 設定檔規劃：`gameplay/squad.yml`

由 `ConfigManager` 統一載入並支援熱重載：

```yaml
enabled: false

limits:
  max-members: 8
  max-squads-per-player: 1
  min-name-length: 2
  max-name-length: 16
  max-tag-length: 4
  invite-expire-seconds: 120
  invite-cooldown-seconds: 15
  chat-cooldown-ms: 800

integration:
  land-auto-trust: true       # 允許領地綁定小隊
  waypoint-auto-share: true   # 允許路徑點一鍵分享給小隊
  portal-squad-tier: true     # 允許傳送門 TRUSTED 模式納入小隊成員
  dungeon-party-hook: false   # 待 dungeon Phase 2 實裝組隊後開啟

sidebar:
  show-online-count: true
  show-member-dimension: true
  share-coordinates-default: false # 預設僅顯示維度／距離，不直接暴露精準座標
```

---

## 4. 資料庫結構（`MigrationRunner` 版本化 `DatabaseMigration`）

一律透過 `DatabaseManager#withConnection(...)` 與 `tablePrefix()` 存取，同時相容 SQLite / MySQL / MariaDB：

### 4.1 `{prefix}squads`
| 欄位 | 型別 | 說明 |
|---|---|---|
| `squad_id` | VARCHAR(36) PK | 小隊 UUID |
| `name` | VARCHAR(32) NOT NULL | 小隊名稱（顯示用） |
| `owner_uuid` | VARCHAR(36) NOT NULL | 隊長 UUID |
| `tag` | VARCHAR(16) | 選填短標籤（隊頻／HUD 用） |
| `color` | VARCHAR(16) | 顯示色碼名稱（預設 `AQUA`） |
| `created_at` | BIGINT NOT NULL | 建立時間戳（ms） |
| `updated_at` | BIGINT NOT NULL | 更新時間戳（ms） |

### 4.2 `{prefix}squad_members`
| 欄位 | 型別 | 說明 |
|---|---|---|
| `squad_id` | VARCHAR(36) NOT NULL | 小隊 UUID |
| `player_uuid` | VARCHAR(36) NOT NULL | 成員 UUID |
| `role` | VARCHAR(16) NOT NULL | `OWNER` / `OFFICER` / `MEMBER` |
| `notify_enabled` | BOOLEAN NOT NULL | 是否接收隊伍通知 |
| `joined_at` | BIGINT NOT NULL | 入隊時間戳（ms） |
| PRIMARY KEY | `(squad_id, player_uuid)` | 索引：`player_uuid` |

### 4.3 `{prefix}squad_invites`
| 欄位 | 型別 | 說明 |
|---|---|---|
| `invite_id` | VARCHAR(36) PK | 邀請 UUID |
| `squad_id` | VARCHAR(36) NOT NULL | 小隊 UUID |
| `inviter_uuid` | VARCHAR(36) NOT NULL | 邀請人 UUID |
| `target_uuid` | VARCHAR(36) NOT NULL | 被邀請人 UUID（支援離線收邀請） |
| `created_at` | BIGINT NOT NULL | 建立時間戳（ms） |
| `expires_at` | BIGINT NOT NULL | 過期時間戳（ms） |

### 4.4 `{prefix}squad_links`
| 欄位 | 型別 | 說明 |
|---|---|---|
| `squad_id` | VARCHAR(36) NOT NULL | 小隊 UUID |
| `module_type` | VARCHAR(16) NOT NULL | `LAND` / `WAYPOINT` / `PORTAL` |
| `resource_id` | VARCHAR(128) NOT NULL | 領地 ID／路徑點 ID／傳送門頻率 ID |
| `grant_level` | VARCHAR(16) NOT NULL | 例如 `TRUST`、`COOP`、`VIEW` |
| `linked_by` | VARCHAR(36) NOT NULL | 綁定者（資源擁有者）UUID |
| `created_at` | BIGINT NOT NULL | 綁定時間戳（ms） |
| PRIMARY KEY | `(squad_id, module_type, resource_id)` | 索引：`(module_type, resource_id)` |

**級聯清理規則**：
- 成員退隊或被踢：刪除 `squad_members` 紀錄，同時自動解除該成員**個人所擁有**且綁定於該小隊的 `squad_links`（避免退隊後別的小隊成員仍可進出前隊員基地）。
- 隊長解散小隊：單一交易內清除 `squad_links`、`squad_invites`、`squad_members`、`squads`，並通知各模組快取失效。

---

## 5. 職位與權限矩陣

| 操作 | `OWNER`（隊長） | `OFFICER`（幹部） | `MEMBER`（隊員） |
|---|:---:|:---:|:---:|
| 查看成員清單與維度／狀態 | ✅ | ✅ | ✅ |
| 使用小隊頻道（`/sq chat`） | ✅ | ✅ | ✅ |
| 綁定／解除自己擁有的資源到小隊 | ✅ | ✅ | ✅ |
| 邀請新成員 | ✅ | ✅ | ❌ |
| 踢出 `MEMBER` | ✅ | ✅ | ❌ |
| 踢出 `OFFICER` | ✅ | ❌ | ❌ |
| 升降職（`OFFICER` ⇄ `MEMBER`） | ✅ | ❌ | ❌ |
| 修改隊名／標籤／顏色 | ✅ | ❌ | ❌ |
| 轉讓隊長 | ✅ | ❌ | ❌ |
| 解散小隊 | ✅ | ❌ | ❌ |

> 隊長無法在未轉讓的情況下直接執行 `leave`；必須先 `/sq transfer <成員>`，或直接執行 `/sq disband`。

---

## 6. 既有模組整合介面與最小改動方案

所有業務模組透過 **`SquadAccessService`**（唯讀、記憶體快取優先）查詢，避免直接依賴 `SquadRepository`：

- `boolean isEnabled()`
- `Optional<UUID> getPrimarySquadId(UUID playerUuid)`
- `boolean isSameSquad(UUID playerA, UUID playerB)`
- `boolean hasResourceAccess(SquadLinkModule module, String resourceId, UUID playerUuid)`
- `Optional<String> getResourceGrantLevel(SquadLinkModule module, String resourceId, UUID playerUuid)`

### 6.1 領地 `land/`
- **目標檔案**：`ClaimManager`（權限判定入口）、`LandFlagPreset`
- **行為設計**：
  - 領地擁有者可在領地管理頁單擊切換「小隊存取權限」：`關閉` → `TRUST`（基礎互動／出入）→ `COOP`（協力建造與容器）。
  - 判定玩家權限時，若 `Claim` 個人名單未命中，再查詢 `SquadAccessService#getResourceGrantLevel(LAND, claimId, playerUuid)`。
  - **不動**既有 `ClaimRepository` / `ClaimDbRepository` 欄位結構。

### 6.2 路徑點 `waypoint/`
- **目標檔案**：`WaypointManager`
- **行為設計**：
  - 保留既有個人分享流程（`shareExpireSeconds` / `shareCooldownSeconds`）。
  - 新增「**一鍵分享給小隊**」按鈕：按下後將目前路徑點同步推播給在線隊友，並可寫入 `squad_links`（`WAYPOINT`）供離線／新加入隊友於「小隊共用路徑點」分頁直接取用。

### 6.3 傳送門 `portal/`
- **目標檔案**：`PortalModels`（`case TRUSTED ->` 判定）、`PortalTeleportService`、`PortalGui`
- **行為設計**：
  - **不修改 `PortalVisibility` enum**（維持 `PRIVATE` / `TRUSTED` / `PUBLIC` 舊資料相容）。
  - 當頻率設為 `TRUSTED` 時，除檢查原本的 `trustedUuids.contains(playerUuid)` 外，再額外判斷 `SquadAccessService#hasResourceAccess(PORTAL, frequencyId, playerUuid)`。
  - 在 `PortalGui`（與基岩表單）的頻率權限頁新增單擊開關：**「允許小隊成員使用」**。

### 6.4 地牢 `dungeon/`（預留對接 Phase 2）
- **目標檔案**：`DungeonManager`、`DungeonMenu`、`DungeonTeleportGuard`
- **行為設計**：
  - Phase 1 單人流程完全不動。
  - 預留 `DungeonPartyProvider` 介面，供未來 Phase 2 在開局前「一鍵帶入目前在線且位於入口範圍內的小隊成員」組成地牢隊伍。
  - 臨時野隊與長期共居小隊分離，避免玩家為了打一場地牢而被迫退掉原本的共居小隊。

---

## 7. 指令與雙端 UI 規劃

### 7.1 指令（`/squad`，別名 `/sq`）
- `/sq`：開啟小隊主選單（Java 箱子 GUI／基岩自動分流原生表單）
- `/sq create <名稱>`：建立小隊
- `/sq invite <玩家>`：邀請玩家（支援離線）
- `/sq accept` / `/sq decline`：接受或拒絕邀請
- `/sq leave`：退出小隊（觸發確認提示）
- `/sq kick <玩家>`：踢出成員（觸發確認提示）
- `/sq promote <玩家>` / `/sq demote <玩家>`：升降職
- `/sq transfer <玩家>`：轉讓隊長
- `/sq disband`：解散小隊（觸發二次確認）
- `/sq chat <訊息>`（或簡寫 `/sqc <訊息>`）：小隊專屬頻道

### 7.2 Java GUI（`SquadMenu`）與基岩表單（`BedrockSquadForms`）
- **主選單入口**：整合進 `MainMenu`（`MainMenuCategoryRenderer` / `MainMenuClickRouter`）。
- **四個核心視圖**：
  1. **主頁**：隊名、標籤、人數、在線數、我的職位、快速入口（成員／聯動管理／邀請／隊頻提示／退出或解散）。
  2. **成員頁**：每位成員顯示頭顱（Java）、職位、在線狀態、所在世界／維度；點擊成員進入「單擊操作子選單」（升職／降職／轉讓隊長／踢出，皆需二次確認）。
  3. **資源聯動頁**：列出自己擁有的領地、路徑點、傳送門頻率，每個項目提供單擊切換開關（不使用右鍵或 Shift+左鍵）。
  4. **確認頁**：所有破壞性操作統一導向獨立確認頁（Java 綠／紅按鈕、基岩 `ModalForm`）。
- **Geyser 相容性**：避免複雜巢狀 Adventure `Component`，顏色與標題採扁平簡潔格式。

---

## 8. 驗收標準與分階段開發清單（agy 任務拆解）

### Phase 1：核心系統與雙端 UI
- [x] 新增 `gameplay/squad.yml` 並註冊進 `ConfigManager`（依討論改為預設 `enabled: true`）。
- [x] 新增 `DatabaseMigration` 建立 `squads`、`squad_members`、`squad_invites`、`squad_links` 四張表。
- [x] 實作 `SquadRole`、`SquadLinkModule`、`SquadLandGrantLevel`、`SquadModels`、`SquadConfig`、`SquadRepository`、`SquadAccessService`、`SquadManager`、`SquadModule`。
- [x] 實作 `SquadCommand`（`/squad`、`/sq`、`/sqc`、Tab 補完與隊頻模式切換）與 `SquadMenu` / `BedrockSquadForms`、`MainMenu`（帳號與系統分頁 slot 29）入口。
- [x] 撰寫純邏輯 JUnit 5 單元測試（不碰 Paper `Registry`、無 Mockito）：
  - [x] 職位權限檢查矩陣
  - [x] 人數上限、名稱長度驗證
  - [x] 邀請過期與冷卻判定
  - [x] 隊長未轉讓前禁止 `leave`
  - [x] 退隊／踢出自動解除該成員個人擁有的 `squad_links`
  - [x] 解散小隊完整清理資料與快取
- [x] 執行 `.\gradlew.bat build --no-daemon` 通過編譯、JUnit 5 與 JAR 打包。

### Phase 2：既有模組聯動
- [x] `land/` 接入 `SquadAccessService`，支援 `TRUST` / `COOP` 兩級單擊開關（不覆蓋個人顯式設定）。
- [x] `waypoint/` 新增「一鍵分享給小隊」與動態唯讀「小隊共用路徑點」分頁（含羅盤追蹤與一鍵複製）。
- [x] `portal/` 於 `TRUSTED` 模式疊加小隊判斷，並於 `PortalGui`（與基岩表單）加入開關。
- [ ] 實機 P0 驗收：踢出隊員後立即驗證其失去領地互動與傳送門通行權；基岩端全流程單擊確認可用。

### Phase 3：地牢對接與周邊強化
- [ ] 預留 `DungeonPartyProvider` 介面，待地牢 Phase 2 實裝組隊後開啟 `dungeon-party-hook`。
- [ ] （選配）`SidebarInfoManager` 顯示小隊在線人數；`PlayerPreferencesManager` 新增小隊通知與座標共享開關；`discord/` 隊伍重大事件通知。

---

## 9. 開發注意事項（對齊專案慣例）

- **換行格式**：編輯既有 `MainMenu`、`BaseMenu`、`Bedrock*Forms`、`plugin.yml` 等檔案時保留原有 CRLF 換行。
- **既有 API**：一律使用 `ServiceResult.ok(...)` / `ServiceResult.fail(...)`；資料庫呼叫一律使用 `DatabaseManager#withConnection(...)` 與 `getConfig().tablePrefix()`。
- **結案規則**（`.agents/rules/spec-doc-completion.md`）：各 Phase 實作與驗證通過後，更新本文件標題與核取方塊並加上 `✅ 已實作 ` 前綴。
