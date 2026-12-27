# SFUtilityBridge 專屬附加材質包（方案 A：多材質包疊加）

本資料夾為獨立的伺服器附加材質包專案，使用專屬命名空間 **`sfutilitybridge`**，透過 Paper 26.3 原生多材質包 API（`Player#addResourcePack`）自動疊加在 `server.properties` 的黏液科技材質包（`Slimefun-PC-26.3-v5.zip`）之上，**完全互不覆蓋、互不衝突**。

## 目錄結構

```text
resourcepack/
├── java/
│   ├── pack.mcmeta                              # 支援 Minecraft 1.21.9 ~ 26.3+ (min_format / max_format)
│   ├── pack.png                                 # 材質包縮圖
│   └── assets/sfutilitybridge/
│       ├── font/icons.json                      # 食物飽食度／飽和度像素小圖示字型 (\uE001~\uE004)
│       ├── items/bridge_terminal.json           # Paper 26.3 新版 item_model 範例
│       ├── models/item/bridge_terminal.json     # 對應模型檔
│       ├── textures/font/                       # 9x9 像素雞腿與金色飽和度圖示
│       ├── textures/item/                       # 16x16 自訂物品貼圖（自由替換與新增）
│       └── sounds.json                          # 自訂音效設定模板
├── bedrock/
│   ├── manifest.json                            # Geyser 基岩版 .mcpack 清單
│   └── pack_icon.png
└── build-pack.ps1                               # 一鍵打包 Java .zip（含自動算 SHA-1）與基岩版 .mcpack
```

## 使用與更新步驟

1. **編輯或替換貼圖**：
   - 把你畫好的 16×16（或 32×32）PNG 放進 `java/assets/sfutilitybridge/textures/item/`。
   - 若要微調食物雞腿／飽和度圖示，直接替換 `java/assets/sfutilitybridge/textures/font/` 裡的四張 PNG。
2. **一鍵打包並產生 SHA-1**：
   ```powershell
   .\resourcepack\build-pack.ps1
   ```
   產物會輸出到 `resourcepack/dist/`（已被 `.gitignore` 忽略，不會汙染 Git）。
3. **上傳至 GitHub Releases**（或用指令一鍵上傳）：
   ```powershell
   gh release create pack-v1 resourcepack/dist/SFUtilityBridge-Pack.zip --title "SFUtilityBridge Pack v1" --notes "專屬附加材質包"
   ```
4. **套用到伺服器**：
   - 複製下載網址與 `build-pack.ps1` 印出的 **SHA-1**，填入伺服器 `plugins/SFUtilityBridge/config.yml` 的 `resource-pack:` 區塊：
     ```yaml
     resource-pack:
       enabled: true
       pack-id: "7f3c9a10-4b2e-4d8a-9c5f-1e2a3b4c5d6e"
       url: "https://github.com/kubryan/Slimefun-4-26.3/releases/download/pack-v1/SFUtilityBridge-Pack.zip"
       sha1: "<貼上40碼SHA-1>"
       required: false
     ```
   - 若要讓 Slimefun 食物 Lore 顯示 AppleSkin 風格像素雞腿圖示，將 `food-tooltip.use-resourcepack-icons` 改為 `true`。
   - 基岩版（Geyser-Spigot）：
     1. 將 `resourcepack/dist/SFUtilityBridge-Pack-Bedrock.mcpack` 放入伺服器 `plugins/Geyser-Spigot/packs/`。
     2. 將 `resourcepack/dist/sfutilitybridge_mappings.json`（已同步保存於 `resourcepack/geyser/`）放入伺服器 `plugins/Geyser-Spigot/custom_mappings/`。
     3. 重啟伺服器後，基岩版玩家的背包、快捷欄與黏液科技指南書即會顯示全部 78 項專屬圖示（含 4 大儲存終端、模塊化機械、AE2 ME 倉、通量／鑄魂與生態釣魚）。
   - 執行 `/sfbridge reload`，再輸入 `/sfbridge pack send` 就能在遊戲內立刻看到效果！
