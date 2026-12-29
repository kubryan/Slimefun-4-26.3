# SFUtilityBridge 音樂歌單與統一播放佇列設計規格書

- **目標專案**：`SFUtilityBridge`（`kubryan/Slimefun-4-26.3`，Purpur 26.3 / Java 25，MIT License）
- **影響模組**：`com.kubryan.sfutilitybridge.music`、`com.kubryan.sfutilitybridge.bedrock`、`src/main/resources/gameplay/music.yml`
- **相容性原則**：零資料庫 Schema 變更、完全向後相容既有 `gameplay/music.yml` 與現有單元測試
- **已拍板設計決策**：
  - **1A（不覆蓋 `RepeatMode`）**：`RepeatMode.OFF` 顯示名稱改為「播完即停（單輪）」；歌單／收藏佇列在 `OFF` 下自動接續播完最後一首才停，不改寫玩家資料庫設定。
  - **2A（洗牌快照）**：隨機播放時於佇列建立不可變 `queueSnapshot`，保證一輪不重複且 `prevPersonal` 可精準回頭。
  - **3B（雙端 UI 與收藏連播）**：整合 Java `MusicMenu`（含 28 格分頁與去手勢化按鈕）、基岩版 `BedrockMusicForms`（精簡 3 層 `SimpleForm`）與「我的收藏（`favorites`）」佇列連播。

## 1. 目標與範圍

目前 `SFUtilityBridge` 音樂模組僅支援單一 `categoryFilter`，無法將同一首曲目收錄進多張主題歌單（例如周杰倫紅石音符盒歌單），且「我的收藏」點播單曲後會退回全曲庫循環，無法連播收藏；此外 `MusicMenu` 頂排僅顯示前 2 個分類且中央 28 格無分頁。

本規格分兩階段落地：

| 階段 | 範圍 | 驗收目標 |
| :--- | :--- | :--- |
| **Phase 1（後端核心＋指令＋測試）** | `MusicModels`、`MusicConfig`、`MusicLibrary`、`MusicPlaybackCoordinator`、`MusicCommand`、`MusicModule`、`gameplay/music.yml`、單元測試 | `/music playlist`、`/music fav` 與 `PlaybackQueue` 全數通過 QA 5 大邊界測試 |
| **Phase 2（雙端 UI＋分頁）** | `MusicMenu`、`BedrockMusicForms` | Java 54 格選單去手勢化＋分頁、基岩版 3 層 `SimpleForm` 歌單與收藏連播可用 |

## 2. 設定檔規格（`src/main/resources/gameplay/music.yml`）

在 `music:` 下新增與 `tracks:` 同層的 `playlists:` 區段（選填；缺省或為空時載入空 `Map`）：

```yaml
music:
  playlists:
    jaychou:
      title: "&e周杰倫精選（紅石音符盒）"
      description: "經典旋律連播"
      icon: JUKEBOX
      shuffle-default: false
      # permission: "sfutilitybridge.music.playlist.jaychou"
      tracks:
        - jay_qingtian
        - jay_daoxiang
        - jay_qinghuaci
        - jay_yequ
```

| 欄位 | 型別 | 預設值 | 說明 |
| :--- | :--- | :--- | :--- |
| `title` | `String` | 歌單 `id` | 顯示標題（支援 `&` 色碼） |
| `description` | `String` | `null` | 歌單簡介（選填） |
| `icon` | `Material` | `JUKEBOX` | Java 選單圖示材質（無效時退回 `JUKEBOX`） |
| `shuffle-default` | `boolean` | `false` | 預設是否以洗牌快照播放 |
| `permission` | `String` | `null` | 選填權限節點；未設定時所有具備 `sfutilitybridge.music.use` 者皆可用 |
| `tracks` | `List<String>` | `[]` | 曲目 ID 清單；載入時逐一 `trim().toLowerCase(Locale.ROOT)`、略過空白並去重（保留第一次出現，避免洗牌快照重複與回頭跳錯） |

## 3. 資料模型規格（`MusicModels.java`）

### 3.1 `RepeatMode` 顯示名稱微調（決策 1A）
- 將 `OFF("不循環")` 的顯示名稱更新為 `OFF("播完即停（單輪）")`，enum 常數名稱與 `parse(...)` 行為完全不變（不影響資料庫儲存值）。

