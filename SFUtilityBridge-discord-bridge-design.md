# SFUtilityBridge Discord ↔ Minecraft 雙向連通設計文件

> 狀態：已完成實作（含 Java／基岩版雙端選單入口、頻道權限防呆與定時重啟系統通知整合，2026-12-12）  
> 日期：2026-12-12  
> 專案：SFUtilityBridge（Paper 26.3 / Java 25，Slimefun4 addon）

## 1. 目的

為 SFUtilityBridge 建立穩定、安全且好維護的 **Discord ↔ Minecraft 雙向橋接模組**，讓 Java 版與基岩版玩家在遊戲內外皆能即時交流、追蹤伺服器開關與黏液科技研究進度、透過 Discord 斜線指令查詢伺服器即時狀態，並可選擇性將 Minecraft 帳號與 Discord 帳號進行雙向配對綁定。

## 2. 已定案規格（2026-12-12 KU 確認）

- **架構定位**：直接整合在 `SFUtilityBridge` 內（`com.kubryan.sfutilitybridge.discord`），使用獨立設定檔 `discord.yml`（比照 `database.yml`、`land.yml`、`messages.yml`、`gui.yml`）。
- **依賴策略**：透過 Paper `plugin.yml` `libraries:` 於執行期自動下載 **`net.dv8tion:JDA:6.7.0`**，`build.gradle.kts` 僅宣告 `compileOnly("net.dv8tion:JDA:6.7.0")`（排除不需要的語音模組 `opus-java`），**不打包進插件 JAR**。
- **Webhook 整合**：MC ➔ DC 優先使用 Discord Webhook（以 Java 25 內建 `java.net.http.HttpClient` 非同步發送，免額外第三方依賴），顯示玩家頭像與遊戲名稱；未設定 Webhook URL 或 Webhook 失敗時自動降級為 Bot 一般訊息／Embed。
- **第一版功能範圍**：
  1. **雙向聊天同步**：MC 全域聊天 ↔ DC 指定文字頻道。
  2. **伺服器與玩家事件通知**：開服／關服、玩家上下線、死亡、原版成就（進度）、Slimefun 科技研究解鎖（各項均可獨立開關）。
  3. **Discord 斜線指令查詢**：`/online`（在線玩家與 Java／基岩標籤）、`/status`（TPS、在線人數、世界時間／運行時間）、`/player`（查詢玩家群組與基本狀態）、`/link` 與 `/unlink`（帳號綁定操作）。
  4. **MC ↔ DC 帳號綁定**：以 6 位數限時配對碼完成雙向綁定，資料持久化於既有的 `com.kubryan.sfutilitybridge.database` 資料庫基底（支援 SQLite / MySQL / MariaDB）。
- **明確排除項目（安全邊界）**：
  - 第一版**不開放** Discord 遠端執行 Minecraft 主控台指令，避免 Discord 帳號遭盜導致伺服器提權風險。
  - **不改動**既有 Home、Warp、TPA、領地、資料庫核心與其他模組邏輯。

## 3. 模組架構設計

新增套件 `com.kubryan.sfutilitybridge.discord`，與既有模組分工保持一致：

```text
src/main/resources/
  discord.yml                              # 獨立設定檔（預設 enabled: false，避免未填 Token 誤連）

src/main/java/com/kubryan/sfutilitybridge/discord/
  DiscordConfig.java                       # 讀取／自動釋出／補齊 discord.yml 預設鍵，Token/Webhook 遮罩
  DiscordBridgeManager.java                # 生命週期管理（start / reload / shutdown）、JDA 隔離載入與降級
  DiscordWebhookClient.java                # Java 25 HttpClient 非同步 Webhook 發送與自動退回 Bot
  DiscordChatListener.java                 # MC -> DC（Paper AsyncChatEvent MONITOR）與 DC -> MC 雙向同步
  DiscordEventNotifier.java                # 開關服、上下線、死亡、成就、Slimefun ResearchUnlockEvent 通知
  DiscordSlashCommandHandler.java          # JDA SlashCommandInteractionEvent（/online /status /player /link /unlink）
  DiscordLinkRepository.java               # 繼承 AbstractRepository，模組遷移 discord_link v1（<prefix>discord_links）
  DiscordLinkManager.java                  # 6 位數配對碼產生、3 分鐘過期、綁定查詢與解除、防重入
```

