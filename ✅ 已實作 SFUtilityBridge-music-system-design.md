# SFUtilityBridge 音樂系統基底設計規格書（✅ 已實作 Phase 1）

> **狀態**：✅ **Phase 1 + Phase 2（領地 BGM）已實作完成**（完成日期：2026-12-20，`.\gradlew.bat build --no-daemon` → `BUILD SUCCESSFUL in 22s`，零錯誤；依現況略過已移除之 `DungeonMusicProvider`）
> **建立日期**：2026-12-19
> **目標環境**：Paper / Purpur 26.3、Java 25、Gradle Kotlin DSL、Slimefun4 RC-37、Floodgate / Geyser（基岩版相容）
> **架構紅線**：零 NMS、零 Vault／經濟依賴、零外部播放函式庫依賴、JUnit 5 純邏輯測試（無 Mockito）

---

## 1. 設計目標與已確認決策

本規格書定義 `SFUtilityBridge` 音樂系統的**可擴充基底架構**，一次把三種音源播放引擎、分層優先級調度、雙材質包降級、玩家偏好持久化與 UI 介面骨架設計到位，方便後續各玩法系統（地牢、領地、釣魚、活動廣播、Slimefun 道具）平滑接入。

| 決策項目 | 已確認方案 |
| :--- | :--- |
| **播放引擎架構** | **混合雙引擎基底**：統一 `MusicTrack` / `MusicEngine` 介面，同時支援 `.ogg` 材質包音檔、`.nbs` 音符盒樂譜與原版唱片／音效 ID |
| **優先級與定位** | **分層優先級基底**：`PERSONAL`（個人手動點歌）＞ `CONTEXT`（區域／情境 BGM）＞ `BROADCAST`（全服廣播／活動），預留統一 `MusicContextProvider` 介面 |
| **本階段交付** | 先輸出本規格書，確認後依 Phase 1 → Phase 2 → Phase 3 順序實作 |
| **材質包與基岩版** | **雙包同步 + 智慧降級**：每首曲目支援 `fallbackId`，Java 與 Bedrock 材質包皆支援打包 `.ogg`，未套用包或載入失敗時自動降級至 `.nbs` 或原版唱片 |
| **預設音源頻道與提示** | 預設 `SoundCategory.RECORDS`（獨立音量滑桿、避開原版隨機背景音樂衝突）；預設**靜默無提示**（`now-playing-mode: NONE`，僅在 `/music` 播放器選單內查看） |
| **Context Provider 順序** | 介面一次定義完整；**Phase 1** 接 `World` + `Dungeon/Boss`；**Phase 2** 接 `Land`（領地 BGM）與時間／天氣／釣魚情境 |
| **預設啟用與權限** | `enabled: true`（預設開啟，直接附帶內建原版唱片範例曲庫）；全員可使用 `/music`，管理員（`sfutilitybridge.music.admin`）控制全服廣播與熱重載 |

---

## 2. 系統整體架構

```mermaid
flowchart TD
    subgraph Sources["曲庫來源 (MusicLibrary)"]
        OGG[".ogg 材質包音檔<br/>(sounds.json / sound_definitions.json)"]
        NBS[".nbs 音符盒樂譜<br/>(plugins/SFUtilityBridge/music/*.nbs)"]
        VAN["原版唱片／音效 ID<br/>(MUSIC_DISC_* / Sound)"]
    end

    subgraph Layers["分層優先級調度 (MusicPlaybackCoordinator)"]
        L1["1. PERSONAL<br/>個人手動點歌／個人歌單"]
        L2["2. CONTEXT<br/>區域／情境 BGM (最高權重 Provider 勝出)"]
        L3["3. BROADCAST<br/>全服廣播／活動音樂"]
    end

    subgraph Providers["MusicContextProvider 註冊表"]
        P_DUN["DungeonMusicProvider<br/>(Phase 1: Boss 戰 / 地牢探索)"]
        P_WLD["WorldMusicProvider<br/>(Phase 1: 主世界 / 地獄 / 終界)"]
        P_LND["LandMusicProvider<br/>(Phase 2: 領地自訂 BGM)"]
        P_ENV["Environment / Fishing Provider<br/>(Phase 2: 晝夜 / 天氣 / 釣魚)"]
    end

    subgraph Engines["MusicEngine 播放引擎"]
        E_SOUND["SoundTrackEngine<br/>(OGG + Vanilla + Fallback 判定)"]
        E_NBS["NbsPlaybackEngine<br/>(純 Java 解析器 + Tick 排程器)"]
    end

    Sources --> Layers
    Providers --> L2
    L1 --> Resolve["resolveEffectiveTrack(player)"]
    L2 --> Resolve
    L3 --> Resolve
    Resolve --> Fallback["ResourcePack / Bedrock<br/>智慧降級解析 (fallbackId)"]
    Fallback --> Engines
    Engines --> Player["Java / Bedrock 玩家"]
```

