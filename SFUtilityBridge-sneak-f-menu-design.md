# SFUtilityBridge 蹲下 + F 開啟菜單設計文件（已完成）

> 狀態：已完成實作（實作檔案：`listener/MenuShortcutListener.java`，已於 `SFUtilityBridge.java` 註冊）。  
> 日期：2026-12-10  
> 專案：SFUtilityBridge（Paper 26.3 / Java 25，Slimefun4 addon）

## 1. 目的

讓 Java 版玩家不必輸入指令，就能用「蹲下 + F」快速開啟 SFUtilityBridge 主選單，同時保留只按 F 時原本的副手交換行為。

## 2. 已定案規格

- Java 玩家蹲下 + F 時，開啟 SFU 主選單。
- 蹲下 + F 時取消原本的主手／副手物品交換。
- 只按 F、沒有蹲下時，維持 Minecraft 原本的副手交換。
- 快捷鍵全服固定啟用。
- 不提供管理員設定開關。
- 不提供玩家個人開關。
- 不保存玩家偏好資料。

## 3. 現有程式檢查

2026-12-10 檢查目前 repo 後確認：

- 尚未監聽 `PlayerSwapHandItemsEvent`。
- 主選單已有 `MainMenu`，可由指令與其他選單開啟。
- `/sfbridge` 開啟主選單前會檢查 `sfutilitybridge.use` 權限。
- `plugin.yml` 中 `sfutilitybridge.use` 預設為 `true`。
- 專案已有基岩版玩家判定工具 `InputValidator.isBedrockPlayer(Player)`。
- 插件主 class 在啟用時集中註冊各 listener。

部署版本可能領先目前 repo，實作前仍應先同步最新原始碼，再確認主選單開啟入口與 listener 註冊位置是否已有變化。

## 4. 建議觸發邏輯

監聽 Bukkit／Paper 的 `PlayerSwapHandItemsEvent`。事件發生時依序檢查：

1. 玩家是否正在蹲下。
   - 否：不處理，維持原版副手交換。
2. 玩家是否為 Java 版玩家。
   - 基岩版玩家不套用此快捷鍵，維持現有入口。
3. 玩家是否具有 `sfutilitybridge.use` 權限。
   - 沒有權限時不開啟選單，也不取消副手交換。
4. 條件全部成立時：
   - 取消 `PlayerSwapHandItemsEvent`，避免主手與副手物品交換。
   - 開啟現有 `MainMenu`。

權限與基岩版處理是依現有程式架構提出的實作建議；KU 已定案的是 Java 玩家蹲下 + F、取消副手交換與全服固定啟用。

## 5. 程式架構建議

建議新增獨立 listener，例如：

```text
listener/MenuShortcutListener.java
```

責任只包含：

- 監聽副手交換事件
- 檢查蹲下狀態、平台與權限
- 取消事件
- 開啟 `MainMenu`

在 `SFUtilityBridge` 啟用流程中註冊此 listener。不要把快捷鍵邏輯塞進 `MainMenu`、`MainCommand` 或 GUI listener，避免選單顯示、指令處理與鍵盤事件互相耦合。

不需要新增：

- 設定檔區段
- 玩家 PersistentDataContainer 資料
- 指令或子指令
- 權限節點
- 資料庫或 YAML 資料檔

## 6. 相容性與邊界情況

實作與測試時應確認：

- 玩家改綁副手交換按鍵時，快捷鍵跟隨玩家的副手交換鍵，而不是硬編碼偵測鍵盤上的 F。
- 主手或副手為空時，蹲下 + F 仍應開啟選單。
- 玩家已開啟其他 GUI 時，不應重複觸發或造成選單狀態異常。
- 玩家死亡、睡覺、乘坐載具或處於旁觀模式時的行為應實測；若事件仍會觸發，應避免在不適合開啟選單的狀態下開啟。
- 其他插件已取消副手交換事件時，不應強行開啟選單。
- 基岩版經 Geyser／Floodgate 連入時，不應誤判為 Java 版快捷鍵。
- 沒有 `sfutilitybridge.use` 權限的玩家，蹲下 + F 應維持原版副手交換。

## 7. 分階段實作順序

### 階段 0：同步來源

- 同步部署版本最新原始碼。
- 確認 `MainMenu` 開啟方式、listener 註冊位置與權限檢查沒有變化。

### 階段 1：快捷鍵 listener

- 新增副手交換事件 listener。
- 實作蹲下、平台與權限檢查。
- 條件成立時取消事件並開啟主選單。

### 階段 2：驗證

- 依第 8 節逐項測試。
- 確認沒有新增設定或玩家資料。

## 8. 驗收測試

至少驗證：

1. Java 玩家只按 F，主手與副手正常交換，不開啟選單。
2. Java 玩家蹲下 + F，開啟 SFU 主選單，主手與副手不交換。
3. 主手或副手為空時，蹲下 + F 仍開啟選單。
4. 改綁副手交換按鍵後，蹲下加新按鍵可開啟選單。
5. 沒有 `sfutilitybridge.use` 權限時，蹲下 + F 不開選單並維持副手交換。
6. 基岩版玩家不觸發此快捷鍵，現有入口仍可使用。
7. 已開啟 GUI、死亡、睡覺、乘坐載具與旁觀模式下不出現異常。
8. 插件重載或伺服器重啟後，快捷鍵仍固定啟用。
