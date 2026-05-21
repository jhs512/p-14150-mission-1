package com.back.simpleDb;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public class SimpleDb {
    private final String host;
    private final String user;
    private final String password;
    private final String dbName;
    // 개발 모드 변수
    private boolean devMode = false;
    private String url;

    private ThreadLocal<Connection> connectionContext = new
            ThreadLocal<>();

    public SimpleDb(String host, String user, String password, String
            dbName) {
        this.host = host;
        this.user = user;
        this.password = password;
        this.dbName = dbName;

        this.url = String.

                format("jdbc:mysql://%s:3306/%s?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Seoul",
        this.host, this.dbName);
    }

    // DB 연결을 전담하는 헬퍼 메서드
    public Connection getConnection() throws SQLException {
        // 현재 쓰레드 보관함에 커넥션이 있는지 확인한다.
        Connection conn = connectionContext.get();

        // 있다면 그대로 반환한다 (트랜잭션 중이라는 뜻)
        if (conn != null) return conn;

        // 없다면 새로 만들어서 반환한다.
        return DriverManager.getConnection(url, user, password);
    }

    public void closeConnection(Connection conn) {
        // 현재 쓰레드가 트랜잭션 중이 아닐 때만 진짜로 닫는다.
        if (connectionContext.get() == null) {
            try {
                if (conn != null && !conn.isClosed()) {
                    conn.close();
                }
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }
    }

    // 현재 트랜잭션이 활성화 상태(ThreadLocal에 커넥션이 보관된상태)인지확인하는 메서드
    public boolean isInTransaction() {
        return connectionContext.get() != null;
    }

    public void setDevMode(boolean b) {
        this.devMode = b;
    }

    public Sql genSql() {
        return new Sql(this);
    }

    private void logSql(String sql) {
        if (devMode) {
            System.out.println("실행된 SQL : " + sql);
        }
    }

    public int run(String sql, Object... params) {
        return genSql().append(sql, params).update();
    }

    // 삽입하기 (위임 버전)
    public long insert(String sql, Object... params) {
        return genSql().append(sql, params).insert();
    }

    // 수정하기 (위임 버전)
    public int update(String sql, Object... params) {
        return genSql().append(sql, params).update();
    }

    // 삭제하기 (위임 버전)
    public int delete(String sql, Object... params) {
        return genSql().append(sql, params).delete();
    }

    // 전체 row 조회하기 (Map 반환 - 위임 버전)
    public List<Map<String, Object>> selectRows(String sql, Object...
            params) {
        logSql(sql);
        return genSql().append(sql, params).selectRows();
    }

    // 특정 row 조회하기 (Map 반환 - 위임 버전)
    public Map<String, Object> selectRow(String sql, Object... params) {
        logSql(sql);
        return genSql().append(sql, params).selectRow();
    }

    // 전체 row 조회하기 (객체 반환 - 위임 버전)
    public <T> List<T> selectRows(Class<T> cls, String sql, Object...
            params) {
        logSql(sql);
        return genSql().append(sql, params).selectRows(cls);
    }

    // 특정 row 조회하기 (객체 반환 - 위임 버전)
    public <T> T selectRow(Class<T> cls, String sql, Object... params) {
        logSql(sql);
        return genSql().append(sql, params).selectRow(cls);
    }

    public LocalDateTime selectDatetime(String sql, Object... params) {
        logSql(sql);
        return genSql().append(sql, params).selectDatetime();
    }

    public Long selectLong(String sql, Object... params) {
        logSql(sql);
        return genSql().append(sql, params).selectLong();
    }

    public List<Long> selectLongs(String sql, Object... params) {
        logSql(sql);
        return genSql().append(sql, params).selectLongs();
    }

    public String selectString(String sql, Object... params) {
        logSql(sql);
        return genSql().append(sql, params).selectString();
    }

    public Boolean selectBoolean(String sql, Object... params) {
        logSql(sql);
        return genSql().append(sql, params).selectBoolean();
    }

    public void close() {
        Connection connection = connectionContext.get();
        if (connection != null) {
            try {
                if (!connection.isClosed()) {
                    connection.close();
                }
            } catch (SQLException e) {
                throw new RuntimeException(e);
            } finally {
                connectionContext.remove();
            }
        }
    }

    public void startTransaction() {
        try {
            Connection conn = DriverManager.getConnection(url, user,
                    password);
            conn.setAutoCommit(false); // 수동 커밋 모드로 전환 (트랜잭션시작)
            connectionContext.set(conn); // 보관함에 넣기
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public void rollback() {
        Connection conn = connectionContext.get();
        if (conn != null) {
            try {
                conn.rollback();
                conn.close(); // 진짜로 닫기
            } catch (SQLException e) {
                throw new RuntimeException(e);
            } finally {
                connectionContext.remove(); // 보관함 비우기 (매우 중요!)
            }
        }
    }

    public void commit() {
        Connection conn = connectionContext.get();
        if (conn != null) {
            try {
                conn.commit(); // 현재 쓰레드의 커넥션에 '확정' 명령을내림
                conn.close();  // 일을 다 마쳤으니 커넥션을 진짜로 닫음
            } catch (SQLException e) {
                throw new RuntimeException(e);
            } finally {
                connectionContext.remove(); // 다음 작업을 위해 보관함비우기 (필수!)
            }
        }
    }
}