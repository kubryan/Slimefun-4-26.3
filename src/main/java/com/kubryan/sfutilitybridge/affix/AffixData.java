package com.kubryan.sfutilitybridge.affix;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 儲存於裝備 PDC 上的完整詞綴與寶石槽位狀態。
 */
public record AffixData(
        AffixRarity rarity,
        List<AffixRoll> rolls,
        int socketCount,
        List<SocketedGem> gems
) {

    public record SocketedGem(GemType type, GemPurity purity) {
        public String serialize() {
            return type.getId() + ":" + purity.getId();
        }

        public static SocketedGem deserialize(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            String[] parts = raw.split(":");
            if (parts.length != 2) {
                return null;
            }
            GemType t = GemType.fromId(parts[0]);
            GemPurity p = GemPurity.fromId(parts[1]);
            if (t == null || p == null) {
                return null;
            }
            return new SocketedGem(t, p);
        }
    }

    public AffixData {
        rolls = (rolls == null) ? List.of() : Collections.unmodifiableList(new ArrayList<>(rolls));
        socketCount = Math.clamp(socketCount, 0, 3);
        gems = (gems == null) ? List.of() : Collections.unmodifiableList(new ArrayList<>(gems));
        if (gems.size() > socketCount) {
            gems = Collections.unmodifiableList(new ArrayList<>(gems.subList(0, socketCount)));
        }
    }

    public boolean isEmpty() {
        return rarity == null && rolls.isEmpty() && socketCount == 0 && gems.isEmpty();
    }

    public int emptySockets() {
        return Math.max(0, socketCount - gems.size());
    }

    public AffixData withGems(List<SocketedGem> newGems) {
        return new AffixData(rarity, rolls, socketCount, newGems);
    }

    public AffixData withSocketCount(int newSocketCount) {
        return new AffixData(rarity, rolls, Math.clamp(newSocketCount, 0, 3), gems);
    }
}
