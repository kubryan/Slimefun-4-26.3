package com.kubryan.sfutilitybridge.naming;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 特化命名標籤定義：
 * 玩家使用命名牌為生物命名時，只要名稱包含獨立詞或括號包覆的標籤（前後不緊鄰英文字母或數字），
 * 即可啟用對應效果（支援多個標籤同時疊加，大小寫皆可）。
 */
public enum SpecialNamingTag {

    ND("nd", "無敵（免疫任何傷害）", true),
    NED("ned", "不死（會受傷但不會死亡）", true),
    NATK("natk", "不主動鎖定或攻擊目標", true),
    NBR("nbr", "移除 Boss 血條（限凋零怪）", false),
    SILENT("silent", "生物完全靜音", false),
    NMOVE("nmove", "不會自主移動（仍受水流與重力影響）", true);

    private static final Pattern TAG_PATTERN = Pattern.compile(
            "(?i)(?<![A-Za-z0-9])(nd|ned|natk|nbr|silent|nmove)(?![A-Za-z0-9])"
    );

    private final String keyword;
    private final String description;
    private final boolean claimRequired;

    SpecialNamingTag(String keyword, String description, boolean claimRequired) {
        this.keyword = keyword;
        this.description = description;
        this.claimRequired = claimRequired;
    }

    public String getKeyword() {
        return keyword;
    }

    public String getDescription() {
        return description;
    }

    public boolean isClaimRequired() {
        return claimRequired;
    }

    public static SpecialNamingTag fromKeyword(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "nd" -> ND;
            case "ned" -> NED;
            case "natk" -> NATK;
            case "nbr" -> NBR;
            case "silent" -> SILENT;
            case "nmove" -> NMOVE;
            default -> null;
        };
    }

    /**
     * 從純文字名稱中解析所有符合規則的特化命名標籤。
     * 例如「小黑 nd」、「小黑[nd]」、「[silent][nmove]展示怪」皆會觸發，
     * 但「Panda」、「Friend」、「Cindy」、「SilentHill」不會誤觸。
     */
    public static Set<SpecialNamingTag> parseTags(String plainName) {
        Set<SpecialNamingTag> result = EnumSet.noneOf(SpecialNamingTag.class);
        if (plainName == null || plainName.isBlank()) {
            return result;
        }
        Matcher matcher = TAG_PATTERN.matcher(plainName);
        while (matcher.find()) {
            SpecialNamingTag tag = fromKeyword(matcher.group(1));
            if (tag != null) {
                result.add(tag);
            }
        }
        return result;
    }
}
