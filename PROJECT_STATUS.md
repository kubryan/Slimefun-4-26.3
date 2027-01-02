# SFUtilityBridge — PROJECT_STATUS.md

> 最後更新：**2027-01-02**｜全專案共 **96 個 Java 套件**、`122` 支 `*Test.java`（475 項 JUnit 5 純邏輯 + 記憶體 SQLite 測試）。  
> 常駐規則見 [AGENTS.md](./AGENTS.md)。本檔**不常駐載入**，採「**每個模組獨立一條、原地更新**」原則，只記錄經程式碼／設定確認的注意事項，不堆疊流水帳（完整歷史請查 `git log`）。

---

## 1. 基建、資料庫、介面與系統（26 模組）

- **`afk/`** — 智慧 AFK 掛機保護（`gameplay/afk-protection.yml`，預設啟用；1 測試）
  - 主來源依賴軟依賴 `Essentials`（`AfkStatusChangeEvent`／`isAfk()`），缺插件須維持降級運作；已掛 `ModuleRegistry`。
- **`atlas/`** — 伺服器活體拓荒圖誌與 Dynmap 級高清實景熱力地圖 `/atlas`、`/sfbridge atlas`（`gameplay/living-atlas.yml`，預設啟用；1 測試）
  - 內建 1px=1格（`256×256` RGBA PNG）背景非同步實景圖磚引擎（`AtlasBlockPalette`＋`LivingAtlasTileStore`，含生態域草木染色、水深漸層、西北光照坡度陰影、地獄防天花板切片、玩家周邊 5×5 自動增量＋方塊變更防抖重繪，以及 `/sfbridge atlas render [半徑|stop]` 不生新地形背景補掃）。
  - 64×64 粗粒度建築／足跡統計、點對點移動廊道線段（DB 遷移 `atlas` v1+v2）、黑名單排除 `resource` 並動態收錄 Galactifun 等黏液擴充世界、12 週時間軸、`PreferenceKey.LIVING_ATLAS_CONTRIBUTE` 雙端隱私開關與主選單入口；雙軌免費發佈（開服 6 秒自動首推＋單筆原子 Commit 推送快照與變動圖磚至 GitHub `atlas-data`＋選用 HTTP 端點同步提供 `/tiles/`）；`web/` 整合 `#atlas` 銳利像素古地圖（移除霧狀光暈，改清晰分級格框＋角標＋點對點路徑線）。
- **`bedrock/`** — Floodgate / Cumulus 基岩版原生表單門面與 26 支領域表單 + `PlayerPingResolver`（1 測試）
  - `BedrockFormManager` 為薄門面，新增 Java GUI 互動須同步補對應表單與委派方法；`Bedrock*Forms` 常見 CRLF 換行；`BedrockFormSupport` 支援 Cumulus `FormImage`（`PATH`）反射封裝與純文字降級。
  - 基岩真實延遲一律走 `PlayerPingResolver`；避開 Geyser 不相容的複雜巢狀 Component。
- **`chat/`** — 聊天室物品／背包展示（`[item]`/`[i]`、`[inv]`，可轉發摘要至 Discord）
  - 快照與冷卻須在玩家離線／`shutdown()`／`reload()` 時正確清理，並遵守聊天非同步執行緒邊界。
- **`cleanup/`** — 內建地面清理（取代外部 `ClearLag`）與舊 RPG 道具回滾（`system/cleanup.yml`，預設啟用；2 測試）
  - 僅清理掉落物、插地箭矢（排除三叉戟）與經驗球，**絕不殺怪或動物**；正式服無 `ClearLag`。
- **`command/`** — 獨立共用指令（`MainCommand`、`MenuCommand`、`LandCommand`、`LinkedInventoryCommand`、`SoulCommand`、`OffhandCommand`、`TopCommand`；1 測試）
  - `/top` 預設開放全體玩家（`sfutilitybridge.top`），冷卻 5 秒（`cooldowns.top`）；改指令或權限須同步 `plugin.yml` 與 `PluginLifecycleCoordinator`。
- **`config/`** — 分資料夾設定檔管理與註解保留合併（`ConfigManager`、`CommentPreservingYamlMerger`；1 測試）
  - 新增任何 YAML 區段**必須同步加入 `ConfigManager.MODULE_SECTIONS`**，否則不會被合併進 `getConfig()` 檢視。
- **`cooldown/`** — 統一冷卻管理（`CooldownManager`）
  - 回傳剩餘冷卻秒數（無條件進位）；具繞過權限或已過期時回傳 `0`。
- **`database/`** — 統一 SQLite / MySQL / MariaDB 資料庫層與版本化遷移（`system/database.yml`；1 測試）
  - 結構異動一律新增版本化 `DatabaseMigration`；`DatabaseManager` 用 `withConnection(...)` 與 `getConfig().tablePrefix()`（無 `getProvider()`）；連線失敗時降級本地 YAML。
  - 已套用 SQLite RAM `temp_store`／WAL 上限與錯誤 Log 節流，降低 SSD 寫入放大。
- **`discord/`** — Discord 雙向橋接、斜線指令、帳號綁定與健康監控（`system/discord.yml`，**預設 `enabled: false`**；1 測試）
  - `JDA` 為 `compileOnly`（由 `plugin.yml` `libraries` 載入）；Log **嚴禁輸出 Token**；6 位數配對碼需限時且持久化於 `DiscordLinkRepository`。
- **`food/`** — Slimefun／擴充食物飽食度與飽和度純 Lore 標示（`ui/display.yml`）
  - **刻意不改原版食物、不寫 `DataComponentTypes.FOOD`**，確保免模組 Java 與基岩版皆可見且新舊物品可正常堆疊。
- **`gui/`** — Java 版箱子 GUI 基礎與 30+ 選單（`ui/gui.yml`、`ConvenienceGuideMenu`、`MainMenu` 等；3 測試）
  - `MainMenu` 採 7 大分類（`1–7`：傳送／生存與領地／黏液科技／生活與裝潢／進度與排行／個人設定／帳號與系統，與基岩版同步）；`BaseMenu` 支援 Adventure `Component` 標題重載（供 Bitmap Font 底圖使用）；`MainMenu`、`BaseMenu`、`WarpMenu` 等檔可能為 CRLF。
