# SFUtilityBridge 地牢實例系統設計文件（純原生虛空世界版）

> 狀態：定案（2026-12-14 KU 拍板＋顧問團審查修訂＋原始碼傳送防線對接），未 push、未實作。
> 開發排程：**排在詞綴＋菁英怪 RC3（`SFUtilityBridge-affix-elite-master-design.md`）Phase 1–2 上線驗證之後**，直接復用其菁英、入侵者 Boss 與個人戰利品箱系統，避免重工。
> 核心變更：拔除 `Multiverse-Core` / `Multiverse-Portals` 相依，改用 Paper 原生 `WorldCreator` 自建單一虛空世界 `sfb_dungeon`；納入 `EntityDamageEvent` 假死攔截防 `TracesDeath` 衝突、`dungeon_boss.nbt` 缺口修補、ActionBar 進度提示，以及對齊現有 `SFUtilityBridge` 傳送體系的四層防白嫖守衛。

## 1. 結論與技術分工

地牢系統**不需安裝 Multiverse-Core 或 Multiverse-Portals**，也不使用 `Multiverse-Inventories`（地牢必須帶原有詞綴裝與飾品入場）：

- **Paper 原生 `WorldCreator`（`dungeon/` 內建，約 30 行）**：負責建立與載入單一虛空地牢世界 `sfb_dungeon`（空白 `ChunkGenerator`＋固定世界規則），零外部插件衝突、完全不碰 `Galactifun` 星球世界，也不增加第 49 個插件的維護風險。
- **`SFUtilityBridge`（`dungeon/` 套件）**：負責房間模板拼裝、分區實例分配、隊伍、刷怪、進度 HUD、戰利品、Boss、假死保護、傳送防白嫖守衛、實例回收與防作弊。
- **實體傳送門（Phase 2 選配）**：改用自家區域觸發（座標範圍／`waypoint/`）或門框方塊偵測，進入後一樣走選單／實例分配流程，不再依賴 `Multiverse-Portals`。

## 2. 與既有系統重疊與相容檢查

- 48 插件清單內無其他地牢實例系統；`Galactifun` 自行管理星球世界，地牢獨立存在於 `sfb_dungeon`，不直接在星球地表生成實例。
- **復用既有系統**：菁英怪（`elite/`）、入侵者 Boss 宣告與個人戰利品箱（`apotheosis/`）、任務書（`quest/`）、路徑點（`waypoint/`）皆直接串接，不另造一套。
- **`TracesDeath` 死亡衝突防護（必做）**：地牢內定案「死亡保留背包不噴裝、回入口房」。若直接觸發原版 `PlayerDeathEvent`，`TracesDeath` 會在實例內生成墓碑，實例一回收墓碑即蒸發或造成複製漏洞。改採**假死攔截機制**（見第 7.1 節）並同步將 `sfb_dungeon` 列入 `TracesDeath` 排除世界作為雙重保險。

## 3. 實例空間方案：單一虛空地牢世界＋分區實例

透過 `WorldCreator("sfb_dungeon")` 配空白 `ChunkGenerator` 建立單一虛空世界，每個實例分配一塊互不重疊的區域（保留足夠間距，防止玩家看見、聽見或跨進別隊實例）：

- **優點**：免除每隊建世界／刪世界的 I/O 負擔與孤兒世界風險；世界規則集中鎖定（冒險模式、禁自然生怪、禁地獄門／終界門、固定時間）。
- **代價與防呆**：同世界共用 TPS，須限制全服同時實例數、單實例怪物數與粒子量；禁止任何方塊破壞／放置／流體／爆炸／鞘翅跨區。

## 4. 房間模板與實測修正（`.nbt` 檢查結果）

