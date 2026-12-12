package com.kubryan.sfutilitybridge.quiz;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 全服彈藥教冊快問快答（搶答）系統：
 * - 每隔設定分鐘數自動向全服廣播一題選擇題（A/B/C/D）。
 * - 玩家在聊天室直接輸入 A / B / C / D 搶答（會攔截作答訊息避免洗頻或同步至 Discord）。
 * - 首位答對者獲得輕量經驗值與可選少量經濟獎勵，並公布解析。
 */
public final class AmmoQuizManager implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    public record QuizQuestion(
            String id,
            String category,
            String question,
            Map<String, String> options,
            String answer,
            String explanation
    ) {
    }

    private final SFUtilityBridge plugin;
    private final List<QuizQuestion> questionBank = new ArrayList<>();
    private final Deque<QuizQuestion> shuffledDeck = new ArrayDeque<>();
    private final Set<UUID> attemptedThisRound = ConcurrentHashMap.newKeySet();

    private boolean enabled;
    private int intervalMinutes;
    private int answerTimeoutSeconds;
    private int minOnlinePlayers;
    private int rewardExp;
    private double rewardMoney;
    private int maxAttemptsPerPlayer;

    private BukkitTask scheduleTask;
    private BukkitTask timeoutTask;
    private volatile QuizQuestion activeQuestion;
    private long activeStartMillis;

    public AmmoQuizManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        reload();
    }

    public void reload() {
        stopTasks();
        cancelActiveRound(false);

        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("ammo-quiz.enabled", true);
        this.intervalMinutes = Math.max(1, cfg.getInt("ammo-quiz.interval-minutes", 10));
        this.answerTimeoutSeconds = Math.max(10, cfg.getInt("ammo-quiz.answer-timeout-seconds", 45));
        this.minOnlinePlayers = Math.max(1, cfg.getInt("ammo-quiz.min-online-players", 1));
        this.rewardExp = Math.max(0, cfg.getInt("ammo-quiz.reward-exp", 35));
        this.rewardMoney = Math.max(0.0, cfg.getDouble("ammo-quiz.reward-money", 50.0));
        this.maxAttemptsPerPlayer = Math.max(1, cfg.getInt("ammo-quiz.max-attempts-per-player", 1));

        loadQuestionBank();
        startScheduler();
    }

    public void shutdown() {
        stopTasks();
        cancelActiveRound(false);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public int getQuestionCount() {
        return questionBank.size();
    }

    public int getIntervalMinutes() {
        return intervalMinutes;
    }

    public boolean hasActiveQuestion() {
        return activeQuestion != null;
    }

    private void loadQuestionBank() {
        questionBank.clear();
        shuffledDeck.clear();

        File quizFile = new File(plugin.getDataFolder(), "quiz.yml");
        if (!quizFile.exists()) {
            plugin.saveResource("quiz.yml", false);
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(quizFile);
        List<Map<?, ?>> rawList = yaml.getMapList("questions");
        int idx = 0;
        for (Map<?, ?> entry : rawList) {
            idx++;
            String id = str(entry.get("id"), "q-" + idx);
            String category = str(entry.get("category"), "彈藥教冊");
            String question = str(entry.get("question"), "");
            String answer = normalizeOptionLetter(str(entry.get("answer"), ""));
            String explanation = str(entry.get("explanation"), "");

            Map<String, String> options = new LinkedHashMap<>();
            Object rawOpts = entry.get("options");
            if (rawOpts instanceof Map<?, ?> optMap) {
                for (String key : List.of("A", "B", "C", "D")) {
                    Object val = optMap.get(key);
                    if (val == null) {
                        val = optMap.get(key.toLowerCase(Locale.ROOT));
                    }
                    if (val != null && !val.toString().isBlank()) {
                        options.put(key, val.toString().trim());
                    }
                }
            }

            if (question.isBlank() || answer == null || !options.containsKey(answer) || options.size() < 2) {
                plugin.getLogger().warning("quiz.yml 第 " + idx + " 題（id=" + id + "）格式不完整，已略過。");
                continue;
            }
            questionBank.add(new QuizQuestion(id, category, question, Collections.unmodifiableMap(options), answer, explanation));
        }

        plugin.getLogger().info("已載入 " + questionBank.size() + " 題彈藥教冊快問快答題庫（每 "
                + intervalMinutes + " 分鐘全服廣播，作答限時 " + answerTimeoutSeconds + " 秒）。");
    }

    private void startScheduler() {
        if (!enabled || questionBank.isEmpty()) {
            return;
        }
        long periodTicks = intervalMinutes * 60L * 20L;
        this.scheduleTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!enabled || questionBank.isEmpty() || activeQuestion != null) {
                return;
            }
            if (Bukkit.getOnlinePlayers().size() < minOnlinePlayers) {
                return;
            }
            triggerNextQuestion();
        }, periodTicks, periodTicks);
    }

    private void stopTasks() {
        if (scheduleTask != null) {
            scheduleTask.cancel();
            scheduleTask = null;
        }
        if (timeoutTask != null) {
            timeoutTask.cancel();
            timeoutTask = null;
        }
    }

    /**
     * 立即觸發下一題全服搶答（供排程與 /sfbridge quiz now 呼叫）。
     */
    public boolean triggerNextQuestion() {
        if (!enabled || questionBank.isEmpty()) {
            return false;
        }
        if (activeQuestion != null) {
            cancelActiveRound(false);
        }

        QuizQuestion next = drawNextQuestion();
        if (next == null) {
            return false;
        }

        activeQuestion = next;
        activeStartMillis = System.currentTimeMillis();
        attemptedThisRound.clear();

        broadcastQuestion(next);

        timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            QuizQuestion expired = activeQuestion;
            if (expired == null) {
                return;
            }
            activeQuestion = null;
            attemptedThisRound.clear();
            timeoutTask = null;

            String answerText = expired.options().getOrDefault(expired.answer(), "");
            broadcast("&8&m----------------------------------------");
            broadcast("&6[彈藥快問快答] &e時間到！本題無人搶答成功。");
            broadcast("&7正確答案：&a" + expired.answer() + ". &f" + answerText);
            if (!expired.explanation().isBlank()) {
                broadcast("&7解析：&f" + expired.explanation());
            }
            broadcast("&8&m----------------------------------------");
        }, answerTimeoutSeconds * 20L);

        return true;
    }

    public boolean cancelActiveRound(boolean announce) {
        if (timeoutTask != null) {
            timeoutTask.cancel();
            timeoutTask = null;
        }
        QuizQuestion prev = activeQuestion;
        activeQuestion = null;
        attemptedThisRound.clear();
        if (announce && prev != null) {
            broadcast("&6[彈藥快問快答] &e管理員已結束本回合題目。");
        }
        return prev != null;
    }

    private QuizQuestion drawNextQuestion() {
        if (questionBank.isEmpty()) {
            return null;
        }
        if (shuffledDeck.isEmpty()) {
            List<QuizQuestion> copy = new ArrayList<>(questionBank);
            Collections.shuffle(copy);
            shuffledDeck.addAll(copy);
        }
        return shuffledDeck.pollFirst();
    }

    private void broadcastQuestion(QuizQuestion q) {
        broadcast("&8&m----------------------------------------");
        broadcast("&6&l✦ 彈藥教冊快問快答 &8[" + q.category() + "&8] &7(限時 &e" + answerTimeoutSeconds + " &7秒)");
        broadcast("&f題目：&e" + q.question());
        for (Map.Entry<String, String> opt : q.options().entrySet()) {
            broadcast("  &b" + opt.getKey() + ". &f" + opt.getValue());
        }
        broadcast("&7請直接在聊天室輸入 &aA&7 / &aB&7 / &aC&7 / &aD &7搶答！");
        broadcast("&8&m----------------------------------------");

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.3f);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        QuizQuestion current = activeQuestion;
        if (!enabled || current == null) {
            return;
        }

        String raw = PLAIN.serialize(event.message()).trim();
        String letter = normalizeOptionLetter(raw);
        if (letter == null || !current.options().containsKey(letter)) {
            return;
        }

        // 攔截單獨的 A/B/C/D 選項輸入，避免聊天室洗頻與轉發到 Discord
        event.setCancelled(true);
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> handlePlayerAnswer(player, current, letter));
    }

    private void handlePlayerAnswer(Player player, QuizQuestion expectedQuestion, String choice) {
        if (!player.isOnline()) {
            return;
        }
        QuizQuestion live = activeQuestion;
        if (live == null || !live.id().equals(expectedQuestion.id())) {
            player.sendMessage(BaseMenu.colorizeItemText("&6[彈藥快問快答] &e這題已經結束囉！"));
            return;
        }

        if (maxAttemptsPerPlayer <= 1 && !attemptedThisRound.add(player.getUniqueId())) {
            player.sendMessage(BaseMenu.colorizeItemText("&6[彈藥快問快答] &e本題你已經作答過了，請等下一題！"));
            return;
        }

        if (live.answer().equals(choice)) {
            // 搶答成功！立即鎖定並結束本回合
            if (timeoutTask != null) {
                timeoutTask.cancel();
                timeoutTask = null;
            }
            activeQuestion = null;
            attemptedThisRound.clear();

            double elapsedSec = Math.max(0.1, (System.currentTimeMillis() - activeStartMillis) / 1000.0);
            String rewardSummary = grantLightReward(player);
            String answerText = live.options().getOrDefault(live.answer(), "");

            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.25f);
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.getUniqueId().equals(player.getUniqueId())) {
                    other.playSound(other.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, 1.2f);
                }
            }

            broadcast("&8&m----------------------------------------");
            broadcast("&6[彈藥快問快答] &a恭喜 &f" + player.getName() + " &a搶答成功！&7("
                    + String.format(Locale.ROOT, "%.1f", elapsedSec) + " 秒)");
            broadcast("&7正確答案：&a" + live.answer() + ". &f" + answerText);
            if (!live.explanation().isBlank()) {
                broadcast("&7解析：&f" + live.explanation());
            }
            if (!rewardSummary.isBlank()) {
                broadcast("&7獎勵：&e" + rewardSummary);
            }
            broadcast("&8&m----------------------------------------");
        } else {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&6[彈藥快問快答] &c答錯囉（你選了 &f" + choice + "&c），下題再接再厲！"
            ));
        }
    }

    private String grantLightReward(Player player) {
        List<String> parts = new ArrayList<>(2);
        if (rewardExp > 0) {
            player.giveExp(rewardExp);
            parts.add("+" + rewardExp + " 經驗值");
        }
        if (rewardMoney > 0.0 && tryDepositVaultMoney(player, rewardMoney)) {
            String moneyStr = (Math.abs(rewardMoney - Math.rint(rewardMoney)) < 0.001)
                    ? String.valueOf((long) Math.rint(rewardMoney))
                    : String.format(Locale.ROOT, "%.1f", rewardMoney);
            parts.add("+$" + moneyStr);
        }
        return String.join("、", parts);
    }

    private boolean tryDepositVaultMoney(Player player, double amount) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            return false;
        }
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            var rsp = Bukkit.getServicesManager().getRegistration(econClass);
            if (rsp == null || rsp.getProvider() == null) {
                return false;
            }
            Object economy = rsp.getProvider();
            Method deposit = econClass.getMethod("depositPlayer", org.bukkit.OfflinePlayer.class, double.class);
            deposit.invoke(economy, player, amount);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void broadcast(String legacyMessage) {
        Component comp = BaseMenu.colorizeItemText(legacyMessage);
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(comp);
        }
    }

    private static String normalizeOptionLetter(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() != 1) {
            return null;
        }
        char ch = trimmed.charAt(0);
        // 支援全形 ＡＢＣＤ
        if (ch >= 'Ａ' && ch <= 'Ｄ') {
            ch = (char) ('A' + (ch - 'Ａ'));
        } else if (ch >= 'ａ' && ch <= 'ｄ') {
            ch = (char) ('A' + (ch - 'ａ'));
        } else {
            ch = Character.toUpperCase(ch);
        }
        return (ch >= 'A' && ch <= 'D') ? String.valueOf(ch) : null;
    }

    private static String str(Object obj, String fallback) {
        if (obj == null) {
            return fallback;
        }
        String s = obj.toString().trim();
        return s.isEmpty() ? fallback : s;
    }
}