### 2.1 優先級解析規則（Pure Logic）

1. 若玩家開啟個人靜音（`muted = true`）→ 停止播放，回傳 `NONE`（除非管理員未來新增 `ignoreMute` 緊急廣播旗標）。
2. **`PERSONAL`（最高）**：若玩家正在手動播放曲目或個人歌單 → 播放個人曲目。
3. **`CONTEXT`（次高）**：若玩家允許接收區域／情境 BGM（`contextEnabled = true`）→ 查詢所有已註冊 `MusicContextProvider`，取 `priority` 數值最大且回傳非空 `trackId` 的項目（Phase 1 內建：`Dungeon/Boss = 300`、`Land = 200`（預留）、`Environment/Fishing = 100`（預留）、`World = 10`）。
4. **`BROADCAST`（最低）**：若目前有進行中的全服廣播曲目且玩家未關閉廣播（`broadcastEnabled = true`）→ 播放廣播曲目。
5. 若皆無 → 停止並釋放播放器狀態。

> **防抖與切歌保護**：`CONTEXT` 層變化（例如玩家在地牢房間邊界或領地邊界來回踏步）套用 `context-switch-debounce-ms`（預設 `1500ms`），避免音效頻繁重啟。手動 `/music play` 與 `/music stop` 不受防抖延遲影響。

---

## 3. 套件與檔案規劃

全部新建於 `src/main/java/com/kubryan/sfutilitybridge/music/`（加上 `bedrock/BedrockMusicForms.java` 與 `gameplay/music.yml`）：

```text
src/main/java/com/kubryan/sfutilitybridge/music/
├── MusicModule.java                  # 實作 BridgeModule (id = "music")，管理啟停、熱重載與 DI 接線
├── MusicModels.java                  # 列舉與 Immutable records（TrackType、MusicLayer、RepeatMode、NowPlayingMode、MusicTrack、MusicContextMatch、PlayerMusicSettings）
├── MusicConfig.java                  # 解析 gameplay/music.yml，提供不可變快照
├── MusicLibrary.java                 # 統一曲庫註冊表、分類/標籤查詢、循環參考 fallbackId 偵測
├── MusicContextProvider.java         # 區域／情境 BGM 擴充介面（Phase 1 / 2 / 第三方模組共用）
├── MusicPlaybackCoordinator.java     # 分層優先級解析、智慧降級、防抖排程、個人/全服播放生命週期
├── MusicEngine.java                  # 播放引擎介面（start / stop / pause / resume / supports / isRunning）
├── SoundTrackEngine.java             # .ogg 材質包音檔與原版唱片／音效播放引擎（含 SoundCategory 與時長循環）
├── NbsSong.java                      # .nbs 樂譜資料模型（header、tempo、layers、notes、lengthTicks）
├── NbsParser.java                    # 零依賴純 Java .nbs 二進位解析器（支援 Classic v0 與 OpenNBS v1–v5）
├── NbsPlaybackEngine.java            # 輕量 NBS 逐 tick 排程播放器（Instrument 對映、八度偏移、音量混音）
├── MusicRepository.java              # DatabaseMigration ("music" v1) + ConnectionExecutor + YAML 備援 (content/music-prefs.yml)
├── MusicCommand.java                 # /music 與 Tab 補全（一般玩家 + admin 子指令）
├── MusicMenu.java                    # Java 54 格播放器 GUI（曲庫瀏覽、播放控制、歌單／偏好設定、管理員廣播分頁）
└── provider/
    ├── WorldMusicProvider.java       # Phase 1：依世界名稱提供預設 BGM
    └── DungeonMusicProvider.java     # Phase 1：依 DungeonManager 狀態提供探索 / Boss 戰 BGM

src/main/java/com/kubryan/sfutilitybridge/bedrock/
└── BedrockMusicForms.java            # Floodgate/Geyser 原生表單（播放控制、選曲、音量與偏好）

src/main/resources/gameplay/
└── music.yml                         # 音樂系統主設定檔與內建原版唱片範例曲庫

src/test/java/com/kubryan/sfutilitybridge/music/
├── MusicLibraryTest.java             # 曲庫解析、fallbackId 鏈式與循環偵測測試
├── MusicPlaybackCoordinatorTest.java # 優先級解析、靜音/開關覆蓋、Java/Bedrock 降級、防抖邏輯測試
├── NbsParserTest.java                # 記憶體 ByteArray 合成 NBS v0/v4/v5 解析、非法檔案防護測試
└── MusicRepositoryTest.java          # YAML 備援與 SQL 偏好存取測試（無 Mockito）
```

