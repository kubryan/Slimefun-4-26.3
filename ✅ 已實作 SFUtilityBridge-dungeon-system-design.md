# SFUtilityBridge 地牢實例系統設計文件（純原生虛空世界版）（✅ 已實作）

> 狀態：**Phase 1 已實作完成（2026-12-19）**，已通過 `.\gradlew.bat build --no-daemon`（`BUILD SUCCESSFUL`，全部 JUnit 5 單元測試通過）。預設 `gameplay/dungeon.yml` 為 `enabled: false`，待服主完成 P0 實機驗證後即可改為 `true` 開放。
> 說明：因專案內尚未放置 `.nbt` 結構檔，`DungeonTemplateBuilder` 同時支援載入 `plugins/SFUtilityBridge/dungeons/templates/<id>.nbt`（Paper Structure API）與內建 13 種主題房程式化備援生成器（保留玫瑰塔裝飾用 `PINK_WOOL`），開服即可直接遊玩測試。
> 開發排程：**排在詞綴＋菁英怪 RC3（`SFUtilityBridge-affix-elite-master-design.md`）Phase 1–2 上線驗證之後**，直接復用其菁英、入侵者 Boss 與個人戰利品箱系統，避免重工。
> 核心變更：拔除 `Multiverse-Core` / `Multiverse-Portals`、`MythicMobs` 與 `EliteMobs` 等所有外部相依，全數由 `SFUtilityBridge` 採純 Paper 26.3 API 內建（虛空世界 `WorldCreator`＋`DungeonBossController` 5 招 YAML 技能積木＋`EntityDamageEvent` 假死攔截＋四層傳送防白嫖守衛），並整合 v5 14 模板（含魔法金屬 M3 主題房與 3 項程式檢查修補；模板為程式生成，尚未進 26.3 遊戲實測），將地牢 HUD 全數移出 ActionBar 以徹底避開 mcMMO 洗版衝突。

## 1. 結論與技術分工

地牢系統**不新增任何第 49 個外部插件**——不安裝 `Multiverse-Core` / `Multiverse-Portals` / `Multiverse-Inventories`，也**不引入 `MythicMobs` 或 `EliteMobs`**（避免 NMS 升版斷裂、Geyser 基岩端模型／hitbox 錯位，以及與無金幣 RC3 詞綴系統衝突）：

- **Paper 原生 `WorldCreator`（`dungeon/` 內建，約 30 行）**：負責建立與載入單一虛空地牢世界 `sfb_dungeon`（空白 `ChunkGenerator`＋固定世界規則），零外部插件衝突、完全不碰 `Galactifun` 星球世界。
- **`SFUtilityBridge`（`dungeon/` 套件，純 Paper API、零 NMS）**：負責房間模板拼裝、分區實例分配、隊伍、刷怪、進度 HUD、戰利品、內建輕量 Boss 引擎（`DungeonBossController`）、假死保護、傳送防白嫖守衛、實例回收與防作弊。
- **實體傳送門（Phase 2 選配）**：改用自家區域觸發（座標範圍／`waypoint/`）或門框方塊偵測，進入後一樣走選單／實例分配流程，不再依賴 `Multiverse-Portals`。

## 2. 與既有系統重疊與相容檢查

- 48 插件清單內無其他地牢實例系統；`Galactifun` 自行管理星球世界，地牢獨立存在於 `sfb_dungeon`，不直接在星球地表生成實例。
- **復用既有系統**：菁英怪（`elite/`）、入侵者 Boss 宣告與個人戰利品箱（`apotheosis/`）、任務書（`quest/`）、路徑點（`waypoint/`）皆直接串接，不另造一套。
- **`TracesDeath` 死亡衝突防護（必做）**：地牢內定案「死亡保留背包不噴裝、回入口房」。若直接觸發原版 `PlayerDeathEvent`，`TracesDeath` 會在實例內生成墓碑，實例一回收墓碑即蒸發或造成複製漏洞。改採**假死攔截機制**（見第 7.1 節）並同步將 `sfb_dungeon` 列入 `TracesDeath` 排除世界作為雙重保險。
- **`mcMMO` ActionBar 衝突防護（必做）**：因伺服器將 mcMMO 經驗與技能通知輸出至 ActionBar，戰鬥中高頻揮擊會瞬間覆蓋 ActionBar 內容。地牢系統一律**不把保命警語與戰鬥進度放在 ActionBar**，改由 **Paper 原生 `BossBar`（清怪進度／Boss 血條）＋ 空主標題 `SubTitle`（技能前搖／進房主題／假死提示）** 承載，將 ActionBar 全權讓給 mcMMO，零閃爍、零遮擋。