- **`hud/`** — Jade 頂部 HUD、側邊欄資訊板與 SlimeHUD 橋接（`ui/display.yml`，預設啟用；4 測試）
  - 優先顯示 SFU 核心機器進階 HUD（避免被 `EnergyNetComponent`／`yield-to-slimehud` 蓋掉）；透過 `SlimeHudSuppressor`（純反射軟依賴）在 SFU BossBar 顯示期間暫時抑制 `SlimeHUD` `PlayerWAILA` 防雙重 BossBar 疊加，禮讓或隱藏時清空 `previousFacing` 並無閃現即時恢復，同時尊重玩家 `/slimehud toggle` 與世界停用設定。
- **`input/`** — 聊天輸入等待與零阻塞玩家名稱解析（`ChatInputManager`、`InputValidator`）
  - 解析玩家名須先查線上再查 Paper 本地快取（`getOfflinePlayerIfCached`），**禁止在主執行緒同步打 Mojang HTTP API**。
- **`listener/`** — 全域 GUI 與選單快捷監聽（`GUIListener`、`MenuShortcutListener`）
  - `onDisable()` 與熱重載時必須呼叫 `GUIListener.closeAllMenus()`，防止物品殘留玩家游標。
- **`lore/`** — `LoreSectionCoordinator` 物品 Lore 區段協調器（1 測試）
  - 固定區段順序與冪等覆寫，各模組新增 Lore 應走協調器，避免互蓋或重複疊加。
- **`manager/`** — 雙向帳號綁定與跨線上／離線共享背包（`gameplay/survival.yml` `linked-inventory`、`AccountLinkManager`）
  - reload 前須呼叫 `closeAllSessionsForReload()` 防複製；`block-soulbound` 預設阻擋靈魂綁定物品。
- **`mcmmo/`** — mcMMO 軟依賴橋接與防衝突（`gameplay/survival.yml` `mcmmo-bridge`）
  - 零硬編譯依賴，未裝 mcMMO 自動休眠；在他人無權限領地攔截爆破／伐木等破壞技能，禁 PvP 領地攔截 `Disarm`。
- **`module/`** — `BridgeModule` 與 `ModuleRegistry` 分模組熱重載框架（1 測試）
  - 新支援 `/sfbridge reload <模組>` 的子系統請掛入 `PluginLifecycleCoordinator` 的註冊表。
- **`preferences/`** — 個人功能總控面板與 DB 持久化（`PlayerPreferencesManager`、`PreferencesRepository`）
  - 首次開啟會自動同步既有 PDC 個人設定（無痛遷移不重置）；同一 `prefs_data` 欄位同時承載布林開關（含 `PASS_THROUGH_LABELS`、`LADDER_FAST_CLIMB`、`BULK_CONCRETE`）與輕量整數偏好（如 `slot_lock_mask`，免新資料表）；同時維護 Java 選單與基岩表單（皆附 `/sl` 鎖格快捷入口）。
- **`provider/`** — `Essentials`／`LuckPerms`／`NoOp` 服務實作與降級層（1 測試）
  - 缺軟依賴時自動切到 `NoOp*Service`，不可假設 provider 必為非 null 或已安裝。
- **`quiz/`** — 全服彈藥教冊快問快答搶答（`content/quiz.yml`）
  - 攔截聊天室 `A/B/C/D` 作答訊息，避免洗頻或誤轉發至 Discord。
- **`ranking/`** — 跨端榮譽排行榜 `/rank`（純榮譽無經濟；1 測試）
  - 聚合 mcMMO 戰力、有效遊玩時數、釣魚／美食圖鑑與 SFU 任務進度。
- **`resourcepack/`** — Paper 26.3 原生多材質包疊加推送與雙端全自動同步（`config.yml` `resource-pack`；1 測試）
  - 使用獨立 `pack-id` UUID 透過 `Player#addResourcePack` 疊加，不覆蓋 `server.properties` 的 Slimefun 主材質包；打包腳本 `resourcepack/build-pack.ps1` 同步產出 Java `.zip`、基岩 `.mcpack`（v1.15.0，173 張貼圖）與 Geyser v2 映射（120 項）並以 `pack-v15` 發佈於 GitHub Releases，音樂復古木質純視覺資產由 `resourcepack/tools/build_music_assets.py` 生成、空中纜車 3D 建模由 `build_cableway_assets.py` 生成、平滑實體電梯 3 款精雕 3D 轎廂／3 款 3D 帶窗滑門／動態旋轉捲揚滾筒與多部件物品模型由 `build_elevator_assets.py` 生成。
  - **零手動改檔部署**：Java 端開服自動透過 `syncOfficialResourcePackConfig` 覆蓋升級官方 `pack-v*` URL 與 SHA-1；基岩端由 `build.gradle.kts` 將 `.mcpack` 與 `sfutilitybridge_mappings.json` 打進 JAR（`bundled-geyser/`），開服 `onLoad()` 早於 Geyser 啟用前自動 SHA-256 比對並覆蓋至 `plugins/Geyser-Spigot/`（`resource-pack.auto-sync-geyser: true`）。
- **`service/`** — 核心服務介面與 `ServiceResult`（`Home`/`Warp`/`Back`/`Rtp`/`PlayerInfo`）
  - **`ServiceResult` 方法名為 `ok(...)` / `fail(...)`**（不是 `success`/`failure`）。
- **`system/`** — 定時自動重啟管理（`config.yml` `auto-restart`，預設啟用）
  - 預設運行 4 小時（240 分鐘）前依序倒數提醒並存檔重啟，支援管理員延後／取消／立即倒數。
- **禁忌保留類別（根套件／既有引用）** — `MenuSessionManager` 除非明確要求，**勿刪除、初始化或擴充**。

---

## 2. 傳送、探索與領地小隊（13 模組）