### 4.1 模板來源與現有測試房盤點
- 管理員於創造模式用原版結構方塊製成 `.nbt` 放於 `dungeons/templates/`（更新 jar 不得覆蓋），由 Paper Structure API 載入放置，並分 tick 掃描實例區域內標記方塊。
- 第一版僅允許原版方塊，Slimefun 方塊須實機驗證 Structure API 還原度後才開放白名單。
- **已檢視現有 4 個測試模板（`DataVersion: 4189`）之修補待辦**：
  - `dungeon_entrance.nbt`（11×7×11）：含 `lime_wool`（出生）、`cyan_wool`（出口），缺封門標記。
  - `dungeon_combat.nbt`（15×8×15）：含 `red_wool`（刷怪）、`yellow_wool`（戰利品），缺封門標記。
  - `dungeon_boss.nbt`（17×10×17）：含 `red_wool`、`yellow_wool`、`purple_wool`（Boss），**實測缺少 `cyan_wool`（通關出口標記），開工前必須補上**，否則 Boss 擊殺後無出口方塊可替換。
  - `dungeon_corridor.nbt`（5×6×9）：純通道結構，正常。

### 4.2 標記方塊定義（全數收進 YAML，不寫死）
- `red_wool`：刷怪點；`yellow_wool`：個人化戰利品箱；`purple_wool`：Boss 生成點；`lime_wool`：入口出生點；`cyan_wool`：通關／離開出口；`orange_wool`（Phase 2 預留）：清怪封門點。

## 5. 進入流程與遊玩體驗（含進度 HUD）

1. 玩家從主選單（Java 箱子 GUI／基岩表單）選擇難度與消耗「入場鑰匙」（消耗 Slimefun／原版材料控產），進入大廳／實例分配。
2. 系統檢查：冷卻、同時實例上限、玩家是否已在其他實例、背包／飾品狀態（如未處於靈魂出竅）。
3. 分配實例區域並分批貼房、替換標記；**全部就緒後才核發一次性合法入場憑證並傳送玩家**。
4. **遊玩中即時提示（Java＋基岩共用）**：
   - 戰鬥／Boss 房進行中，透過 **ActionBar 顯示剩餘怪物數**（例如 `戰鬥進度：剩餘 4 隻怪物`），讓玩家明確知道還要清幾隻。
   - 斷線重連時，若原實例仍保留席位，登入立即發送提示與一鍵返回入口按鈕／指令。
5. 通關（擊殺 Boss 開啟 `cyan_wool` 出口）、主動離開或逾時後，結算並回收該區實例方塊與實體。

## 6. 內容注入：接既有系統，不重做

- **普通怪／菁英怪**：直接呼叫 `elite/` 屬性與詞綴套用器（標記 `sfu_dungeon_instance` PDC，不走自然生成冷卻）。
- **Boss**：直接接入入侵者 Boss 的宣告、Paper 原生 BossBar、信標柱與掉落規則。
- **戰利品**：接個人化戰利品箱（`apotheosis/` §4），原箱本體保持空白防偷取，依地牢難度注入詞綴裝、寶石與探索寶物。
- **難度與任務**：Phase 1 難度只綁地牢階級，Phase 3 再綁 Galactifun 星球進度；通關接任務書（`quest/`），mcMMO 經驗先記錄數據暫不硬設上限。

## 7. 防作弊、假死保護與傳送防白嫖守衛

### 7.1 假死攔截防 `TracesDeath` 衝突（關鍵）
- 監聽 `EntityDamageEvent`（`EventPriority.HIGHEST`，`ignoreCancelled = true`），當 `sfb_dungeon` 內的玩家承受致命傷（`player.getHealth() - event.getFinalDamage() <= 0`）且未觸發手上不死圖騰時：
  1. 取消致命傷事件（不觸發 `PlayerDeathEvent`，徹底避開 `TracesDeath` 墓碑）。
  2. 回滿生命與飽食度、清除負面藥水效果與著火狀態。
  3. 傳送回該實例入口房出生點，扣除實例復活次數（若有設定；耗盡則結算失敗傳回主世界）。
  4. 發送 Title／ActionBar 提示「你在地牢中倒下了（保留裝備）」。

### 7.2 傳送防白嫖守衛（對齊現有 `SFUtilityBridge` 原始碼）
因現有專案採「`SFUtilityBridge` GUI／無縫裂隙動畫 + 底層 `EssentialsX`」雙軌並行，為徹底杜絕玩家在副本內設家／設地標、利用 `/back` 免費重進、`/tpahere` 拉人白嫖、或在地牢內觸發 `RTP` 飛到隔壁實例，採**底層絕對兜底 + 既有服務友善預檢**兩層防護：