## 3. 實例空間方案：單一虛空地牢世界＋分區實例

透過 `WorldCreator("sfb_dungeon")` 配空白 `ChunkGenerator` 建立單一虛空世界，每個實例分配一塊互不重疊的區域（保留足夠間距，防止玩家看見、聽見或跨進別隊實例）：

- **優點**：免除每隊建世界／刪世界的 I/O 負擔與孤兒世界風險；世界規則集中鎖定（冒險模式、禁自然生怪、禁地獄門／終界門、固定時間）。
- **代價與防呆**：同世界共用 TPS，須限制全服同時實例數、單實例怪物數與粒子量；禁止任何方塊破壞／放置／流體／爆炸／鞘翅跨區。

## 4. 房間模板與 v5 程式檢查盤點（待實機驗證）（14 個 `.nbt`）

### 4.1 模板來源與統一規格
- 管理員於創造模式用原版結構方塊製成 `.nbt` 放於 `dungeons/templates/`（更新 jar 不得覆蓋），由 Paper Structure API 載入放置，並分 tick 掃描實例區域內標記方塊。之後升級更立體的建築僅需覆蓋 `.nbt` 檔，不改一行 Java。
- **全部 14 個 v5 模板（`DataVersion: 4189`）已完成程式檢查（尚未進 26.3 遊戲實測，見第 9 節 P0 清單）**：100% 封頂天花板、南北軸 3×3 門洞對齊，且完成 3 項程式檢查修補：
  - **入口房（1 間，北門 `N=9`）**：`dungeon_entrance.nbt`（11×7×11，含 `lime_wool`、`cyan_wool`）。
  - **走廊（2 間，南北雙門 `N=9, S=9`）**：
    - `dungeon_corridor.nbt`（5×6×9，標準石磚走廊）。
    - `dungeon_corridor_trap.nbt`（5×6×13，v5 已將 6 個 `dispenser` 朝向走廊內側並填入 64 支箭矢；由程式監聽 `PlayerInteractEvent` `Action.PHYSICAL` 踩踏 `stone_pressure_plate` 直接發射箭矢，不依賴複雜紅石；**Phase 2 啟用**）。
  - **標準戰鬥／寶藏房（4 間，南北雙門 `N=9, S=9`）**：
    - `dungeon_combat.nbt`（15×8×15）、`dungeon_combat_crypt.nbt`（15×8×15，地穴）。
    - `dungeon_combat_lava.nbt`（15×8×15，v5 已移除 `y=1` 液態熔岩改為嵌入式 `y=0` 岩漿塊溝槽＋中央 3 格安全橋，杜絕淹水、墜落虛空與基岩版擊退掉漿挫折）。
    - `dungeon_treasure.nbt`（9×6×9，v5 已補開 3×3 北門，可直接串接於主線作休整／獎勵房；Phase 2 亦可配合岔路走廊掛於支線）。
  - **魔法金屬 M3 風格主題戰鬥房（4 間，南北雙門 `N=9, S=9`）**：
    - `dungeon_m3_skeleton_cellar.nbt`（13×7×13，骷髏地窖）。
    - `dungeon_m3_white_snake_temple.nbt`（15×9×15，白蛇神殿）。
    - `dungeon_m3_rose_tower.nbt`（11×10×11，玫瑰塔；含 18 塊裝飾用 `pink_wool`）。
    - `dungeon_m3_undead_tomb.nbt`（15×8×15，不死古墓）。
  - **Boss 房（3 間，南門 `S=9`，全數具備 `red/yellow/purple/cyan_wool`）**：
    - `dungeon_boss.nbt`（17×10×17，v5 已補齊 `cyan_wool` 出口）。
    - `dungeon_boss_throne.nbt`（17×10×17，王座 Boss 房）。
    - `dungeon_m3_sky_boss.nbt`（17×10×17，天空神殿 Boss 房）。

### 4.2 標記方塊定義（嚴格白名單，全數收進 YAML）
- **僅掃描白名單標記羊毛**：`red_wool`（刷怪點）、`yellow_wool`（個人化戰利品箱）、`purple_wool`（Boss 生成點）、`lime_wool`（入口出生點）、`cyan_wool`（通關／離開出口）、`orange_wool`（Phase 2 預留：清怪封門點）。
- **防誤刪規則**：掃描器**嚴禁通吃 `*_wool`**，必須只比對 YAML 白名單，確保 `dungeon_m3_rose_tower.nbt` 的 18 塊裝飾用 `pink_wool` 不被刪除。