### 3.2 新增 `PlaybackSourceType` 列舉
```java
public enum PlaybackSourceType {
    ALL,        // 全曲庫
    CATEGORY,   // 分類篩選
    PLAYLIST,   // 指定歌單
    FAVORITES   // 玩家個人收藏
}
```

### 3.3 新增 `MusicPlaylist` Record
```java
public record MusicPlaylist(
    String id,
    String title,
    @Nullable String description,
    Material icon,
    @Nullable String permission,
    boolean shuffleDefault,
    List<String> trackIds
) {
    public MusicPlaylist {
        Objects.requireNonNull(id, "id");
        title = (title == null || title.isBlank()) ? id : title;
        description = (description == null || description.isBlank()) ? null : description;
        icon = (icon == null) ? Material.JUKEBOX : icon;
        permission = (permission == null || permission.isBlank()) ? null : permission.trim();
        trackIds = (trackIds == null)
            ? List.of()
            : trackIds.stream()
                .filter(Objects::nonNull)
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public String normalizedId() {
        return id.trim().toLowerCase(Locale.ROOT);
    }
}
```

### 3.4 新增 `PlaybackQueue` Record（收斂原本散落的 `PersonalState` 欄位）
```java
public record PlaybackQueue(
    PlaybackSourceType sourceType,
    @Nullable String sourceId,     // CATEGORY 名稱或 PLAYLIST id；ALL / FAVORITES 為 null
    List<String> trackIds,         // PLAYLIST / FAVORITES 為不可變快照；ALL / CATEGORY 可為 List.of()
    int currentIndex,              // 佇列模式有效索引（0 <= currentIndex < trackIds.size()）
    boolean shuffled
) {
    public boolean hasSnapshot() {
        return (sourceType == PlaybackSourceType.PLAYLIST || sourceType == PlaybackSourceType.FAVORITES)
            && !trackIds.isEmpty();
    }
}
```

## 4. 設定載入與曲庫管理（`MusicConfig.java` & `MusicLibrary.java`）

### 4.1 `MusicConfig.java`
- 新增欄位與 getter：`Map<String, MusicModels.MusicPlaylist> playlists`（以 `LinkedHashMap` 保留 YAML 定義順序）。
- 解析 `music.playlists` 區段：若區段不存在則回傳空 Map；`icon` 解析失敗時退回 `Material.JUKEBOX` 並輸出 warning。

### 4.2 `MusicLibrary.java`
- 新增欄位：`private final Map<String, MusicModels.MusicPlaylist> playlists = new LinkedHashMap<>();`
- **重載方法（維持向後相容）**：
  - 保留舊簽章 `public void reload(Map<String, MusicModels.MusicTrack> newTracks)`，內部呼叫 `reload(newTracks, Map.of())`。
  - 新增 `public void reload(Map<String, MusicModels.MusicTrack> newTracks, Map<String, MusicModels.MusicPlaylist> newPlaylists)`。
- **查詢 API**：
  - `public @Nullable MusicModels.MusicPlaylist getPlaylist(@Nullable String playlistId)`（正規化小寫查詢）
  - `public Collection<MusicModels.MusicPlaylist> allPlaylists()`（回傳不可變視圖）
  - `public Set<String> playlistIds()`（回傳不可變鍵集）
  - `public List<MusicModels.MusicTrack> tracksInPlaylist(@Nullable String playlistId)`：依 `playlist.trackIds()` 順序對應 `tracks.get(id)`，自動過濾不存在的 ID。
- **啟動／重載驗證**：
  - 新增 `public List<String> validatePlaylists()`：
    1. 檢查每個歌單的 `trackIds` 是否皆存在於 `tracks`，不存在則加入警告訊息。
    2. 檢查過濾後的有效曲目數是否為 `0`，為空則加入警告訊息。
  - 在 `MusicModule` 啟動與 `reload` 時呼叫 `validatePlaylists()` 並以 `logger.warning(...)` 輸出（比照既有 `validateFallbacks()`）。

## 5. 播放協調器與佇列狀態機（`MusicPlaybackCoordinator.java`）

### 5.1 `PersonalState` 重構與請求版本號（防競態）
將原本 `private record PersonalState(String trackId, @Nullable String categoryFilter)` 重構為：

```java
private record PersonalState(
    String trackId,
    MusicModels.PlaybackQueue queue,
    long requestSeq
) {}
```