### 3.1 與現有系統的接線點

| 現有檔案 | 變更內容 |
| :--- | :--- |
| `config/ConfigManager.java` | 新增 `MUSIC_PATH = "gameplay/music.yml"` 並納入載入／重載列表 |
| `SFUtilityBridge.java` | 持有 `MusicModule` getter（沿用 `PortalModule` 模式） |
| `PluginLifecycleCoordinator.java` | 註冊 `MusicModule` 至 `ModuleRegistry`（支援 `/sfbridge reload music`）、註冊 `MusicRepository.createMigrationV1()` 至 `DatabaseManager`、註冊 `/music` 指令與事件監聽器 |
| `bedrock/BedrockFormManager.java` | 新增 `openMusicForm(Player)` 入口，由 `MusicMenu.open(Player)` 自動分流 |
| `gui/MainMenuCategoryRenderer.java` / `MainMenuClickRouter.java` | 在主選單新增「音樂播放器」按鈕入口（沿用既有分頁整理結構） |
| `bedrock/BedrockMainForms.java` | 同步新增「音樂播放器」按鈕入口 |
| `src/main/resources/plugin.yml` | 註冊 `/music`（別名 `bgm`、`jukebox`）與權限節點 `sfutilitybridge.music.use`（`default: true`）、`sfutilitybridge.music.admin`（`default: op`） |
| `resourcepack/java/assets/sfutilitybridge/sounds.json` | 保留為 `.ogg` 自訂音效登錄處（加入文件說明，Phase 1 不塞入大型假音檔以免膨脹包體） |
| `resourcepack/bedrock/sounds/sound_definitions.json` | 預留基岩版音效定義範本（與 Java 命名空間對齊，`build-pack.ps1` 自動打包） |

---

## 4. 核心資料模型與介面設計

### 4.1 列舉

```java
public enum TrackType {
    VANILLA,   // Minecraft 內建 Sound / MUSIC_DISC_*
    OGG_PACK,  // 材質包自訂音檔（Java sounds.json / Bedrock sound_definitions.json）
    NBS        // plugins/SFUtilityBridge/music/*.nbs 音符盒樂譜
}

public enum MusicLayer {
    BROADCAST(10),
    CONTEXT(20),
    PERSONAL(30);
    // 數值越大優先權越高
}

public enum RepeatMode {
    OFF,           // 播完停止
    REPEAT_ONE,    // 單曲循環
    REPEAT_LIST    // 曲庫／分類循環
}

public enum NowPlayingMode {
    NONE,          // 預設：靜默無提示，僅在 /music 選單內查看
    ACTIONBAR,
    CHAT,
    BOSSBAR
}
```

### 4.2 `MusicTrack` 紀錄模型

| 欄位 | 型別 | 說明 |
| :--- | :--- | :--- |
| `id` | `String` | 唯一識別碼（全小寫英數字、底線與連字號，例如 `disc_pigstep`、`boss_crypt`） |
| `title` | `String` | 顯示名稱（支援色碼，繁體中文） |
| `artist` | `String` | 作者／來源標記（選填，用於 GUI Lore） |
| `category` | `String` | 分類標籤（例如 `chill`、`adventure`、`boss`、`disc`） |
| `type` | `TrackType` | `VANILLA` / `OGG_PACK` / `NBS` |
| `source` | `String` | `VANILLA` → Sound Key（如 `music_disc.pigstep`）；`OGG_PACK` → 材質包音效 Key（如 `sfutilitybridge:music.boss_theme`）；`NBS` → 相對於 `music/` 的檔名（如 `town.nbs`） |
| `durationSeconds` | `int` | 曲目長度（秒）；`NBS` 若填 `0` 由解析結果自動推算；`VANILLA`/`OGG_PACK` 用於判斷自動重播／下一首 |
| `volume` | `float` | 曲目基準音量倍率（`0.1`–`2.0`，預設 `1.0`） |
| `pitch` | `float` | 基準音高（`0.5`–`2.0`，預設 `1.0`，僅 `VANILLA`/`OGG_PACK`） |
| `fallbackId` | `@Nullable String` | 當 `OGG_PACK` 無法播放（Java 未載入材質包、或 Bedrock 未假設已載入／缺乏 `.ogg`）或 `NBS` 檔案缺失時自動改播的曲目 ID |
| `permission` | `@Nullable String` | **預留欄位**：Phase 1 預設皆為 `null`（所有人可播），未來可直接支援成就／通行證解鎖曲目 |
| `icon` | `Material` | Java GUI 顯示圖示 |
| `loopByDefault` | `boolean` | 作為區域 BGM 時是否預設循環 |

