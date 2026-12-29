# SFUtilityBridge 音樂歌單、統一播放佇列與復古木質視覺改版設計規格書

- **目標專案**：`SFUtilityBridge`（`kubryan/Slimefun-4-26.3`，Purpur 26.3 / Java 25，MIT License）
- **影響模組**：`com.kubryan.sfutilitybridge.music`、`com.kubryan.sfutilitybridge.bedrock`、`src/main/resources/gameplay/music.yml`、`resourcepack/java/`、`resourcepack/bedrock/`
- **相容性原則**：零資料庫 Schema 變更、完全向後相容既有 `gameplay/music.yml` 與現有單元測試；純視覺資源包**不包含 `.ogg` 音檔**（新增體積控制在 150 KB 以內）
- **已拍板設計決策**：
  - **1A（不覆蓋 `RepeatMode`）**：`RepeatMode.OFF` 顯示名稱改為「播完即停（單輪）」；歌單／收藏佇列在 `OFF` 下自動接續播完最後一首才停，不改寫玩家資料庫設定。
  - **2A（洗牌快照）**：隨機播放時於佇列建立不可變 `queueSnapshot`，保證一輪不重複且 `prevPersonal` 可精準回頭。
  - **3B（雙端 UI 與收藏連播）**：整合 Java `MusicMenu`（含 28 格分頁與去手勢化按鈕）、基岩版 `BedrockMusicForms`（精簡 3 層 `SimpleForm`）與「我的收藏（`favorites`）」佇列連播。
  - **Phase 3 視覺改版（純視覺、復古木質風）**：以溫潤胡桃木／橡木木紋、仿古黃銅飾條、米白羊皮紙標籤與黑膠唱片意象打造復古木質留聲機 UI（**嚴禁任何工業風元素**，不使用鍛鐵、鉚釘、鋼板或機械儀表），並依 `javaPackLoaded` 自動降級防亂碼。

## 1. 目標與分階段範圍

本規格將音樂系統升級為支援主題歌單、收藏連播、分頁瀏覽與復古木質客製介面的完整體驗，分為三個階段交付：

| 階段 | 範圍 | 驗收目標 |
| :--- | :--- | :--- |
| **Phase 1（後端核心＋指令＋測試）** | `MusicModels`、`MusicConfig`、`MusicLibrary`、`MusicPlaybackCoordinator`、`MusicCommand`、`MusicModule`、`gameplay/music.yml`、單元測試 | `/music playlist`、`/music fav` 與 `PlaybackQueue` 全數通過 QA 邊界測試 |
| **Phase 2（雙端 UI＋分頁）** | `MusicMenu`、`BedrockMusicForms` | Java 54 格選單去手勢化＋28 格分頁、基岩版 3 層 `SimpleForm` 歌單與收藏連播可用 |
| **Phase 3（復古木質純視覺資源包）** | `resourcepack/java/`、`resourcepack/bedrock/`、`MusicMenu`（Bitmap Font＋`item_model` 自動降級）、`BedrockMusicForms`（`FormImage`） | 載入資源包呈現復古木質播放器 UI 與 16×16 專屬圖示；未載入時自動無縫退回原版介面零亂碼 |

## 2. 設定檔規格（`src/main/resources/gameplay/music.yml`）

在 `music:` 下新增與 `tracks:` 同層的 `playlists:` 區段（選填；缺省或為空時載入空 `Map`），同時於 `tracks.<id>` 與 `playlists.<id>` 支援選填的 `icon-model`（供 Phase 3 套用 `item_model`）：

