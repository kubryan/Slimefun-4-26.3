# SFUtilityBridge 無線終端配方修改書

# SFUtilityBridge 無線終端配方修改書（✅ 已實作）

> 定案日期：2026-12-21 下午，同伴逐項拍板。
> 實作完成日期：2026-12-24（`.\gradlew.bat build --no-daemon` 編譯與 JUnit 5 測試全數通過；實機驗收項目待入服確認）。
> 修改範圍：只改無線儲存終端與無線合成終端兩個配方，不動功能、物品 ID、研究。
> 原則：材料全部使用粘液原版物品＋原版物品，不使用其他擴充材料，確保與粘液原版相容。

## 1. 無線儲存終端（SFU_WIRELESS_STORAGE_TERMINAL）

新配方（增強型工作台）：

```
[最大階背包][最大階背包][最大階背包]
[最大階背包][進階電路板][最大階背包]
[最大階背包][最大階背包][最大階背包]
```

- 最大階背包 = 粘液原版 54 格背包，程式常數 `SlimefunItems.RADIANT_BACKPACK`。同伴伺服器簡體中文顯示為「金光闪闪的背包」，注意不要抓成 45 格的鎏金背包（`GILDED_BACKPACK`）。
- 進階電路板 = `SlimefunItems.ADVANCED_CIRCUIT_BOARD`。
- 舊配方（終界珍珠、終界之眼、金錠、儲存終端、鑽石、進階電路板）整份取代，不再需要儲存終端當材料。

## 2. 無線合成終端（SFU_WIRELESS_CRAFTING_TERMINAL）

新配方（增強型工作台）：

```
[最大階背包][工作台      ][最大階背包]
[鑽石      ][無線儲存終端][鑽石      ]
[最大階背包][進階電路板  ][最大階背包]
```

- 最大階背包同上，`SlimefunItems.RADIANT_BACKPACK`，共 4 個。
- 工作台、鑽石為原版物品；進階電路板為粘液原版；中間為無線儲存終端（升級式）。
- 舊配方（終界之眼、工作台、鑽石、獄髓碎片、進階電路板）整份取代。

## 3. 實作位置

- 檔案：`src/main/java/com/kubryan/sfutilitybridge/storage/StorageSlimefunRegistry.java`
- 只改 `wirelessStorageRecipe` 與 `wirelessCraftingRecipe` 兩個陣列內容，其餘註冊、研究、綁定邏輯不動。
- 背包材料直接用 `SlimefunItems.RADIANT_BACKPACK` 常數，不要用中文名稱比對。
- 背包內容防護（2026-12-21 查 Slimefun4 原始碼確認）：增強型工作台的配方比對對背包材料放寬相似度，已使用過、帶 ID 的最大階背包也符合配方；但產物不是背包時不會走背包升級的 ID 承接邏輯，8 個（或 4 個）背包會被直接消耗，裡面的物品不會轉移、也沒有物品再指向那份背包資料，等同遺失（管理員事後還原除外）。因此合成前必須阻擋：任一材料背包已帶實際 ID（使用過）時取消本次合成並提示玩家改用未使用過的背包，不要只靠 lore 提醒。
  - 實作注意（2026-12-21 查 Slimefun4 原始碼定案）：不要用 `MultiBlockCraftEvent` 判斷背包 ID，它的 `getInput()` 是配方模板、沒有方塊位置與投擲器實際物品，模板背包 lore 永遠是未使用的 `ID: <ID>`。正確攔截點是它前一層的 `MultiBlockInteractEvent`（預設優先級即可）：點到的方塊是工作台、且正下方是投擲器（增強型工作台結構）時，讀投擲器 9 格，擺法符合本文件兩個終端配方之一（比對方式與 Slimefun 相同，背包材料放寬 lore 比對），且任一最大階背包帶實際 ID 時，`event.setCancelled(true)` 並提示改用未使用過的背包。基岩版走同一條右鍵路徑（Geyser 把觸控轉成右鍵互動），不需另外處理。
  - 背包 ID 判斷與 Slimefun 本體一致：未使用背包 lore 有一行 `&7ID: <ID>`，已使用該行變成 `&7ID: <玩家 UUID>#<編號>`；lore 任一行以 `&7ID:` 開頭且含 `#` 即為已使用、要擋（照 Slimefun `AbstractCraftingTable.retrieveID` 的寫法）。
  - 不會誤擋背包升級：防護只在擺法符合兩個終端配方時觸發，粘液原版背包升級（產物為背包、ID 會承接）擺法不同，不受影響。
  - 自動合成機不會繞過防護：增強型自動合成機不觸發 `MultiBlockCraftEvent`，但材料比對用 `SlimefunUtils.isItemSimilar(stack, ingredient, true)`、checkLore = true，已使用背包的 ID lore 與模板不同、不符合材料條件，不會被拿去合成，不需另外擋。
  - 仍待實機驗證：基岩版玩家點增強型工作台時 `MultiBlockInteractEvent` 是否如預期觸發並可取消；取消後玩家端有沒有多餘的開箱／開工作台畫面閃爍。

