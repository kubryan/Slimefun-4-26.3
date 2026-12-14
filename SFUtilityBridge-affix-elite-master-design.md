# SFUtilityBridge 詞綴＋菁英怪整合設計文件（48 插件整合版 — RC3）

> **整合日期**：2026-12-14
> **伺服器基準**：Purpur 26.3 / Java 25 / Slimefun4 / Geyser + Floodgate / 48 插件環境（含 mcMMO、Galactifun、ClearLag、Networks、SimpleStorage 等）
> **文件狀態**：**RC3 候選規格**（已整合 Muse、ChatGPT 與 Claude 三方技術審查修正，待 `agy` 完成既有程式碼、依賴版本與實機盤點驗證後升級為正式實作版）
> **文件組成**：第一部（裝備詞綴閉環系統）＋第二部（菁英怪與世界階級）＋附錄（48 插件整合矩陣）

## 第一部：裝備詞綴閉環系統（Affix & Gem System）

> **配套章節**：本文件「第二部：菁英怪與世界階級」
> **設計定位**：以 Apotheosis（神化）Adventure 模組為藍本，打造純伺服器端（免客戶端模組）、**無金錢經濟（純物品＋經驗消耗）**的裝備詞綴、寶石插槽、重鑄與分解閉環。
> **RC3 關鍵修正**：擴充全裝備類別詞綴池（每類 ≥ 5 條，解決弓／盾／工具抽不滿與神話護甲撞衫）、新增鍛造台升級獄髓與合成格修補防護、加入全身詞綴總量上限（`caps`）、補齊 `ReforgeSeedStore` 持久化與 1x/2x/3x 規則、明確 Phase 1 寶石來源與 Phase 2 詞綴精華閉環、將插槽濃縮為單行 Lore（壓在 6 行內）、明訂黑名單優先於白名單，並補齊 `gameplay/affix.yml` 完整範例。
> **給 `agy` 的執行前置規則**：開始寫程式前，請先依 `SFUtilityBridge-Gemini-agy-rules.md` 與 `project-structure.txt` 盤點下方「第 2 節」列出的既有類別，確認實際套件路徑與方法簽章後，提出實作計畫待確認再動工。

### 1. 已拍板的核心設計決策

| 決策項目 | 定案內容 | 設計考量 |
| :--- | :--- | :--- |
| **特殊附魔 × 詞綴疊加** | **允許疊加，分流定位（1A）** | 特殊附魔維持「功能／主動特效」定位；詞綴與寶石主打「白值補強＋輕量觸發」，並設全身總量上限防失控。 |
| **裝備白名單範圍** | **原版戰鬥／工具裝＋白名單 Slimefun 戰鬥裝（2A）；黑名單永遠優先於白名單** | 允許原版武器、工具、護甲、弓／弩、盾牌及經 `SlimefunItem.getById()` 核對之白名單 Slimefun 裝備；強制排除容器、帶電工具、法杖、Galactifun 太空／氧氣裝、`INFINITY_` 無盡裝、`SlimefunWarfare` 槍械與 `SlimeTinker`。 |
| **數值上限基準** | **Apotheosis 結構＋全域縮放倍率（預設 `0.45`）＋全身總上限** | 透過 `global-stat-multiplier` 控制單件強度，再透過 `caps` 限制全身 5 件疊加總上限，避免反傷／生命值膨脹。 |
| **裝備安全交易模式** | **鏡像鎖格（不暫存真實裝備）** | 裝備全程留在玩家背包原格位並鎖定，台子只顯示鏡像；確認時同 tick 校驗快照、扣料、寫入，零吞裝風險。 |
| **分期策略** | **Phase 1：重鑄＋寶石鑲嵌（含一期寶石來源）；Phase 2：分解台＋詞綴精華完整閉環** | 一期即提供可玩的寶石來源（基礎合成／菁英低機率掉落），二期接入分解台與高階精華消耗完成閉環。 |

### 2. 開發前盤點清單（`agy` 必查項目）

1. **Lore 系統**：盤點 `SpecialEnchantUtil.rebuildLore`（特殊附魔置於最上方）與 `FoodTooltipManager`（標記字串偵測邏輯）。
2. **鐵砧、砂輪、鍛造台與合成格**：盤點 `SpecialEnchantAnvilListener` 並確認 `PrepareSmithingEvent` 與 `PrepareItemCraftEvent` 掛鉤點。
3. **耐久保險**：盤點 `isInsuredBroken` 判定與修復解除鎖定的呼叫點。
4. **設定與模組註冊**：盤點 `ConfigManager`、`BridgeModule` 熱重載介面與主類別手動註冊 Listener 位置。
5. **自動化與生命週期模組**：盤點 `soul/`（靈魂出竅）、自動補貨、自動最佳工具、背包整理與 `database/`（供 `ReforgeSeedStore` 持久化）。
6. **經驗、Slimefun 與 Galactifun**：盤點 `XpBankManager`、`slimefun/` 物品 ID 查詢，並核對實際白名單與黑名單 ID。

### 3. 系統架構與既有註冊接軌

於主插件下新增獨立套件 `affix/`（並與 `elite/` 共用 `CombatRecursionGuard`）：
- **設定檔註冊**：於既有 `ConfigManager` 註冊 `gameplay/affix.yml`，頂層保留 `enabled: false`。
- **模組與監聽註冊**：`AffixModule` 實作既有 `BridgeModule` 僅負責熱重載與啟動校驗；所有監聽器依專案規範於**主類別手動註冊**。

