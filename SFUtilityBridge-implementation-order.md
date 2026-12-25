# SFUtilityBridge 開發總表與現況（2026-12-20 更新）

> 本表已反映最新專案狀態：先前規劃之詞綴、菁英怪、飾品欄、Apotheosis 擴充與地牢實例已全數移除並加上無損回退機制；下列為目前已實作系統與可選後續方向。
> 開發原則：基岩版單擊友好、更新不掉資料、零經濟系統、模組獨立開關、每個改動皆通過 `.\gradlew.bat build --no-daemon`。

## ✅ 已實作模組（2026-12-19 ～ 2026-12-20 完成）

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
| 展示玻璃封裝 | `decor/GlassDisplayManager.java` | `/encase` 與龍蛋蹲下＋右鍵玻璃封裝、防爆炸活塞、重開機無殘留重建、無損取出 |
| 領地 Flags 分頁與耐久修正 | `gui/LandDetailMenu.java`、`land/LandProtectionListener.java` | 補齊 63 項 Flags 分頁；連鎖砍樹／挖礦／右鍵收割／銅塊氧還全面遵守 `ITEM_DURABILITY` |
| 終端主選單與便利指南對齊 | `gui/MainMenuCategoryRenderer.java`、`gui/ConvenienceGuideMenu.java` | 探索分頁對稱 4+4、生存分頁置中、世界便利指南更新至 19 項 |

## 📝 可選後續待辦（下週回歸後自由挑選）

- **音樂系統 Phase 2 延伸**：`EnvironmentMusicProvider`（晝夜／雷雨／釣魚情境 BGM）、`/music check` 診斷指令；放入自訂 `.ogg` 音檔至雙材質包。
- **智慧跳夜（Smart Sleep）**：自動排除 `[AFK]` 玩家，達比例平滑跳過夜晚並清雷雨。
- **死亡自動羅盤指引**：死亡後自動建立 `waypoint/` 暫存羅盤目標引導回屍體。
- **Discord 健康告警**：TPS 過低／記憶體過高警報與定時摘要。
- **傳送動畫多主題**：沿用 `HomeTeleportAnimationManager` 擴充多主題與基岩版降粒子選項。
- **實機清理確認**：於正式服移除外部 `ClearLag-2.0.3-VER-1.18-26.3.jar`（已由內建 `ItemCleanupManager` 取代），並視需要執行 `/sfbridge rollback` 掃描舊裝備。

## 已擱置（不要做）

Velocity＋Limbo 重啟待機、Sophisticated 世界箱子升級、冠軍詞綴擴充、距離難度、心之水晶、彩色電梯（Slimefun 本體已有），以及已全數移除之詞綴／菁英怪／飾品欄／Apotheosis／地牢系統。
