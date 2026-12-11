package com.kubryan.sfutilitybridge.database;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * 資料庫連線供應層抽象介面，將連線池／驅動細節與業務管理層完全解耦。
 */
public interface DatabaseProvider {

    void initialize() throws SQLException;

    Connection getConnection() throws SQLException;

    DatabaseType getType();

    SqlDialect getDialect();

    boolean isAvailable();

    boolean ping();

    void shutdown();
}