- **`cableway/`** — 空中纜車與觀光交通網 `/cableway`（`gameplay/cableway.yml`，預設啟用；1 測試）
  - 1～4 人共乘、支援接電 2× 超頻與 `MusicModule` 路線 BGM；已接入 4 套主題客運車廂（雪山原木／全景玻璃／科技磁浮／櫻花和風）與空車／滿載貨運吊籃之單實體 3D 建模（`sfutilitybridge:cableway/*`、`ItemDisplay` `scale=1.6` 對齊鋼索與座位）及 7 件套 Slimefun 物品 `item_model`＋Geyser v2 映射，並依 `ResourcePackManager.hasLoadedPack` 自動對基岩與未載包玩家降級為 `BlockDisplay` 外殼；關服或重載需清殘留載具顯示實體。
- **`elevator/`** — 平滑實體電梯系統 `/elevator`（`gameplay/elevator.yml`，預設啟用；1 測試；Phase 1～3 與 3D 美術動態升級全數完成，`pack-v15` 已上線）
  - 零實方塊搬運、S-curve 平滑加減速、3×3（4人）／2×2（2人，支援 4 象限微調與粒子框線預覽）、3 款 50～62 元素精雕 3D 主題轎廂（胡桃木黃銅 Art Deco＋指針錶盤＋水晶吊燈＋絲絨長椅／全景玻璃八角膠囊＋懸浮光環＋全息控台／切製銅斜撐桁架＋外露齒輪＋壓力錶＋避震彈簧）、對應風格 **3D 帶窗內外雙開滑門**（精準適配 `3×3` 與 `2×2` 門洞，基岩／無包自動降級複合 `BlockDisplay`）、**頂部動態旋轉 3D 捲揚滾筒**、井道雙側金屬導軌、每層壁掛發光數位樓層螢幕、門楣狀態燈、過層即時跳數＋微音、主題氛圍粒子＋超頻電弧與抵達副標題儀式感。
  - 免電基礎速（4 格/秒）＋捲揚機 `EnergyNetComponent` 相容 Slimefun 電網／6 面相鄰 `SFU_FLUX_POINT` 直充 2× 超頻（8 格/秒，斷電平滑降回基礎速）；支援異層兩段式自動接送與簡易呼叫佇列、雙擊 Shift 原地脫離緩降、領地 `PUBLIC`/`SQUAD` 面板與 `RIDING` 自動放行、`PoseManager#clearPose`、研究 `#850029`、`MusicModule` 優先級 `290`、Java/基岩主選單「生活與裝潢」入口與分模組熱重載。
- **`compass/`** — 生態域指南針 `SFU_BIOME_COMPASS`（`gameplay/biome-compass.yml`，預設啟用；1 測試）
  - 註冊於 Slimefun `TOOLS` 分類；同時維護 Java 與 `BedrockBiomeCompassForms`。
- **`land/`** — 完整領地系統 `/land`（`gameplay/land.yml`，預設啟用；5 測試）
  - 對齊 Residence 63 項 Flags；`ClaimManager` 可能為 CRLF。Slimefun 保護模組採延遲註冊（最多重試 5 次）。
  - 改動領地保護邏輯時須確認 `LandFlag`、雙端 UI、`SquadAccessService` 與 `SlimefunLandProtectionModule` 同步。
- **`nether/`** — 地獄上層基岩穿透（`gameplay/survival.yml` `nether-roof-pass`）與地獄門 8:1 座標換算工具 `/portalcalc`（`/pc`、`/ncalc`；1 測試）
  - **基岩穿透**：**僅限地獄 `Y = 123~127` 上層基岩**，絕不觸及底層基岩與虛空；需避開岩漿與窒息並相容栓繩跟隨。
  - **地獄門座標換算**：主世界 ↔ 地獄 8:1 換算（負象限用 `Math.floorDiv`、Y 軸安全鉗制地獄 `5..120`／主世界 `-60..315`）；支援無參、`x z`、`x y z`、`wp [x] [y] [z] [名稱]`，複用 `WaypointManager#createWaypointManual` 一鍵建點（Java 可點擊按鈕／基岩無參精簡 `SimpleForm`）。
- **`portal/`** — 跨維度科技傳送門網路（`gameplay/portal.yml`，**預設 `enabled: false`**；3 測試）
  - 未啟用時不註冊事件監聽器以維持零開銷；待實機切 `enabled: true` 驗證 P0。
  - 涉 `BlockDisplay` 16 色同步、雙層持久化與寵物／栓繩跟隨，關服需清理顯示實體。
- **`signwaypoint/`** — 快捷路牌 `/signwp`（`gameplay/teleport.yml` `sign-waypoints`，預設啟用；1 測試）
  - 以 TileState PDC 獨立儲存正／反兩面；寫 `[?]` 可開互動精靈，尊重領地權限且跨領地公開觸發傳送。
- **`soul/`** — 靈魂出竅 `/soul`（`gameplay/teleport.yml` `soul-projection`，預設啟用；1 測試）
  - 使用帶玩家頭顱與裝備的假人 `ArmorStand`；限 64 格球形旁觀範圍，關服／斷線必須自動還原真身與清除假人。
  - 多項互動系統（如村民背包／交易刷新）需主動排除 `isProjecting(player)` 狀態。
- **`squad/`** — 統一小隊／共居群組 `/squad`、`/sqc`（`gameplay/squad.yml`，預設啟用；1 測試）
  - 透過 `SquadAccessService` 與 `squad_links` 選擇性聯動領地／路徑點／傳送門；退隊／踢人／解散時同步撤銷權限。
- **`teleport/`** — 家園／地標／RTP 歸航無縫傳送動畫（`gameplay/teleport.yml` `home-teleport-animation`；2 測試）
  - 含 3 秒倒數、淡出切換與防卡狀態恢復；玩家處於動畫期間基岩表單會被暫時攔截（`isBlockedByHomeAnimation`）。
- **`tpa/`** — TPA 請求管理與 `Essentials` 監聽整合（`gameplay/teleport.yml` `tpa-notify`）
  - 與基岩 `ModalForm` 彈窗連動（`isTpaPopupEnabled()`）；請求過期與離線須清理。
- **`vehicle/`** — 載具體驗優化（`gameplay/teleport.yml` `vehicle-qol`，預設啟用；1 測試）
  - 船／空礦車破壞直接回包（滿格掉腳邊）；**含物品的儲物船／儲物礦車維持原版掉落**，嚴防遺失或複製。
