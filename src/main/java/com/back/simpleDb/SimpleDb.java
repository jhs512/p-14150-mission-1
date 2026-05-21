package com.back.simpleDb;

import java.lang.reflect.Field;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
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

    private ThreadLocal<Connection> connectionContext = new ThreadLocal<>();

    public SimpleDb(String host, String user, String password, String dbName) {
        this.host = host;
        this.user = user;
        this.password = password;
        this.dbName = dbName;

        this.url = String.format("jdbc:mysql://%s:3306/%s?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Seoul", this.host, this.dbName);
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

    // 현재 트랜잭션이 활성화 상태(ThreadLocal에 커넥션이 보관된상태)인지 확인하는 메서드 추가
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
        Connection connection = null;
        try {
            connection = getConnection();
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                for (int i = 0; i < params.length; i++) {
                    stmt.setObject(i + 1, params[i]);
                }
                return stmt.executeUpdate();
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnection(connection);
        }
    }




    // 삽입하기 (트랜잭션 대응 버전)
    public long insert(String sql, Object... params) {
        logSql(sql);
        Connection connection = null; // finally에서 사용하기 위해 미리 선언

        try {
            connection = getConnection(); // 여기서 발생하는 SQLException을 아래 catch에서 잡습니다.

            // PreparedStatement는 try-with-resources로 관리 (자동 close)
            try (PreparedStatement stmt = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                for (int i = 0; i < params.length; i++) {
                    stmt.setObject(i + 1, params[i]);
                }
                stmt.executeUpdate();

                try (ResultSet rs = stmt.getGeneratedKeys()) {
                    if (rs.next()) {
                        return rs.getLong(1);
                    }
                }
            }
        } catch (SQLException e) {
            // 모든 SQL 관련 예외를 런타임 예외로 전환
            throw new RuntimeException(e);
        } finally {
            // 트랜잭션 여부를 closeConnection 메서드 내부에서 체크하므로 호출만 하면 끝!
            closeConnection(connection);
        }
        return -1;
    }

    // 수정하기
    public int update(String sql, Object... params) {
        logSql(sql);
        return executeUpdate(sql, params);
    }

    // 삭제하기
    public int delete(String sql, Object... params) {
        logSql(sql);
        return executeUpdate(sql, params);
    }

    // 수정하기, 삭제하기 통합된 로직
    private int executeUpdate(String sql, Object... params) {
        Connection connection = null;
        try {
            connection = getConnection();
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                for(int i = 0; i < params.length; i++) {
                    stmt.setObject(i + 1, params[i]);
                }
                return stmt.executeUpdate();
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnection(connection);
        }
    }

    // 전체 row 조회하기 (Map 반환)
    public List<Map<String, Object>> selectRows(String sql, Object... params) {
        List<Map<String, Object>> rows = new ArrayList<>();
        Connection connection = null;
        try {
            connection = getConnection();
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                // 1. 파라미터 바인딩 (? 채워넣기) 로직 추가
                for (int i = 0; i < params.length; i++) {
                    stmt.setObject(i + 1, params[i]);
                }

                // 2. ResultSet 실행 및 올바른 컬럼명(getColumnLabel) 매핑
                try (ResultSet rs = stmt.executeQuery()) {
                    ResultSetMetaData metaData = rs.getMetaData();
                    int columnCount = metaData.getColumnCount();

                    while (rs.next()) {
                        Map<String, Object> row = new HashMap<>();
                        for (int i = 1; i <= columnCount; i++) {
                            row.put(metaData.getColumnLabel(i), rs.getObject(i));
                        }
                        rows.add(row);
                    }
                }
            }
            return rows;
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnection(connection); // 트랜잭션 중에는 닫지 않도록 방어
        }
    }

    // 특정 row 조회하기 (Map 반환)
    public Map<String, Object> selectRow(String sql, Object... params) {
        List<Map<String, Object>> rows = selectRows(sql, params);
        return rows.isEmpty() ? null : rows.get(0);
    }

    // 전체 row 조회하기 (객체 반환)
    public <T> List<T> selectRows(Class<T> cls, String sql, Object... params) {
        List<T> rows = new ArrayList<>();
        Connection connection = null;
        try {
            connection = getConnection();
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                // 파라미터 바인딩 누락 방지
                for (int i = 0; i < params.length; i++) {
                    stmt.setObject(i + 1, params[i]);
                }

                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        T row = mapRowToEntity(rs, cls);
                        rows.add(row);
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
            return rows;
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnection(connection); // 트랜잭션 유지 보장
        }
    }

    // 특정 row 조회하기 (객체 반환)
    public <T> T selectRow(Class<T> cls, String sql, Object... params) {
        List<T> rows = selectRows(cls, sql, params);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private <T> T mapRowToEntity(ResultSet rs, Class<T> cls) throws Exception {
        // 1. 객체 생성
        T instance = cls.getDeclaredConstructor().newInstance();

        // 2. 메타데이터로 컬럼 정보 가져오기
        ResultSetMetaData metaData = rs.getMetaData();
        int columnCount = metaData.getColumnCount();

        // 3. 컬럼마다 루프 돌면서 필드에 채우기
        for (int i = 1; i <= columnCount; i++) {
            String columnName = metaData.getColumnLabel(i);
            Object value = rs.getObject(i);

            try {
                // 필드 찾기 (DB 컬럼명과 필드명이 같다는 가정 하에!)
                Field field = cls.getDeclaredField(columnName);
                field.setAccessible(true);

                // 데이터 타입 변환 로직 보강
                if (value != null) {
                    Class<?> fieldType = field.getType();
                    
                    // Timestamp -> LocalDateTime 자동 변환
                    if (value instanceof java.sql.Timestamp && fieldType == LocalDateTime.class) {
                        value = ((java.sql.Timestamp) value).toLocalDateTime();
                    }
                    
                    // Integer <-> Long 등의 숫자형 보정
                    if (value instanceof Number) {
                        Number num = (Number) value;
                        if (fieldType == Long.class || fieldType == long.class) {
                            value = num.longValue();
                        } else if (fieldType == Integer.class || fieldType == int.class) {
                            value = num.intValue();
                        } else if (fieldType == Double.class || fieldType == double.class) {
                            value = num.doubleValue();
                        }
                    }
                }

                field.set(instance, value);
            } catch (NoSuchFieldException e) {
                // 클래스에 해당 필드가 없으면 그냥 넘어갑니다. (DB에는 있지만 객체에는 없을 수 있음)
                continue;
            }
        }
        return instance;
    }


    // 한 줄의 ResultSet을 Map으로 변환한다.
    private Map<String, Object> rowToMap(ResultSet rs) throws SQLException {
        Map<String, Object> row = new HashMap<>();
        ResultSetMetaData metaData = rs.getMetaData();
        int columnCount = metaData.getColumnCount();

        // 해당 줄의 칸(Column) 단위로 반복합니다.
        for (int i = 1; i <= columnCount; i++) {
            row.put(metaData.getColumnLabel(i), rs.getObject(i));
        }
        return row;
    }

    public LocalDateTime selectDatetime(String sql, Object... params) {
        logSql(sql);
        return selectOne(LocalDateTime.class, sql, params);
    }

    public Long selectLong(String sql, Object... params) {
        logSql(sql);
        return selectOne(Long.class, sql, params);
    }

    public List<Long> selectLongs(String sql, Object... params) {
        return selectList(Long.class, sql, params);
    }

    public String selectString(String sql, Object... params) {
        logSql(sql);
        return selectOne(String.class, sql, params);
    }

    public Boolean selectBoolean(String sql, Object... params) {
        logSql(sql);
        return selectOne(Boolean.class, sql, params);
    }

    // 단일 행, 단일 열의 결과값을 지정한 타입(cls)으로 반환하는 범용 조회 메서드
    public <T> T selectOne(Class<T> cls, String sql, Object... params) {
        Connection connection = null;
        try {
            connection = getConnection();
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                for (int i = 0; i < params.length; i++) {
                    stmt.setObject(i + 1, params[i]);
                }
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        Object value = rs.getObject(1);
                        if (value == null) return null;

                        // 유연한 숫자 및 논리 타입 캐스팅 가드
                        if (cls.isInstance(value)) return cls.cast(value);
                        if (cls == Long.class || cls == long.class) {
                            if (value instanceof Number) return (T) Long.valueOf(((Number) value).longValue());
                        }
                        if (cls == Integer.class || cls == int.class) {
                            if (value instanceof Number) return (T) Integer.valueOf(((Number) value).intValue());
                        }
                        if (cls == Boolean.class || cls == boolean.class) {
                            if (value instanceof Number) return (T) Boolean.valueOf(((Number) value).intValue() != 0);
                        }
                        return cls.cast(value);
                    }
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnection(connection); // 트랜잭션 도중 커넥션 조기 폐쇄 방어
        }
        return null;
    }

    public <T> List<T> selectList(Class<T> cls, String sql, Object... params) {
        List<T> list = new ArrayList<>();
        Connection connection = null;
        try {
            connection = getConnection();
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                for (int i = 0; i < params.length; i++) {
                    stmt.setObject(i + 1, params[i]);
                }
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        Object value = rs.getObject(1);
                        if (value == null) {
                            list.add(null);
                            continue;
                        }
                        if (cls.isInstance(value)) {
                            list.add(cls.cast(value));
                        } else if (cls == Long.class || cls == long.class) {
                            list.add((T) Long.valueOf(((Number) value).longValue()));
                        } else if (cls == Integer.class || cls == int.class) {
                            list.add((T) Integer.valueOf(((Number) value).intValue()));
                        } else if (cls == Boolean.class || cls == boolean.class) {
                            list.add((T) Boolean.valueOf(((Number) value).intValue() != 0));
                        } else {
                            list.add(cls.cast(value));
                        }
                    }
                }
            }
            return list;
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnection(connection);
        }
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
            Connection conn = DriverManager.getConnection(url, user, password);
            conn.setAutoCommit(false); // 수동 커밋 모드로 전환 (트랜잭션 시작)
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
                conn.commit(); // 현재 쓰레드의 커넥션에 '확정' 명령을 내림
                conn.close();  // 일을 다 마쳤으니 커넥션을 진짜로 닫음
            } catch (SQLException e) {
                throw new RuntimeException(e);
            } finally {
                connectionContext.remove(); // 다음 작업을 위해 보관함 비우기 (필수!)
            }
        }
    }
}
