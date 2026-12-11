package com.kubryan.sfutilitybridge.database;

import java.sql.SQLException;

@FunctionalInterface
public interface SqlConsumer<T> {
    void accept(T input) throws SQLException;
}