- **`waypoint/`** — 個人探索路徑點與 ActionBar 導航（`gameplay/teleport.yml` `waypoints`；1 測試）
  - 高優先即時通知（耐久警告／TPA）時會暫時讓位 ActionBar，逾時自動恢復追蹤。

---

## 3. 生存便利、世界互動與裝飾（33 模組）

- **`alchemy/`** — 靈魂火焰世界內轉化（`gameplay/survival.yml` `soul-fire-alchemy`；1 測試）
  - 留意 `SOUL_SAND` 碰撞箱高度 `0.875`，偵測上方 `SOUL_FIRE` 不可只寫死整格 `dy = +1` 偏移。
- **`anvil/`** — 鐵砧懲罰查詢 `/rct`、解除 40 級上限、純改名免懲罰與彩色文字（`gameplay/survival.yml` `anvil-penalty`；2 測試）
  - 含超過原版上限附魔時預設不繞過 40 級上限（保留 Slimefun 自動鐵砧價值）；阻擋 `&k` 亂碼。
- **`backpack/`** — 黏液背包快速開啟 `/sfbridge bp`（`BackpackQuickService`）
  - 掃描主背包／快捷欄／副手所有 `SlimefunBackpack`；1 個直開，≥2 個開雙端選擇介面。
- **`beehive/`** — 蜂箱／蜂窩內部資訊檢視與絲綢 Lore（`gameplay/survival.yml` `beehive-info`）
  - 蹲下＋右鍵僅限空手或非方塊／非剪刀／非玻璃瓶，避免誤吃剪蜂巢／取蜜動作。
- **`chest/`** — 被擋箱子照常開啟與穿透標籤開箱（`gameplay/decor-and-building.yml` `blocked-chest-open`、`pass-through-labels`，預設啟用；2 測試）
  - **被擋箱子開啟**：支援上方有完整方塊或貓咪坐著的普通箱／陷阱箱／全 8 種銅箱（含大箱）、終界箱，以及 6 個朝向展開受阻的 17 色界伏盒；蹲下手持物品維持貼箱放置、排除 Slimefun 方塊與旁觀者／靈魂出竅；大箱雙半領地 `CONTAINER` 檢查防跨領地漏洞，終界箱以引用計數同步 `Lidded` 開關蓋動畫與音效。
  - **穿透標籤開箱**：未蹲下右鍵貼在原版容器上的牆面告示牌或展示框／螢光展示框，直接委託 `BlockedChestOpenManager#openVanillaContainer` 開啟後方容器（並於 `LandInteractProtectionListener` 放行僅具 `CONTAINER` 權限之訪客穿透）；蹲下右鍵保留編輯／上蠟／旋轉，空展示框手持物品不攔截，自動避讓快捷路牌與裝飾工具。
- **`chop/`** — 連鎖砍樹（`gameplay/survival.yml` `tree-chop`）
  - 與 `mining/SlimefunToolCompatPolicy` 共用邏輯，自動避開 `SlimyTreeTaps` 樹液龍頭與擴充神斧；完成後銜接 `leafdecay/`。
- **`concrete/`** — 混凝土粉末「裝滿水煉藥鍋整組硬化」（`gameplay/survival.yml` `bulk-concrete`，預設啟用；1 測試）
  - 僅保留「丟入裝滿水之煉藥鍋（`WATER_CAULDRON` 滿水位）」觸發整組原地硬化（不攔截右鍵煉藥鍋），同時支援玩家丟棄與漏斗／投擲器投入，透過近期掉落追蹤表批次掃描（預設延遲 10 ticks）、排除 Slimefun 與自訂 Meta 物品，並提供 `PreferenceKey.BULK_CONCRETE` 個人開關；預設不消耗水位且免領地權限（設 `consume-water-level: true` 時檢查領地 `USE`）。
- **`copper/`** — 原版斧頭蹲下調整未上蠟銅塊氧化階級（`gameplay/survival.yml` `copper-oxidation`）
  - 已上蠟銅方塊受保護不可改；耗耐久需遵守耐久附魔與剩 1 耐久防爆。
- **`decor/`** — 盔甲座／展示框編輯器、畫作切換器、裝飾調整工具與玻璃展示封裝 `/encase`（`gameplay/decor-and-building.yml`；3 測試）
  - 畫作切換需驗證牆面空位且絕不掉落原畫；裝飾工具僅主手有效；玻璃展示分流 Java/基岩視覺。
- **`door/`** — 雙扇木門同步開關（`gameplay/decor-and-building.yml` `double-door-sync`；1 測試）
  - 僅針對木門（含緋紅／扭曲木門），排除鐵門／銅門／柵欄門／活板門；蹲下右鍵改單開。
- **`durability/`** — 工具耐久防爆與頭飾防誤戴（`gameplay/survival.yml`；1 測試）
  - `DurabilityGuardManager` **必須維持 `EventPriority.LOWEST`**，搶在 Slimefun4／擴充工具監聽器之前攔截（多格爆發鎬按 27 點安全門檻保護）。
- **`enchanting/`** — 附魔台「青金石常駐留存」（`gameplay/survival.yml` `enchanting-lapis`，預設啟用；1 測試）
  - 對齊 `workbench/` Checkout 單一所有權架構，僅持久化槽位 1 的純原版青金石（1..64，槽位 0 裝備／書本照原版退回）；使用 DB 遷移 `persistent_enchanting` v1（`<prefix>persistent_enchanting_tables`）與原子 YAML 降級（`persistent-enchanting-data.yml`）；同一附魔台僅限單人開啟（第二人提示使用中並阻擋）、領地內有留存青金石時強制檢查 `CONTAINER` 權限、破壞／爆炸自動掉落、關服／重載先結算落盤，並整合 Jade HUD 顯示青金石留存與使用中狀態。
- **`filter/`** — 隨身雜物過濾器（`gameplay/survival.yml` `trash-filter`）
  - 鍵值標準為 `sf:<ID>` 或 `vanilla:<MATERIAL>`；保守過濾，避免誤刪背包／界伏盒／終端等重要物。
