package com.kubryan.sfutilitybridge.affix;

import java.util.Objects;

/**
 * 單條已骰出的裝備詞綴。
 */
public record AffixRoll(AffixType type, double value) {

    public AffixRoll {
        Objects.requireNonNull(type, "type");
        if (Double.isNaN(value) || Double.isInfinite(value) || value < 0.0) {
            value = 0.0;
        }
    }

    public String serialize() {
        return type.getId() + ":" + value;
    }

    public static AffixRoll deserialize(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split(":");
        if (parts.length != 2) {
            return null;
        }
        AffixType type = AffixType.fromId(parts[0]);
        if (type == null) {
            return null;
        }
        try {
            double val = Double.parseDouble(parts[1]);
            return new AffixRoll(type, val);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