```text
combat/
└── CombatRecursionGuard.java        // [共用] affix 與 elite 共用的反傷／吸血防遞迴守衛＋冷卻

affix/
├── AffixModule.java                 // 實作 BridgeModule（熱重載與白／黑名單啟動校驗）
├── config/
│   └── AffixConfig.java             // 讀取 gameplay/affix.yml（詞綴池、寶石表、配方、總上限）
├── model/
│   ├── AffixRarity.java             // COMMON / UNCOMMON / RARE / EPIC / MYTHIC（供 elite/ 引用）
│   ├── AffixCategory.java           // MELEE / RANGED / ARMOR / TOOL / SHIELD
│   ├── AffixEntry.java              // 單條詞綴實例（id, value, isPercent）
│   ├── GemData.java                 // 寶石資料（id, purity, categoryBonuses；固定數值無獨立 UUID）
│   └── ItemAffixData.java           // 裝備 PDC 完整模型（schemaVersion, baseMaterial, rarity, affixes, maxSockets, gems）
├── storage/
│   ├── AffixPdcCodec.java           // PersistentDataContainer 讀寫與版本遷移
│   └── ReforgeSeedStore.java        // 玩家重鑄種子持久化（database/，綁定 playerUuid，防登出／換裝洗種子）
├── engine/
│   ├── AffixAttributeApplier.java   // ItemMeta AttributeModifier 同步（含原版基礎屬性保留、鍛造升級重算與保險鎖定）
│   ├── AffixRollEngine.java         // 依持久化種子與類別池生成 3 組不重複重鑄預覽（不足池長自動截斷）
│   ├── AffixCombatCache.java        // 玩家觸發型詞綴快取（套用全身總量上限 caps）
│   └── AffixWhitelistService.java   // 原版＋Slimefun 白黑名單判定（黑名單永遠優先，啟動校驗無效 ID）
├── lore/
│   └── LoreSectionCoordinator.java  // 共用 Lore 區段協調器（整合特殊附魔、詞綴、飽食度）
├── gui/
│   ├── LockedSlotSession.java       // 鏡像鎖格狀態、isLocked(uuid, slot) 對外查詢與快照驗證
│   ├── ReforgeGui.java              // Java 重鑄台 GUI（3 選 1 完整預覽＋1x/2x/3x 階梯消耗）
│   ├── SocketGui.java               // Java 寶石鑲嵌／拆卸 GUI
│   ├── SalvageGui.java              // [Phase 2] Java 分解台 GUI
│   └── AffixBedrockForms.java       // 基岩版 BedrockFormManager 整合表單
└── listener/
    ├── AffixCombatListener.java     // 觸發型與遠程／工具事件詞綴結算（HIGHEST/MONITOR、ignoreCancelled、防遞迴）
    ├── AffixCraftProtectListener.java // 鐵砧、砂輪、鍛造台升級獄髓與工作台合併修補保護
    ├── AffixCacheListener.java      // 快取刷新鉤子（換裝、死亡、重生、靈魂出竅、保險修復、離線）
    └── LockedSlotGuardListener.java // 原版事件鎖格保護（Click / Drag / Drop / SwapHand）
```

### 4. 既有系統整合與防衝突規範

#### 4.1 共用 Lore 區段協調器（壓在 6 行內）
直接**重構 `SpecialEnchantUtil.rebuildLore` 並調整 `FoodTooltipManager`** 改走共用 `LoreSectionCoordinator`：
- **固定渲染順序**：`SPECIAL_ENCHANT`（最上方）→ 原生／Slimefun 基礎 Lore → `AFFIX` → `FOOD_TOOLTIP`（最下方）。
- **獨立不可見標記**：三個受管區段採互不重疊標記，詞綴文案嚴禁包含 `FoodTooltipManager` 偵測關鍵字。
- **基岩版行數上限（≤ 6 行）**：`AFFIX` 區段固定為 **1 行稀有度標題＋最多 4 行詞綴＋1 行濃縮插槽列**（例如 `插槽: ◆紅寶石 ◇空 ◇空`），即使神話 4 詞綴＋3 孔也嚴格控制在 **6 行以內**。

#### 4.2 鐵砧、砂輪、鍛造台與合成格保護（協調 `SpecialEnchantAnvilListener`）
1. **鐵砧合併（兩件裝備）**：詞綴僅保留左槽主裝備；若右槽（副素材裝）也帶詞綴或寶石，直接**阻擋合併**並提示。凡鐵砧產出帶詞綴裝備（含附魔書、修補、改名），皆重跑 `AffixAttributeApplier.sync(result)` 與 Lore 協調。
2. **砂輪洗附魔（Grindstone）**：**僅清除原版附魔，完整保留詞綴、插槽與寶石**，並重跑屬性與 Lore 同步。
3. **鍛造台升級（`PrepareSmithingEvent`，如鑽石 → 獄髓）**：保留完整詞綴與寶石，但強制清除舊材質的基礎屬性複本，改以**新產出材質（獄髓）的 `getDefaultAttributeModifiers(slot)`** 重建基礎屬性後再疊加 `sfu_affix_*`，並更新 PDC 的 `baseMaterial`。
4. **工作台合成格修補（`PrepareItemCraftEvent`）**：若原料包含任一件帶詞綴或寶石的裝備，直接**阻擋原版合併修補**（防止合成格默默洗掉所有 PDC）。

#### 4.3 耐久保險鎖定狀態處理（`isInsuredBroken`）
- 觸發保險鎖定時移除 `sfu_affix_*` 靜態屬性修飾器（保留 PDC）並刷新快取；鎖定期間快取跳過該裝備，重鑄台／寶石台／分解台一律拒絕鎖定；修復解除後立即重跑 `AffixAttributeApplier.sync` 與快取刷新。

#### 4.4 物品層級 `ItemMeta AttributeModifier` 與原版屬性版本同步
- 所有靜態屬性掛於物品 `ItemMeta`（搭配 `EquipmentSlotGroup`），命名空間前綴固定為 `sfu_affix_`。
- 首次寫入前複製 `item.getType().getDefaultAttributeModifiers(slot)` 以免清空原版基礎數值；同時在 PDC 記錄 `baseMaterial` 與 `mcDataVersion`，若偵測到裝備材質變更（鍛造升級）或伺服器更新 MC 版本，自動以最新預設屬性重算基礎值後再套用 `sfu_affix_*`，避免卡在舊版數值。

#### 4.5 傷害防遞迴、快取刷新與自動化鎖格相容
- `AffixCombatListener` 採 `EventPriority.HIGHEST`（改傷）或 `MONITOR`（純吸血／觸發），強制 `ignoreCancelled = true`，吸血與反傷皆經共用 **`CombatRecursionGuard`**。
- 快取刷新時機：登入、換裝／切換手持／副手、死亡、重生、進出靈魂出竅、保險鎖定／修復、重鑄／鑲嵌完成；離線時清除。
- `LockedSlotSession` 攔截 Click / Drag / Drop / SwapHand，並對外提供 `isLocked(UUID, int slot)` 供**自動補貨、自動最佳工具、背包整理**模組跳過鎖定格。

### 5. 稀有度、詞綴池、全身總上限與寶石閉環

#### 5.1 五階稀有度與重鑄台規則（Apotheosis 3 選 1 種子制）
- **1x / 2x / 3x 的差異**：三格預覽分別代表三組不同的隨機詞綴＋孔數結果（如附魔台式 3 選 1），玩家在扣費前即可**完整預覽三組結果的詞綴與孔數**——左格（1x）最便宜，中格（2x）與右格（3x）雖消耗 2 倍／3 倍材料與經驗，但若骰出高孔數或理想詞綴組合，玩家可選擇直接買下該結果，且可於 YAML 設定 `slot-quality-bias`（2x／3x 享有較高的孔數與數值骰點下限）。
- **`ReforgeSeedStore` 持久化**：種子**綁定玩家 `UUID` 並持久化存入 `database/`**（不綁單一裝備），登出重登、伺服器重啟或更換待重鑄裝備皆不會洗掉種子；唯有完成一次重鑄才會更新種子。
- **已鑲嵌寶石保護**：裝備仍有寶石時預設阻擋重鑄並提示先拆卸。Phase 1 經驗一律扣玩家身上等級。