1. **底層集中守衛（新建 `dungeon/DungeonTeleportGuard.java`，手動註冊於主類別）**：
   - **`PlayerTeleportEvent`（`EventPriority.HIGHEST`，`ignoreCancelled = true`）**：
     - 凡 `event.getTo().getWorld()` 為 `sfb_dungeon`，一律檢查玩家是否持有 `DungeonManager` 核發的**一次性合法入場憑證（`authorizedEntries` UUID Set，傳送完成即消耗）**，無憑證直接 `event.setCancelled(true)`（僅具 `sfutilitybridge.dungeon.bypass` 權限之管理員放行）。
     - 同時攔截跨實例同世界非法傳送（玩家已於 `sfb_dungeon` 內時，非系統核准之傳送不得跳出所屬實例邊界）。
     - 此層可一次兜底封死 `/home`、`/warp`、`/back`、`/tpa`、`/tpahere`、`/tp`、Slimefun 傳送裝置與終界珍珠穿區。
   - **`PlayerCommandPreprocessEvent`（`EventPriority.HIGH`，`ignoreCancelled = true`）**：
     - 玩家身處 `sfb_dungeon` 時，直接攔截 `/sethome`、`/setwarp`、`/tpa`、`/tpahere`、`/tpaccept`、`/rtp`、`/tpr`（含 `e` 前綴與 `essentials:` 命名空間），防止繞過 GUI 直打 EssentialsX 指令。
   - **離場 `/back` 清洗（`PlayerTeleportEvent` `MONITOR`）**：
     - 當 `from` 為 `sfb_dungeon` 且 `to` 非 `sfb_dungeon` 時，不寫入（或主動覆寫清除）EssentialsX `User.setLastLocation(...)`，避免原版 EssentialsX 記錄地牢座標。
   - **孤兒實例與重登驅離（`PlayerJoinEvent`）**：
     - 登入時若玩家身在 `sfb_dungeon` 但不屬於任何進行中的實例（或實例已回收／逾時），立即傳回進場前安全座標或主世界出生點。

2. **既有類別與方法預檢清單（提供 Java GUI／基岩表單清楚中文提示，避免點了才被靜默攔截）**：
   - **`EssentialsHomeService`**：
     - `setHome()`：開頭攔截身在 `sfb_dungeon` 設家。
     - `teleportHome()`：若目標 `homeLocation` 在 `sfb_dungeon` 直接攔截。
     - `completeEssentialsArrival()`（原第 461 行 `liveUser.setLastLocation(origin)`）：加 `!isDungeonWorld(origin)` 判斷，離場不寫入 `/back`。
   - **`EssentialsWarpService`**：
     - `createWarp()`：開頭攔截身在 `sfb_dungeon` 建立公開地標。
     - `teleportWarp()`：若目標 `warpLocation` 在 `sfb_dungeon` 直接攔截。
     - `recordWarpBackLocation()`（原第 194 行 `user.setLastLocation(origin)`）：加 `!isDungeonWorld(origin)` 判斷。
   - **`EssentialsBackService`**：
     - `teleportBack()`：檢查 `lastLocation.getWorld()`，若為 `sfb_dungeon` 直接回傳失敗提示。
     - `completeBackArrival()`（原第 86 行 `liveUser.setLastLocation(origin)`）：加 `!isDungeonWorld(origin)` 判斷。
   - **`EssentialsTeleportService`**：
     - `sendTpaInternal()` 與 `acceptTpa()`：任一方（`sender`/`target` 或 `traveler`/`anchor`）身在 `sfb_dungeon` 時直接攔截。
     - `acceptTpa()`（原第 365 行 `travelerUser.setLastLocation(...)`）：加 `!isDungeonWorld(...)` 判斷。
   - **`EssentialsRtpService`（必補隱藏地雷）**：
     - `isAllowedWorld()`（原第 416 行在 `allowedWorlds.isEmpty()` 時會放行所有 `Environment.NORMAL` 世界）：**必須顯式排除 `sfb_dungeon`**，避免 `teleport.yml` 維持 `allowed-worlds: []` 時玩家在副本內觸發 RTP 飛進別隊實例。
   - **`HomeTeleportAnimationManager`**：
     - 目的地為 `sfb_dungeon` 時禁止啟動高空裂隙動畫；若玩家身在 `sfb_dungeon` 觸發合法離場傳送，跳過 `Y+80` 升空動畫（避免穿過封閉屋頂看到隔壁實例）改採直接傳送。
   - **`SoulProjectionManager` 與 `WaypointManager`**：
     - `SoulProjectionManager`：於 `sfb_dungeon` 內禁止啟動靈魂出竅，防止旁觀者穿牆探圖／偷看 Boss 房與隔壁實例。
     - `WaypointManager`：雖為純羅盤導航無傳送能力，仍於 `createWaypointAtCurrentLocation()` 與 `createWaypointManual()` 禁止建立 `sfb_dungeon` 路徑點，避免殘留無效副本座標。
   - **`LandSettings`（`gameplay/land.yml`）**：維持白名單制，絕不將 `sfb_dungeon` 加入 `allowed-worlds`，即可天然阻斷圈地與領地傳送。