### 4.3 `MusicContextProvider` 介面

```java
public interface MusicContextProvider {
    /** 唯一識別碼，例如 "world"、"dungeon"、"land"。 */
    String id();

    /** 優先權重（數值越大越優先）：World=10, Environment=100, Land=200, Dungeon/Boss=300。 */
    int priority();

    /**
     * 查詢玩家當下所處情境應播放的背景曲目。
     * 回傳 null 代表本 Provider 目前不接管該玩家（交由下一順位處理）。
     */
    @Nullable MusicContextMatch match(Player player);
}

public record MusicContextMatch(
    String providerId,
    String contextKey,     // 例如 "dungeon:boss:crypt_lord"、"world:world_nether"，用於防抖與狀態顯示
    String trackId,
    boolean loop
) {}
```

### 4.4 `PlayerMusicSettings`（個人偏好）

| 欄位 | 型別 | 預設值 | 說明 |
| :--- | :--- | :--- | :--- |
| `playerUuid` | `UUID` | — | 玩家 UUID |
| `muted` | `boolean` | `false` | 總靜音開關 |
| `volumePercent` | `int` | `100` | 個人音量百分比（`0`–`100`，步進 `10`） |
| `contextEnabled` | `boolean` | `true` | 是否接收區域／情境 BGM |
| `broadcastEnabled` | `boolean` | `true` | 是否接收全服廣播音樂 |
| `repeatMode` | `RepeatMode` | `REPEAT_LIST` | 個人播放循環模式 |
| `nowPlayingMode` | `NowPlayingMode` | `NONE` | 跟隨伺服器預設 `NONE`，預留個人覆寫 |
| `favorites` | `Set<String>` | `{}` | 收藏曲目 ID 清單（上限由設定檔控制，預設 `30`） |

---

## 5. 雙包同步與智慧降級機制

### 5.1 材質包音效命名空間規範

1. **Java 版**：`resourcepack/java/assets/sfutilitybridge/sounds.json`
   ```json
   {
     "music.example_theme": {
       "sounds": [
         {
           "name": "sfutilitybridge:music/example_theme",
           "stream": true
         }
       ]
     }
   }
   ```
   - 音檔放置路徑：`resourcepack/java/assets/sfutilitybridge/sounds/music/example_theme.ogg`（**強制使用 `"stream": true`**，避免長音檔完整解碼佔滿客戶端記憶體）。
   - 程式端統一以 `sfutilitybridge:music.<name>` 呼叫 `player.playSound(location, key, category, volume, pitch)`。
2. **Bedrock 版**：`resourcepack/bedrock/sounds/sound_definitions.json`
   ```json
   {
     "format_version": "1.14.0",
     "sound_definitions": {
       "sfutilitybridge:music.example_theme": {
         "category": "record",
         "sounds": [
           {
             "name": "sounds/music/example_theme",
             "stream": true
           }
         ]
       }
     }
   }
   ```
   - 音檔放置路徑：`resourcepack/bedrock/sounds/music/example_theme.ogg`（由既有 `resourcepack/build-pack.ps1` 自動打包進 `.mcpack`）。
   - 建議規格：Ogg Vorbis、Mono 或 Stereo、44.1 kHz、96–128 kbps，兼顧音質與下載體積。

### 5.2 智慧降級解析演練（`resolveTrackForPlayer`）

以純邏輯函式實作（方便單元測試覆蓋），最多追蹤 `MAX_FALLBACK_DEPTH = 4` 防止循環引用：