| 稀有度（ID） | 顯示名稱與配色 | 詞綴數量 | 最大寶石孔數 | 重鑄預覽經驗（1x / 2x / 3x） |
| :--- | :--- | :---: | :---: | :---: |
| `COMMON` | 普通（`#AAAAAA` 灰白） | 1 條 | 0 孔 | 3 / 6 / 9 級 |
| `UNCOMMON` | 精良（`#55FF55` 綠） | 2 條 | 0～1 孔 | 5 / 10 / 15 級 |
| `RARE` | 稀有（`#5555FF` 藍） | 2～3 條 | 1～2 孔 | 8 / 16 / 24 級 |
| `EPIC` | 史詩（`#AA00AA` 紫） | 3～4 條 | 1～3 孔 | 12 / 24 / 36 級 |
| `MYTHIC` | 神話（`#FFAA00` 橘） | 4 條 | 2～3 孔（YAML 可調至 4） | 18 / 36 / 54 級 |

#### 5.2 全裝備類別詞綴池（每類 ≥ 5 條，防抽空與撞衫）
抽詞綴時若目標類別可用詞綴數小於設定數量，上限自動截斷為可用池大小。數值公式：`最終數值 = 原味基準 × global-stat-multiplier (0.45) × attribute-multiplier`：

| 詞綴 ID | 適用類別 | 類型 | 神話原味基準（1.0x） | 預設生存實算值（0.45x） | 實作方式 |
| :--- | :--- | :--- | :---: | :---: | :--- |
| `attack_damage` | 近戰 | 靜態 | +6.0 ～ +10.0 | +2.7 ～ +4.5 | `ItemMeta` `ATTACK_DAMAGE` |
| `attack_speed` | 近戰 | 靜態 | +20% ～ +40% | +9% ～ +18% | `ItemMeta` `ATTACK_SPEED` |
| `entity_reach` | 近戰 | 靜態 | +0.75 ～ +1.5 格 | +0.35 ～ +0.7 格 | `ItemMeta` `ENTITY_INTERACTION_RANGE` |
| `projectile_damage` | 弓／弩 | 事件 | +25% ～ +45% | +11% ～ +20% | `AffixCombatListener` 投射物乘傷 |
| `arrow_velocity` | 弓／弩 | 事件 | +20% ～ +35% | +9% ～ +16% | `EntityShootBowEvent` 箭速加成 |
| `crit_chance` | 近戰、弓／弩 | 觸發 | +15% ～ +30% | +7% ～ +14% | `AffixCombatListener`（1.5x 暴擊） |
| `crit_damage` | 近戰、弓／弩 | 觸發 | +25% ～ +50% | +11% ～ +23% | 暴擊時額外倍率加成 |
| `life_steal` | 近戰、弓／弩 | 觸發 | 8% ～ 15%（`mult: 0.8`） | **2.9% ～ 5.4%** | `AffixCombatListener`（0.5s 冷卻＋守衛） |
| `armor` | 護甲、盾 | 靜態 | +4.0 ～ +7.0 | +1.8 ～ +3.2 | `ItemMeta` `ARMOR` |
| `armor_toughness` | 護甲、盾 | 靜態 | +2.0 ～ +4.0 | +0.9 ～ +1.8 | `ItemMeta` `ARMOR_TOUGHNESS` |
| `max_health` | 護甲、盾 | 靜態 | +6.0 ～ +10.0 | +2.7 ～ +4.5 | `ItemMeta` `MAX_HEALTH` |
| `knockback_resistance` | 護甲、盾 | 靜態 | +15% ～ +30% | +7% ～ +14% | `ItemMeta` `KNOCKBACK_RESISTANCE` |
| `thorns_reflect` | 護甲、盾 | 觸發 | 12% ～ 25% | 5.4% ～ 11.3% | `AffixCombatListener`（守衛） |
| `movement_speed` | 靴子 | 靜態 | +15% ～ +30% | +7% ～ +14% | `ItemMeta` `MOVEMENT_SPEED` |
| `fall_damage_reduction` | 靴子 | 觸發 | -25% ～ -45% | -11% ～ -20% | `EntityDamageEvent (FALL)` 減傷 |
| `oxygen_bonus` | 頭盔 | 靜態 | +2.0 ～ +4.0 | +0.9 ～ +1.8 | `ItemMeta` `OXYGEN_BONUS` |
| `mining_efficiency` | 工具 | 靜態 | +25% ～ +50% | +11% ～ +23% | `ItemMeta` `MINING_EFFICIENCY` |
| `block_reach` | 工具 | 靜態 | +1.0 ～ +2.0 格 | +0.45 ～ +0.9 格 | `ItemMeta` `BLOCK_INTERACTION_RANGE` |
| `unbreaking_chance` | 工具 | 觸發 | 20% ～ 40% | 9% ～ 18% | `PlayerItemDamageEvent` 機率免損 |
| `fortune_bonus` | 工具 | 觸發 | 15% ～ 30% | 7% ～ 14% | 非複製類礦石額外掉 1 個 |
| `xp_boost` | 工具、近戰 | 觸發 | +25% ～ +50% | +11% ～ +23% | 挖掘／擊殺經驗加成 |

> 各類別池大小：近戰 **7 條**、弓／弩 **5 條**、護甲 **5～7 條**（依部位含移速／摔傷減免／氧氣）、盾牌 **5 條**、工具 **5 條**，全面杜絕抽不滿與神話護甲撞衫。

#### 5.3 全身詞綴總量上限（Total Caps）
為防 5 件裝備（4 件護甲＋盾牌）疊加爆表，透過 `gameplay/affix.yml` 的 `caps` 強制封頂：
- 觸發型詞綴於 `AffixCombatCache` 彙總時直接截斷至上限（如 `thorns_reflect_total: 0.25`、`crit_chance_total: 0.40`、`life_steal_total: 0.10`）。
- 靜態型詞綴（如 `max_health_total: 12.0` 最多 +6 顆心）於裝備穿脫刷新快取時檢核玩家總詞綴加成，超額部分透過玩家層級負值補償修飾器（`sfu_affix_cap_clamp`）平滑壓帽，脫裝即自動釋放。

#### 5.4 寶石（Gem）、堆疊相容與 Phase 1 / 2 素材閉環
- **純度與堆疊**：`CRACKED` → `FLAWED` → `NORMAL` → `FLAWLESS` → `PERFECT`；**同類型＋同純度採固定數值，PDC 僅存 `gem_id` 與 `purity`（絕不寫獨立 UUID）**，可完美堆疊進 `Networks` 與 `SimpleStorage`。
- **Phase 1 寶石與重鑄來源（讓一期即可完整遊玩）**：
  - **一期重鑄材料**：消耗原版素材（青金石、紫水晶碎片、鑽石、獄髓碎片）＋玩家經驗等級。
  - **一期寶石來源**：開放基礎合成配方（如紫水晶塊＋鑽石＋對應原版催化物合成 `CRACKED`/`FLAWED` 寶石），並於第二部 Phase 1 菁英怪掉落池加入低機率 `CRACKED`/`FLAWED` 寶石原石。