- 維護 `private final AtomicLong requestSeqCounter = new AtomicLong(0);`，每次個人點歌／切歌遞增 `requestSeq`。
- **非同步 NBS 競態防護**：在 `NbsPlaybackEngine` 非同步讀檔完成回呼準備啟動播放前，檢查該玩家的當前 `activeResolved` 或最新 `requestSeq` 是否仍與發起時一致；若玩家已切到下一首，直接丟棄過期回呼，絕不覆蓋正在播放的新曲。

### 5.2 新增高階播放方法
- `public boolean playPlaylist(Player player, String playlistId, @Nullable String startTrackId, @Nullable Boolean shuffleOverride)`：
  1. 取得 `MusicPlaylist`，若不存在或玩家無 `playlist.permission()` 回傳 `false`。
  2. 透過 `library.tracksInPlaylist(playlistId)` 過濾出玩家具備 `track.permission()` 的曲目 ID 清單；若為空則提示玩家並回傳 `false`（保留原本播放狀態）。
  3. 決定 `shuffled = (shuffleOverride != null) ? shuffleOverride : playlist.shuffleDefault()`。
  4. 建立 `queueSnapshot`：
     - 若 `shuffled == true`：複製清單執行 `Collections.shuffle(copy)`；若有指定 `startTrackId` 且在清單內，將其與 index `0` 交換，使 `startIndex = 0`。
     - 若 `shuffled == false`：保留原順序；若有指定 `startTrackId` 則將 `startIndex` 定位於該曲（否則 `0`）。
  5. 以 `PlaybackQueue(PLAYLIST, playlist.normalizedId(), List.copyOf(copy), startIndex, shuffled)` 開播，沿用既有解除靜音邏輯。
- `public boolean playFavorites(Player player, @Nullable String startTrackId, boolean shuffle)`：
  1. 讀取 `repository.getSettings(uuid).favorites()`（`LinkedHashSet` 保留順序），過濾存在於 `library` 且具備權限的曲目 ID。
  2. 若為空則提示玩家並回傳 `false`。
  3. 依上述相同規則建立 `queueSnapshot` 與 `startIndex`，以 `PlaybackQueue(FAVORITES, null, List.copyOf(copy), startIndex, shuffle)` 開播。
- 既有 `playPersonal(Player, String trackId, @Nullable String categoryFilter)`：
  - 內部封裝為 `PlaybackQueue(categoryFilter == null ? ALL : CATEGORY, categoryFilter, List.of(), 0, false)`，維持所有呼叫端相容。

### 5.3 播完切換（`handleTrackFinished`）與切歌規則（決策 1A + QA 護欄）

| 玩家 `RepeatMode` | `PLAYLIST` / `FAVORITES`（有快照） | `ALL` / `CATEGORY`（無快照） |
| :--- | :--- | :--- |
| **`REPEAT_ONE`** | 重播當前曲目（`currentIndex` 不變） | 重播當前曲目 |
| **`REPEAT_LIST`** | 往下一首有效曲目推進並取模循環 `(idx + 1) % size` | 呼叫 `library.nextTrack(...)` |
| **`OFF`（播完即停）** | **不修改 `RepeatMode`**；若 `currentIndex + 1 < size` 則推進下一首有效曲目，抵達結尾後移除 `personalTracks` 退回下層 | 移除 `personalTracks` 退回下層 |

### 5.4 防無窮迴圈護欄（`advanceQueue` 共用核心）
`nextPersonal(Player)`、`prevPersonal(Player)` 與 `handleTrackFinished(...)` 在佇列模式下共用同一段迭代查找邏輯：
- 給定步進方向 `step`（`+1` 或 `-1`）與是否允許繞回 `wrap`（`REPEAT_LIST` 為 `true`；`OFF` 播完推進為 `false`；手動 `prevPersonal` 在 `index == 0` 且 `OFF` 時停在 `0` 重播）。
- 迴圈上限嚴格設為 `int maxAttempts = queue.trackIds().size()`（**禁止遞迴呼叫**）：
  1. 計算候選索引 `candidateIdx`（若 `wrap == false` 且越界，直接停止個人播放並返回）。
  2. 取出 `candidateId = queue.trackIds().get(candidateIdx)`，驗證 `library.get(candidateId)` 非空、玩家有權限，且 `resolvePlayable(candidateId, canPlay)` 能解析出可播放曲目。
  3. 找到第一首有效曲目即更新 `PersonalState` 並播放；若嘗試滿 `maxAttempts` 次仍無任何可播曲目，立刻 `stopPersonal(player)` 並發送提示訊息，避免主執行緒卡死。