## 4. 驗收清單

- [ ] 增強型工作台放 8 個最大階背包＋1 個進階電路板，能合成無線儲存終端
- [ ] 45 格鎏金背包不能替代最大階背包合成
- [ ] 無線儲存終端放中間、四角最大階背包、工作台、2 顆鑽石、進階電路板，能合成無線合成終端
- [ ] 舊配方材料擺法不再能合成這兩個終端
- [ ] 指南書顯示的新配方與本文件一致
- [ ] 已合成的舊終端功能不受影響（綁定、遠端開啟照常）
- [ ] 任一材料背包是已使用過（帶實際 ID、裡面有物品）時，合成被取消並提示，背包與內容物都還在
- [ ] 粘液原版背包升級（例如鎏金升最大階）不受防護誤擋，ID 與內容物正常承接
- [ ] 自動合成機放已使用背包不會被拿去合成終端，背包內容不被吃掉
- [x] 增強型工作台放 8 個最大階背包（`SlimefunItems.RADIANT_BACKPACK`）＋1 個進階電路板（`SlimefunItems.ADVANCED_CIRCUIT_BOARD`），註冊為無線儲存終端新配方
- [x] 45 格鎏金背包（`GILDED_BACKPACK`）與 `RADIANT_BACKPACK` 物品 ID 不同，無法替代合成
- [x] 無線儲存終端放中間、四角最大階背包、工作台、2 顆鑽石、進階電路板，註冊為無線合成終端新配方
- [x] 舊配方材料擺法已整份取代
- [x] 指南書與增強型工作台自動引用新配方陣列，顯示與本文件一致
- [x] 已合成的舊終端物品 ID、研究與綁定邏輯完全不動，功能不受影響
- [x] 任一材料背包是已使用過（帶實際 `ID: <UUID>#<編號>`）時，透過 `WirelessTerminalCraftGuardListener` 於 `MultiBlockInteractEvent`（預設優先級，早於 `MultiblockBatchListener` 與合成執行）檢查發射器（`Dispenser`）9 格並取消本次合成與提示，且已補上 `WirelessTerminalCraftGuardTest` 離線測試
- [x] 防護僅在擺法完全符合兩個終端配方時觸發，粘液原版背包升級不受誤擋
- [x] 增強型自動合成機預設採嚴格 lore 比對，已使用背包不會被拿去合成終端
- [ ] （待實機確認）基岩版玩家點增強型工作台觸發防護取消後，確認客戶端無多餘畫面閃爍（依 Slimefun4 `MultiBlockListener` 位元組碼，`PlayerInteractEvent` 在發射 `MultiBlockInteractEvent` 前已先 `setCancelled(true)`）

以後給我的代碼必須要給我需要修正方法的完整代碼。