- **Phase 2 完整閉環（詞綴精華定義）**：
  - 玩家將淘汰詞綴裝丟進 `SalvageGui` 分解台，依裝備稀有度拆解為對應階級可堆疊「詞綴精華」×1～2；菁英怪與入侵者亦掉落對應階級詞綴精華與高純度寶石。
  - Phase 2 起，`RARE` 以上重鑄**必須消耗「對應階級詞綴精華」**＋原版素材＋經驗，正式閉合「冒險打菁英 → 掉寶石與精華 → 重鑄與鑲嵌 → 淘汰裝備分解回精華」的無金錢循環。

### 6. Java GUI 與基岩版表單流程

- **Java 版**：`ReforgeGui` 上方顯示鎖定裝備鏡像與稀有度切換，中央並列 3 個完整預覽格（顯示 1x / 2x / 3x 消耗與預期詞綴／孔數）；`SocketGui` 左側顯示裝備鏡像與孔位，右側列出背包合法寶石與拆卸鈕（消耗分離符取回或免費摧毀清空）。
- **基岩版（`BedrockFormManager`）**：重鑄預覽頁採「選項 1（1x）」「選項 2（2x）」「選項 3（3x）」「取消」四按鈕；寶石選單底層綁定 **`slotIndex + itemSnapshotHash`** 回查原格位，禁止以名稱比對。

### 7. `gameplay/affix.yml` 完整設定檔範本

```yaml
enabled: false

balance:
  # 0.45 = 適合原版+Slimefun生存；1.0 = Apotheosis 原味倍率
  global-stat-multiplier: 0.45
  attribute-multipliers:
    attack_damage: 1.0
    attack_speed: 1.0
    max_health: 1.0
    life_steal: 0.8
  # 全身裝備疊加總上限（防 5 件神話裝數值失控）
  caps:
    max_health_total: 12.0       # 最多 +6 顆心
    thorns_reflect_total: 0.25   # 最多反彈 25%
    crit_chance_total: 0.40      # 最多 +40% 暴擊率
    life_steal_total: 0.10       # 最多 10% 吸血
    movement_speed_total: 0.25   # 最多 +25% 移速

compatibility:
  allow-stack-with-special-enchants: true
  block-reforge-when-socketed: true
  disable-when-insured-broken: true
  # 規則：黑名單永遠優先於白名單；啟動時必以 SlimefunItem.getById(id) 校驗
  slimefun-whitelist: []
  slimefun-blacklist-prefixes:
    - "BACKPACK"
    - "COOLER"
    - "ELECTRIC_"
    - "ENERGY_"
    - "INFINITY_"
    - "SPACE_SUIT"
    - "OXYGEN_"
    - "THERMAL_PADDING"

rarities:
  COMMON:
    display-name: "普通"
    color: "#AAAAAA"
    affix-count: [1, 1]
    sockets: [0, 0]
    base-xp-levels: 3
    phase1-materials: { LAPIS_LAZULI: 4 }
    phase2-essence-cost: 1
  UNCOMMON:
    display-name: "精良"
    color: "#55FF55"
    affix-count: [2, 2]
    sockets: [0, 1]
    base-xp-levels: 5
    phase1-materials: { AMETHYST_SHARD: 6, LAPIS_LAZULI: 8 }
    phase2-essence-cost: 1
  RARE:
    display-name: "稀有"
    color: "#5555FF"
    affix-count: [2, 3]
    sockets: [1, 2]
    base-xp-levels: 8
    phase1-materials: { DIAMOND: 2, AMETHYST_SHARD: 8 }
    phase2-essence-cost: 2
  EPIC:
    display-name: "史詩"
    color: "#AA00AA"
    affix-count: [3, 4]
    sockets: [1, 3]
    base-xp-levels: 12
    phase1-materials: { DIAMOND: 4, BLAZE_ROD: 4 }
    phase2-essence-cost: 2
  MYTHIC:
    display-name: "神話"
    color: "#FFAA00"
    affix-count: [4, 4]
    sockets: [2, 3]
    base-xp-levels: 18
    phase1-materials: { NETHERITE_SCRAP: 1, DIAMOND: 6 }
    phase2-essence-cost: 3

reforge:
  # 2x / 3x 預覽格的品質下限加權（0.0 = 純隨機三選一；>0 = 高價格保底較佳骰點下限）
  slot-quality-bias: [0.0, 0.15, 0.30]

affix-pool:
  attack_damage:      { categories: [MELEE],               weight: 20, mythic-range: [6.0, 10.0] }
  attack_speed:       { categories: [MELEE],               weight: 16, mythic-range: [0.20, 0.40] }
  entity_reach:       { categories: [MELEE],               weight: 10, mythic-range: [0.75, 1.50] }
  projectile_damage:  { categories: [RANGED],              weight: 22, mythic-range: [0.25, 0.45] }
  arrow_velocity:     { categories: [RANGED],              weight: 14, mythic-range: [0.20, 0.35] }
  crit_chance:        { categories: [MELEE, RANGED],       weight: 15, mythic-range: [0.15, 0.30] }
  crit_damage:        { categories: [MELEE, RANGED],       weight: 14, mythic-range: [0.25, 0.50] }
  life_steal:         { categories: [MELEE, RANGED],       weight: 10, mythic-range: [0.08, 0.15] }
  armor:              { categories: [ARMOR, SHIELD],       weight: 20, mythic-range: [4.0, 7.0] }
  armor_toughness:    { categories: [ARMOR, SHIELD],       weight: 16, mythic-range: [2.0, 4.0] }
  max_health:         { categories: [ARMOR, SHIELD],       weight: 18, mythic-range: [6.0, 10.0] }
  knockback_resistance: { categories: [ARMOR, SHIELD],     weight: 14, mythic-range: [0.15, 0.30] }
  thorns_reflect:     { categories: [ARMOR, SHIELD],       weight: 12, mythic-range: [0.12, 0.25] }
  movement_speed:     { categories: [ARMOR_BOOTS],         weight: 15, mythic-range: [0.15, 0.30] }
  fall_damage_reduction: { categories: [ARMOR_BOOTS],      weight: 12, mythic-range: [0.25, 0.45] }
  oxygen_bonus:       { categories: [ARMOR_HELMET],        weight: 12, mythic-range: [2.0, 4.0] }
  mining_efficiency:  { categories: [TOOL],                weight: 22, mythic-range: [0.25, 0.50] }
  block_reach:        { categories: [TOOL],                weight: 14, mythic-range: [1.0, 2.0] }
  unbreaking_chance:  { categories: [TOOL],                weight: 18, mythic-range: [0.20, 0.40] }
  fortune_bonus:      { categories: [TOOL],                weight: 12, mythic-range: [0.15, 0.30] }
  xp_boost:           { categories: [TOOL, MELEE],         weight: 12, mythic-range: [0.25, 0.50] }

gems:
  # 同類型＋同純度採固定數值（無獨立 UUID），可堆疊存入 Networks / SimpleStorage
  purity-multipliers: { CRACKED: 0.35, FLAWED: 0.55, NORMAL: 0.75, FLAWLESS: 0.90, PERFECT: 1.00 }
  types:
    ruby:
      display-name: "紅寶石"
      bonuses: { MELEE: { attack_damage: 3.0 }, RANGED: { projectile_damage: 0.15 }, ARMOR: { max_health: 3.0 } }
    sapphire:
      display-name: "藍寶石"
      bonuses: { ARMOR: { armor: 2.5 }, SHIELD: { armor_toughness: 2.0 }, TOOL: { mining_efficiency: 0.25 } }
    topaz:
      display-name: "黃玉"
      bonuses: { MELEE: { crit_chance: 0.10 }, RANGED: { arrow_velocity: 0.15 }, TOOL: { xp_boost: 0.20 } }
    amethyst_gem:
      display-name: "紫晶核心"
      bonuses: { MELEE: { life_steal: 0.04 }, ARMOR: { thorns_reflect: 0.06 }, SHIELD: { knockback_resistance: 0.15 } }
```