- **熱重載處理（`reload(MusicConfig nextConfig)`）**：
  - 對所有線上玩家的 `personalTracks` 檢查：若為 `PLAYLIST` 且該歌單已不存在，或目前曲目在 `library` 中已失效，於下次切歌時由 `advanceQueue` 安全跳過或平滑停止。

### 5.5 狀態摘要方法
新增 `public String describePersonalSource(UUID playerUuid)`：
- `PLAYLIST`：`"歌單：" + stripColor(playlist.title()) + (shuffled ? "（隨機）" : "") + "（" + (idx + 1) + "/" + size + "）"`
- `FAVORITES`：`"我的收藏" + (shuffled ? "（隨機）" : "") + "（" + (idx + 1) + "/" + size + "）"`
- `CATEGORY`：`"分類：" + sourceId`
- `ALL`：`"全曲庫"`

## 6. 指令與 Tab 補全規格（`MusicCommand.java`）

| 指令 | 說明 | 權限 |
| :--- | :--- | :--- |
| `/music playlist` 或 `/music playlist list`（別名 `pl`） | 列出玩家有權限的所有歌單（ID、標題、有效曲數） | `sfutilitybridge.music.use` |
| `/music playlist <playlistId> [shuffle]` | 播放指定歌單；加 `shuffle` 時強制啟用洗牌快照 | `sfutilitybridge.music.use`（＋歌單自訂權限） |
| `/music playlist info <playlistId>` | 列出該歌單內所有有效曲目與編號 | `sfutilitybridge.music.use`（＋歌單自訂權限） |
| `/music favorites [shuffle]`（別名 `fav`） | 連播「我的收藏」；加 `shuffle` 時隨機洗牌連播 | `sfutilitybridge.music.use` |
| `/music check` | 於診斷輸出新增「個人播放來源：`describePersonalSource(uuid)`」 | `sfutilitybridge.music.use` |

**`onTabComplete` 規則**：
- `args.length == 1`：加入 `"playlist"`、`"fav"`。
- `args.length == 2`：
  - `args[0]` 為 `playlist` / `pl`：補全 `list`、`info` 以及玩家具備權限的 `library.playlistIds()`。
  - `args[0]` 為 `favorites` / `fav`：補全 `shuffle`。
- `args.length == 3`：
  - `args[0]` 為 `playlist` / `pl` 且 `args[1]` 為 `info`：補全玩家有權限的 `playlistIds()`。
  - `args[0]` 為 `playlist` / `pl` 且 `args[1]` 為有效歌單 ID：補全 `shuffle`。

## 7. Java 選單規格（`MusicMenu.java`，54 格箱子）

全面採用**去手勢化原則**（取消同格綁定三種點擊手勢）並補上 **28 格分頁**。

### 7.1 選單狀態欄位
- `private ViewMode viewMode = ViewMode.ALL;`（`ALL`、`FAVORITES`、`CATEGORY`、`PLAYLIST_INDEX`、`PLAYLIST_DETAIL`）
- `private @Nullable String selectedCategory = null;`
- `private @Nullable String selectedPlaylistId = null;`
- `private int page = 0;`（每次切換 `viewMode`、`selectedCategory` 或 `selectedPlaylistId` 時**強制歸零 `page = 0`**）

### 7.2 頂排槽位（`0–8`）配置

| 槽位 | 材質 | 顯示與行為（單一明確點擊） |
| :--- | :--- | :--- |
| `0` | 邊框玻璃板 | 裝飾 |
| `1` | `NETHER_STAR` | **全部曲目**：切換至 `ViewMode.ALL`、`page = 0` |
| `2` | `GOLD_INGOT` | **我的收藏**：切換至 `ViewMode.FAVORITES`、`page = 0`（Lore 顯示收藏數） |
| `3` | `BOOKSHELF` | **精選歌單**：切換至 `ViewMode.PLAYLIST_INDEX`、`page = 0`（Lore 顯示可用歌單數） |
| `4` | `JUKEBOX` | **目前播放狀態**（純展示）：新增一行顯示 `describePersonalSource(uuid)` 與頁碼 |
| `5` | `LIME_DYE`（情境亮起） | **▶ 順序連播目前清單**：僅在 `FAVORITES` 或 `PLAYLIST_DETAIL` 且清單非空時顯示；點擊呼叫 `playFavorites(..., null, false)` 或 `playPlaylist(..., null, false)` |
| `6` | `MUSIC_DISC_STRAD` | **分類切換**：點擊循環切換下一個 `category`（並進入 `ViewMode.CATEGORY`、`page = 0`），突破原本 2 分類上限 |
| `7` | `FEATHER`（情境亮起） | **隨機連播目前清單**：僅在 `FAVORITES` 或 `PLAYLIST_DETAIL` 且清單非空時顯示；點擊呼叫隨機版 `playFavorites(..., null, true)` 或 `playPlaylist(..., null, true)` |
| `8` | 邊框玻璃板 | 裝飾 |

