# SFUtilityBridge 多主題傳送動畫擴充設計規格書（✅ 已實作）

> 實作完成日期：2026-12-18  
> 狀態：✅ 已實作並通過全部 JUnit 5 單元測試與建置驗證

---

## 1. 目標與適用範圍
- 將現有僅服務 `/home` 的 [HomeTeleportAnimationManager](src/main/java/com/kubryan/sfutilitybridge/teleport/HomeTeleportAnimationManager.java) 升級／抽象為**多主題傳送動畫系統**（玩家單一選擇模式：選哪一個主題，全部支援的傳送就統一播放該特效）。
- **適用傳送來源**（皆可於 `gameplay/teleport.yml` 個別開關）：
  - `/home`
  - `/warp` 與公開地標 GUI（`WaypointMenu`）
  - `/spawn`
  - `/tpa` / `/tpaccept`
  - `/back`
- **全服預設主題**：維持現有「**科技錨點（GTA 升空俯衝鏡頭）**」。
- **共 4 大可選主題（另含「關閉」）**：
  1. `TECH_ANCHOR`：**科技錨點**（現有 GTA 升空俯衝鏡頭）
  2. `DIMENSIONAL_RIFT`：**次元裂隙（奇異博士傳送門）** — 4 色可選（`GOLD_SPARK` 預設 / `VOID_PURPLE` / `CYBER_CYAN` / `CRIMSON_CHAOS`）
  3. `BLOSSOM_SHADOW_STEP`：**櫻花忍術／暗影瞬身** — 2 種風格可選（`BLOSSOM` 粉白花瓣 / `SHADOW` 紫黑煙霧）
  4. `QUANTUM_BEAM`：**星艦量子分解** — 科幻掃描光環分解與重組

---

## 2. 「次元裂隙」演出流程與半互動規則

### 階段 1：開門與蓄能（約 2.5 秒 / 50 ticks）
- **生成位置**：
  - 依玩家面朝的水平方向，在前方 **2.2 格**處（若前方遇實心方塊阻擋，自動安全縮短至 1.2～2.0 格並確保不卡牆）展開一道垂直圓環傳送門（半徑由 `0.2` 平滑膨脹至 `1.45` 格，圓心高度 `Y + 1.35`）。
  - 同步非同步預載目的地 Chunk，避免傳送當下卡頓。
- **視覺與音效**：
  - **外環**：沿圓周高速旋轉，每 tick 依切線方向噴射火花粒子（`FLAME` / `LAVA` / 對應配色 `DustOptions`），呈現懸戒旋轉火花感。
  - **門核**：內圈低速螺旋 `PORTAL` / `END_ROD` / 深色微光粒子。
  - **音效**：開門爆鳴（`BLOCK_RESPAWN_ANCHOR_CHARGE` / `ITEM_FIRECHARGE_USE`）＋持續空間嗡鳴（`BLOCK_PORTAL_AMBIENT`）。
- **半互動觸發**：
  - 開門展開達 0.5 秒（10 ticks）後即進入可穿越狀態：
    - **主動走門**：玩家只要往前走進傳送門半徑內，**立即觸發傳送**，不需乾等 2.5 秒。
    - **自動吸入**：若玩家站著不動，約 2.5 秒蓄能滿後，短暫施加吸力牽引粒子並**自動觸發傳送**。
  - **中斷保護**：開門期間若玩家受到傷害（可設定）、死亡、斷線，或走離傳送門超過 6 格，自動安全取消並收合傳送門。

### 階段 2：跨維度切換與終點出門（約 1.0 秒 / 20 ticks）
- **瞬時切場**：給予玩家極短的視覺轉場（Title 黑幕淡入淡出約 0.25s + 空間傳送音效 `ENTITY_ENDERMAN_TELEPORT`），完成安全傳送（自動尋找安全落腳點）。
- **終點出門**：
  - 在目的地玩家**身後 1.0 格**同步展開一道相同配色的次元裂隙門，呈現「剛從傳送門踏出」的電影感。
  - 隨後在 0.8 秒內由大縮小收合關閉並伴隨收束火花與音效。

---