### 7.3 空間邊界與異常復原
- **空間邊界**：冒險模式、禁止方塊破壞／放置、活塞、爆炸、流體跨區、鞘翅飛行。
- **異常復原**：斷線保留實例席位一段時間，逾時釋放；伺服器重啟後啟動掃描，將殘留於 `sfb_dungeon` 的玩家安全傳回主世界出生點並回收未完成實例。
- **ClearLag 與機器**：確認 ClearLag 不清地牢 Boss 與標記實體；禁止於 `sfb_dungeon` 放置 `ChunkLoader` 與刷怪籠。

## 8. 資料與設定

- `gameplay/dungeon.yml`（預設 `enabled: false`）：含世界名 `sfb_dungeon`、同時實例上限、區域間距、逾時、隊伍上限、入場鑰匙配方、標記羊毛定義。
- `dungeons/templates/`：房間 `.nbt` 模板；`dungeons/rooms.yml`：房間權重與難度池。
- DB 實例表：實例 ID、隊長、成員、難度、區域原點、狀態、開始／結束時間、通關結果。
- 套件 `dungeon/`，`ConfigManager` 註冊，`BridgeModule` 只做熱重載（不中斷進行中實例），監聽器於主類別手動註冊。

## 9. 分期與驗收

- **Phase 1（證明整條鏈）**：原生 `WorldCreator` 建 `sfb_dungeon` → 單人＋選單＋鑰匙入場 → 3 種房間貼圖與標記掃描（補齊 `dungeon_boss.nbt` `cyan_wool`）→ 假死回入口房 → `DungeonTeleportGuard` 與既有服務傳送防線 → ActionBar 剩餘怪數 → 個人戰利品、Boss 與通關回收。
- **Phase 2（可玩版本）**：房間變體隨機拼裝、封門清怪（`orange_wool`）、多難度、組隊、斷線重連、自家實體傳送門觸發區、任務書／Discord 通關播報。
- **Phase 3（主題地牢）**：Galactifun 星球主題房間池與進度綁定、陷阱與謎題房、限時排行榜。

### 開工前 P0 實機驗證清單（精簡版）
1. Purpur 26.3 原生 `WorldCreator` 建立 `sfb_dungeon` 後，重啟伺服器載入正常且完全不影響 `Galactifun` 星球世界。
2. `DataVersion: 4189` 測試 `.nbt` 模板透過 Structure API 分批貼上正常且無 TPS 尖峰。
3. 假死攔截於 `sfb_dungeon` 生效，確認 `TracesDeath` 不會生成墓碑且裝備零複製。
4. 傳送防白嫖驗證：地牢內無法 `/sethome`、`/setwarp`、`/tpa`、`/tpahere`、`/rtp`、靈魂出竅與建路徑點；離場後 `/back` 無法回地牢；任何無入場憑證之傳送皆被 `DungeonTeleportGuard` 攔截。
5. 基岩版玩家經選單進出、假死回入口、ActionBar 剩餘怪數與 BossBar 顯示正常；實例回收後實體與方塊完全清除。