- **`furniture/`** — 傢俱裝潢系統 `/furniture`、木工工作台與 23 款五主題精選套組（`gameplay/furniture.yml`，預設啟用；9 測試）
  - 採複合 `BlockDisplay`/`ItemDisplay` 拼裝＋預留 `item_model` 資源包覆蓋、分級佔位（`BARRIER`／真實 `LIGHT`／隱形小型互動錨點）、48 格視距休眠與單區塊上限 24 件；所有實體 `setPersistent(false)`＋啟動／關服孤兒清理。
  - 支援 11 木種（耗 1 木板）／16 配色（耗 1 染料）切換與收回保留 PDC、單／雙人座（與 `pose/` 互斥）、1–3 格展示架（直立／平放）、花盆插花、壁爐點火、落地鐘報時、留聲機掛載 `MusicModule`（優先級 250）；Slimefun 研究 `850027`＋指南子分類 `FURNITURE`＋雙端 GUI／`BedrockFurnitureForms`＋網頁圖鑑同步。
  - **`furniture/boardgame/`（胡桃木棋盤桌 `board_game_table`）**：2×2 實體客廳棋盤桌，內建零箱子全息懸浮大廳投影（`TextDisplay`＋`Interaction`＋3D 射線備援）與 3 款純 Java 實體桌面小遊戲（9×9 五子棋＋AI、8×8 黑白棋＋骨牌翻轉動畫＋AI、4×4 記憶翻牌單／雙人），支援一律公開社交與旁觀加油粒子、60s 回合／離桌 12 格 20s 防卡桌、Java 單擊／基岩雙擊確認與 `BedrockBoardGameForms` 備援；DB 遷移 `furniture` v2 持久化分遊戲本桌連勝牌坊與個人趣味統計（整合至 `PlayerInfoMenu` 與基岩個人資訊頁）。
- **`harvest/`** — 農作物右鍵收割與自動補種（`gameplay/survival.yml` `right-click-harvest`；1 測試）
  - 含 `VanillaCropAdapter` 與 `SlimefunCropAdapter` 雙適配器；預設 `require-seed-in-drops: true`。
- **`ladder/`** — 梯子體驗升級（`gameplay/survival.yml` `ladder-qol`，預設啟用；1 測試）
  - 爬梯看下方（`pitch >= 55°`、未蹲下未觸地）快速滑落（`-0.35` 並清除摔落距離）、看上方（`pitch <= -45°` 且上升中）輕量加速（`+0.22`）；手持梯子右鍵既有梯子支援最深 32 格向下延伸鋪設（自動支援水源格含水梯子、背後實心支撐與領地 `PLACE`/`BUILD` 權限檢查）。
- **`leafdecay/`** — 樹葉快速腐爛（`gameplay/survival.yml` `fast-leaf-decay`；1 測試）
  - 支援 Slimefun／ExoticGarden 樹葉與樹苗上限防爆噴（預設 4 顆）；事件後清方塊防浮空。
- **`leash/`** — 栓繩優化（`gameplay/survival.yml` `leash-enhancement`）
  - 允許牽引村民／熊貓／烏龜等友善生物（排除 Boss 與 NPC）；傳送跟隨與防斷繩拉近。
- **`lightblock/`** — 生存光源方塊 `SFU_LIGHT_BLOCK` 與顯示模式 `/sfu light`（`gameplay/decor-and-building.yml` `light-block`，預設啟用；1 測試）
  - 採 `NotPlaceableSlimefunItem` 避免寫入 `BlockStorage`；增強型工作檯 8 玻璃＋1 螢光石產 4 個；亮度 0～15 綁定於物品堆疊，支援水下含水、雙端編輯／回收、覆蓋與外力破壞統一退還亮度 15，並將 `Material.LIGHT` 列入 `DebugStickManager` 黑名單。
- **`mining/`** — 連鎖挖礦與擴充工具相容策略（`gameplay/survival.yml` `vein-miner`；1 測試）
  - `SlimefunToolCompatPolicy` 為零 Bukkit `Registry` 純邏輯，可離線 JUnit 測試；排除 Slimefun／FluffyMachines／ExtraTools／InfinityExpansion／SlimeTinker 特殊鎬斧。
- **`naming/`** — 生物特化命名標籤（`gameplay/survival.yml` `special-naming`；1 測試）
  - `nd`／`ned`／`natk`／`nmove` 預設限領地內生效；`nbr` 預設限凋零怪；`silent` 完全靜音。
- **`phantom/`** — 個人夜魅開關 `/pt`（`gameplay/survival.yml` `phantom-control`）
  - 個人預設開啟生成；與領地 `PHANTOM_SPAWN` Flag 連動。
- **`placement/`** — Litematica Easy Place (V2/V3) 與 Tweakeroo 精準方塊放置（`AccurateBlockPlacementManager`；1 測試）
  - 依賴 `compileOnly("io.netty:netty-transport")` 封包攔截；**完全不碰 `servux:*` 頻道**，避免與 Servux 衝突。
- **`pose/`** — 坐下 `/sit` 與趴下 `/crawl`（`gameplay/survival.yml` `pose`）
  - 使用非持久化隱形 Marker `ArmorStand`，離線／起身／方塊破壞／關服須徹底清除。
- **`restock/`** — 快捷欄自動補貨（`gameplay/survival.yml` `auto-restock`）
  - 注意勿誤補綁定／容器類物品與破壞堆疊狀態。
- **`shulker/`** — 界伏盒免放置開啟 `/shulker`（`gameplay/survival.yml` `shulker-open-in-hand`；1 測試）
  - 僅主手右鍵空氣觸發（右鍵方塊照原版放置、副手不觸發）；開盒期間須防止取出或移動自己造成複製。
- **`slotlock/`** — 快捷欄／副手防誤丟鎖定 `/lockslot`（`/sl`）（`gameplay/survival.yml` `slot-lock`，預設啟用；1 測試）
  - 10 位元整數遮罩 `slot_lock_mask` 複用既有 `player_preferences` 持久化（零新資料表）；自身背包（E 鍵）允許自由整理換位但攔截 Q／Ctrl+Q／拖出窗外與 Esc 游標誤噴，開啟任何外部容器時嚴格鎖死（防點擊、Shift 轉移、數字鍵換位、F 副手交換、雙擊聚集與拖曳）；不作為死亡防噴；提供 Java 27 格 `SlotLockMenu`、基岩 `BedrockSlotLockForms` 與 `/sl hand|<1-9|offhand|clear|status>` 快捷指令。
