package com.kubryan.sfutilitybridge.database;

import java.sql.PreparedStatement;
import java.sql.SQLException;

@FunctionalInterface
public interface StatementBinder {

    StatementBinder NONE = ps -> {};

    void bind(PreparedStatement ps) throws SQLException;
}