1. 若 `track.type == OGG_PACK`：
   - **Java 玩家**：呼叫 `ResourcePackManager.hasLoadedPack(player)`（已在 `ResourcePackManager.java:107` 實作）。
     - 若為 `true` → 直接播 `.ogg`。
     - 若為 `false` → 沿 `fallbackId` 往下解析（通常為 `.nbs` 或 `VANILLA`）。
   - **Bedrock 玩家**（`InputValidator.isBedrockPlayer(player)`）：
     - 由於 Paper API 無法直接查詢 Geyser `.mcpack` 是否安裝成功，透過 `gameplay/music.yml` 的 `resource-pack.bedrock-pack-assumed-loaded` 控制（預設 `false`，保守降級確保基岩版一定聽得到；管理員確認 Geyser 已放妥含音檔的 `.mcpack` 後可改 `true`）。
2. 若 `track.type == NBS`：
   - 若 `.nbs` 檔案存在且解析成功 → 播放 NBS。
   - 若檔案缺失或損壞 → 記錄一次警告並沿 `fallbackId` 降級。
3. 若最終仍無可用曲目（`fallbackId` 為空或到達最大深度）→ 靜默略過，不噴錯誤、不洗頻。

### 5.3 停止音軌相容性

- **停止 `OGG_PACK` / `VANILLA`**：呼叫 `player.stopSound(soundKey, soundCategory)`；切換 `SoundCategory.RECORDS` 時精準停止前一首，避免誤殺其他音效（例如 UI 點擊聲）。
- **停止 `NBS`**：從 `NbsPlaybackEngine` 移除該玩家的播放狀態游標，下一個 tick 即完全無聲。
- **玩家離線 / 切世界 / 伺服器關閉**：在 `PlayerQuitEvent`、`MusicModule.disable()` 自動清理排程與播放狀態，避免記憶體洩漏。

---

## 6. 輕量 NBS 音符盒引擎規格（零依賴）

為了不引入外部 JAR 依賴並確保在 Java 25 / Paper 26.3 下長期穩定，`NbsParser` 與 `NbsPlaybackEngine` 自行實作標準 **OpenNBS 格式**子集：

- **支援版本**：Classic v0（舊版 Note Block Studio）以及 OpenNBS v1–v5（含 custom instrument count、tempo、loop metadata）。
- **安全防護**：
  - 單檔大小上限（預設 `4 MB`）與最大 tick 數／音符數上限，防止異常檔案造成 OOM。
  - 小端序（Little-Endian）讀取封裝，不拋出未捕捉 `BufferUnderflowException`。
  - 無效檔案僅在載入階段印出清晰警告，不影響其他曲目與啟動流程。
- **音色對映（0–15 標準原版樂器）**：
  - 對映 `Sound.BLOCK_NOTE_BLOCK_HARP`、`BASS`、`BASEDRUM`、`SNARE`、`HAT`、`GUITAR`、`FLUTE`、`BELL`、`CHIME`、`XYLOPHONE`、`IRON_XYLOPHONE`、`COW_BELL`、`DIDGERIDOO`、`BIT`、`BANJO`、`PLING`。
  - 未知自訂樂器（`>= 16`）預設安全降級至 `HARP`。
- **排程效能設計**：
  - 全服共用**單一** `BukkitTask`（每 `1 tick` 執行一次，使用 accumulator 處理任意 BPM/tempo，例如 10 TPS、12.5 TPS 等），僅在有玩家實際正在聽 NBS 曲目時才會運算，無人聽歌時為 O(1) 早退。
  - 音高公式：`pitch = 2^((key - 45) / 12.0)`，並限制在 Minecraft 合法區間 `[0.5, 2.0]`（保留 `0..87` 鍵位夾擠保護）。
  - 每個 tick 每個玩家僅派送該 tick 對應的音符，音量乘上 `layerVolume * noteVelocity * trackVolume * playerVolumePercent`。
  - 統一使用 `gameplay/music.yml` 設定的 `sound-category`（預設 `SoundCategory.RECORDS`），確保與玩家遊戲內音量滑桿同步。

---

## 7. Phase 1 內建 Context Provider 規格

### 7.1 `WorldMusicProvider`（priority = `10`）
- 讀取 `gameplay/music.yml` 的 `contexts.worlds.<worldName>`。
- 支援明確世界名（`world`、`world_nether`、`world_the_end`）與可選預設鍵 `default`。
- 未設定的世界回傳 `null`（不強制播音樂）。