- **`sort/`** — 自動整理與擴充食物／藥水分類（`gameplay/survival.yml` `auto-sort`；1 測試）
  - 會將 ExoticGarden／Gastronomicon／PotionExpansion／AlchimiaVitae 等物品歸位至「食物」或「藥水」。
- **`tool/`** — 自動切換最快工具 `/bt` 與工具防誤改方塊保護（`ToolTransformGuardManager`；2 測試）
  - `/bt` 跳過剩 1 耐久瀕危工具；防誤改支援蹲下右鍵放行原版去皮／刮氧／鏟徑／耕地。
- **`villager/`** — 村民背包檢視（`Shift+右鍵`）與交易無縫刷新 `/vt`（`gameplay/survival.yml`；1 測試）
  - 背包第 9 格綠寶石兼一鍵刷新（基岩／跨端友好）；Java 交易視窗按 `F` 觸發 `SWAP_OFFHAND` 刷新並重開 `MerchantView`（動態標題列倒數 3 秒與 8 秒防刷過頭確認）。
  - 原生串接客戶端 **Trade Cycling** 模組協議（`trade_cycling:cycle_trades`，`client-mod-bridge: true`，支援 Fabric / NeoForge / Forge 交易介面按鈕與熱鍵），偵測到模組玩家時自動精簡標題避開左上按鈕重疊，並統一沿用所有本服驗證、冷卻與防刷過頭保護。
  - 重置交易前**必須先退回 `MerchantInventory` 0/1 格內物品**防吃物／複製；嚴格限制成年未鎖定（XP=0、Lv.1）且綁定有效 `JOB_SITE` 的村民＋領地 `CONTAINER` 權限；個人關注附魔上限 5 項且不限價格（PDC 持久化）。
- **`wool/`** — 原地直接染色（`gameplay/decor-and-building.yml` `wool-dye-in-place`；1 測試）
  - 支援羊毛三形態／地毯／玻璃／玻璃片／蠟燭免蹲下單格染色，完整保留 `BlockData` 並檢查領地權限。
- **`workbench/`** — 原版工作檯物品留存（`PersistentWorkbenchManager`；1 測試）
  - 關閉原版工作檯時 3×3 材料留存該方塊，破壞／卸載／關服須確保安全處理不遺失或複製。
- **`xp/`** — 經驗銀行與經驗球合併／智慧修補（`gameplay/survival.yml` `xp-bank`、`xp-orb`；1 測試）
  - 經驗銀行預設上限 1,000,000；經驗球合併上限預設 2,000 XP 並附浮字顯示。

---

## 4. Slimefun 整合、物流與工業擴充（24 模組）

- **`cardboard/`** — 領地搬家「方塊打包箱」（`gameplay/cardboard-box.yml`，預設啟用；1 測試）
  - 限領地內白名單容器（DB `WRAPPED`）；**嚴禁界伏盒／背包套娃**。
- **`conveyor/`** — Slimefun CargoNet 專用 Create 風格 3D 視覺輸送帶 `/conveyor`（`gameplay/visual-conveyor.yml`，預設啟用；4 測試）
  - 100% 只讀快照比對（Slimefun `BlockMenu` 優先掃 `WITHDRAW`/`INSERT` 槽位＋`DoubleChest` 歸一化），嚴格限定同張 `CargoNet` 同頻道、水平正交或 45° 斜坡，允許 1 對多分流與共用中繼節點；預設磨製深板岩台階槽型基底（`0.84×0.44`）＋兩側切製銅細條（總寬 `1.00`，每 2 格分段拼接）＋無碰撞 `0.66×0.58×0.66` 帶頻道色環滾輪機匣完整包覆真實節點頭顱。
  - 48 格自動休眠＋全服 `1500` 實體／`80` 條「近 60 秒有流動 → 距離近」優先降級、`/conveyor toggle` 接入 `PlayerPreferencesManager` 持久化、研究 `#850028`、雙端控制台（Java `ConveyorMenu`＋基岩 `BedrockConveyorForm`）與主選單／網頁圖鑑（259 筆）同步。
- **`chunkdestroyer/`** — T1～T5 區塊破壞器（`gameplay/storage.yml` `chunk-destroyer`，預設啟用；1 測試）
  - 固定 1×1 區塊（16×16），單一共享排程器每 10 ticks 輪巡，受全服每批破壞格數預算保護防掉 TPS。
- **`chunkloader/`** — 區塊加載器與燃料緩存預警（`gameplay/storage.yml` `chunk-loader`，預設啟用；2 測試）
  - 27 格燃料緩存自動續航；低燃料／耗盡自動遊戲內與已綁定 Discord 私訊提醒。
- **`crusher/`** — 巨型雙齒輪粉碎磨坊 `/crusher`（`gameplay/crushing-mill.yml`，預設啟用；1 測試）
  - 含 2-tick 3D 齒輪視覺、20-tick 加工與雙口箱子吸推、10-tick 掉物吸料；與 `modular/` 支援倉室共掛橋接。
- **`debugstick/`** — 生存安全調試棒 `SFU_DEBUG_STICK`（`gameplay/survival.yml` `debug-stick`）
  - 僅調整安全外觀屬性，須遵守領地與防刷檢查。
- **`farm/`** — 自動化農牧系統（農場／農田／林業／溫室灑水器／牧場／自動漁網，`gameplay/survival.yml`；2 測試）
  - 林業管理器支援安全跨葉橋接（不誤併獨立扎根鄰樹）、紅樹根系連砍＋單點中心補種、距離 7 格／2560 片樹冠 BFS 清葉＋異種孤兒葉收尾、正下方＋四側面黏液果實頭顱與藤蔓／可可豆／苔蘚地毯收割（保護蜂窩與 `SlimyTreeTaps`）、邊界物理更新＋`FastLeafDecayManager` 銜接，以及圍欄模式分片空閒殘局清掃。
  - 6 台農牧機器全套整合 64×64 農牧木工銅鐵貼圖與立體 3D 模型（`sfutilitybridge:agro/*`）＋ `AgroMachineDisplayManager`（Java 世界內 3D 外殼貼皮、基岩自動隱藏防浮紙並走 Geyser v2 映射）；灑水器預設 6 秒催熟且有 4 秒單格冷卻防重疊；自動存檔拉長至 60s 降 SSD 寫入放大。