## 5. 進入流程與遊玩體驗（含無衝突進度 HUD）

1. 玩家從主選單（Java 箱子 GUI／基岩表單）選擇難度與「入場鑰匙」（消耗 Slimefun／原版材料控產；鑰匙於實例就緒、核發入場憑證時才扣除，分配或生成失敗不扣），進入大廳／實例分配。
2. 系統檢查：冷卻、同時實例上限、玩家是否已在其他實例、背包／飾品狀態（如未處於靈魂出竅）。
3. 分配實例區域並分批貼房、替換標記；**全部就緒後才核發一次性合法入場憑證並傳送玩家**。
4. **遊玩中即時提示（Java＋基岩共用，全面避開 mcMMO ActionBar）**：
   - **進房主題提示**：踏入主題房時以「空主標題＋短 `SubTitle`」呈現主題氛圍（不佔用 ActionBar、不刷長篇聊天字）。
   - **戰鬥清怪進度**：普通戰鬥房進行中，透過頂部 **Paper 原生 `BossBar`** 顯示剩餘怪物數與進度比例（例如 `⚔ 戰鬥進度：剩餘 4 / 6 隻`），進入 Boss 房時無縫切換為 Boss 血條，完全不與 mcMMO 經驗條閃爍打架。
   - **斷線重連**：若原實例仍保留席位，登入立即發送提示與一鍵返回入口按鈕／指令。
5. 通關（擊殺 Boss 開啟 `cyan_wool` 出口）、主動離開或逾時後，結算並回收該區實例方塊與實體。

## 6. 內容注入：主題怪池與二階段特色 Boss 系統

### 6.1 房間怪池與輕量主題參數（`dungeons/rooms.yml`）
- **普通怪／菁英怪**：直接呼叫 `elite/` 屬性與詞綴套用器（標記 `sfu_dungeon_instance` PDC，不走自然生成冷卻）。
- **主題怪池與輕量房間參數**：每個模板可選填 `mob-pool`、`waves`（波次）與 `ambient-hook`（Phase 2 選配），在不寫複雜自訂 AI 的前提下做出魔法金屬 RPG 體感：
  - `dungeon_m3_skeleton_cellar` / `dungeon_m3_undead_tomb`：亡靈系怪池（骷髏、凋零骷髏、屍殼），支援 `waves: 2` 破棺增援。
  - `dungeon_m3_white_snake_temple`：毒系怪池（洞穴蜘蛛、女巫、沼骸），Phase 2 可加中央祭壇定時短暫原版毒霧（`AreaEffectCloud`）。
  - `dungeon_m3_rose_tower`：法系／近戰混編，Phase 2 可加中央核心定時為場上怪物微幅回血機制。
  - 命名與文案保持原創二創風格，避免直接照搬外部模組專有名詞造成版權或玩家預期落差。

### 6.2 地牢 Boss 系統：純 Paper API 內建引擎＋5 招 YAML 技能積木＋3 隻二階段特色王
- **引擎選型定案**：由 `SFUtilityBridge` 內建輕量 `DungeonBossController`（約 250–350 行純 Paper API、零 NMS、零外部依賴），不引入 `MythicMobs` 或 `EliteMobs`。保留 `BossSkill` 與 `BossSpawner` 介面以利日後擴充（未來若確實要導入 3D 骨架模型，再以選配 `softdepend` 掛接，不影響現有核心）。
- 拒絕為單一 Boss 硬編碼複雜狀態機，並嚴格遵守**無鎖血無敵、無解盾卡關、Java＋基岩皆可閃招**原則（設定全數收進 `dungeons/bosses.yml`）：

1. **5 個可重複組合的原版 Paper 技能積木**：
   - `GROUND_SLAM`（震地重擊）：鎖定周圍半徑，1.5 秒地面高亮紅圈粒子前搖後造成範圍傷害與短暫擊退。
   - `SUMMON_ADDS`（護衛增援）：於 50% 血線轉階段時，於房內 `red_wool` 點位召喚 2 隻主題護衛怪（上限鎖定，不無限召）。
   - `PROJECTILE_VOLLEY`（扇形彈幕）：前搖後朝目標方向發射 3–5 枚凋零頭顱／火球／箭矢。
   - `BLINK_STRIKE`（預警閃現）：於目標附近地面顯示 1.5 秒落點粒子後現身斬擊（絕不無預警背後瞬殺）。
   - `HAZARD_RING`（區域危險圈）：前搖後於地面生成短暫 `AreaEffectCloud`（毒霧／火焰／落雷預警區），逼迫玩家繞柱走位。