## 2B. 「櫻花忍術／暗影瞬身」演出流程（極速約 1.2 秒）
- **風格切換**：
  - `BLOSSOM`（櫻花飛舞）：粉白 `CHERRY_LEAVES` + 粉色 `DustOptions` + 微風輕響（`ITEM_TRIDENT_RIPTIDE_1` / `BLOCK_CHERRY_LEAVES_STEP`）。
  - `SHADOW`（暗影瞬身）：紫黑 `SMOKE` / `SQUID_INK` / `SCULK_SOUL` + 暗影低鳴（`ENTITY_PHANTOM_FLAP` / `ENTITY_ENDERMAN_TELEPORT`）。
- **起點（0.4 秒）**：周身炸開高速旋轉花瓣／暗影漩渦，並於原地留下 **0.8 秒**微光殘影粒子輪廓後爆散消失。
- **終點（0.8 秒）**：抵達目的地瞬間伴隨花瓣／暗影旋風向四周綻放散開，全程不鎖視角、極快不拖時間。

---

## 2C. 「星艦量子分解」演出流程（標準科幻約 2.2 秒）
- **起點分解（1.4 秒）**：
  - 玩家周身浮起兩道青白色水平掃描光環（`DustOptions` + `END_ROD` / `ELECTRIC_SPARK`）自腳底向頭頂高速上下掃描，搭配信標充能與科技蜂鳴音效（`BLOCK_BEACON_ACTIVATE` / `BLOCK_BEACON_AMBIENT`）。
  - 掃描過半後身體短暫隱形，並由垂直上升的青白發光像素粒子柱取代。
  - **不鎖視角**，移動超過 **1.2 格**或受擊才中斷取消。
- **終點重組（0.8 秒）**：
  - 抵達目的地後由下而上發射掃描光環與凝聚光點粒子，呈現「3D 重組現身」質感並解除隱形。

---

## 3. 可見性、權限與跨平台適配
- **可見性**：起點與終點周圍（半徑 32 格內）**所有玩家皆可見**傳送門特效與音效。
- **防惡意吸人**：**僅發起傳送的玩家本人**能觸發穿越，其他玩家靠近或走過該門完全不受影響。
- **基岩版（Floodgate / Geyser）專項優化**：
  - 次元裂隙不依賴觀察者相機綁定，天然不會造成基岩版卡視角或暈眩。
  - 對基岩版玩家自動套用較精簡的粒子密度（約 Java 版的 40%～50%），保留主旋轉火環與音效，確保手機端流暢不掉幀。

---

## 4. 玩家切換介面與持久化
- **切換入口**：
  - 橋接終端主選單 / 個人功能總控介面新增「**傳送動畫主題與配色**」設定按鈕。
  - 支援 **Java 獨立 GUI**（選擇：科技錨點 / 次元裂隙 / 關閉，以及 4 種裂隙配色，點擊可先**原地預覽 3 秒**）與 **基岩版原生表單（`CustomForm` / `SimpleForm`）**。
- **資料儲存**：存入玩家 PDC（或 `PlayerPreferencesManager` 資料庫），重啟與重登皆保留選擇。

---

## 5. 建議實作模組架構
- `com.kubryan.sfutilitybridge.teleport.TeleportAnimationTheme`（`TECH_ANCHOR`、`DIMENSIONAL_RIFT`、`BLOSSOM_SHADOW_STEP`、`QUANTUM_BEAM`、`NONE`）
- `com.kubryan.sfutilitybridge.teleport.RiftColorPreset`（次元裂隙 4 種配色）與 `StepStylePreset`（瞬身 2 種風格）
- `com.kubryan.sfutilitybridge.teleport.DimensionalRiftAnimator`（開門膨脹、切線火花、半互動距離偵測、終點關門演出）
- `com.kubryan.sfutilitybridge.teleport.BlossomShadowAnimator`（1.2 秒極速花瓣／暗影瞬身與 0.8 秒微光殘影）
- `com.kubryan.sfutilitybridge.teleport.QuantumBeamAnimator`（2.2 秒星艦掃描光環分解與終點重組）
- `com.kubryan.sfutilitybridge.teleport.TeleportAnimationMenu`（Java GUI + 3 秒原地預覽功能，與 `BedrockFormManager` 同步）
- 擴充 `HomeTeleportAnimationManager`（統一攔截 `/home`、`/warp`、`/spawn`、`/tpa`、`/back` 並依玩家主題分派）與 `gameplay/teleport.yml`（由 `CommentPreservingYamlMerger` 自動補齊新設定，保留既有註解）。
