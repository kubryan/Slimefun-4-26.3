# SFUtilityBridge 開發總表與實作順序（2026-12-25 更新）

> 本表已反映最新專案狀態：先前規劃之詞綴、菁英怪、飾品欄、Apotheosis 擴充與地牢實例已全數移除並加上無損回退機制；下列為目前已實作系統與 7 份設計文件之三波實作清單。
> 開發原則：基岩版單擊友好、更新不掉資料、零經濟系統、模組獨立開關、每個改動皆通過 `.\gradlew.bat build --no-daemon`。

## ✅ 已實作模組（2026-12-19 ～ 2026-12-25 完成）

| 項目 | 設計文件／主要套件 | 說明 |
| --- | --- | --- |
| 統一小隊／共居群組（Phase 1＋2） | [✅ 已實作 sfutilitybridge_squad_system_design.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/%E2%9C%85%20%E5%B7%B2%E5%AF%A6%E4%BD%9C%20sfutilitybridge_squad_system_design.md) | `/squad` (`/sq`)、`/sqc`、整合領地 TRUST／COOP、共用路標與傳送門 |
| 內建地面掉落物清理（取代 ClearLag） | `cleanup/`、`system/cleanup.yml` | 保護靈魂綁定／背包／界伏盒／死亡掉落物，最後 10 秒 ActionBar 倒數，完成後聊天欄回報 1 行 |
| 舊擴充系統移除與無損回退 | `cleanup/LegacyItemRollbackService.java` | 移除 `apotheosis`／`elite`／`affix`／`enchant`／`accessory`／`dungeon`，安全保護 LuckyBlocks 高附魔與 Slimefun 護符 |
| 生態域指南針 | [✅ 已實作 SFUtilityBridge-qol-four-features-design.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/%E2%9C%85%20%E5%B7%B2%E5%AF%A6%E4%BD%9C%20SFUtilityBridge-qol-four-features-design.md) | Slimefun `TOOLS` 合成道具，整合 `waypoint/` 暫存羅盤目標（不佔上限） |
| 跨插件美食料理圖鑑 | 同上 | 動態偵測 ExoticGarden／Gastronomicon／BreweryMenu／生態魚料理／Slimefun 食物，零 GPL 原始碼依賴，純外觀稱號 |
| 領地搬家「方塊打包箱」 | 同上 | Mekanism 三段手感，嚴格白名單、防套娃與 Slimefun 方塊、DB 三態原子防複製 |
| 智慧 AFK 掛機保護 | 同上 | 連動 EssentialsX AFK（無 Ess 內建備援），抗仇恨／防推擠／岩漿火窒息免疫（15s 戰鬥延遲）、TPA／密語自動提示 |
| 放置方塊直接染色 v2 | [✅ 已實作 SFUtilityBridge-wool-dye-in-place-design.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/%E2%9C%85%20%E5%B7%B2%E5%AF%A6%E4%BD%9C%20SFUtilityBridge-wool-dye-in-place-design.md) | 支援羊毛三形態、地毯、染色／普通玻璃與玻璃片、染色／原色蠟燭，保留完整 BlockData、輕聲＋輕量粉塵粒子 |
| 音樂系統 Phase 1＋Phase 2（領地 BGM） | [✅ 已實作 SFUtilityBridge-music-system-design.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/%E2%9C%85%20%E5%B7%B2%E5%AF%A6%E4%BD%9C%20SFUtilityBridge-music-system-design.md) | `/music` 雙引擎（原版唱片／`.ogg`／零依賴 `.nbs`）＋ `LandMusicProvider` 進出領地自動切歌 |
| Ponder 多方塊 3D 逐格組裝教學 | `multiblock/Ponder*.java` | `/ponder`、10 座內建 Slimefun 核心多方塊＋SFU 自訂多方塊、125 格上限、雙端控制盤 |
| 展示玻璃封裝（含基岩雙端分流） | `decor/GlassDisplayManager.java` | `/encase` 與龍蛋蹲下＋右鍵玻璃封裝；Java 顯示 `BlockDisplay`/`ItemDisplay`，基岩版自動分流 Marker 掛載浮空 `Item` 實體，防爆炸／活塞／掃地 |
| 儲物終端分類頁籤＆區塊加載器燃料緩存 | `storage/`、`chunkloader/` | 儲物終端 5 分類篩選頁籤、收發器／終端蹲下防誤開原版介面、區塊加載器 27 格燃料緩存區自動續航 |
| 無線終端新配方＆已使用背包防誤吃 | [✅ 已實作 SFUtilityBridge-wireless-terminal-recipe-change.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/%E2%9C%85%20%E5%B7%B2%E5%AF%A6%E4%BD%9C%20SFUtilityBridge-wireless-terminal-recipe-change.md) | 改用 54 格最大階背包配方，並於 `MultiBlockInteractEvent` 攔截消耗已帶 ID 背包 |
| 純伺服器端 JEI 協議橋接（方案 A） | `jei/` | 免裝伴侶模組，支援 Fabric／NeoForge JEI 26.x 與 1.21.x 原版容器 `+` 號一鍵轉移與安全容器白名單 |
| 雙扇木門同步開關 | [✅ 已實作 SFUtilityBridge-double-door-sync-design.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/%E2%9C%85%20%E5%B7%B2%E5%AF%A6%E4%BD%9C%20SFUtilityBridge-double-door-sync-design.md) | 僅木門、蹲下繞過、紅石與村民同步、領地權限檢查與個人開關 |
| 54 格 L 形 6 分類主選單大改 | `gui/MainMenu*.java`、`bedrock/BedrockMainForms.java` | 6 大分類、左排 4 格漸層資訊條＋Slot 27 智慧待辦跳轉、Slot 7 常駐黏液指南、底部 6 格自訂捷徑（Slot 45/52 純裝飾）＋Slot 53 關閉 |

