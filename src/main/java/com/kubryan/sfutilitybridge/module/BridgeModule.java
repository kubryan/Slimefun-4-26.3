package com.kubryan.sfutilitybridge.module;

/**
 * 統一的功能模組生命週期與熱重載介面，
 * 讓管理員可透過 {@code /sfbridge reload <模組>} 單獨重載特定子系統而無需整包重載。
 */
public interface BridgeModule {

    /** 模組唯一識別碼（全小寫英數字與連字號，如 {@code land}、{@code farm}、{@code storage}）。 */
    String id();

    /** 模組繁體中文顯示名稱。 */
    String displayName();

    /** 重新載入此模組的設定與快取。 */
    void reload();

    default void enable() {}

    default void disable() {}
}