### 8. JUnit 5 單元測試與驗收清單（第一部）

- **詞綴池與上限測試**：驗證 5 大裝備類別各可抽出不重複詞綴不死迴圈；驗證 5 件裝備疊加後觸發與靜態總值皆受 `caps` 封頂。
- **Lore 區段協調測試**：驗證順序為「特殊附魔 → 原生／SF Lore → 詞綴與單行插槽（≤ 6 行）→ 飽食度」。
- **鐵砧／砂輪／鍛造台／合成格測試**：驗證雙詞綴合併與合成格修補遭阻擋；驗證鑽石升獄髓後採用獄髓基礎屬性＋保留詞綴；驗證砂輪洗附魔保留詞綴。
- **耐久保險與種子持久化測試**：驗證 `isInsuredBroken` 屬性失效與禁重鑄；驗證登出重登／換裝不洗 `ReforgeSeedStore` 種子。
- **白黑名單與堆疊測試**：驗證黑名單永遠優先於白名單；驗證同類同純度寶石 `isSimilar == true` 可堆疊進網路。

## 第二部：菁英怪與世界階級（Elite & World Tiers — RC3）

> **配套章節**：本文件「第一部：裝備詞綴閉環系統」
> **RC3 關鍵修正**：改用 `EntitiesLoadEvent`／`EntitiesUnloadEvent` 取代 `ChunkLoadEvent`、重套屬性前保留血量比例＋首次轉換補滿血、傷害倍率改走 `EntityDamageByEntityEvent`（涵蓋箭矢與藥水）且 `swift` 不假設怪物有 `ATTACK_SPEED`、召喚小怪零掉落零經驗、高底傷怪改用 `entity-damage-scale` 縮放保留史詩／神話差距、`COOP_TOTAL` 明訂全隊共用一份戰利品（防多人倍增），並統一用字為「菁英」。

### 9. 核心決策總覽

| 項目 | 定案規則（RC3） | 設計理由 |
| :--- | :--- | :--- |
| **菁英雙來源** | ① 自然生成敵對白名單怪機率轉菁英＋區塊冷卻；② 野外探險定時主動生成「入侵者 Boss（Apothic Invader）」 | 兼顧日常遭遇與 Apotheosis 招牌 Boss 儀式感，並防止非敵對或未知生物誤轉。 |
| **防農場三層控管** | ① 生成資格（`SpawnReason`＋白黑名單＋世界/3×3 區塊原子冷卻）；② 傷害歸屬（獨立玩家傷害表）；③ 獎勵門檻（`INDIVIDUAL` 或 `COOP_TOTAL` ≥ 50%，**全隊共用一份掉落**） | 封堵刷怪籠、摔殘尾刀、環境掛機塔與多人組隊倍增寶石漏洞。 |
| **世界階級解析** | 手動 `world-tiers` > Galactifun 行星 ID 映射 > 公里對數距離分桶後備 > 預設 `+0` | 解決火星／金星軌道相位跨桶問題，確保已知星球階級穩定，同時自動兼容未知星球。 |
| **Phase 1 解耦** | 透過 `EliteLootProvider` 介面接入掉落（一期先給經驗＋低機率初階寶石原石，二期接完整精華與高純度寶石工廠） | 確保 Phase 1 即可與詞綴鑲嵌聯動，同時不強耦合未完成的 Phase 2 模組。 |
| **預設開關** | `enabled: false` 且 `invader.enabled: false` | 與 `gameplay/affix.yml` 一致，方便測試服分期驗證。 |

### 10. 開發前盤點清單（`agy` 必查項目，禁止猜測 API）

1. **領地保護介面**：盤點 `LandProtectionListener.onCreatureSpawn`（約第 1106 行）並抽離／呼叫**共用領地生成許可服務**，供自然菁英與主動入侵者共用。
2. **個人開關模式**：盤點 `PhantomControlManager.onPhantomCreatureSpawn`，比照設計世界／玩家開關。
3. **mcMMO 橋接**：盤點 `mcmmo/McMmoBridgeManager` 既有 `softdepend` 與經驗事件處理方式。
4. **詞綴與共用守衛**：盤點 `affix/` 與 `combat/CombatRecursionGuard` 實際簽章。
5. **Galactifun 實機驗證**：確認實際版本之 API 套件名、`PlanetaryWorld`、行星識別鍵、`distanceTo(BaseUniverse.EARTH)` 單位與主執行緒限制，以及外星生物實際 `SpawnReason`。
6. **ClearLag 與 `ElectricSpawners` 實機確認**：確認 ClearLag 排除命名怪設定；同時確認 `ElectricSpawners` 生怪所觸發的 `SpawnReason`（若為 `CUSTOM`，盤點如何在 Galactifun 星球排除電動刷怪籠實體）。

### 11. 系統架構與既有註冊接軌

新增獨立套件 `elite/`，設定檔 `gameplay/elite.yml` 經 `ConfigManager` 註冊；`EliteModule` 實作既有 `BridgeModule` 僅負責熱重載與啟動校驗，所有監聽器依專案規範於**主類別手動註冊**。

