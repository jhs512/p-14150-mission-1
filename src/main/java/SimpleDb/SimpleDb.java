package SimpleDb;

import java.sql.*;
import java.util.Arrays;

public class SimpleDb {
    Connection conn;
    public SimpleDb(String localhost, String user, String pw, String dbName) {

        String url = String.format(
                "jdbc:mysql://%s:3306/%s?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Seoul",
                localhost, dbName);

        try {
            conn = DriverManager.getConnection(url, user, pw);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }

    }

    public void run(String cmd, Object... a) {
        genSql().run(cmd, a);
    }

    public Sql genSql() {
        return new Sql(conn);
    }

    public void setDevMode(boolean b) {

    }

    public void close() {
    }

    public void startTransaction() {
        try {
            conn.setAutoCommit(false);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public void rollback() {
        try {
            conn.rollback();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public void commit() {
        try {
            conn.commit();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }
}
