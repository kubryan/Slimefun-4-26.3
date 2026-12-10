# SFUtilityBridge 星期五 agy 任務簡報（更新版）

> 本版取代先前簡報。先前簡報中「領地要整合現成插件還是自行開發」「目前沒有 Scoreboard」等前提已被 2026-12-10 的定案推翻，不要再依舊前提實作。
> 開始前先讀 `SFUtilityBridge-Gemini-agy-rules.md`，並依 `SFUtilityBridge-friday-implementation-order.md` 的階段順序進行；每一項的完整規格以對應設計文件為準，本簡報只作索引。

## 階段 0：先同步部署版本原始碼

GitHub `main` 目前落後伺服器部署版本：部署版已有 Scoreboard（主選單「未知地圖」）與漸進式砍樹，但 repo 裡找不到對應程式。

1. 把部署版本最新原始碼同步回 repo。
2. 確認本機可正常編譯。
3. 定位現有 Scoreboard 與漸進式砍樹程式。

未完成同步前，不修改 Scoreboard 與樹葉快速腐爛，避免覆蓋部署版已有功能。

## 實作順序與設計文件

1. 蹲下 + F 開啟 SFU 菜單 — `SFUtilityBridge-sneak-f-menu-design.md`
   - Java 玩家蹲下 + F 開啟菜單並取消副手交換；只按 F 維持原行為；全服固定啟用，不提供管理員或玩家開關。
2. 樹葉快速腐爛 — `SFUtilityBridge-fast-leaf-decay-design.md`
   - 整合進現有漸進式砍樹；失去支撐的樹葉 1～3 秒內腐爛；不誤刪玩家放置或仍有支撐的樹葉。
3. 右鍵收取農作物並補種 — `SFUtilityBridge-right-click-harvest-design.md`
   - 支援所有可辨識的 Slimefun 作物（ExoticGarden 優先）；只收單格；補種從本次掉落扣一顆；任何物品可收穫但骨粉與催熟物品除外；只有鋤頭幸運生效；掉落全掉地上。
4. Scoreboard 模組化 — `SFUtilityBridge-scoreboard-design.md`
   - 玩家逐項開關模組；現有模組預設開啟，新增模組預設關閉；點擊「未知地圖」開啟設定；不超過 15 行上限；領地模組待領地完成後加入。
5. 領地系統 — `SFUtilityBridge-land-design.md`
   - 自行開發（不整合現成領地插件）、不要飛行；兩點選區、全高度；面積由有效遊玩時間成長（初始 400、每小時 +50、上限 10,000）；選區支援菜單與專用圈地工具；完整 Flags（整個領地與指定玩家）；預留子領地架構；設定另用專用 YAML；每人最多 5 塊、最小 5×5；預設所有世界可圈地；粒子顯示邊界。
   - 這是最大的一項，分階段實作與驗收；預設 Flags 等未定事項先確認再寫。
6. 多方塊結構基底 — `SFUtilityBridge-multiblock-base-design.md`
   - 基於 Slimefun `MultiBlockMachine` 擴充；支援一般互動與任意尺寸；程式碼分層圖案定義；圖案支援原版材質、方塊標籤與 Slimefun 方塊；四個水平方向旋轉；只右鍵指定觸發方塊啟動且觸發時完整驗證；Fluffy Wrench 與專用板手可診斷並以粒子標出錯誤位置；Slimefun 指南逐層顯示；每個多方塊各自設定研究；基底統一檢查領地使用權限。
   - 放在領地之後，先有領地權限 API 再接，避免重改。

## 跳過項目

- Slimefun 藥水擴充：跳過自行開發，改裝現成擴充，不要實作。

## 星期五建議目標

不以一次完成全部功能為目標。先完成階段 0 與階段 1，視同步結果推進階段 2 或 3；領地與多方塊基底保留完整時段分階段實作。每一項完成編譯與基本驗收後，才進入下一項。