```text
combat/
└── CombatRecursionGuard.java        // [共用] 與 affix/ 共用反傷／吸血防遞迴守衛＋冷卻

elite/
├── EliteModule.java                 // 實作 BridgeModule（熱重載、世界／白名單校驗、觸發 Galactifun 快照）
├── config/
│   └── EliteConfig.java             // 讀取 gameplay/elite.yml（經 ConfigManager 管理）
├── bridge/
│   ├── GalactifunWorldTierBridge.java // 隔離類別載入；僅偵測到 Galactifun 啟用時實例化，防 NoClassDefFoundError
│   └── EliteLootProvider.java       // 掉落服務介面（Phase 1 / Phase 2 解耦切換）
├── model/
│   ├── EliteTier.java               // UNCOMMON / RARE / EPIC / MYTHIC（對應 AffixRarity）
│   ├── MobAffix.java                // 8 種怪物詞綴定義與參數上限
│   └── ChunkGroupKey.java           // record(UUID worldId, int groupX, int groupZ)（Math.floorDiv）
├── engine/
│   ├── EliteRollEngine.java         // 兩階段唯一演算法（總機率 → 世界階級加權抽取階級 → 抽詞綴）
│   ├── EliteAttributeApplier.java   // 冪等 AttributeModifier（保留血量比例、首次補滿血、null 屬性防呆）
│   ├── EliteTrackerService.java     // 活躍追蹤、EntitiesLoad 重建、傷害歸屬表、BossBar、24 格粒子與脫戰計時
│   ├── EliteSpawnCooldownStore.java // 原子性 3×3 區塊冷卻（僅轉換成功寫入）＋入侵者個人冷卻
│   └── InvaderSpawnScheduler.java   // [Phase 2] 入侵者 Boss 排程、pre-spawn 標記、鎖敵與安全格搜尋
└── listener/
    ├── EliteSpawnListener.java      // CreatureSpawnEvent 自然轉換（pre-spawn 標記跳過、白黑名單、共用領地檢查）
    ├── EliteLifecycleListener.java  // EntitiesLoadEvent / EntitiesUnloadEvent / EntityRemove / WorldUnload 追蹤重建與清理
    ├── EliteCombatListener.java     // 統一傷害倍率結算（含近戰／箭矢／藥水）、傷害歸屬、詞綴觸發、mcMMO 上限
    └── EliteLootListener.java       // EntityDeathEvent 獎勵結算、召喚小怪清掉落／清經驗、共用掉落分配
```

### 12. 生成安全、防農場與生命週期規則

#### 12.1 敵對生物白名單＋強制黑名單雙層過濾
- **防二次轉換（入口第一行）**：`EliteSpawnListener` 見實體 PDC 已含 `sfu_elite_invader`、`sfu_elite_tier` 或 `sfu_elite_minion`，立即 `return`。
- **白名單優先、黑名單一票否決**：僅允許 `mob-whitelist` 敵對生物轉換；`mob-blacklist` 永遠優先於白名單（預設排除 `CREEPER`、`WARDEN`、`WITHER`、`ENDER_DRAGON`、`ELDER_GUARDIAN`，重疊時印 `WARN` 並以黑名單為準）。
- **Galactifun `CUSTOM` 例外**：僅對「Galactifun 行星世界＋`galactifun-custom-spawn-types` 白名單」放行，仍須通過黑名單、領地與區塊冷卻，並於盤點確認排除 `ElectricSpawners` 跨星球生成的實體。
- **領地許可共用介面**：自然菁英與入侵者皆直接呼叫既有領地服務的生成許可方法，且事件已取消（`ignoreCancelled = true`）時絕不轉換。

#### 12.2 原子性 3×3 區塊冷卻（修正負座標與跨世界）
- 強制使用 `Math.floorDiv(chunkX, 3)`、`Math.floorDiv(chunkZ, 3)` 與 `record ChunkGroupKey(UUID worldId, int groupX, int groupZ)`。
- **僅在成功完成菁英轉換時原子寫入冷卻**；轉換失敗不消耗冷卻，同一 tick 同一區塊群至多成功轉換 1 隻。

#### 12.3 實體載入與卸載生命週期（`EntitiesLoadEvent` / `EntitiesUnloadEvent`）
- Paper 1.17+ 實體與區塊分開載入，**禁止使用 `ChunkLoadEvent#getEntities()`**，一律改監聽 **`EntitiesLoadEvent` 與 `EntitiesUnloadEvent`**：
  - **`EntitiesUnloadEvent`**：保留實體 PDC（階級、詞綴、入侵者標記、`sfu_elite_base_max_hp` 與脫戰截止時間戳），從記憶體追蹤表與 BossBar 移除。
  - **`EntitiesLoadEvent`**：遍歷 `event.getEntities()` 中帶 `sfu_elite_tier` PDC 的活體怪物，**冪等重建** `EliteTrackerService` 紀錄，恢復 24 格粒子、BossBar、脫戰計時與活躍入侵者計數。
- **ClearLag 與 Mob Cap**：實機確認 ClearLag 排除命名怪設定（不假設 ClearLag 讀 PDC）；脫戰超時由 `EliteTrackerService` 恢復自然消失許可。

### 13. 兩階段階級機率、屬性冪等與怪物詞綴

#### 13.1 兩階段唯一階級擲骰
1. **階段一**：擲總機率 `spawn.elite-chance`（例如 `0.0435`）。
2. **階段二**：以 `finalWeight(tier) = baseWeight(tier) + worldTierBonus(worldTier, tier)` 正規化抽取唯一 `EliteTier`。

| 菁英階級 | 對應稀有度 | 基準權重示例 | 血量倍率 | 傷害倍率 | 怪物詞綴數 |
| :--- | :--- | :---: | :---: | :---: | :---: |
| 菁英 | `UNCOMMON` | 70 | ×2.5 | ×1.4 | 1 |
| 稀有菁英 | `RARE` | 23 | ×4.0 | ×1.8 | 2 |
| 史詩菁英 | `EPIC` | 6 | ×7.0 | ×2.4 | 2～3 |
| 神話菁英 | `MYTHIC` | 1 | ×12.0 | ×3.2 | 3～4 |

#### 13.2 屬性冪等、血量比例保護與事件制傷害倍率（修正 3 大實機坑）
- **重套屬性不洗血量**：重建 `sfu_elite_max_health` 前，必須先保存 `double hpRatio = entity.getHealth() / oldMaxHp`；移除舊 `sfu_elite_*` 修飾器並寫入新修飾器後，將血量還原為 `Math.min(newMaxHp, Math.max(1.0, newMaxHp * hpRatio))`。**首次轉換完成時明確將血量補滿至 `newMaxHp`**。
- **統一事件制傷害倍率（涵蓋遠程與藥水）**：由於骷髏、流浪者、女巫、掠奪者的箭矢與藥水傷害不吃 `ATTACK_DAMAGE` 屬性，**菁英怪的傷害倍率一律不在實體上掛 `ATTACK_DAMAGE`，改於 `EliteCombatListener`（`EntityDamageByEntityEvent`）統一乘算**（追溯投射物射手與藥水投擲者），並套用高底傷怪**縮放係數（`entity-damage-scale`）**：
  $$\text{實際倍率} = 1 + (\text{階級倍率} - 1) \times \text{scale}$$
  例如 `PIGLIN_BRUTE` 設 `0.70` 時，史詩為 `1.98×`、神話為 `2.54×`，既防秒殺又完整保留史詩與神話的難度階梯。
- **屬性 `null` 防呆**：操作任何 `AttributeInstance`（移速、護甲等）前必須判空，絕不假設所有生物皆具備該屬性。

#### 13.3 八種怪物詞綴參數規格（YAML 可調，正式值待實測）