### 7.2 `DungeonMusicProvider`（priority = `300`）
- 注入 `DungeonManager`，使用既有公開 API：
  - `dungeonManager.getInstanceOfPlayer(player.getUniqueId())`
  - `dungeonManager.isDungeonWorld(player.getWorld())`
- 依 `DungeonModels.DungeonInstance.getState()` 分流（對齊 `DungeonModels.java:32-39`）：
  - `BOSS_FIGHT` → 先查 `contexts.dungeon.boss-overrides.<bossId>`（透過 `DungeonBossController.getBossDefForInstance(instanceId)` 取得 `BossDef`），未覆寫則用 `contexts.dungeon.boss-default`。
  - `ACTIVE` / `PREPARING` → `contexts.dungeon.explore`。
  - `CLEARED` → `contexts.dungeon.victory`（`loop = false`）。
  - `FAILED` / `CLEANING` → 回傳 `null`（交回下一順位或停止）。
- 若 `DungeonManager` 未啟用或玩家不在副本內，回傳 `null`。

> **Phase 2 預留掛鉤**：
> - `LandMusicProvider`（priority = `200`）：在 `ClaimMetadataCodec` 擴充 `musicTrackId` 欄位，玩家進出領地時自動切歌，並在 `LandDetailMenu` / `BedrockLandForms` 加上「領地背景音樂」選擇器。
> - `EnvironmentMusicProvider`（priority = `100`）：依晝夜、雷雨或釣魚狀態（`FishingManager`）提供環境 BGM。

---

## 8. `gameplay/music.yml` 範例結構

```yaml
enabled: true

# 統一音效頻道：RECORDS（建議，獨立滑桿且不與原版隨機 BGM 重疊）或 MUSIC
sound-category: RECORDS

# 「正在播放」提示模式：NONE（預設靜默）/ ACTIONBAR / CHAT / BOSSBAR
now-playing-mode: NONE

# 區域／情境 BGM 切換防抖毫秒數與輪詢間隔（tick）
context-switch-debounce-ms: 1500
context-poll-interval-ticks: 20

# 個人收藏曲目數量上限
max-favorites-per-player: 30

# NBS 讀取安全上限（MB）
nbs-max-file-size-mb: 4

resource-pack:
  # Paper 無法直接偵測 Geyser .mcpack 是否安裝完成。
  # false = 保守降級（基岩版改播 fallbackId，如 NBS / 原版唱片）
  # true  = 確認已在 Geyser packs/ 放好含 .ogg 的 .mcpack 後開啟
  bedrock-pack-assumed-loaded: false

# 區域／情境 BGM 設定（Phase 1）
contexts:
  worlds:
    # 留空代表主世界／地獄／終界預設不強制播放 BGM，可隨時填入曲目 ID 啟用
    world: ""
    world_nether: ""
    world_the_end: ""
  dungeon:
    explore: "disc_otherside"
    boss-default: "disc_pigstep"
    victory: "disc_relic"
    boss-overrides: {}

# 曲庫定義（預設內建原版唱片範例，開箱即用）
tracks:
  disc_pigstep:
    title: "&cPigstep（豬靈舞步）"
    artist: "Lena Raine"
    category: "disc"
    type: VANILLA
    source: "music_disc.pigstep"
    duration-seconds: 149
    volume: 1.0
    pitch: 1.0
    icon: MUSIC_DISC_PIGSTEP
    loop-by-default: true

  disc_otherside:
    title: "&aOtherside（彼岸）"
    artist: "Lena Raine"
    category: "disc"
    type: VANILLA
    source: "music_disc.otherside"
    duration-seconds: 195
    volume: 1.0
    pitch: 1.0
    icon: MUSIC_DISC_OTHERSIDE
    loop-by-default: true

  disc_relic:
    title: "&eRelic（遺跡）"
    artist: "Aaron Cherof"
    category: "disc"
    type: VANILLA
    source: "music_disc.relic"
    duration-seconds: 218
    volume: 1.0
    pitch: 1.0
    icon: MUSIC_DISC_RELIC
    loop-by-default: true

  disc_cat:
    title: "&bCat"
    artist: "C418"
    category: "chill"
    type: VANILLA
    source: "music_disc.cat"
    duration-seconds: 185
    volume: 1.0
    pitch: 1.0
    icon: MUSIC_DISC_CAT
    loop-by-default: true

  disc_stal:
    title: "&7Stal"
    artist: "C418"
    category: "chill"
    type: VANILLA
    source: "music_disc.stal"
    duration-seconds: 150
    volume: 1.0
    pitch: 1.0
    icon: MUSIC_DISC_STAL
    loop-by-default: true

  # .ogg + 智慧降級範例（預設停用／註解，放入音檔並更新 sounds.json 後解除註解）
  # custom_boss_theme:
  #   title: "&4&l深淵領主降臨"
  #   artist: "Server OST"
  #   category: "boss"
  #   type: OGG_PACK
  #   source: "sfutilitybridge:music.boss_theme"
  #   duration-seconds: 120
  #   fallback-id: "disc_pigstep"
  #   icon: NETHER_STAR
  #   loop-by-default: true

  # .nbs 範例（將檔案放到 plugins/SFUtilityBridge/music/town.nbs 後解除註解）
  # nbs_town:
  #   title: "&d微風小鎮 (NBS)"
  #   artist: "NBS"
  #   category: "chill"
  #   type: NBS
  #   source: "town.nbs"
  #   duration-seconds: 0
  #   fallback-id: "disc_cat"
  #   icon: NOTE_BLOCK
  #   loop-by-default: true
```