## 🚀 進行中：7 份設計文件三波實作清單（2026-12-25 定案）

> 執行原則：由簡入繁三波逐份實作；每完成 1 份即執行 `.\gradlew.bat build --no-daemon` 驗證並自動標記對應規格書；漏斗／熔爐採智慧跳格主動搬運；界伏盒與裝飾工具內建基岩版備案。

| 順序 | 波次 | 狀態 | 設計文件 | 備註 |
| :---: | :---: | :---: | :--- | :--- |
| **#1** | 第 1 波 | ✅ 已實作 | [✅ 已實作 SFUtilityBridge-tool-transform-guard-design.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/%E2%9C%85%20%E5%B7%B2%E5%AF%A6%E4%BD%9C%20SFUtilityBridge-tool-transform-guard-design.md) | 工具右鍵改方塊保護（個人開關 #18，與 `CopperOxidationManager`／耐久保護協調） |
| **#2** | 第 1 波 | ✅ 已實作 | [✅ 已實作 SFUtilityBridge-shulker-open-in-hand-design.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/%E2%9C%85%20%E5%B7%B2%E5%AF%A6%E4%BD%9C%20SFUtilityBridge-shulker-open-in-hand-design.md) | 界伏盒免放置開啟（個人開關 #19、防複製鎖格、`LOWEST` 死亡寫回、含 `/shulker` 基岩備案） |
| **#3** | 第 2 波 | ✅ 已實作 | [✅ 已實作 SFUtilityBridge-painting-switch-design.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/%E2%9C%85%20%E5%B7%B2%E5%AF%A6%E4%BD%9C%20SFUtilityBridge-painting-switch-design.md) | 畫作切換（54 格雙色畫廊 GUI、牆面錨點碰撞檢測、基岩兩層表單、領地 `BUILD` 與冒險／旁觀防護） |
| **#4** | 第 2 波 | ⏳ 待辦 | `SFUtilityBridge-item-frame-lock-invisible-design.md` | 裝飾調整工具（Slimefun `TOOLS` 道具、共用 `setFixed`/`setVisible`、空隱形框粒子提示） |
| **#5** | 第 3 波 | ⏳ 待辦 | `SFUtilityBridge-furnace-ingredient-guard-design.md` | 熔爐／煙燻爐／高爐原料格守衛（共用 `hopper.disable-move-event` 檢查＋智慧跳格搬運） |
| **#6** | 第 3 波 | ⏳ 待辦 | `SFUtilityBridge-hopper-filter-design.md` | 漏斗／發射器／投擲器過濾（`LOGISTICS` 升級＋黏貼板、TileState PDC、位置快取、`HIGH`＋智慧跳格） |
| **#7** | 第 3 波 | ⏳ 待辦 | `SFUtilityBridge-hopper-counter-design.md` | 漏斗計數器（依賴 #6：`LOGISTICS` 計數器工具、`MONITOR`＋`ignoreCancelled=true`） |

## 📝 可選後續待辦

- **音樂系統 Phase 2 延伸**：`EnvironmentMusicProvider`（晝夜／雷雨／釣魚情境 BGM）、`/music check` 診斷指令；放入自訂 `.ogg` 音檔至雙材質包。
- **智慧跳夜（Smart Sleep）**：自動排除 `[AFK]` 玩家，達比例平滑跳過夜晚並清雷雨。
- **死亡自動羅盤指引**：死亡後自動建立 `waypoint/` 暫存羅盤目標引導回屍體。
- **Discord 健康告警**：TPS 過低／記憶體過高警報與定時摘要。
- **實機清理確認**：於正式服移除外部 `ClearLag-2.0.3-VER-1.18-26.3.jar`（已由內建 `ItemCleanupManager` 取代），並視需要執行 `/sfbridge rollback` 掃描舊裝備。

## 已擱置（不要做）

Velocity＋Limbo 重啟待機、Sophisticated 世界箱子升級、冠軍詞綴擴充、距離難度、心之水晶、彩色電梯（Slimefun 本體已有），以及已全數移除之詞綴／菁英怪／飾品欄／Apotheosis／地牢系統。