| 詞綴 | 參數項目與安全上限 |
| :--- | :--- |
| **疾風（`swift`）** | 移速 `+15%～+25%`（`MOVEMENT_SPEED`）＋遠程怪投射物速度 `+20%`（不依賴怪物不存在的 `ATTACK_SPEED` 屬性）。 |
| **坦克（`tank`）** | 護甲 `+4.0～+8.0`、護甲韌性 `+2.0～+4.0`（判空保護）。 |
| **狂暴（`berserk`）** | 血量低於 `30%` 觸發（不可重複疊加），事件傷害倍率再乘 `×1.35`（受全域 `max-damage-multiplier: 4.0` 上限約束）。 |
| **反傷（`thorns`）** | 反彈 `12%` 傷害，單次上限 `6.0`，冷卻 `10 ticks`，必經 `CombatRecursionGuard`，反傷不計入玩家有效傷害。 |
| **吸血（`lifesteal`）** | 回復造成傷害的 `25%`，單次上限為最大生命 `4%`，冷卻 `10 ticks`，必經 `CombatRecursionGuard`。 |
| **劇毒（`venom`）** | `35%` 機率施加中毒 I（持續 `4s`），不疊加延長，尊重原版免疫。 |
| **爆炸（`volatile`）** | 死亡時半徑 `3.0` 格造成最高 `6.0` 傷害、輕微擊退，**全域強制不破壞方塊**。 |
| **召喚（`summoner`）** | 受擊 `15%` 機率召喚同種小怪（冷卻 `12s`、存活上限 `3` 隻）；避開 `SLIME`/`MAGMA_CUBE`/`EVOKER`；pre-spawn 寫入 `sfu_elite_minion=true`，**死亡時強制清空原版掉落物、經驗值設為 `0`、不給 mcMMO 經驗、不掉寶石精華**。 |

### 14. 入侵者 Boss 主動生成與鎖敵規則（Phase 2）

- **Pre-Spawn 防二次轉換**：透過 Paper `world.spawn(loc, clazz, CUSTOM, entity -> ...)` 在事件觸發前先寫入 `sfu_elite_invader=true` PDC。
- **生成條件**：玩家非 AFK／旁觀／無敵／靈魂出竅、通過個人冷卻（預設 25 分鐘）、24 格內無其他活躍入侵者、全服活躍入侵者 `< 5`；距玩家 `12～24` 格內搜尋安全格最多 8 次，並通過**共用領地生成許可檢查**。
- **目標選擇與追擊**：生成時鎖定觸發玩家，每 `40 ticks` 檢查狀態，僅鎖定生存／冒險模式且不在受保護安全區的玩家；目標離線／死亡／超出 `48` 格則改鎖 `32` 格內最近合法玩家，否則進入 10 分鐘脫戰淡出。
- **視覺與雙平台**：純視覺落雷、48 格提示訊息、32 格 Paper 原生 BossBar（純文字前綴）、24 格內發送粒子（基岩版減半）。

### 15. 世界階級、傷害歸屬與共用掉落分配

- **世界階級優先序**：手動 `world-tiers` > Galactifun 行星 ID 映射（`planet-tiers`）> 公里對數距離分桶後備（`distanceTo` 光年 × `9.4607304725808e12`）> 預設 `+0`；Galactifun 呼叫全數隔離於 `GalactifunWorldTierBridge`（`softdepend`＋`compileOnly`）。
- **傷害歸屬公式**：由 `EliteCombatListener` 單一入口維護 `Map<UUID, Double> playerDamage`，以生成時快照之 $H_{\max}$ 為分母計算 $R_i = D_i / H_{\max}$（計入近戰與投射物、忽略環境與反傷衍生傷害）。
- **獎勵資格與共用份數（防多人倍增）**：
  - **`INDIVIDUAL`**：單一玩家 $R_i \ge 0.5$ 才觸發該隻怪的戰利品掉落，最後一擊不繼承他人傷害。
  - **`COOP_TOTAL`**：全體玩家合計 $\sum R_i \ge 0.5$ 即觸發掉落，但**無論多少人參與，每隻菁英／入侵者永遠只產出「全隊共用一份」戰利品**（絕不因 6 人組隊變成 6 顆寶石），並依 `coop-drop-distribution` 決定歸屬（預設 `SHARED_POOL` 讓貢獻 $\ge 15\%$ 的參與者皆可拾取，或 `HIGHEST_DAMAGE` 給最高輸出者保護拾取）。
- **mcMMO 經驗上限**：透過 `McMmoBridgeManager` 限制單隻菁英／入侵者總戰鬥經驗上限（預設 `500`）。

### 16. `gameplay/elite.yml` 設定檔範本（RC3）

```yaml
enabled: false

spawn:
  hostile-only: true
  allowed-reasons: [NATURAL, CHUNK_GEN]
  elite-chance: 0.0435
  chunk-group-cooldown-seconds: 180
  out-of-combat-despawn-seconds: 900
  particle-view-distance: 24
  bedrock-particle-ratio: 0.5
  mob-whitelist:
    - ZOMBIE
    - SKELETON
    - SPIDER
    - CAVE_SPIDER
    - ENDERMAN
    - WITCH
    - PILLAGER
    - VINDICATOR
    - HUSK
    - STRAY
    - WITHER_SKELETON
    - PIGLIN_BRUTE
  mob-blacklist:
    - CREEPER
    - WARDEN
    - WITHER
    - ENDER_DRAGON
    - ELDER_GUARDIAN
  galactifun-custom-spawn-types: []

tier-weights:
  UNCOMMON: 70
  RARE: 23
  EPIC: 6
  MYTHIC: 1

world-tier-weight-bonus:
  0: {}
  1: { RARE: 10, EPIC: 4, MYTHIC: 1 }
  2: { RARE: 20, EPIC: 10, MYTHIC: 3 }
  3: { RARE: 25, EPIC: 18, MYTHIC: 6 }

invader:
  enabled: false
  check-interval-seconds: 60
  player-cooldown-seconds: 1500
  spawn-chance-per-check: 0.25
  max-active-invaders: 5
  spawn-radius-min: 12
  spawn-radius-max: 24
  bossbar-range: 32
  announce-range: 48
  out-of-combat-despawn-seconds: 600
  min-tier: RARE
  guaranteed-gems: 1
  essence-drop-range: [2, 3]
  mob-pool: [ZOMBIE, SKELETON, WITHER_SKELETON, STRAY, HUSK, PILLAGER, VINDICATOR]
  targeting:
    target-trigger-player: true
    target-range: 48
    retarget-interval-ticks: 40
    allow-retarget: true
    target-only-survival: true

affixes:
  global:
    max-active-affixes: 4
    max-health-multiplier: 12.0
    max-damage-multiplier: 4.0
    # 高底傷怪縮放係數（保留史詩與神話傷害差距，同時防秒殺）
    entity-damage-scale:
      PIGLIN_BRUTE: 0.70
      ENDERMAN: 0.75
  swift:
    speed-bonus: 0.20
    projectile-velocity-bonus: 0.20
  berserk:
    health-threshold: 0.30
    damage-multiplier: 1.35
  thorns:
    reflect-percent: 0.12
    max-damage-per-hit: 6.0
    cooldown-ticks: 10
  lifesteal:
    percent: 0.25
    max-hp-percent-cap: 0.04
    cooldown-ticks: 10
  summoner:
    chance: 0.15
    cooldown-seconds: 12
    max-minions: 3
    blacklisted-mobs: [SLIME, MAGMA_CUBE, EVOKER]

world-tier-resolution:
  mode: PLANET_ID
  fallback: DISTANCE_KM

world-tiers:
  world: 0
  world_nether: 1
  world_the_end: 1

galactifun:
  planet-tiers:
    moon: 1
    venus: 2
    mars: 2
    jupiter: 3
    saturn: 3
  distance-buckets-km:
    - max-km: 1000000
      tier-bonus: 1
    - max-km: 100000000
      tier-bonus: 2
    - max-km: -1
      tier-bonus: 3

loot:
  require-player-kill-for-gems: true
  attribution-mode: COOP_TOTAL        # INDIVIDUAL 或 COOP_TOTAL
  coop-drop-distribution: SHARED_POOL # 全隊共用一份（SHARED_POOL 或 HIGHEST_DAMAGE，不依人數倍增）
  min-player-damage-ratio: 0.5
  min-coop-participant-ratio: 0.15
  count-pet-damage: true
  mcmmo-xp-cap-per-elite: 500
```

