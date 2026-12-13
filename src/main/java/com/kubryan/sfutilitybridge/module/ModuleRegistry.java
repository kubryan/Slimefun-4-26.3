package com.kubryan.sfutilitybridge.module;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 集中式模組登錄與分模組熱重載管理器。
 */
public final class ModuleRegistry {

    private final Map<String, BridgeModule> modules = new LinkedHashMap<>();

    public void register(BridgeModule module) {
        if (module == null || module.id() == null || module.id().isBlank()) {
            return;
        }
        modules.put(module.id().toLowerCase(Locale.ROOT), module);
    }

    public void registerSimple(String id, String displayName, Runnable reloadAction) {
        register(new BridgeModule() {
            @Override
            public String id() { return id; }

            @Override
            public String displayName() { return displayName; }

            @Override
            public void reload() {
                if (reloadAction != null) {
                    reloadAction.run();
                }
            }
        });
    }

    public BridgeModule get(String id) {
        if (id == null) return null;
        return modules.get(id.toLowerCase(Locale.ROOT));
    }

    public List<String> listIds() {
        return Collections.unmodifiableList(new ArrayList<>(modules.keySet()));
    }

    public int size() {
        return modules.size();
    }

    public boolean reloadModule(String id) {
        BridgeModule mod = get(id);
        if (mod == null) {
            return false;
        }
        mod.reload();
        return true;
    }
}