---

## 9. 指令、權限與雙端 UI 設計

### 9.1 指令（`/music`，別名 `/bgm`、`/jukebox`）

| 指令 | 權限 | 說明 |
| :--- | :--- | :--- |
| `/music` | `sfutilitybridge.music.use` | 開啟音樂播放器 GUI（基岩版自動分流 `BedrockMusicForms`） |
| `/music play <trackId>` | `sfutilitybridge.music.use` | 手動播放指定曲目（覆蓋至 `PERSONAL` 層） |
| `/music stop` | `sfutilitybridge.music.use` | 停止個人點歌並回歸 `CONTEXT` / `BROADCAST` 層 |
| `/music next` / `prev` | `sfutilitybridge.music.use` | 切換至下一首／上一首（依目前分類／收藏） |
| `/music mute` | `sfutilitybridge.music.use` | 切換個人總靜音 |
| `/music volume <0-100>` | `sfutilitybridge.music.use` | 調整個人音量百分比 |
| `/music context <on\|off>` | `sfutilitybridge.music.use` | 開關是否接收區域／情境 BGM |
| `/music repeat <off\|one\|list>` | `sfutilitybridge.music.use` | 切換個人循環模式 |
| `/music list` | `sfutilitybridge.music.use` | 列出目前可用曲目 ID |
| `/music broadcast <trackId\|stop>` | `sfutilitybridge.music.admin` | 全服廣播指定曲目或停止廣播 |
| `/music playfor <player> <trackId\|stop>` | `sfutilitybridge.music.admin` | 指定玩家播放／停止（支援活動演出） |
| `/music reload` | `sfutilitybridge.music.admin` | 重載 `gameplay/music.yml` 與 `.nbs` 快取（同步支援 `/sfbridge reload music`） |

### 9.2 Java GUI（`MusicMenu`，54 格）與 Bedrock 表單（`BedrockMusicForms`）

- **頂部狀態列（Slot 4）**：顯示目前實際播放曲目、來源層（`個人`／`區域`／`全服`）、是否處於降級播放狀態、音量與循環模式（**靜默無提示模式下，這是玩家唯一查看曲名的地方**）。
- **中央曲庫區（Slots 10–43）**：分頁瀏覽曲目，支援左鍵播放、Shift+左鍵加入／移除收藏；分類篩選按鈕（全部／收藏／唱片／輕鬆／戰鬥／NBS）。
- **底部控制列（Slots 45–53）**：
  - `45` 上一首、`46` 停止個人播放（回到區域音樂）、`47` 下一首
  - `48` 循環模式切換（OFF → ONE → LIST）
  - `49` 靜音／音量調整（左鍵 -10%、右鍵 +10%、Shift 點擊靜音）
  - `50` 區域 BGM 開關
  - `51` 全服廣播開關（一般玩家切換是否接收；管理員另可開廣播子選單）
  - `53` 返回主選單
- **Bedrock 表單（`BedrockMusicForms`）**：沿用既有 `BedrockFormSupport` 工具，提供「目前播放與控制」「瀏覽曲庫／收藏」「個人音量與偏好設定」「管理員廣播（僅 OP）」四個簡潔表單。

---

## 10. 資料持久化（`MusicRepository`）