2. **3 間 Boss 房對應 3 隻固定職責二階段王（100% / 50% 血線）**：
   - **石磚古殿（`dungeon_boss`）— 重甲守護者**：近戰坦克定位；技能 `GROUND_SLAM` + 50% 血 `SUMMON_ADDS`（2 隻骷髏護衛）；戰利品箱微幅偏向**近戰武器與攻擊詞綴**。
   - **王座大廳（`dungeon_boss_throne`）— 亡靈領主**：中遠程控場定位；技能 `PROJECTILE_VOLLEY`（凋零彈幕）+ `HAZARD_RING`（地面毒霧圈）；戰利品箱微幅偏向**防具詞綴與寶石**。
   - **天空神殿（`dungeon_m3_sky_boss`）— 蒼穹審判者**：機動遠程定位；技能 `HAZARD_RING`（落雷預警區）+ `GROUND_SLAM`（擊退風暴）；戰利品箱微幅偏向**遠程武器與飾品強化素材**。

3. **數值護欄與基岩版可讀性規範**：
   - **單次傷害上限（Damage Cap）**：每擊最多扣除 Boss 最大血量的 `8%–10%`（YAML 可調），防止畢業詞綴裝 3 秒蒸發 Boss，同時將單人標準 Boss 戰時長控制在 **60–90 秒**；多人組隊僅線性縮放 Boss 血量，不拉高單擊秒殺傷害。
   - **1.5–2 秒強制前搖（避開 ActionBar）**：所有技能施放前皆給足 1.5–2 秒地面外框粒子（基岩端維持 50% 粒子密度但高亮邊界）＋清脆警告音效＋**空主標題 `SubTitle` 短警語**（例如主標題 `""`、副標題 `§c⚠ 震地重擊！快退開！`，`fadeIn: 0ms / stay: 1200ms / fadeOut: 200ms`），確保不被 mcMMO 經驗條洗掉且不擋準心。
   - **結算與宣告**：直接復用 `elite/` 入侵者 Boss 的 Paper 原生 BossBar、擊殺播報與 `apotheosis/` 個人化戰利品箱（原箱本體保持空白防偷取）；通關接任務書（`quest/`），mcMMO 經驗先記錄數據暫不硬設上限。

## 7. 防作弊、假死保護與傳送防白嫖守衛

### 7.1 假死攔截防 `TracesDeath` 衝突（關鍵）
- 監聽 `EntityDamageEvent`（`EventPriority.HIGHEST`，`ignoreCancelled = true`），當 `sfb_dungeon` 內的玩家承受致命傷（`player.getHealth() - event.getFinalDamage() <= 0`）且未觸發手上不死圖騰時：
  1. 取消致命傷事件（不觸發 `PlayerDeathEvent`，徹底避開 `TracesDeath` 墓碑）。
  2. 回滿生命與飽食度、清除負面藥水效果與著火狀態。
  3. 傳送回該實例入口房出生點，扣除實例復活次數（若有設定；耗盡則結算失敗傳回主世界）。
  4. 以 `Title` / `SubTitle` 提示「你在地牢中倒下了（保留裝備）」（不依賴 ActionBar）。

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
   - **`EssentialsHomeService`**：`setHome()` 攔截地牢設家；`teleportHome()` 攔截目的地為地牢；`completeEssentialsArrival()`（原第 461 行 `liveUser.setLastLocation(origin)`）加 `!isDungeonWorld(origin)` 判斷。
   - **`EssentialsWarpService`**：`createWarp()` 攔截地牢建地標；`teleportWarp()` 攔截目的地為地牢；`recordWarpBackLocation()`（原第 194 行 `user.setLastLocation(origin)`）加 `!isDungeonWorld(origin)` 判斷。
   - **`EssentialsBackService`**：`teleportBack()` 檢查 `lastLocation` 不得為 `sfb_dungeon`；`completeBackArrival()`（原第 86 行）加 `!isDungeonWorld(origin)` 判斷。
   - **`EssentialsTeleportService`**：`sendTpaInternal()` 與 `acceptTpa()` 攔截任一方在 `sfb_dungeon`；`acceptTpa()`（原第 365 行 `travelerUser.setLastLocation(...)`）加 `!isDungeonWorld(...)` 判斷。
   - **`EssentialsRtpService`（必補隱藏地雷）**：`isAllowedWorld()`（原第 416 行在 `allowedWorlds.isEmpty()` 時放行所有 `Environment.NORMAL` 世界）必須顯式排除 `sfb_dungeon`。
   - **`HomeTeleportAnimationManager`**：目的地為 `sfb_dungeon` 禁止啟動高空裂隙動畫；身在 `sfb_dungeon` 合法離場時跳過 `Y+80` 升空動畫改直接傳送。
   - **`SoulProjectionManager` 與 `WaypointManager`**：地牢內禁止靈魂出竅與建立個人探索路徑點。
   - **`LandSettings`（`gameplay/land.yml`）**：維持白名單制，絕不將 `sfb_dungeon` 加入 `allowed-worlds`。