### 17. 三層測試與驗收清單（第二部）

- **Unit Test（JUnit 5）**：負座標 `Math.floorDiv`＋`worldId` 冷卻鍵、轉換失敗不扣冷卻、兩階段機率正規化、`entity-damage-scale` 史詩與神話差距、傷害比例與 `COOP_TOTAL` 單份掉落、白黑名單優先序、公里分桶邊界值。
- **Integration Test**：pre-spawn PDC 防二次轉換、`EntitiesUnloadEvent` → `EntitiesLoadEvent` 追蹤重建、重套屬性保留血量比例（半血神話怪重載仍為半血）＋首次補滿血、遠程箭矢／藥水事件乘傷、召喚小怪死亡清掉落與 0 經驗、共用領地檢查介面與 `EliteLootProvider` 降級。
- **Live Server Test（Java + 基岩版）**：ClearLag 實際掃地驗證、Galactifun 行星 ID 與外星生物 `SpawnReason`、`ElectricSpawners` 跨星球排除、基岩版 BossBar／粒子／純文字名稱／落雷、入侵者追擊與安全區阻擋。

> **未來擴充預留（非 Phase 1／2 範圍）**：菁英怪圖鑑、星球專屬稀有戰利品表、全服世界級入侵事件。

## 附錄：48 插件整合矩陣（2026-12-14 基準）

伺服器目前 48 個插件全數納入考量，分四類處理。未列入直接整合者已判定與詞綴／菁英系統無事件或資料衝突，僅需於白名單盤點時涵蓋其裝備類物品。

### A. 直接整合（程式碼層級接軌）

| 插件 | 整合點 |
| :--- | :--- |
| Slimefun | 物品 ID 白名單校驗（`SlimefunItem.getById`）、研究狀態、指南顯示 |
| Galactifun | `softdepend`＋`compileOnly`；行星 ID 映射優先、`distanceTo(BaseUniverse.EARTH)` 公里分桶後備；太空衣／氧氣裝黑名單；外星生物 `CUSTOM` 白名單 |
| mcMMO | 既有 `McMmoBridgeManager`；菁英單隻經驗上限 500；技能避讓與領地保護沿用 |
| ClearLag | 菁英命名保護、掃地實測；不假設讀 PDC |
| Geyser-Spigot＋floodgate | 基岩版表單、粒子減半、BossBar、純文字名稱 |
| Essentials | Home／傳送與靈魂出竅、入侵者安全區判定協調 |
| LuckPerms | 詞綴台／菁英指令權限節點 |
| Vault | 僅存在、不使用；維持無金錢經濟原則 |

### B. 裝備白名單／黑名單盤點來源（黑名單永遠優先於白名單）

| 插件 | 處理 |
| :--- | :--- |
| ExtraGear、ExtraTools、Obsidian-Armor、TranscEndence | 戰鬥裝備候選白名單；終局超模裝排除 |
| SlimefunWarfare | 僅收純近戰武器與護甲；**排除右鍵自訂傷害槍械**（避免骰出無效近戰詞綴） |
| InfinityExpansion | 終局無盡神裝強制排除（黑名單前綴 `INFINITY_`） |
| DynaTech、EcoPower、FoxyMachines、FluffyMachines、ElectricSpawners | 帶電工具／機器黑名單（前綴 `ELECTRIC_`／`ENERGY_` 等） |
| SlimeTinker | 工具改造與詞綴疊加須實測，預設黑名單 |
| HotbarPets、ExtraHeads | 功能性裝備黑名單 |
| SpiritsUnchained | 靈魂裝備預設黑名單；喚魔者靈魂刷物 bug 優先實測 |

### C. 世界／怪物／掉落相關

| 插件 | 處理 |
| :--- | :--- |
| Wildernether | 地獄生態與生物納入菁英白名單盤點；地獄階級 +1 一併驗證 |
| ElectricSpawners | 刷怪籠生成一律不轉菁英；**注意其底層可能觸發 `SpawnReason.CUSTOM`**，於 `/plan` 盤點跨星球搬移至 Galactifun 時的排除方式 |
| SoulJars、SpiritsUnchained | 菁英靈魂捕捉是否允許須定案，預設禁止捕捉菁英／入侵者 |
| SlimefunLuckyBlocks、SlimefunOreChunks | 戰利品來源，不產出寶石／精華，避免繞過菁英掉落 |
| TracesDeath | 死亡保護與菁英擊殺掉落不衝突；入侵者擊殺玩家時確認不複製裝備 |
| VillagerUtil | 村民交易不得販售寶石／精華（平衡） |

### D. 儲存／食物／介面相容

| 插件 | 處理 |
| :--- | :--- |
| Networks、SimpleStorage、CompressionCraft | 精華與寶石皆採**固定數值、無獨立 UUID** 以完美堆疊存入網路；壓縮物品不得壓縮帶詞綴裝備 |
| Gastronomicon、ExoticGarden、BreweryMenu、PotionExpansion、AlchimiaVitae、FlowerPower | 食物／藥水 Lore 與飽食度區段協調；藥水效果與怪物劇毒詞綴不疊加失控 |
| JadePlugin、SlimeHUD、SfChunkInfo、SlimefunTextureBridge | HUD 顯示菁英名稱不衝突；基岩版名稱不退回原版 |
| CMILib、GuizhanLibPlugin、SimpleUtils、SlimyTreeTaps | 函式庫／工具類，無直接衝突 |

> 註：`SlimeAEPlugin` 已移除，儲存整合不再考慮。以上 B／C 類 ID 盤點與實測項目，`agy` 於 `/plan` 階段逐項提出清單待 KU 確認後才寫入設定。