- **`fishing/`** — 生態釣魚與圖鑑系統（`gameplay/fishing.yml`，預設啟用；1 測試）
  - 含魚群生態池、Rarity 色階、釣竿模組與魚料理；圖鑑站 `web/` 同步顯示對應材質與稀有度色階。
- **`flux/`** — 通量無線電力網路 `/flux`（`gameplay/storage.yml` `flux-energy`，預設啟用；1 測試）
  - 跨世界傳電、防同網迴路、支援私人／小隊／密碼共享與遠端監控表單。
- **`gourmet/`** — 跨插件美食料理圖鑑（`gameplay/gourmet-codex.yml`，預設啟用；1 測試）
  - **延遲 25 ticks** 掃描 Slimefun / ExoticGarden / Gastronomicon / 生態魚料理與 YAML 補錄清單，確保外部插件已載入完成。
- **`inscription/`** — 鑄魂銘刻台（`gameplay/storage.yml` `soul-inscription`，預設啟用；1 測試）
  - 3×3×2 多方塊驗證、斷電暫停續跑進度、原子化鎖料防複製。
- **`jei/`** — 純伺服器端 JEI 協議橋接（`system/integrations.yml` `jei-bridge`，預設啟用；1 測試）
  - 註冊原生 Plugin Channel（含 `jei:delete_player_item` 握手）；作弊模式僅限 OP 且預設需由設定開啟。
- **`kinetic/`** — 動能綠能工坊（風力風車／水力水車）`/kinetic`（`gameplay/kinetic-energy.yml`，預設啟用；1 測試）
  - 每 5 秒環境評估、2-tick 3D 旋轉與電網即時供電；關服／卸載需清理 `Display` 實體。
- **`logistics/`** — 熔爐原料格守衛、漏斗過濾／黏貼板、漏斗計數器（`gameplay/logistics.yml`，預設啟用；3 測試）
  - 漏斗計數器 PDC 寫回已節流為 **30s** 降 SSD 寫入；熔爐守衛攔截上方推入不可燒物與 Slimefun 物品。
- **`modular/`** — SFU 模塊化工業機械 `/mm`（`gameplay/modular-machinery.yml`，預設啟用；2 測試）
  - 5 類 15 款通用倉室＋多擴充自動組裝線／工業煉金與發酵蒸餾槽，並與 `crusher/` 共掛橋接。
- **`multiblock/`** — 多方塊結構基底、診斷扳手與 Ponder 3D 投影 `/ponder`（2 測試）
  - `BlockDisplay` 投影需在離線／停止／關服時徹底清理；與基岩 `BedrockPonderForms` 同步。
- **`music/`** — 音樂系統、主題歌單、地點情境 BGM、NBS 引擎與復古木質純視覺 UI `/music`（`gameplay/music.yml`＋選用本地覆寫 `gameplay/music-local.yml`，預設啟用；8 測試）
  - Phase 1+2+3 全數完成：`MusicPlaylist`／`PlaybackQueue` 洗牌快照、`/music playlist`／`/music fav`、Java 54 格 28 格分頁與單擊收藏切換、基岩 3 層 `SimpleForm`＋`FormImage` 復古圖示、`NbsPlaybackEngine` 非同步預載＋`requestSeq` 競態防護。
  - Phase 3 純視覺資源包（`resourcepack/tools/build_music_assets.py` 產出 256×256 胡桃木底圖、`font/music_ui.json`、28 張 16×16 像素圖示，總體積 16.14 KB）：Java `MusicMenu` 嚴格以 `ResourcePackManager.hasLoadedPack(viewer)`（＋選填 `java-ui-pack-assumed-loaded`）自動降級防 `□□□`；基岩端由 `bedrock-form-images-enabled` 控制 `FormImage` 路徑 `textures/items/sfutilitybridge/music/*.png`。
  - 地點優先級：纜車（`300`，含 `contexts.cableway-default`）> 電梯（`290`，行程達門檻才切歌）> 留聲機（`250`）> 領地（`200`）> 動態環境（`130`：`fishing > thunder > rain`）> 生態域（`120`：`BiomeMusicProvider`）> 日夜（`100`）> 世界（`10`）；所有情境／領地／纜車皆支援 `playlist:<id>` 輪播；`local-music/` 與 `*.nbs` 受 `.gitignore` 隔離、本地建置自動打進 JAR 並增量釋放。
- **`planner/`** — 製作材料規劃器與網頁圖鑑連動（`gameplay/survival.yml` `material-planner`；2 測試）
  - `web-url` 內建預設 `"https://kubryan.github.io/Slimefun-4-26.3/"`；支援 Java 購物車（`PlannerWebCartMenu`）與基岩表單輸出連結。
  - **材質清單同步**：`src/main/resources/planner-web-catalog-ids.txt` 須與圖鑑站 `web/` 同步。
- **`quest/`** — SFU 任務書進度追蹤（`gameplay/survival.yml` `quests`、`content/quests.yml`）
  - 監聽多方塊使用事件時**刻意不設 `ignoreCancelled = true`**，確保潛行批次合成也能正常紀錄進度。
- **`research/`** — 科技研究同步與 SFU 自訂研究註冊（`gameplay/survival.yml` `research`/`research-sync`；1 測試）
  - **`SfuResearchRegistry` 固定使用研究 ID 區段 `850001..850015`**，勿與原版 Slimefun 或擴充插件衝突；成本改為 `0` 即免研究。
- **`slimeae/`** — AE2 風格丟水冒泡催化合成福魯伊克斯水晶（`system/integrations.yml` `slimeae-integration`；1 測試）
  - 充能賽特斯石英水晶＋下界石英＋紅石粉丟入同一格水催化。