### 與既有系統的銜接點

- **`SFUtilityBridge.java`**：
  - `onEnable()`：在 `databaseManager` 與 `serviceManager` 就緒後初始化 `discordBridgeManager`（非同步啟動 JDA，不卡住開服主執行緒）。
  - `reloadPlugin()`：呼叫 `discordBridgeManager.reload()`（先安全關閉舊 JDA 連線，再依新 `discord.yml` 重連）。
  - `onDisable()`：先發送關服通知（限時等待最多 2 秒避免卡關服），再呼叫 `discordBridgeManager.shutdown()` 釋放 JDA 與排程／HTTP 資源。
- **`MainCommand.java`**：新增 `/sfbridge discord [link|unlink|status]` 子指令（沿用既有 `sfutilitybridge.use` 權限，不新增權限節點）供 Java／基岩版玩家在遊戲內產生配對碼、查看狀態或解除綁定。
- **`MainMenu.java` & `BedrockFormManager.java`**：於 Java 版主選單與基岩版原生表單的「帳號與跨平台」分類皆固定顯示「Discord 帳號綁定」按鈕（未啟用時亦顯示狀態提示），支援一鍵產生 6 位數配對碼、查看狀態與解除綁定。
- **權限防呆與系統通知**：`DiscordJdaClient` 於發送訊息／Embed 前檢查 `channel.canTalk()` 並捕捉 `InsufficientPermissionException`（每 60 秒限流輸出中文設定提示，不中斷 Bukkit 事件）；另提供 `DiscordBridgeManager#sendSystemNotice(...)` 供 `AutoRestartManager` 發送定時重啟倒數通知。

## 4. 資料庫結構設計（沿用 `com.kubryan.sfutilitybridge.database`）

`DiscordLinkRepository` 繼承 `AbstractRepository(db, "discord_link")`，透過 `DatabaseMigration`（version 1）自動建立 `<table-prefix>discord_links`（預設 `sfub_discord_links`）：

| 欄位 | 型別 | 說明 |
| --- | --- | --- |
| `mc_uuid` | `VARCHAR(36) PRIMARY KEY` | Minecraft 玩家 UUID（一對一綁定） |
| `mc_name` | `VARCHAR(32) NOT NULL` | 最近一次同步的 Minecraft 玩家名稱 |
| `discord_id` | `VARCHAR(32) NOT NULL UNIQUE` | Discord 使用者 Snowflake ID（禁止一對多） |
| `discord_name` | `VARCHAR(64) NOT NULL` | Discord 顯示名稱／帳號 |
| `linked_at` | `BIGINT NOT NULL` | 綁定建立時間戳（epoch millis） |

- 若管理員將 `database.yml` 的 `enabled` 設為 `false`，聊天同步、事件通知與查詢型斜線指令仍**照常運作**；僅帳號綁定功能優雅降級並回覆友善提示訊息，不會噴錯。

## 5. 執行緒模型、安全與防呆設計

1. **優雅降級與類別隔離（比照 `DatabaseManager` 模式）**：
   - `DiscordBridgeManager` 不在欄位簽章直接暴露 JDA 型別，或於初始化時捕捉 `LinkageError | Exception`；若伺服器離線無法下載 `libraries:`、未填入 Bot Token 或 `enabled: false`，僅記錄 info/warning 日誌並安全停用，完全不影響主插件其餘功能。
2. **嚴禁阻塞主執行緒**：
   - JDA 連線（`JDABuilder.createLight(...)`）、Webhook HTTP POST、斜線指令回覆與資料庫查詢全部在非同步執行緒完成。
   - 凡需存取 Bukkit / Paper / LuckPerms API（如 `/online`、`/status`、`/player` 讀取在線清單與 TPS、DC ➔ MC 聊天廣播），一律透過 `Bukkit.getScheduler().runTask(...)`（或 `callSyncMethod`）切回主執行緒取得不可變快照。
