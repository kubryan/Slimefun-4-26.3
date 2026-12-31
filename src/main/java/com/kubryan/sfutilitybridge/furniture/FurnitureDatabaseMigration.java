package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.database.DatabaseMigration;

import java.sql.SQLException;
import java.sql.Statement;

/**
 * 傢俱系統資料庫版本遷移（{@code moduleId = "furniture"}，相容 SQLite / MySQL / MariaDB）。
 */
public final class FurnitureDatabaseMigration {

    public static final String TABLE_INSTANCES = "furniture_instances";

    private FurnitureDatabaseMigration() {
    }

    public static DatabaseMigration v1() {
        return new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "furniture";
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public String description() {
                return "Create furniture_instances table for placed furniture state and display items";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                String table = ctx.table(TABLE_INSTANCES);
                String quoted = ctx.dialect().quote(table);
                String createSql = "CREATE TABLE IF NOT EXISTS " + quoted + " ("
                        + "`instance_id` VARCHAR(36) PRIMARY KEY, "
                        + "`world` VARCHAR(64) NOT NULL, "
                        + "`x` INT NOT NULL, "
                        + "`y` INT NOT NULL, "
                        + "`z` INT NOT NULL, "
                        + "`definition_id` VARCHAR(64) NOT NULL, "
                        + "`owner_uuid` VARCHAR(36) NOT NULL, "
                        + "`yaw` DOUBLE NOT NULL DEFAULT 0, "
                        + "`offset_x` DOUBLE NOT NULL DEFAULT 0, "
                        + "`offset_y` DOUBLE NOT NULL DEFAULT 0, "
                        + "`offset_z` DOUBLE NOT NULL DEFAULT 0, "
                        + "`wood_type` VARCHAR(32) NOT NULL DEFAULT 'OAK', "
                        + "`dye_color` VARCHAR(32) NOT NULL DEFAULT 'WHITE', "
                        + "`active` INT NOT NULL DEFAULT 0, "
                        + "`music_track_id` VARCHAR(128), "
                        + "`music_radius` INT NOT NULL DEFAULT 16, "
                        + "`display_items_data` TEXT NOT NULL, "
                        + "`updated_at` BIGINT NOT NULL DEFAULT 0"
                        + ")" + ctx.dialect().tableOptions();
                try (Statement st = ctx.connection().createStatement()) {
                    st.execute(createSql);
                }
                // 建立世界座標查詢索引（若已存在則忽略）
                String idxName = table + "_world_pos_idx";
                String indexSql = "CREATE INDEX " + ctx.dialect().quote(idxName)
                        + " ON " + quoted + " (`world`, `x`, `y`, `z`)";
                try (Statement st = ctx.connection().createStatement()) {
                    st.execute(indexSql);
                } catch (SQLException ignored) {
                    // MySQL / MariaDB 不支援通用 IF NOT EXISTS 索引時，已存在即忽略
                }
            }
        };
    }
}
