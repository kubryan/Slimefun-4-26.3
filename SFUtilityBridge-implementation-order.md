# SFUtilityBridge 開發先後順序（agy 實作總表）

> 2026-12-14 統整。給 agy 的用法：照編號順序，一次只做一項；每項先 `/plan` 盤點等 KU 批准，再 `/goal` 實作＋編譯驗收（見 `SFUtilityBridge-Gemini-agy-rules.md`）。
> 原則：新系統預設 `enabled: false`；基岩版單擊友好；更新不掉資料；不引入金錢經濟；每項完成後實機驗證才進下一項，不把「程式存在」當完成。

## 第 0 步：基準驗收（先做，擋住全部）

最新程式版 `e485f97` 尚未確認 clean build 與逐項實機。先跑 clean build＋JUnit，逐項驗收 chat／decor／mcmmo／module／pose／preferences／農牧機器／多方塊投影，Discord Bot 連線驗收。通過後才疊新系統，否則出問題分不清新舊。

## 主線順序（依賴排序）

| # | 項目 | 設計文件 | 依賴 | 完成定義 |
|---|------|----------|------|----------|
| 1 | 詞綴＋菁英怪 RC3 Phase 1（重鑄＋寶石鑲嵌＋基礎寶石來源） | `SFUtilityBridge-affix-elite-master-design.md` | 第 0 步 | 編譯過、實機開 `affix.yml` 驗證、Lore 6 行內、基岩顯示正常 |
| 2 | 詞綴＋菁英怪 RC3 Phase 2（分解台＋精華閉環＋入侵者 Boss） | 同上 | #1 | 菁英掉落→分解→重鑄閉環實機跑通 |
| 3 | 飾品欄 Phase 1（藥水護符頁） | `SFUtilityBridge-accessory-system-design.md` | #1（caps 總覽） | 護符充能／啟用開關實機驗證 |
| 4 | Apo 擴充包 Phase A（刷怪籠改造＋寶石粉鐵砧砸） | `SFUtilityBridge-apotheosis-expansion-design.md` | #1 寶石系統；同步修訂 RC3 重鑄成本 | 絲綢挖籠保留參數、鐵砧砸產出依純度 |
| 5 | Apo 擴充包 Phase B（流浪 Boss 宣告＋藥水護符擴充） | 同上 | #2 入侵者、#3 護符頁 | 宣告／信標柱／50% 掉詞綴裝驗證 |
| 6 | 飾品欄 Phase 2–3（探索頁、戰鬥詞綴飾品） | `SFUtilityBridge-accessory-system-design.md` | #3 | 三子頁面齊全、Galactifun 邊界驗證 |
| 7 | Apo 擴充包 Phase C（附魔台屬性化＋流氓刷怪籠＋個人化戰利品箱） | `SFUtilityBridge-apotheosis-expansion-design.md` | #1；個人箱是 #8 地牢前置 | Geyser 31–50 級按鈕列 P0 實測、個人箱防偷驗證 |
| 8 | 地牢實例系統 Phase 1（單人＋選單＋鑰匙＋假死攔截＋傳送守衛） | `SFUtilityBridge-dungeon-system-design.md` | #2 菁英／Boss、#7 個人箱；模板 `.nbt` 另行提供（未進 repo） | P0 清單全過：WorldCreator 建世界、貼模板、TracesDeath 不生墓碑、傳送防白嫖、基岩進出 |
| 9 | Ponder 投影組裝教學 | `SFUtilityBridge-ponder-projection-tutorial-design.md` | 既有 `MultiblockHologramManager`；與主線無依賴，可穿插 | 逐格動畫＋步驟說明、單擊控制、125 格上限 |
| 10 | 傳送動畫多主題 | `SFUtilityBridge-teleport-rift-design.md` | 無；可穿插 | 主題切換、基岩降粒子實測 |

## 穿插規則

- #9、#10 與主線無依賴，卡關或等驗證時可先做，但不要同時改同一批檔案。
- 地牢 Phase 2（組隊、封門、實體傳送門）與 Phase 3（星球主題）不在本表，Phase 1 驗證後再排。
- 待 KU 拍板未定：地牢入場鑰匙配方。（改造籠 mcMMO 經驗已定案：SFU 不設上限，mcMMO `Mobspawners.Multiplier` 建議 0.1。）做到該項前先問 KU，不要自行決定。

## 已擱置（不要做）

Velocity＋Limbo 重啟待機、Sophisticated 世界箱子升級、冠軍詞綴擴充、距離難度、心之水晶、彩色電梯（Slimefun 本體已有）、`MenuSessionManager` 死碼處理（等 KU 明確指示）。