3. **防注入、防刷屏與防迴圈**：
   - **防提及濫用**：Webhook 強制帶入 `"allowed_mentions": {"parse": []}`；JDA Bot 訊息一律設定 `setAllowedMentions(Collections.emptyList())`，防止玩家在 MC 聊天輸入 `@everyone`、`@here` 或 `<@&roleId>` 轟炸 Discord。
   - **防無限迴圈**：DC ➔ MC 監聽器嚴格忽略 `event.getAuthor().isBot()`、`event.isWebhookMessage()` 與非指定頻道訊息。
   - **防聊天輸入洩漏**：MC ➔ DC 監聽 `io.papermc.paper.event.player.AsyncChatEvent` 使用 `EventPriority.MONITOR` 且 `ignoreCancelled = true`，確保 `ChatInputManager`（家園／地標／搜尋輸入）、`ResearchSyncManager` 配對碼輸入與禁言插件攔截的訊息**絕不會**外洩到 Discord。
   - **訊息清理與長度限制**：DC ➔ MC 去除危險控制字元、過濾或截斷超長訊息（預設 256 字元）、若有附件／貼圖補上 `[圖片/附件]` 提示；支援簡易冷卻防洗頻。
   - **敏感資訊保護**：`discord.yml` 的 `bot-token` 與 `webhook-url` 絕不輸出至伺服器日誌或玩家訊息。

## 6. `discord.yml` 預設設定草案

```yaml
# ==============================================================================
# SFUtilityBridge Discord 雙向連通設定檔 (discord.yml)
# ==============================================================================

# 預設關閉：請先填入 bot-token 與 chat-channel-id 後改為 true 並執行 /sfbridge reload
enabled: false

bot:
  token: ""
  guild-id: ""                 # 選填：填入伺服器 ID 可讓斜線指令即時生效；留空則註冊為全域指令
  activity-enabled: true
  activity-format: "在線 %online%/%max% 人 | SFUtilityBridge"
  activity-update-seconds: 60

channels:
  chat-channel-id: ""          # 雙向聊天主頻道 ID（必填）
  event-channel-id: ""         # 選填：事件通知專用頻道 ID；留空則沿用 chat-channel-id

webhook:
  enabled: true
  url: ""                      # 選填：聊天頻道的 Webhook URL；留空時自動改用 Bot 訊息
  avatar-url: "https://mc-heads.net/avatar/%uuid%/128"
  username-format: "%player%"

chat:
  mc-to-dc:
    enabled: true
    bot-format: "**%player%**: %message%"
    strip-color-codes: true
  dc-to-mc:
    enabled: true
    format: "&9[DC] &b%user%&7: &f%message%"
    linked-format: "&9[DC] &a%mc_name% &7(%user%)&7: &f%message%"
    max-length: 256
    show-attachments: true
    ignore-prefix: "!"         # 以指定前綴開頭的 DC 訊息不同步到遊戲內（留空表示不排除）

events:
  server-start: true
  server-stop: true
  player-join: true
  player-quit: true
  player-death: true
  player-advancement: true
  slimefun-research: true

slash-commands:
  enabled: true
  online: true
  status: true
  player: true
  link: true

account-link:
  enabled: true
  code-expire-seconds: 180
```

## 7. 分階段實作計畫

為降低風險並確保每階段皆可獨立編譯與驗證，預計分為 4 個階段實作：

### 階段 1：設定檔、依賴與 Bot 核心連線層
- **預計修改／新增檔案**：
  - `build.gradle.kts`（新增 `compileOnly("net.dv8tion:JDA:6.7.0")` 並排除 `opus-java`）
  - `src/main/resources/plugin.yml`（`libraries:` 新增 `net.dv8tion:JDA:6.7.0`）
  - `src/main/resources/discord.yml`（新增獨立設定檔）
  - `discord/DiscordConfig.java`、`discord/DiscordBridgeManager.java`、`discord/DiscordWebhookClient.java`
  - `SFUtilityBridge.java`（接入 `onEnable`、`reloadPlugin`、`onDisable` 與 getter）