完全沿用 `PortalRepository` 已驗證的架構：
- 提供 `MusicRepository.createMigrationV1()`（`moduleId = "music"`，version = `1`），由 `DatabaseManager` 統一執行建表。
- 透過 `ConnectionExecutor` 委派 `DatabaseManager#withConnection(...)`，支援 SQLite 與 MySQL 雙資料庫方言。
- 若資料庫未啟用或初始化失敗，自動降級為 YAML 備援（`plugins/SFUtilityBridge/content/music-prefs.yml`）。

### 資料表 Schema（v1）

```sql
CREATE TABLE IF NOT EXISTS {prefix}music_prefs (
    player_uuid       VARCHAR(36)  PRIMARY KEY,
    muted             INT          NOT NULL DEFAULT 0,
    volume_percent    INT          NOT NULL DEFAULT 100,
    context_enabled   INT          NOT NULL DEFAULT 1,
    broadcast_enabled INT          NOT NULL DEFAULT 1,
    repeat_mode       VARCHAR(16)  NOT NULL DEFAULT 'REPEAT_LIST',
    now_playing_mode  VARCHAR(16)  NOT NULL DEFAULT 'NONE',
    favorites_json    TEXT         NOT NULL
);
```

- 採「登入時非同步載入快取、變更時防抖非同步寫入、停用／登出時 flush」策略，絕不在主執行緒阻塞等待 SQL。

---

## 11. 分階段實作計畫與驗收清單

### Phase 1 — 音樂系統基底（✅ 已實作・2026-12-20）
- [x] `ConfigManager.MUSIC_PATH` + `src/main/resources/gameplay/music.yml`（頂層包裝 `music:`，預設 `enabled: true` + 5 首原版唱片範例）
- [x] `MusicModels`、`MusicConfig`、`MusicLibrary`（含 `fallbackId` 循環偵測）
- [x] `NbsSong`、`NbsParser`（v0–v5 + 檔案大小與長度安全防護）、`NbsPlaybackEngine`
- [x] `SoundTrackEngine`（`SoundCategory.RECORDS` + 時長循環／自動下一首）
- [x] `MusicContextProvider` + `WorldMusicProvider`（`DungeonMusicProvider` 因 `dungeon/` 已移除故略過）
- [x] `MusicPlaybackCoordinator`（三層優先級、智慧降級、1500ms 防抖、全服廣播）
- [x] `MusicRepository`（Migration v1 + SQLite／MySQL／MariaDB + YAML 備援 `content/music-prefs.yml`）
- [x] `MusicModule`（`BridgeModule` id `"music"`）+ `PluginLifecycleCoordinator` + `SFUtilityBridge` 接線
- [x] `MusicCommand` + `plugin.yml` 權限與別名註冊（`/music`、`/bgm`、`/jukebox`）
- [x] `MusicMenu` + `BedrockMusicForms` + `MainMenu`（探索分頁對稱 4+4：`28` 音樂、`30` 側邊欄、`32` Jade、`34` 靈魂） / `BedrockMainForms` 入口
- [x] `resourcepack/java/assets/sfutilitybridge/sounds.json` 與 `resourcepack/bedrock/sounds/sound_definitions.json` 範本
- [x] 單元測試（`MusicLibraryTest`、`MusicPlaybackCoordinatorTest`、`NbsParserTest`、`MusicRepositoryTest`）並通過 `.\gradlew.bat build --no-daemon`

### Phase 2 — 生態情境與領地整合（進行中）
- [x] `LandMusicProvider`（priority = `200`）+ `ClaimMetadataCodec` 擴充領地自訂 BGM 欄位（`music-track-id`）+ `LandDetailMenu` / `BedrockLandForms` 選曲 UI + `ClaimMusicMetadataTest`（已完成・2026-12-20）
- [ ] `EnvironmentMusicProvider`（priority = `100`）：晝夜、雷雨、釣魚狀態情境 BGM
- [ ] `/music check` 管理員診斷指令（驗證 `.nbs` 解析、檢查 `.ogg` Key 與 `fallbackId` 鏈）

### Phase 3 — 進階擴充（預留介面）
- [ ] Slimefun 便攜音樂盒／區域點唱機道具（掛載至 `SfuGuideCategoryRegistry`）
- [ ] 啟用 `MusicTrack.permission` 曲目解鎖機制（連動成就／任務／釣魚圖鑑）
- [ ] 個人自訂歌單（多份命名 Playlist）與 `BOSSBAR` 迷你播放列美化
