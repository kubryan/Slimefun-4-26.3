package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.database.DatabaseMigration;

import java.sql.SQLException;
import java.sql.Statement;

/**
 * 傢俱系統資料庫版本遷移（{@code moduleId = "furniture"}，相容 SQLite / MySQL / MariaDB）。
 */
public final class FurnitureDatabaseMigration {

    public static final String TABLE_INSTANCES = "furniture_instances";
    public static final String TABLE_BOARD_STREAKS = "furniture_board_streaks";
    public static final String TABLE_BOARD_PLAYER_STATS = "furniture_board_player_stats";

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

    public static DatabaseMigration v2() {
        return new DatabaseMigration() {
            @Override
            public String moduleId() {
                return "furniture";
            }

            @Override
            public int version() {
                return 2;
            }

            @Override
            public String description() {
                return "Create furniture_board_streaks and furniture_board_player_stats tables for tabletop board games";
            }

            @Override
            public void migrate(MigrationContext ctx) throws SQLException {
                String streaksTable = ctx.table(TABLE_BOARD_STREAKS);
                String quotedStreaks = ctx.dialect().quote(streaksTable);
                String createStreaksSql = "CREATE TABLE IF NOT EXISTS " + quotedStreaks + " ("
                        + "`instance_id` VARCHAR(36) NOT NULL, "
                        + "`game_type` VARCHAR(24) NOT NULL, "
                        + "`current_king_uuid` VARCHAR(36), "
                        + "`current_king_name` VARCHAR(32) NOT NULL DEFAULT '', "
                        + "`current_streak` INT NOT NULL DEFAULT 0, "
                        + "`best_king_uuid` VARCHAR(36), "
                        + "`best_king_name` VARCHAR(32) NOT NULL DEFAULT '', "
                        + "`best_streak` INT NOT NULL DEFAULT 0, "
                        + "`updated_at` BIGINT NOT NULL DEFAULT 0, "
                        + "PRIMARY KEY (`instance_id`, `game_type`)"
                        + ")" + ctx.dialect().tableOptions();

                String statsTable = ctx.table(TABLE_BOARD_PLAYER_STATS);
                String quotedStats = ctx.dialect().quote(statsTable);
                String createStatsSql = "CREATE TABLE IF NOT EXISTS " + quotedStats + " ("
                        + "`player_uuid` VARCHAR(36) NOT NULL, "
                        + "`player_name` VARCHAR(32) NOT NULL DEFAULT '', "
                        + "`game_type` VARCHAR(24) NOT NULL, "
                        + "`wins` INT NOT NULL DEFAULT 0, "
                        + "`losses` INT NOT NULL DEFAULT 0, "
                        + "`draws` INT NOT NULL DEFAULT 0, "
                        + "`current_streak` INT NOT NULL DEFAULT 0, "
                        + "`best_streak` INT NOT NULL DEFAULT 0, "
                        + "`solo_best_moves` INT NOT NULL DEFAULT 0, "
                        + "`matches_played` INT NOT NULL DEFAULT 0, "
                        + "`updated_at` BIGINT NOT NULL DEFAULT 0, "
                        + "PRIMARY KEY (`player_uuid`, `game_type`)"
                        + ")" + ctx.dialect().tableOptions();

                try (Statement st = ctx.connection().createStatement()) {
                    st.execute(createStreaksSql);
                    st.execute(createStatsSql);
                }
            }
        };
    }
}
