# SFUtilityBridge 星期五開工清單

> 整理日期：2026-12-16。順序依 `SFUtilityBridge-implementation-order.md`（已 push）：第 0 步基準驗收 → RC3 P1 → RC3 P2 → 飾品欄 P1 → Apo A → Apo B → 飾品欄 P2–3 → Apo C → 地牢 P1；Ponder 與傳送動畫可穿插。生態釣魚列待排清單，不插隊。

## 開工前（先做完再餵 agy）

1. `git pull` 最新 main（應含釣魚清單 `54c0b65`、完整 prompt `54eb8a9`、傳說魚材質 `13cc8e0`、掃地 bug 報告 `a927478`）。
2. 備份伺服器 `plugins/SFUtilityBridge/` 資料夾（更新不掉資料原則，驗收前先備份）。
3. clean build 一次，確認最新版可編譯（`e485f97` 之後版本尚未確認 clean build）。
4. 伺服器開機冒煙測試：插件正常啟用、主選單可開、舊資料還在。P0 不過就停，先修再談新功能。

## 第 0 步：基準驗收（P1 逐項，Java 先、基岩版後）

1. 靈魂出竅：主選單按鈕與 `/soul` 都能切換；超過 64 格擋住不強制回魂；身體受傷強制回魂；出竅時可看不可拿放／操作／攻擊；傳送先回魂再傳。
2. 多方塊基底：結構驗證、四方向旋轉、板手診斷粒子、指南逐層顯示。
3. 材料規劃器：搜尋、直接／基礎材料切換、缺少計算、保存規劃。
4. 新手教學：Java Dialog／基岩版表單、已讀進度、第一次進服提示。
5. 已知 bug：計分板掃地倒數提前重置（`SFUtilityBridge-bug-clearlag-countdown-reset.md`），記錄現況後依時間窗修法處理，跑完整一輪倒數＋手動 clear 不干擾驗收；順手核對 ClearLag 版本與 `autoremoval-interval` 現值。
6. 每項結果回報蕾米埃爾，更新功能地圖狀態；不要把「程式存在」當完成。

## 順手確認（不用等實作）

- mcMMO `experience.yml` 的 `Mobspawners.Multiplier` 現值（定案建議 0.1，SFU 不設上限）。
- LuckPerms `config.yml` 前綴堆疊（`meta-formatting.prefix`）是否開啟——釣魚稱號 Phase 2B 的前提。
- Discord 伺服器與 Bot 是否已建立、Bot 連線驗收（Discord 整合已實作待驗收）。
- 美食家在 26.3 正常運作已於 2026-12-15 上線確認；料理線自建、不耦合其 API，GPL 程式碼不得複製進 MIT 專案。

## 重構規格執行順序（4 份，皆已 push 至 repo 根目錄）

原則：先第 0 步基準驗收並記錄現況，再重構；每份獨立 commit、跑同一份回歸清單，過了才下一份。不要四份同批給 agy。

1. **領地監聽器**（`SFUtilityBridge-land-listener-refactor-spec.md`）：最獨立的葉節點，先做。`registerAll` 先維持在主類別原註冊點，不要提前搬進協調器。
2. **Bedrock 表單**（`SFUtilityBridge-bedrock-refactor-spec.md`）：最大份（4,691 行），門面簽名不變，外部呼叫端零改動；基岩版回歸逐表單點過。
3. **主選單**（`SFUtilityBridge-mainmenu-refactor-spec.md`）：`open()` 內含基岩版自動導向，排在 bedrock 之後，導向目標定型再拆。
4. **生命週期**（`SFUtilityBridge-lifecycle-refactor-spec.md`）：最後做。動啟動／關閉／reload 與全部註冊，爆炸半徑最大；等前三份定型，協調器一次註冊最終形態。

排程建議：星期五先完成第 0 步驗收；重構不要擠進同一天全做完，RC3 Phase 1 與重構不要同時開工（出問題分不清來源）。

## 驗收通過後

- 依實作順序進 RC3 Phase 1（詞綴重鑄＋寶石鑲嵌），給 agy 前先 `/grill-me` 定案 → `/plan` 盤點等批准 → `/goal` 實作編譯驗收。
- 生態釣魚（設計已 push）維持待排，等同伴指定再排入；魚餌配方、36 條魚名稱材質、稱號名稱、釣竿配方為實作期補齊內容。
