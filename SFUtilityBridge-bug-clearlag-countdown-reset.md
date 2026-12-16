# Bug：計分板掃地倒數提前重置

> 回報日期：2026-12-16（同伴實機遊玩發現）。排程：星期五統一處理，屬第 0 步基準驗收的已知問題。

## 症狀

計分板「掃地」倒數從 **7:40** 倒數到 **7:11** 時，直接重置回 **7:40**，沒有繼續倒到 0。也就是只倒了約 29 秒就跳回起點。

## 相關程式碼（本機 clone 對照）

`src/main/java/com/kubryan/sfutilitybridge/hud/SidebarInfoManager.java`

- `initClearLagTracker()`（約 621 行）：讀 ClearLag 設定 `auto-removal.autoremoval-interval`，預設 460 秒（= 7:40，與症狀起點吻合）。
- 校準方式：監聽 ClearLag `EntityRemoveEvent`，事件觸發就把 `clearLagLastResetMs` 設為現在時間（約 646–648 行）。
- `formatClearLagCountdownLine()`（約 657 行）：以 `(now - clearLagLastResetMs)` 計算剩餘秒數顯示。

## 推測原因（未驗證，星期五查證）

1. **誤觸校準**：`EntityRemoveEvent` 可能不只在定時掃地時觸發，其他移除實體的行為（手動指令、其他 ClearLag 功能）也會觸發，導致倒數被提前重置。29 秒這個時間點可能是某次非定時移除。
2. **reload 重置**：`initClearLagTracker()` 在 reload 時若 `clearLagLastResetMs` 被清掉或重新初始化，也會跳回 7:40；但程式有 `if (clearLagLastResetMs == 0)` 保護，需確認 reload 路徑是否重建了 `SidebarInfoManager` 實例。

## 星期五查證清單

- [ ] 觀察倒數重置時，伺服器主控台／聊天是否有 ClearLag 掃地訊息或實體移除事件。
- [ ] 確認 ClearLag 設定 `autoremoval-interval` 實際值與警告訊息時間點（warn-times）。
- [ ] 在 `EntityRemoveEvent` 處理處加 debug log（觸發時間、移除數量），跑一輪完整倒數比對。
- [ ] 確認 `/sfbridge reload` 是否重建 SidebarInfoManager 並清掉 `clearLagLastResetMs`。
- [ ] 修法方向：只在「定時掃地」時校準（例如檢查移除數量門檻、或比對 ClearLag 內部排程），或改為純時間推算＋事件僅作誤差修正（誤差超過門檻才重置）。

## 查證結果（2026-12-16 晚間，ClearLag 原始碼 bob7l/Clearlag）

1. `EntityRemoveEvent` 只有 `world` 與 `entities` 兩個欄位，**沒有原因／來源欄位**，無法分辨定時掃地與其他移除。
2. 事件由 `EntityManager.removeEntities(List, World)` 統一觸發，**清單為空也照樣觸發、逐世界各一次**。
3. 呼叫路徑不只定時掃地（`ClearTask`），還包括 `/lagg clear`、`/lagg area`、killmobs、triggered removal（`EntityCleanerJob`）。
4. 現行寫法任何一次事件都重置 `clearLagLastResetMs`，與「倒到 7:11 跳回 7:40」吻合。伺服器 ClearLag 實際版本未確認，星期五核對版本與 `autoremoval-interval` 現值。

## 建議修法（時間窗把關）

- 新增 `clearLagSynced` 旗標：開機後第一次事件無條件校準並設已同步。
- 已同步後只接受接近到期的事件（`elapsedSec >= interval - 10`），其餘忽略。
- 空清單事件直接忽略。
- 驗收：完整倒數一輪到 0 附近重置；中途手動 `/lagg clear` 倒數不跳回。