### 7.3 中央 28 格（`TRACK_SLOTS`）與分頁控制
- 每頁顯示 28 筆（`start = page * 28`、`end = Math.min(start + 28, items.size())`）。
- **`PLAYLIST_INDEX` 視圖**：每格顯示一張有權限的歌單（`playlist.icon()`、標題、簡介、有效曲數）；**左鍵點擊**一律進入 `PLAYLIST_DETAIL` 預覽該歌單（`selectedPlaylistId = p.normalizedId()`、`page = 0`）。
- **`PLAYLIST_DETAIL` 視圖**：顯示歌單內所有有效曲目；**左鍵**呼叫 `playPlaylist(viewer, selectedPlaylistId, t.id(), false)` 從該曲連播整張歌單，**右鍵**切換個人收藏（Java 快捷鍵）；基岩版與手機觸控另設單擊「收藏模式」切換鈕，開啟後左鍵改為切換收藏，不得只靠右鍵。
- **`FAVORITES` 視圖**：顯示收藏曲目；**左鍵**呼叫 `playFavorites(viewer, t.id(), false)` 從該曲連播收藏，**右鍵**移除收藏（Java 快捷鍵）；基岩版同上以單擊「收藏模式」切換。
- **分頁按鈕配置**（僅當 `totalPages > 1` 時顯示，不干擾原本底部 `45–51` 與 `53` 控制列）：
  - 定案使用左右側邊框槽位 **`27`**（`◀ 上一頁`，`page > 0` 時顯示）與 **`35`**（`下一頁 ▶`，`page + 1 < totalPages` 時顯示），維持底部 `45–53` 播放控制列完全對稱不變動。

## 8. 基岩版表單規格（`BedrockMusicForms.java`，全 `SimpleForm`）

維持純 `SimpleForm`，並將歌單點播壓縮在 **3 層內**（砍掉多餘的中間確認層）：

1. **`openMusicForm(Player)`（第 1 層：主選單）**：
   - 內文新增 `coordinator.describePersonalSource(uuid)`。
   - 按鈕順序：`0` 瀏覽曲庫／點歌 → **`1` 精選歌單（<數量>）** → `2` 我的收藏（<數量>）→ `3` 上一首 → `4` 下一首 → `5` 停止個人播放 → `6` 音量與偏好設定 → `7`（Admin）管理員全服廣播。
2. **`openPlaylistListForm(Player, MusicModule)`（第 2 層：歌單清單）**：
   - 列出所有有權限的歌單（去除色碼標題＋曲數）＋ 底部 `"返回"`。
   - 點任一歌單直接開啟 `openPlaylistTracksForm(...)`。
3. **`openPlaylistTracksForm(Player, MusicModule, MusicPlaylist)`（第 3 層：歌單曲目與操作合一）**：
   - 內文顯示歌單簡介與曲數。
   - 最上方固定兩顆操作鈕：`0` `"§a▶ 順序播放此歌單"`、`1` `"§d隨機洗牌播放"`。
   - 下方接續該歌單所有有效曲目（點任一首直接呼叫 `playPlaylist(player, playlist.id(), track.id(), false)` 並返回主選單），最後為 `"返回歌單清單"`。
4. **`openTrackList(Player, MusicModule, boolean favoritesOnly)` 升級**：
   - 當 `favoritesOnly == true` 且收藏非空時，最上方插入 `0` `"§a▶ 順序連播我的收藏"` 與 `1` `"§d隨機連播我的收藏"`。
   - 從收藏清單點進 `openTrackActionForm` 按「立即播放此曲」時，改呼叫 `playFavorites(player, track.id(), false)`。

