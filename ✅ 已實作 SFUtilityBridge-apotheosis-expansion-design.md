# SFUtilityBridge Apotheosis 擴充包設計（七項，修訂定案版）

> 設計日期：2026-12-14；KU 選定第六輪 1、2、3、5、8、9、10，已整合多輪審查修正併入正文。
> 實作狀態：**Phase A（刷怪籠改造、寶石粉鐵砧砸）＋ Phase C（附魔台屬性化、個人化戰利品箱、野外流氓刷怪籠）✅ 已實作並通過建置與 JUnit 5 測試（2026-12-18）**；Phase B（藥水護符擴充、流浪 Boss 宣告）待飾品欄系統與 RC3 Phase 2 入侵者完成後接續。
> 前置：詞綴＋菁英怪 RC3（`SFUtilityBridge-affix-elite-master-design.md`）先行；本文件各項依賴關係見第 9 節分期。

## 1. 刷怪籠改造

- **挖起**：絲綢之觸工具可挖下刷怪籠（插件新增，原版絲綢之觸挖不下），保留怪物類型、改造參數與次數（物品 PDC），領地內才可放置。Slimefun 封閉之鎬的損壞刷怪籠流程不介入、不攔截，留給 Slimefun 自己處理（KU 定案）；**一般非絲綢工具挖改造籠走原版行為（直接破壞、不掉籠子、改造遺失並提示）**，避免無絲綢就能免費帶走刷怪籠。
- **改造**：蹲下＋右鍵籠子以物品改造（防誤放方塊誤耗），每種有次數上限（YAML）：
  - 糖：加速（降低 `MinSpawnDelay`／`MaxSpawnDelay`）
  - 發酵蜘蛛眼：增量（`SpawnCount +1`）
  - 羊毛：靜音（籠子生成音效）
  - 比較器：紅石控制（PDC `redstone_controlled`，`SpawnerSpawnEvent` 檢查 `isBlockIndirectlyPowered()`，通電＝開啟）
  - 鐵欄杆：擴大生成範圍（`SpawnRange +1`）
  - 命名牌：生成怪不自然消失（只設 `setRemoveWhenFarAway(false)`、不給 `CustomName`，ClearLag 可掃；單籠存活上限 16 以籠子 ID 計數，計數比照菁英做實體卸載／載入重建）
  - 時鐘：降速（延遲增加）
  - 刷怪蛋：換怪，**白名單制**（`spawner-egg-whitelist`，預設原版常見敵對生物）
- **上限**：`maxNearbyEntities` 硬上限預設 16；每區塊改造籠 ≤ 2、每領地 ≤ 8，超限拒絕放置。靈魂燈籠（免玩家在場）不做，避免 `ChunkLoader` 爆怪風險（KU 定案）。
- **分工**：`ElectricSpawners` 電力刷怪與本系統原版籠改造不互通；改造籠怪不轉菁英、不掉寶石。mcMMO 經驗不由 SFUtilityBridge 設上限（2026-12-15 KU 定案）：改由 mcMMO 自身 `experience.yml` 的 `Experience_Formula.Mobspawners.Multiplier` 控制，建議設 0.1 讓改造籠農場可緩慢練級；實作前先對照專案內 mcMMO 原始碼確認該設定路徑與預設值，星期五驗收時確認伺服器現值並實測改造籠怪經驗。

## 2. 附魔台屬性化

- **三屬性**：力量（書架類，決定等級上限）、奧秘（蠟燭／頭顱／紫水晶，提高稀有附魔權重）、穩定（黑曜石／獄髓，抵銷詛咒）。
- **操作**：蹲下＋右鍵開三屬性明細 GUI／基岩表單；普通右鍵開原版附魔台＋ActionBar 屬性摘要（原版 GUI 旁無法加面板）。
- 攔截附魔事件改寫選項池，力量達門檻解鎖 31–50 級與特殊附魔進池；與特殊附魔系統共用附魔池。
- **P0 實機驗證**：`EnchantmentOffer#setCost()` 超過 30 級時 Geyser 基岩版按鈕顯示，Phase C 開工前先驗。

## 3. 藥水護符（Talisman 擴充）

- **定位**：不另做護符本體，擴充 Slimefun Talisman 的充能與等級；效果載體為飾品欄（見 `SFUtilityBridge-accessory-system-design.md`），放飾品欄才生效。
- **充能**：合成充能（護符＋對應藥水），不用浸泡；等級上限 II。
- **黑名單**：負面效果＋`INSTANT_HEALTH`、`INSTANT_DAMAGE`、`BAD_OMEN`、`HERO_OF_THE_VILLAGE`；不覆蓋既有更高等級效果。
- **耗秒**：同效果多個只耗一個、其餘待機；1～2 秒掃描，剩餘秒數暫存記憶體，每 15～30 秒或換格／離線刷回 PDC，防快捷欄狂閃。

## 4. 個人化戰利品箱