- **預期行為**：未填 Token 時安全降級；填入 Token 後非同步上線並更新 Bot 在線人數狀態；`/sfbridge reload` 與關服時完整關閉連線無殘留執行緒。

### 階段 2：雙向聊天同步與伺服器／玩家事件通知
- **預計新增／修改檔案**：
  - `discord/DiscordChatListener.java`
  - `discord/DiscordEventNotifier.java`
  - `src/main/resources/messages.yml`（新增 Discord 相關提示文案）
- **預期行為**：MC ➔ DC 透過 Webhook 顯示頭像與名稱（未設 Webhook 時退回 Bot 訊息），防 `@everyone` 提及與排除已取消的聊天輸入；DC ➔ MC 即時同步並顯示附件標記；開關服、上下線、死亡、成就與 Slimefun 研究解鎖依設定發送 Embed 通知。

### 階段 3：Discord 斜線指令查詢（`/online`、`/status`、`/player`）
- **預計新增檔案**：
  - `discord/DiscordSlashCommandHandler.java`
- **預期行為**：在 Discord 輸入 `/online`、`/status`、`/player <玩家>` 時，安全於主執行緒快照資料並以清晰 Embed 回覆（含 Java／基岩標籤、TPS、MSPT、玩家 LuckPerms 群組與世界名稱）。

### 階段 4：MC ↔ DC 帳號綁定（資料庫持久化 + Java／基岩版入口）
- **預計新增／修改檔案**：
  - `discord/DiscordLinkRepository.java`、`discord/DiscordLinkManager.java`
  - `command/MainCommand.java`（新增 `/sfbridge discord [link|unlink|status]`）
  - `bedrock/BedrockFormManager.java`（於「帳號與跨平台」分類新增 Discord 綁定原生表單按鈕）
- **預期行為**：玩家於遊戲內產生 6 位數配對碼（3 分鐘有效），在 Discord 輸入 `/link <配對碼>` 完成雙向綁定並寫入 `sfub_discord_links`；已綁定玩家在 DC 發言時於遊戲內優先套用 `linked-format` 顯示其 MC 名稱。

### 不會更動的範圍
- 不更動現有 Home / Warp / TPA / Back / RTP / 領地 / 資料庫核心類別 / 既有選單資料格式。
- 不開放任何 Discord 遠端執行伺服器指令的功能。

## 8. 驗收測試清單（實作完成後逐項驗證）

1. **編譯與打包**：`.\gradlew.bat clean build` 通過，且確認 JDA 未被打包進插件 JAR（僅由 `plugin.yml` `libraries:` 管理）。
2. **未設定／降級測試**：`discord.yml` 保持預設 `enabled: false` 或留空 Token 啟動伺服器，插件正常啟動無報錯，且日誌絕不洩漏 Token。
3. **雙向聊天測試**：
   - MC 玩家說話 ➔ DC 以 Webhook 玩家頭像顯示；移除 Webhook URL 後自動改由 Bot 顯示。
   - MC 玩家輸入 `@everyone` / `@here` ➔ DC 不會觸發全體通知。
   - MC 玩家在「設定家園」或「研究同步輸入配對碼」時於聊天室輸入文字 ➔ 不會外洩到 DC。
   - DC 玩家發送純文字、超長文字與附帶圖片訊息 ➔ MC 正確顯示且不觸發迴圈。
4. **事件通知測試**：開服、關服、上下線、死亡、解鎖成就與解鎖 Slimefun 研究皆依 `discord.yml` 開關正常推送。
5. **斜線指令測試**：在 Discord 執行 `/online`、`/status`、`/player` 正常回覆 Embed。
6. **帳號綁定與資料庫測試**：Java 版與基岩版皆能產生配對碼，在 Discord `/link` 成功寫入 `sfub_discord_links`，重開服後仍保留綁定，`/unlink` 與遊戲內解綁皆可正常解除；`database.yml` 停用時優雅降級。
7. **重載與關服測試**：執行 `/sfbridge reload` 後設定即時套用且不產生重複訊息監聽器；關服無執行緒洩漏。
