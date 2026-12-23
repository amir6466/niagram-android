package org.telegram.messenger;

import org.telegram.SQLite.SQLiteCursor;
import org.telegram.SQLite.SQLiteDatabase;
import org.telegram.SQLite.SQLiteException;
import org.telegram.SQLite.SQLitePreparedStatement;

/** Widget persistence is optional to the core message database. */
final class NiagramWidgetStorageSchema {
    private static final String STATE = "uid,mid,local";
    private static final String HEIGHTS = "uid,mid,width,height,date,anchor";
    private static final String HEIGHTS_WITHOUT_ANCHOR = "uid,mid,width,height,date";

    private NiagramWidgetStorageSchema() {}

    static final class UncertainTransaction extends Exception {
        UncertainTransaction(Exception cause) {
            super(cause);
        }
    }

    static boolean ensure(SQLiteDatabase database) throws UncertainTransaction {
        boolean savepoint = false;
        try {
            if (compatible(database, "main", "widget_state", STATE, 2)
                    && compatible(database, "main", "widget_heights", HEIGHTS, 3)) {
                return true;
            }
            if (!canComplete(database, "main")) {
                return false;
            }
            execute(database, "SAVEPOINT widget_schema");
            savepoint = true;
            create(database);
            execute(database, "RELEASE SAVEPOINT widget_schema");
            return true;
        } catch (Exception error) {
            if (savepoint && !rollback(database, error)) {
                throw new UncertainTransaction(error);
            }
            FileLog.e(error);
            return false;
        }
    }

    private static boolean canComplete(SQLiteDatabase database, String schema) throws SQLiteException {
        return (!exists(database, schema, "widget_state") || compatible(database, schema, "widget_state", STATE, 2))
                && (!exists(database, schema, "widget_heights") || compatible(database, schema, "widget_heights", HEIGHTS, 3)
                    || compatible(database, schema, "widget_heights", HEIGHTS_WITHOUT_ANCHOR, 3));
    }

    private static void create(SQLiteDatabase database) throws SQLiteException {
        execute(database, "CREATE TABLE IF NOT EXISTS main.widget_state(uid INTEGER, mid INTEGER, local TEXT, PRIMARY KEY(uid, mid))");
        execute(database, "CREATE TABLE IF NOT EXISTS main.widget_heights(uid INTEGER, mid INTEGER, width INTEGER, height INTEGER, date INTEGER, anchor INTEGER default 0, PRIMARY KEY(uid, mid, width))");
        if (compatible(database, "main", "widget_heights", HEIGHTS_WITHOUT_ANCHOR, 3)) {
            execute(database, "ALTER TABLE main.widget_heights ADD COLUMN anchor INTEGER default 0");
        }
        if (!compatible(database, "main", "widget_state", STATE, 2)
                || !compatible(database, "main", "widget_heights", HEIGHTS, 3)) {
            throw new SQLiteException("Widget storage schema is incompatible");
        }
    }

    private static boolean exists(SQLiteDatabase database, String schema, String table) throws SQLiteException {
        return database.executeInt("SELECT count(*) FROM " + schema + ".sqlite_master WHERE name = ? COLLATE NOCASE", table) != 0;
    }

    private static boolean compatible(SQLiteDatabase database, String schema, String table, String names, int keyColumns) throws SQLiteException {
        if (database.executeInt("SELECT count(*) FROM " + schema + ".sqlite_master WHERE type = 'table' AND name = ?", table) != 1) {
            return false;
        }
        String[] columns = names.split(",");
        SQLiteCursor cursor = database.queryFinalized("PRAGMA " + schema + ".table_info(" + table + ")");
        try {
            int index = 0;
            while (cursor.next()) {
                if (index >= columns.length || !columns[index].equals(cursor.stringValue(1))
                        || !("local".equals(columns[index]) ? "TEXT" : "INTEGER").equalsIgnoreCase(cursor.stringValue(2))
                        || cursor.intValue(5) != (index < keyColumns ? index + 1 : 0)) {
                    return false;
                }
                index++;
            }
            return index == columns.length;
        } finally {
            cursor.dispose();
        }
    }

    private static void execute(SQLiteDatabase database, String sql) throws SQLiteException {
        SQLitePreparedStatement statement = database.executeFast(sql);
        try {
            // JNI returns -1 for SQLITE_BUSY; stepThis() drops that result.
            if (statement.step() != 1) {
                throw new SQLiteException("Widget schema statement did not complete");
            }
        } finally {
            statement.dispose();
        }
    }

    private static boolean rollback(SQLiteDatabase database, Exception originalError) {
        try {
            execute(database, "ROLLBACK TO SAVEPOINT widget_schema");
            execute(database, "RELEASE SAVEPOINT widget_schema");
            return true;
        } catch (Exception error) {
            originalError.addSuppressed(error);
            return false;
        }
    }
}