- **`slimefun/`** — 指南分類統一註冊、多方塊批次合成、等價材料引擎（`system/integrations.yml` `recipe-equivalence`；1 測試）
  - **指南分類一律走 `SfuGuideCategoryRegistry`**（勿自行 `new ItemGroup(...)`）；等價材料預設僅啟用「原版銅錠 ↔ 黏液銅錠」。
- **`storage/`** — 簡易儲物網路（免電力，仿 Tom's Storage）（`gameplay/storage.yml` `storage-network`，預設啟用；6 測試）
  - 整合原版箱／木桶／無盡儲存／量子儲存等；強制防溢出銷毀與禁界伏盒套娃，機器自動存檔已優化為 60s 週期。
  - 參考 AE2 模組實作分層快取：不可變零深拷貝 `StorageItemKey`、網路級共享 `SharedStorageNetworkCache`＋`StorageKeyCounter` 單箱 Delta 差值同步、`StorageDirtyEventListener`（Paper 容器／漏斗／方塊事件精準標髒＋自適應退避輪詢）、端點與槽位雙層 O(1) 提示直抽、原地單格更新＋500ms 防抖對帳及合成終端批次拉料。
- **`tutorial/`** — 遊戲內 Slimefun 新手教學（`content/tutorial.yml`，預設啟用）
  - Java 走 `TutorialDialog`、基岩走 `BedrockTutorialForms`。

---

## 5. 近期已完成里程碑（維持最近 5 筆）

- **地獄門 8:1 座標換算工具 `/portalcalc`（`nether/`）**（`2027-01-02`）：新增 `PortalCalcLogic` 與 `PortalCalcCommand`（別名 `/pc`、`/ncalc`，權限 `sfutilitybridge.portalcalc` 預設開放），支援主世界 ↔ 地獄 8:1 精準換算（負座標 `floorDiv`、Y 軸安全鉗制）、指定座標換算與 `/pc wp [x] [y] [z] [名稱]` 直接複用 `WaypointManager#createWaypointManual` 建立永久路徑點（Java 可點擊按鈕＋基岩 `BedrockWaypointForms#openPortalCalcForm` 精簡表單）；全專案 475 項測試通過並標記規格書 `✅ 已實作`。
- **生存 QoL 雙件組：煉藥鍋丟入硬化混凝土與附魔台青金石常駐留存（`concrete/`、`enchanting/`）**（`2027-01-02`）：實作 `BulkConcreteManager`（依玩家拍板僅保留丟入滿水煉藥鍋觸發整組原地硬化、不攔截右鍵；支援玩家與漏斗／投擲器投入、低頻掉落追蹤批次掃描、排除 Slimefun／自訂 Meta 與 `PreferenceKey.BULK_CONCRETE` 開關）與 `PersistentEnchantingManager`＋`PersistentEnchantingRepository`（對齊 `workbench/` Checkout 零複製鎖、單人獨占、DB 遷移 `persistent_enchanting` v1＋原子 YAML 降級、領地 `CONTAINER` 保護、破壞掉落與 Jade HUD 留存數顯示）；全專案 470 項單元測試（含記憶體 SQLite CRUD 測試）通過並標記規格書 `✅ 已實作`。
- **生存 QoL 三件組：穿透標籤開箱、快捷欄防誤丟鎖定與梯子體驗升級（`chest/`、`slotlock/`、`ladder/`）**（`2027-01-02`）：擴充 `PreferencesRepository`／`PlayerPreferencesManager` 支援同欄位整數偏好（`slot_lock_mask`，零新資料表）並為 `BlockedChestOpenManager` 新增通用原版容器安全開啟 API；實作 `PassThroughLabelManager`（牆面告示牌／展示框未蹲下穿透開箱＋領地 `CONTAINER` 放行＋避讓路牌／裝飾工具／空框置入）、`SlotLockManager`＋`SlotLockMenu`＋`SlotLockCommand`（`/lockslot`、`/sl`）＋`BedrockSlotLockForms`（自身背包僅防丟棄、開外部容器嚴格鎖死，雙端個人設定入口）與 `LadderQolManager`（快速滑落清摔傷、輕量加速上爬與最深 32 格含水向下延伸）；全專案 462 項單元測試通過並標記規格書 `✅ 已實作`。
- **平滑實體電梯系統全套實作與精雕 3D 資源包 `pack-v15`（`elevator/`）**（`2027-01-02`）：完成 `elevator/` 全三階段＋高精緻視覺體驗升級（S-curve 運動與井道校驗、SQLite/MySQL 版本化遷移＋YAML 降級、3 款 50～62 元素 3D 主題轎廂＋對應風格 3D 帶窗雙開滑門適配 `3×3`/`2×2`＋頂部動態旋轉 3D 捲揚滾筒＋井道導軌＋各層壁掛數位樓層螢幕＋門楣狀態燈＋過層跳數微音＋主題粒子／超頻電弧＋抵達儀式感、`MusicModule` 優先級 `290`、4 件套與研究 `#850029`、雙端 UI 與主選單掛入）；發佈 `pack-v15`（173 張貼圖／120 項 Geyser 映射）與同步 `web/` 圖鑑 264 項（448 項單元測試與 Vite 建置全過；規格書已標記 `✅ 已實作`）。
- **空中纜車全套 3D 建模、材質包與雙端分流渲染（`pack-v12`）**（`2027-01-02`）：新增 `resourcepack/tools/build_cableway_assets.py` 產出 4 套主題客運車廂（經典原木雪山／全景玻璃膠囊／科技磁浮飛梭／櫻花和風觀光轎）與空車／滿載貨運吊籃之 3D JSON 模型、64×64 專屬圖集、Blockbench `.bbmodel` 原始檔及 7 件套 Slimefun 物品貼圖／3D 模型；升級 `CablewayGondolaRenderer`、`CablewayManager` 與 `ResourcePackManager` 依材質包載入狀態動態切換 Java 單實體 3D 建模／基岩與無包 `BlockDisplay` 降級，同步補齊 Geyser v2 映射（115 項）並發佈 `pack-v12`（`CablewayLogicTest` 全過）。

## 6. 待確認／設計中文件

- （目前無待實作之定稿設計文件）
