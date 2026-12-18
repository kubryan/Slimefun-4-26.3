package com.kubryan.sfutilitybridge.bedrock;

import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BedrockFormSupportTest {

    @Test
    void toBedrockSafeTextHandlesNullEmptyColorCodesAndNewlines() {
        assertEquals("", BedrockFormSupport.toBedrockSafeText(null));
        assertEquals("", BedrockFormSupport.toBedrockSafeText("   "));
        assertEquals("§aHello §bWorld", BedrockFormSupport.toBedrockSafeText("  &aHello\r\n&bWorld  "));
        assertEquals("§6測試 行1 行2", BedrockFormSupport.toBedrockSafeText("&6測試\n行1\r\n行2"));
    }

    @Test
    void gracefullyDegradesWhenFloodgateIsAbsent() {
        BedrockFormSupport support = new BedrockFormSupport();
        assertFalse(support.isAvailableFor(null));
        assertFalse(support.isTpaPopupEnabled());

        Player dummyPlayer = (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    if ("isOnline".equals(method.getName())) {
                        return true;
                    }
                    return null;
                }
        );
        assertFalse(support.isAvailableFor(dummyPlayer));
    }
}
