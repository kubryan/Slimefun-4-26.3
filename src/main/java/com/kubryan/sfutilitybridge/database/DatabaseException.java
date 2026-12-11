package com.kubryan.sfutilitybridge.database;

/**
 * 資料庫操作失敗時的統一非受檢例外包裝，方便於 CompletableFuture 管線中傳遞並由上層記錄。
 */
public class DatabaseException extends RuntimeException {

    public DatabaseException(String message) {
        super(message);
    }

    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }
}
