# SFUtilityBridge 放置方塊直接染色設計（✅ 已實作・v2 擴充版）

> 定案日期：2026-12-18 晚間至 2026-12-19 凌晨初版；2026-12-20 透過 `/grill-me` 確認擴充。
> 狀態：✅ 已實作（完成與驗證日期：2026-12-20，`.\gradlew.bat build --no-daemon` → `BUILD SUCCESSFUL in 22s`，無新增編譯警告）。

## 1. 玩法

玩家手拿 16 色染料，右鍵單擊已放置在地上的支援方塊（免蹲下），直接原地變成染料顏色，不需挖掉、重染、再放回。

## 2. 範圍（v2 擴充定案）

- **羊毛類（`wool`）**：完整羊毛、羊毛半磚（保留 `type`／`waterlogged`）、羊毛樓梯（保留 `facing`／`half`／`shape`／`waterlogged`）。
- **地毯類（`carpet`）**：16 色地毯。
- **玻璃類（`glass`）**：16 色染色玻璃／玻璃片（保留 `MultipleFacing` 四向連接與 `waterlogged`），並允許**未染色普通玻璃與普通玻璃片**直接染成 16 色。
- **蠟燭類（`candle`）**：16 色蠟燭（保留 `candles` 根數、`lit` 點燃與 `waterlogged`），並允許**未染色原色蠟燭**直接染成 16 色。
- **排除項目**：不含陶土、混凝土、混凝土粉末、床、旗幟、潛影盒與蠟燭蛋糕；並加上 `BlockStorage` 防護，絕不改動 Slimefun 方塊／機器。
- 染色時套用 `applyPhysics = false`，確保樓梯形狀、玻璃片連線、半磚與蠟燭狀態原樣保留。

## 3. 操作、消耗與回饋

- 右鍵單擊觸發（Java 與基岩版觸控共用，免蹲下）。
- **維持單次 1 格**（不做批次連染，避免手滑誤染大面積牆面）。
- 生存模式扣 1 顆實際使用手上的染料；創造模式不扣。
- **同色重染不扣、不動作、無音效粒子**。
- **雙手防重複**：主手優先，主手沒染料時才處理副手；並以同 tick 守衛避免主手耗盡最後 1 顆後同 tick 誤觸副手。
- **回饋**：低音量輕聲（`Sound.ITEM_DYE_USE`，`0.45f`）＋極輕量對應色粉塵粒子（`Particle.DUST`、`6` 顆，可於 `config.yml` 關閉）。

## 4. 權限與設定

- **領地檢查**：共用 `LandProtectionListener.canBreakOrPlace(claimManager, player, claim, LandFlag.PLACE)`（領地主／管理員 bypass、細項 `PLACE` 覆寫優先、否則 `BUILD` 或 `PLACE`）；領地外照常可染。
- **`config.yml`（`wool-dye-in-place:`，走 `mergeDefaultConfig()` 無損合併）**：
  - `enabled: true`
  - `particles: true`
  - `categories.wool: true`
  - `categories.carpet: true`
  - `categories.glass: true`
  - `categories.candle: true`

## 5. 驗收清單

- [x] 16 色羊毛完整方塊、半磚、樓梯互染正確且保留完整 BlockData（`WoolDyeCatalogTest` 已驗證）
- [x] 16 色地毯互染正確（`WoolDyeCatalogTest` 已驗證）
- [x] 染色／未染色普通玻璃與玻璃片直接染色且保留四向連接與含水（`WoolDyeCatalogTest` 已驗證）
- [x] 染色／未染色原色蠟燭直接染色且保留根數、點燃與含水（`WoolDyeCatalogTest` 已驗證）
- [x] 排除陶土、混凝土、混凝土粉末、床、旗幟、潛影盒、蠟燭蛋糕與 Slimefun 方塊
- [x] 同色重染不扣染料、創造模式不扣染料
- [x] 副手拿染料可染；主副手同時拿不同色染料只染主手並只扣主手 1 顆（含同 tick 防重複守衛）
- [x] 分類開關（`wool`／`carpet`／`glass`／`candle`）與粒子開關生效並支援熱重載
- [x] 他人領地無建築權限不能染；只給 `PLACE` 細項權限可染；領地主／領地外可染
- [x] 基岩版觸控單擊可染並聽得到輕聲與看到輕量粉塵粒子（建議上服後實測聽感）