## 9. QA 必測邊界條件與單元測試清單

於 `src/test/java/com/kubryan/sfutilitybridge/music/` 補齊以下測試案例，須全部通過才視為完成：

| 測試類別 | 測試案例 | 預期結果 |
| :--- | :--- | :--- |
| `MusicLibraryTest` | 載入含無效 `trackId` 的歌單與空歌單 | `tracksInPlaylist` 自動過濾無效 ID；`validatePlaylists()` 回傳對應警告；舊單參數 `reload(tracks)` 維持相容 |
| `MusicPlaybackCoordinatorTest` | **1A**：`RepeatMode.OFF` 播放 2 首曲目的歌單 | 第 1 首播完自動接第 2 首；第 2 首播完停止個人層退回下層；`settings.repeatMode()` 維持 `OFF` |
| `MusicPlaybackCoordinatorTest` | **1A + `REPEAT_LIST`** 播放歌單 | 最後一首播完自動繞回 index `0` 循環播放 |
| `MusicPlaybackCoordinatorTest` | **2A**：`shuffle = true` 連播與回頭 | 一輪內涵蓋所有曲目且不重複；`nextPersonal` 後呼叫 `prevPersonal` 精準回到前一首 |
| `MusicPlaybackCoordinatorTest` | **QA 護欄 1（防無窮迴圈）**：歌單所有曲目皆不可播（缺檔／無權限） | 迴圈達 `size` 上限即停止並呼叫 `stopPersonal`，不拋出 `StackOverflowError` 或卡死 |
| `MusicPlaybackCoordinatorTest` | **QA 護欄 2（競態防呆）**：快速連續切換曲目 | 過期 `requestSeq` 的非同步回呼被丟棄，最終播放狀態為最後一次請求 |
| `MusicPlaybackCoordinatorTest` | **QA 護欄 3（單曲／空歌單）**：1 首歌單與 0 首歌單 | 單曲歌單 `next`/`prev`/`shuffle` 正常不除零；空歌單回傳 `false` 且保留原播放狀態 |
| `MusicPlaybackCoordinatorTest` | **QA 護欄 4（收藏與熱重載）**：播 `FAVORITES` 中途取消當前曲收藏／`/music reload` 刪除歌單 | 播完平滑跳下一首或安全降級停止，不丟 `NullPointerException` 或 `IndexOutOfBoundsException` |
| `MusicMenu` 分頁邏輯測試 | **QA 護欄 5（28 格分頁）**：28 首、29 首、切分類歸零 | 28 首為 1 頁、29 首為 2 頁；於第 2 頁切換分類／歌單時 `page` 強制歸零 |

## 10. AGY 實作順序建議

1. **Phase 1-A（資料與設定）**：更新 `MusicModels.java` → `MusicConfig.java` → `MusicLibrary.java` → `gameplay/music.yml`，先跑通 `MusicLibraryTest`。
2. **Phase 1-B（佇列與指令）**：重構 `MusicPlaybackCoordinator.java`（含 `requestSeq` 與 `advanceQueue` 上界護欄）→ 更新 `MusicModule.java`（啟動與重載呼叫 `validatePlaylists()`）→ 更新 `MusicCommand.java`，補齊 `MusicPlaybackCoordinatorTest` 並跑完整 `mvn test` / `gradle test`。
3. **Phase 2（雙端 UI）**：更新 `MusicMenu.java`（頂排去手勢化＋側邊分頁）與 `BedrockMusicForms.java`（3 層 `SimpleForm`＋收藏連播），最後於本地 Purpur 26.3 伺服器實測 Java 與基岩版端到端流程。

## 11. 版權與 repo 邊界（2026-12-29 同伴定案）

- 歌單功能與設計文件可進公開 repo；**任何受版權保護的曲檔（NBS 等）不得 commit 或 push 到 GitHub**，只放伺服器本機 `plugins/SFUtilityBridge/` 資料目錄。
- repo 內 `music.yml` 範例只用原創或公版曲目；範例歌單名稱避免直接以受版權藝人作品作散布用途。
- `.gitignore` 須涵蓋曲檔目錄與 `*.nbs`，agy 實作與 commit 前須檢查 staged 檔案不含曲檔。
- 本專案 MIT 授權只涵蓋程式碼，不涵蓋、也不授權任何第三方音樂作品；改專案授權不能取得他人作品的權利。