### 7.3 空間邊界與異常復原
- **空間邊界**：冒險模式、禁止方塊破壞／放置、活塞、爆炸、**`BlockFromToEvent` 全域鎖死 `sfb_dungeon` 流體流動**、鞘翅飛行。
- **異常復原**：斷線保留實例席位一段時間，逾時釋放；伺服器重啟後啟動掃描，將殘留於 `sfb_dungeon` 的玩家安全傳回主世界出生點並回收未完成實例。
- **ClearLag 與機器**：確認 ClearLag 不清地牢 Boss 與標記實體；禁止於 `sfb_dungeon` 放置 `ChunkLoader` 與刷怪籠。

## 8. 資料與設定

- `gameplay/dungeon.yml`（預設 `enabled: false`）：含世界名 `sfb_dungeon`、同時實例上限、區域間距、逾時、隊伍上限、入場鑰匙配方、標記羊毛白名單定義。
- `dungeons/templates/`：v5 的 14 個 `.nbt` 模板；`dungeons/rooms.yml`：房間權重、難度池、`mob-pool`、`waves` 與 `ambient-hook`；`dungeons/bosses.yml`：3 隻特色 Boss 數值、技能積木組合、單次傷害上限與掉落偏向。
- DB 實例表：實例 ID、隊長、成員、難度、區域原點、狀態、開始／結束時間、通關結果。
- 套件 `dungeon/`，`ConfigManager` 註冊，`BridgeModule` 只做熱重載（不中斷進行中實例），監聽器於主類別手動註冊。

## 9. 分期與驗收

- **Phase 1（證明整條鏈）**：原生 `WorldCreator` 建 `sfb_dungeon` → 單人＋選單＋鑰匙入場 → 啟用 v5 中 13 間直通房與 3 間 Boss 房（含 4 間 M3 主題房與 `mob-pool`；暫緩 `dungeon_corridor_trap`）→ 假死回入口房 → `DungeonTeleportGuard` 與既有服務傳送防線 → 頂部 `BossBar` 剩餘怪數 → 內建 `DungeonBossController`（5 招積木＋3 隻二階段特色王＋`SubTitle` 前搖警語）→ 個人戰利品與通關回收。
- **Phase 2（可玩版本）**：啟用 `dungeon_corridor_trap`（踩板發射器程式觸發）、封門清怪（`orange_wool`）、M3 輕量主題機制（毒霧／破棺二波／回血核心）、多難度、組隊、斷線重連、自家實體傳送門觸發區、任務書／Discord 通關播報。
- **Phase 3（主題地牢）**：Galactifun 星球主題房間池與進度綁定、謎題房、限時排行榜。

### 開工前 P0 實機驗證清單（精簡版）
1. Purpur 26.3 原生 `WorldCreator` 建立 `sfb_dungeon` 後，重啟伺服器載入正常且完全不影響 `Galactifun` 星球世界。
2. v5 的 `DataVersion: 4189` 模板透過 Structure API 分批貼上正常且無 TPS 尖峰；確認玫瑰塔 `pink_wool` 不被誤刪、熔岩房無流體溢流。
3. 假死攔截於 `sfb_dungeon` 生效，確認 `TracesDeath` 不會生成墓碑且裝備零複製。
4. 傳送防白嫖驗證：地牢內無法 `/sethome`、`/setwarp`、`/tpa`、`/tpahere`、`/rtp`、靈魂出竅與建路徑點；離場後 `/back` 無法回地牢；任何無入場憑證之傳送皆被 `DungeonTeleportGuard` 攔截。
5. Boss 戰與 HUD 驗證：單次傷害上限生效；戰鬥中持續觸發 mcMMO ActionBar 時，頂部 `BossBar` 清怪進度／Boss 血條與空主標題 `SubTitle` 技能前搖警語於 Java 與基岩版皆清晰不閃爍；實例回收後實體與方塊完全清除。