```yaml
music:
  playlists:
    jaychou:
      title: "&e周杰倫精選（紅石音符盒）"
      description: "經典旋律連播"
      icon: JUKEBOX
      # Phase 3 選填：未設定或未載入材質包時自動退回上方原版 icon
      icon-model: "sfutilitybridge:music/cover_jaychou"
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
| `icon` | `Material` | `JUKEBOX` | 原版降級圖示材質（無效時退回 `JUKEBOX`） |
| `icon-model` | `String` | `null` | 選填，Java 26.3 `NamespacedKey`（例：`sfutilitybridge:music/cover_jaychou`），同步推導基岩版 `textures/` 路徑 |
| `shuffle-default` | `boolean` | `false` | 預設是否以洗牌快照播放 |
| `permission` | `String` | `null` | 選填權限節點；未設定時所有具備 `sfutilitybridge.music.use` 者皆可用 |
| `tracks` | `List<String>` | `[]` | 曲目 ID 清單；載入時逐一 `trim().toLowerCase(Locale.ROOT)`、略過空白並去重（保留第一次出現，避免洗牌快照重複與回頭跳錯） |

## 3. 資料模型規格（`MusicModels.java`）

### 3.1 `RepeatMode` 顯示名稱微調（決策 1A）
- 將 `OFF("不循環")` 的顯示名稱更新為 `OFF("播完即停（單輪）")`，enum 常數名稱與 `parse(...)` 行為完全不變（不影響資料庫儲存值）。

### 3.2 `MusicTrack` 擴充（向後相容）
- 為 `MusicTrack` 新增選填欄位 `@Nullable String iconModel`（並保留原有參數順序的建構子 overload 或靜態工廠，避免破壞既有測試）。

### 3.3 新增 `PlaybackSourceType` 列舉
```java
public enum PlaybackSourceType {
    ALL,        // 全曲庫
    CATEGORY,   // 分類篩選
    PLAYLIST,   // 指定歌單
    FAVORITES   // 玩家個人收藏
}
```

### 3.4 新增 `MusicPlaylist` Record
```java
public record MusicPlaylist(
    String id,
    String title,
    @Nullable String description,
    Material icon,
    @Nullable String iconModel,
    @Nullable String permission,
    boolean shuffleDefault,
    List<String> trackIds
) {
    public MusicPlaylist {
        Objects.requireNonNull(id, "id");
        title = (title == null || title.isBlank()) ? id : title;
        description = (description == null || description.isBlank()) ? null : description;
        icon = (icon == null) ? Material.JUKEBOX : icon;
        iconModel = (iconModel == null || iconModel.isBlank()) ? null : iconModel.trim().toLowerCase(Locale.ROOT);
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

### 3.5 新增 `PlaybackQueue` Record（收斂原本散落的 `PersonalState` 欄位）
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
- 解析 `music.playlists` 區段：若區段不存在則回傳空 Map；`icon` 解析失敗時退回 `Material.JUKEBOX` 並輸出 warning；解析 `tracks.<id>.icon-model` 與 `playlists.<id>.icon-model`。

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
  - 新增 `public List<String> validatePlaylists()`：檢查每個歌單的 `trackIds` 是否皆存在於 `tracks`，以及過濾後的有效曲目數是否為 `0`，於 `MusicModule` 啟動與 `reload` 時輸出 warning（比照 `validateFallbacks()`）。

## 5. 播放協調器與佇列狀態機（`MusicPlaybackCoordinator.java`）

### 5.1 `PersonalState` 重構與請求版本號（防競態）
```java
private record PersonalState(
    String trackId,
    MusicModels.PlaybackQueue queue,
    long requestSeq
) {}
```

- 維護 `private final AtomicLong requestSeqCounter = new AtomicLong(0);`，每次個人點歌／切歌遞增 `requestSeq`。
- **非同步 NBS 競態防護**：在 `NbsPlaybackEngine` 非同步讀檔完成回呼準備啟動播放前，比對該玩家的當前 `activeResolved` 或最新 `requestSeq`；若玩家已切到下一首，直接丟棄過期回呼，絕不覆蓋正在播放的新曲。

### 5.2 新增高階播放方法
- `public boolean playPlaylist(Player player, String playlistId, @Nullable String startTrackId, @Nullable Boolean shuffleOverride)`：
  1. 驗證歌單存在與 `playlist.permission()`。
  2. 透過 `library.tracksInPlaylist(playlistId)` 過濾出玩家具備 `track.permission()` 的曲目 ID 清單；若為空則提示玩家並回傳 `false`（保留原本播放狀態）。
  3. 決定 `shuffled = (shuffleOverride != null) ? shuffleOverride : playlist.shuffleDefault()`。
  4. 建立 `queueSnapshot`：
     - `shuffled == true`：複製清單執行 `Collections.shuffle(copy)`；若有指定 `startTrackId` 且在清單內，將其與 index `0` 交換，使 `startIndex = 0`。
     - `shuffled == false`：保留原順序；若有指定 `startTrackId` 則將 `startIndex` 定位於該曲（否則 `0`）。
  5. 以 `PlaybackQueue(PLAYLIST, playlist.normalizedId(), List.copyOf(copy), startIndex, shuffled)` 開播，沿用既有解除靜音邏輯。
- `public boolean playFavorites(Player player, @Nullable String startTrackId, boolean shuffle)`：
  1. 讀取 `repository.getSettings(uuid).favorites()`（`LinkedHashSet` 保留順序），過濾存在於 `library` 且具備權限的曲目 ID。
  2. 若為空則提示玩家並回傳 `false`。
  3. 依相同規則建立 `queueSnapshot` 與 `startIndex`，以 `PlaybackQueue(FAVORITES, null, List.copyOf(copy), startIndex, shuffle)` 開播。
- 既有 `playPersonal(Player, String trackId, @Nullable String categoryFilter)`：內部封裝為 `PlaybackQueue(categoryFilter == null ? ALL : CATEGORY, categoryFilter, List.of(), 0, false)`，維持相容。

### 5.3 播完切換（`handleTrackFinished`）與切歌規則（決策 1A + QA 護欄）

| 玩家 `RepeatMode` | `PLAYLIST` / `FAVORITES`（有快照） | `ALL` / `CATEGORY`（無快照） |
| :--- | :--- | :--- |
| **`REPEAT_ONE`** | 重播當前曲目（`currentIndex` 不變） | 重播當前曲目 |
| **`REPEAT_LIST`** | 往下一首有效曲目推進並取模循環 `(idx + 1) % size` | 呼叫 `library.nextTrack(...)` |
| **`OFF`（播完即停）** | **不修改 `RepeatMode`**；若 `currentIndex + 1 < size` 則推進下一首有效曲目，抵達結尾後移除 `personalTracks` 退回下層 | 移除 `personalTracks` 退回下層 |

### 5.4 防無窮迴圈護欄（`advanceQueue` 共用核心）
`nextPersonal(Player)`、`prevPersonal(Player)` 與 `handleTrackFinished(...)` 在佇列模式下共用同一段迭代查找邏輯，迴圈上限嚴格設為 `int maxAttempts = queue.trackIds().size()`（**禁止遞迴**）：
1. 依方向 `step`（`+1`／`-1`）與是否繞回 `wrap` 計算 `candidateIdx`（`wrap == false` 且越界時停止個人播放；手動 `prevPersonal` 在 `index == 0` 且 `OFF` 時停在 `0` 重播）。
2. 驗證 `library.get(candidateId)` 非空、玩家有權限且 `resolvePlayable(candidateId, canPlay)` 可解析出有效曲目。
3. 嘗試滿 `maxAttempts` 次仍無可播曲目時，立即呼叫 `stopPersonal(player)` 並發送提示，避免主執行緒卡死。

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

**`onTabComplete`**：`args.length == 1` 加入 `playlist`、`fav`；`args.length == 2` 依子指令補全 `list`/`info`/有權限的 `playlistIds()` 或 `shuffle`；`args.length == 3` 針對 `playlist info` 補全歌單 ID，針對 `playlist <id>` 補全 `shuffle`。

## 7. Java 選單規格（`MusicMenu.java`，54 格箱子）

採**去手勢化原則**（取消同格綁定三種手勢）並補上 **28 格分頁**。

- **視圖狀態**：`enum ViewMode { ALL, FAVORITES, CATEGORY, PLAYLIST_INDEX, PLAYLIST_DETAIL }`，搭配 `selectedCategory`、`selectedPlaylistId`、`int page = 0`（任何視圖／分類／歌單切換皆強制 `page = 0`）。
- **頂排槽位（`0–8`）**：
  - `1`：全部曲目（`ViewMode.ALL`）
  - `2`：我的收藏（`ViewMode.FAVORITES`）
  - `3`：精選歌單（`ViewMode.PLAYLIST_INDEX`）
  - `4`：目前播放狀態（純展示，新增 `describePersonalSource(uuid)` 與頁碼）
  - `5`：**▶ 順序連播目前清單**（僅於 `FAVORITES` 或 `PLAYLIST_DETAIL` 且非空時顯示）
  - `6`：**分類輪切按鈕**（點擊依序循環下一個 `category`，解除原 2 分類上限）
  - `7`：**隨機連播目前清單**（僅於 `FAVORITES` 或 `PLAYLIST_DETAIL` 且非空時顯示）
- **中央 28 格（`TRACK_SLOTS`）**：
  - `PLAYLIST_INDEX`：點任一歌單一律進入 `PLAYLIST_DETAIL`（`page = 0`）。
  - `PLAYLIST_DETAIL`：左鍵從該曲連播歌單（`playPlaylist(..., t.id(), false)`），右鍵收藏單曲（Java 快捷鍵）；基岩版與手機觸控另設單擊「收藏模式」切換鈕，開啟後左鍵改為切換收藏，不得只靠右鍵。
  - `FAVORITES`：左鍵從該曲連播收藏（`playFavorites(..., t.id(), false)`），右鍵移除收藏（Java 快捷鍵）；基岩版同上以單擊「收藏模式」切換。
- **側邊分頁按鈕**（僅於 `totalPages > 1` 時顯示，不影響底部 `45–53` 播放控制列）：
  - 槽位 `27`：`◀ 上一頁`（`page > 0` 時顯示）
  - 槽位 `35`：`下一頁 ▶`（`page + 1 < totalPages` 時顯示）

## 8. 基岩版表單規格（`BedrockMusicForms.java`，全 `SimpleForm`）

維持純 `SimpleForm` 並將歌單點播壓縮在 **3 層內**：

1. **`openMusicForm(Player)`（第 1 層）**：內文顯示 `describePersonalSource(uuid)`；按鈕 `0` 瀏覽曲庫 → `1` 精選歌單（<數量>）→ `2` 我的收藏（<數量>）→ `3–5` 上一首／下一首／停止 → `6` 音量與偏好 → `7`（Admin）全服廣播。
2. **`openPlaylistListForm(Player, MusicModule)`（第 2 層）**：列出有權限的歌單（標題＋曲數）與 `"返回"`，點擊直接開第 3 層。
3. **`openPlaylistTracksForm(Player, MusicModule, MusicPlaylist)`（第 3 層）**：最上方固定 `0` `"§a▶ 順序播放此歌單"` 與 `1` `"§d隨機洗牌播放"`，下方接續有效曲目（點擊直接呼叫 `playPlaylist(player, playlist.id(), track.id(), false)`）與 `"返回歌單清單"`。
4. **`openTrackList(..., favoritesOnly = true)` 升級**：收藏非空時於最上方插入「順序連播我的收藏」與「隨機連播我的收藏」；收藏內單曲播放改呼叫 `playFavorites(player, track.id(), false)`。

## 9. Phase 3：復古木質純視覺資源包設計（不含 `.ogg`）

### 9.1 美術風格定位（嚴格排除工業風）
- **核心視覺**：**復古木質留聲機／黑膠唱片櫃（Vintage Wooden Gramophone）**。
- **色彩與材質規範**：
  - **主底板**：溫潤深胡桃木與橡木橫紋（`#4A2E1B`、`#6B4226`、`#8C5A35`），邊框採榫接木框與柔和陰影。
  - **點綴與高亮**：仿古霧面黃銅細邊框（`#C9A24B`、`#E3C578`）、米白羊皮紙內文底色（`#EFE3C8`）、黑膠唱片深炭黑（`#1E1C1A`）與暖琥珀色播放中微光（`#F2A649`）。
  - **禁用元素**：嚴禁鋼板、鍛鐵、鉚釘、齒輪、LED 工業燈條或冷灰金屬控制台。

### 9.2 資源包目錄結構（輕量化，總體積 < 150 KB）

Java 版（`resourcepack/java/assets/sfutilitybridge/`）：
- `font/music_ui.json`：定義負寬度位移字元與 54 格播放器底圖字元。
- `textures/gui/music_player_bg.png`：256×256 復古木質 54 格箱子底圖（頂排木質導覽槽、中央黑膠架背板、底部復古黃銅控制盤）。
- `textures/item/music/*.png`：16×16 扁平像素圖示與透明空槽貼圖 `empty.png`。
- `items/music/*.json` 與 `models/item/music/*.json`：Minecraft 26.3 原生 `item_model` 定義檔（零 `CustomModelData` 整數衝突）。

基岩版（`resourcepack/bedrock/`）：
- `textures/sfutilitybridge/music/*.png`：共用同一批 16×16 PNG 圖示，供 Geyser `SimpleForm` 按鈕透過 `FormImage.of(FormImage.Type.PATH, "textures/sfutilitybridge/music/<name>.png")` 載入。

### 9.3 Java 版 Bitmap Font 與自動降級機制

`resourcepack/java/assets/sfutilitybridge/font/music_ui.json` 範例結構：

```json
{
  "providers": [
    {
      "type": "space",
      "advances": {
        "\uF801": -1,
        "\uF808": -8,
        "\uF828": -16
      }
    },
    {
      "type": "bitmap",
      "file": "sfutilitybridge:gui/music_player_bg.png",
      "ascent": 13,
      "height": 222,
      "chars": ["\uE100"]
    }
  ]
}
```

**`MusicMenu` 自動降級規則（防 `□□□` 亂碼）**：
- 開啟選單前透過 `viewer.hasResourcePack()`（或 `MusicModule` 既有 `javaPackLoaded` 狀態）判定玩家是否已套用伺服器資源包：
  - **`packLoaded == true`**：
    1. 箱子標題使用 Adventure `Component` 組合：白色無陰影位移字元＋`\uE100`（`font = sfutilitybridge:music_ui`），讓復古木質底圖精準覆蓋 54 格箱子。
    2. 邊框裝飾格使用透明 `item_model`（`sfutilitybridge:music/empty`）取代灰玻璃板，讓木質底圖邊框直接顯示。
    3. 所有控制列按鈕與設定了 `icon-model` 的歌單／曲目，透過 `meta.setItemModel(NamespacedKey.fromString(modelKey))` 套用 16×16 復古木質像素圖示。
  - **`packLoaded == false`**：
    1. 標題退回純文字 `"&d&l♪ 音樂播放器"`，不送出任何私人用區 Unicode（`\uE100`／`\uF808`）。
    2. 邊框退回原本 `GRAY_STAINED_GLASS_PANE`，所有按鈕與曲目退回原本 `Material` 圖示。

### 9.4 專屬 16×16 像素圖示資產清單（共 21 張 PNG）

| 資產鍵名（`sfutilitybridge:music/...`） | 用途 | 復古木質視覺描述 |
| :--- | :--- | :--- |
| `empty` | 透明佔位格 | 16×16 全透明 PNG（用於透出木質底圖） |
| `tab_all` | 全部曲目 | 復古黃銅高音譜號徽章 |
| `tab_favorites` | 我的收藏 | 暖金色木雕五角星 |
| `tab_playlists` | 精選歌單 | 小型木質黑膠唱片收納箱 |
| `tab_category` | 分類輪切 | 羊皮紙索引標籤夾 |
| `btn_play_seq` | 順序連播 | 翡翠綠寶石鑲黃銅播放三角 |
| `btn_play_shuffle` | 隨機連播 | 暖琥珀色交錯箭頭 |
| `btn_prev` | 上一首 | 復古黃銅向左雙三角 |
| `btn_stop` | 停止播放 | 深紅漆木方形停止鍵 |
| `btn_next` | 下一首 | 復古黃銅向右雙三角 |
| `btn_repeat_off` | 播完即停（單輪） | 淺木色向右單箭頭 |
| `btn_repeat_one` | 單曲循環 | 暖金色循環箭頭＋數字 1 |
| `btn_repeat_list` | 列表循環 | 翡翠綠循環雙箭頭 |
| `btn_vol_on` | 音量開啟 | 復古黃銅留聲機小喇叭＋音波 |
| `btn_vol_muted` | 靜音狀態 | 暗色喇叭＋斜線叉號 |
| `btn_context_on` / `btn_context_off` | 區域 BGM 開／關 | 亮琥珀色／熄滅色木屋音符燈 |
| `btn_broadcast_on` / `btn_broadcast_off` | 全服廣播開／關 | 亮金／暗木復古銅鈴 |
| `btn_page_prev` / `btn_page_next` | 上一頁／下一頁 | 羊皮紙捲軸左右翻頁箭頭 |
| `btn_back` | 返回主選單 | 復古木門圖示 |
| `cover_jaychou`（範例） | 周杰倫歌單封面 | 黑膠唱片＋暖黃紙標與古典中國風青花細紋 |

### 9.5 第三方開源素材授權聲明（MIT）
- 本階段 UI 圖示由開源圖示庫 **Pixelarticons**（`https://github.com/halfmage/pixelarticons`，MIT License，`Copyright (c) 2019 Gerrit Halfmann`）批次染色與描邊產生；`cover_jaychou` 則由 `build_music_icons.py` 內建復古黑膠程式自繪。
- 依 MIT 授權條款，**Java 與基岩版資源包根目錄皆須隨附 `THIRD_PARTY_LICENSES.txt`**（保留 `Copyright (c) 2019 Gerrit Halfmann` 與完整 MIT 授權全文，`build_music_icons.py` 執行時會自動寫入）。

## 10. QA 必測邊界條件與單元測試清單

於 `src/test/java/com/kubryan/sfutilitybridge/music/` 補齊以下測試案例，須全部通過才視為完成：

| 測試類別 | 測試案例 | 預期結果 |
| :--- | :--- | :--- |
| `MusicLibraryTest` | 載入含無效 `trackId` 的歌單與空歌單 | `tracksInPlaylist` 自動過濾無效 ID；`validatePlaylists()` 回傳對應警告；舊單參數 `reload(tracks)` 維持相容 |
| `MusicPlaybackCoordinatorTest` | **1A**：`RepeatMode.OFF` 播放 2 首曲目的歌單 | 第 1 首播完自動接第 2 首；第 2 首播完停止個人層退回下層；`settings.repeatMode()` 維持 `OFF` |
| `MusicPlaybackCoordinatorTest` | **1A + `REPEAT_LIST`** 播放歌單 | 最後一首播完自動繞回 index `0` 循環播放 |
| `MusicPlaybackCoordinatorTest` | **2A**：`shuffle = true` 連播與回頭 | 一輪內涵蓋所有曲目且不重複；`nextPersonal` 後呼叫 `prevPersonal` 精準回到前一首 |
| `MusicPlaybackCoordinatorTest` | **QA 護欄 1（防無窮迴圈）**：歌單所有曲目皆不可播 | 迴圈達 `size` 上限即停止並呼叫 `stopPersonal`，不拋出 `StackOverflowError` 或卡死 |
| `MusicPlaybackCoordinatorTest` | **QA 護欄 2（競態防呆）**：快速連續切換曲目 | 過期 `requestSeq` 的非同步回呼被丟棄，最終播放狀態為最後一次請求 |
| `MusicPlaybackCoordinatorTest` | **QA 護欄 3（單曲／空歌單）**：1 首歌單與 0 首歌單 | 單曲歌單 `next`/`prev`/`shuffle` 正常不除零；空歌單回傳 `false` 且保留原播放狀態 |
| `MusicPlaybackCoordinatorTest` | **QA 護欄 4（收藏與熱重載）**：播 `FAVORITES` 中途取消收藏／`/music reload` 刪歌單 | 播完平滑跳下一首或安全降級停止，不丟例外 |
| `MusicMenu` 分頁與降級測試 | **QA 護欄 5（分頁與視覺降級）**：28 首、29 首、切分類歸零、`packLoaded=false` | 28 首為 1 頁、29 首為 2 頁、切換視圖 `page` 歸零；`packLoaded=false` 時標題不含 `\uE100` 且不使用 `item_model` |

## 11. AGY 實作順序建議

1. **Phase 1-A（資料與設定）**：更新 `MusicModels.java` → `MusicConfig.java` → `MusicLibrary.java` → `gameplay/music.yml`，先跑通 `MusicLibraryTest`。
2. **Phase 1-B（佇列與指令）**：重構 `MusicPlaybackCoordinator.java`（含 `requestSeq` 與 `advanceQueue` 上界護欄）→ 更新 `MusicModule.java` → 更新 `MusicCommand.java`，補齊 `MusicPlaybackCoordinatorTest` 並跑完整測試。
3. **Phase 2（雙端 UI 與分頁）**：更新 `MusicMenu.java`（頂排去手勢化＋側邊分頁）與 `BedrockMusicForms.java`（3 層 `SimpleForm`＋收藏連播）。
4. **Phase 3（復古木質視覺資源包）**：建立 `resourcepack/java/assets/sfutilitybridge/font/music_ui.json`、`items/music/*.json`、`models/item/music/*.json` 與 `textures/` 資產（Java／基岩版同步），再於 `MusicMenu` 與 `BedrockMusicForms` 接上 `packLoaded` 自動降級與 `FormImage` 路徑，於本地 Purpur 26.3 伺服器實測有／無材質包兩種狀態。

## 版權與 repo 邊界（2026-12-29 同伴定案）

- 歌單功能與設計文件可進公開 repo；**任何受版權保護的曲檔（NBS／OGG 等）不得 commit 或 push 到 GitHub**，只放伺服器本機 `plugins/SFUtilityBridge/` 資料目錄。
- repo 內 `music.yml` 範例只用原創或公版曲目。
- `.gitignore` 須涵蓋曲檔目錄與 `*.nbs`，agy 實作與 commit 前須檢查 staged 檔案不含曲檔。
- 專案授權只涵蓋程式碼，不涵蓋、也不授權任何第三方音樂作品。