- **對象**：有 `LootTable` 的箱子、木桶、箱子礦車。轉換時機：首次互動前攔截（開箱、漏斗抽取、破壞任一觸發）。
- **轉換**：先把原 `LootTable` key 與種子存入 PDC／DB，再清空原方塊／礦車 `LootTable` 與實體物品；開啟改開 DB 虛擬個人 Inventory。漏斗、漏斗礦車、敲箱都偷不到（`BlockBreakEvent`／載具破壞保護提示）。
- **DB 鍵規範（防箱子礦車推動洗箱）**：
  - 方塊箱子／木桶：`worldId + 主半邊座標 + 玩家 UUID`（雙層箱統一以主半邊座標為鍵）。
  - **箱子礦車**：因礦車會移動導致座標改變，轉換時寫入固定不可變的 PDC **`container_uuid`**（或實體 UUID），以 `container_uuid + 玩家 UUID` 為 DB 鍵。
- 個人內容依玩家種子生成，注入詞綴裝與寶石機率（接 RC3 loot rules）；自建箱（無 `LootTable`）不受影響。
- 個人粒子只對 16 格內已載入區塊快取座標 `player.spawnParticle()`。

## 5. 流浪 Boss 宣告強化

- 入侵者生成：隨機命名（名字池 YAML）、稀有度色粒子信標柱（掛 `EliteTrackerService`，48 格內有玩家才送、高度封頂 30 格、基岩密度減半）、Title 宣告記錄已宣告 UUID 防洗頻。
- 掉落：必掉寶石（RC3）＋50% 機率掉同稀有度詞綴裝，基底限定盔甲／武器（詞綴池完整類別）。
- 其餘沿用 RC3 入侵者規則；開關 `invader-announce` 與 `elite.yml` 的 `invader.enabled` 連動，兩者皆開才宣告。

## 6. 野外流氓刷怪籠

- 新區塊低機率（預設 0.5%，洞穴高度優先）地下放置：刷怪籠＋哭泣黑曜石＋下方個人化戰利品箱（含刷怪蛋與詞綴裝機率）。
- 事件：`ChunkPopulateEvent` 可靠性列實機驗證，備案 `ChunkLoadEvent#isNewChunk()`；限流佇列每 tick 至多 1～2 區塊。
- 世界白名單預設僅主世界，排除 Galactifun 星球；籠怪不轉菁英。

## 7. 寶石粉鐵砧砸

- 監聽 `EntityChangeBlockEvent`（`FallingBlock` 落地為 `ANVIL`／`CHIPPED_ANVIL`／`DAMAGED_ANVIL`），掃描落點格內 `Item` 實體，按 `itemStack.getAmount()` 整組換算。
- 產出依寶石純度（`CRACKED`～`PERFECT`）遞增；寶石粉固定 PDC、無獨立 UUID，可堆疊進 `Networks`／`SimpleStorage`。
- 寶石粉為重鑄材料之一，RC3 重鑄成本須同步修訂（列跨文件待辦）。

## 8. 設定（`gameplay/apotheosis-expansion.yml`）

```yaml
enabled: false
spawner-modding: false
enchanting-stats: false
potion-charms: false
instanced-loot: false
invader-announce: false
rogue-spawners: false
gem-crushing: false
spawner:
  max-nearby-entities: 16
  max-per-chunk: 2
  max-per-land: 8
  persistent-cap: 16
  egg-whitelist: [ZOMBIE, SKELETON, SPIDER, CREEPER]
rogue-spawner:
  chance: 0.005
  worlds: [world]
invader:
  affix-drop-chance: 0.5
  name-pool: []
```

套件 `apotheosis/`，`ConfigManager` 註冊設定檔，`BridgeModule` 只做熱重載，監聽器於主類別手動註冊（同 RC3 慣例）。

## 9. 分期（依賴排序）

- **Phase A**：刷怪籠改造（無 RC3 依賴）、寶石粉鐵砧砸（寶石系統就緒才開）。
- **Phase B**：流浪 Boss 宣告（依賴入侵者）、藥水護符擴充（依賴飾品欄）。
- **Phase C**：附魔台屬性化、野外流氓刷怪籠、個人化戰利品箱（風險最高放最後）。

## 10. `agy` 盤點清單

- [x] 既有 `EliteTrackerService`、領地 Flags、DB 層、`BedrockFormManager` 介面確認
- [ ] Slimefun Talisman 物品 ID 與充能介面盤點（Phase B）
- [ ] Geyser 31 級以上附魔按鈕實機驗證（P0，部署後實機驗證）
- [ ] `ChunkPopulateEvent` 可靠性實機驗證（已實作 `ChunkLoadEvent#isNewChunk()` 備案開關）
- [x] RC3 重鑄成本同步修訂（寶石粉 0 / 2 / 5）

## 11. 驗收

- 絲綢挖起保留改造；一般非絲綢工具挖改造籠走原版破壞不掉籠；封閉之鎬流程不受影響；蹲下才改造不誤耗。
- 命名牌怪堆疊不超過 16，重啟後計數正確。
- 漏斗／敲箱偷不到個人戰利品；兩玩家同箱內容不同；雙層箱主半邊鍵正確，**箱子礦車推動後仍對應同一 `container_uuid` 不可洗箱**。
- 基岩版 31 級附魔按鈕正常；護符掃描不狂閃、同效果只耗一個。
- 信標柱封頂 30 格、Title 不洗頻；流氓籠不進星球世界。
- 鐵砧砸整組寶石產粉依純度正確、可堆疊進 `Networks`。
