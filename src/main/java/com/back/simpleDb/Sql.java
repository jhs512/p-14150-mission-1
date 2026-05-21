package com.back.simpleDb;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.LinkedHashMap;

public class Sql {
    private SimpleDb simpleDb;
    private StringBuilder sb;
    List<Object> params;

    public Sql(SimpleDb simpleDb) {
        this.simpleDb = simpleDb;
        this.sb = new StringBuilder();
        this.params = new ArrayList<>();
    }

    // 파라미터를 순서대로 바인딩해주는 공용 헬퍼
    private void bindParameters(PreparedStatement stmt) throws
            SQLException {
        for (int i = 0; i < params.size(); i++) {
            stmt.setObject(i + 1, params.get(i));
        }
    }

    // 트랜잭션 중이 아닐 때만 안전하게 커넥션을 닫아주는 공용 헬퍼
    private void closeConnectionIfNotInTransaction(Connection conn) {
        if (conn != null && !simpleDb.isInTransaction()) {
            simpleDb.closeConnection(conn);
        }
    }

    // 단순 SQL 실행용 (SimpleDb.run 위임용)
    public void execute() {
        String sql = sb.toString().trim();
        Connection conn = null;
        try {
            conn = simpleDb.getConnection();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                bindParameters(stmt);
                stmt.execute();
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnectionIfNotInTransaction(conn);
        }
    }

    public long insert() {
        String sql = sb.toString().trim();
        Connection conn = null;
        try {
            conn = simpleDb.getConnection();
            try (PreparedStatement stmt = conn.prepareStatement(sql,
                    Statement.RETURN_GENERATED_KEYS)) {
                bindParameters(stmt);
                stmt.executeUpdate();
                try (ResultSet rs = stmt.getGeneratedKeys()) {
                    if (rs.next()) {
                        return rs.getLong(1);
                    }
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnectionIfNotInTransaction(conn);
        }
        return -1;
    }

    public int update() {
        String sql = sb.toString().trim();
        Connection conn = null;
        try {
            conn = simpleDb.getConnection();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                bindParameters(stmt);
                return stmt.executeUpdate();
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnectionIfNotInTransaction(conn);
        }
    }

    public int delete() {
        return update();
    }

    public Sql append(String sql, Object... params) {
        sb.append(sql).append(" ");
        Collections.addAll(this.params, params);

        return this;
    }

    public Sql appendIn(String sql, Object... params) {
        if (params == null || params.length == 0) {
            return this;
        }

        // 배열이나 리스트가 인자로 들어왔을 경우를 대비한 '펼치기' 로직
        Object[] actualParams;
        if (params.length == 1 && params[0] instanceof Object[]) {
            actualParams = (Object[]) params[0];
        } else if (params.length == 1 && params[0] instanceof List) {
            actualParams = ((List<?>) params[0]).toArray();
        } else {
            actualParams = params;
        }

        int count = actualParams.length;

        // Stream을 사용하여 ?, ?, ? 형태의 문자열 생성
        String placeholders = Stream.generate(() -> "?")
                .limit(count)
                .collect(Collectors.joining(", "));

        // SQL 문장에서의 ?를 위에서 만든 placeholders로 치환
        String replacedSql = sql.replace("?", placeholders);

        // 결과 저장
        sb.append(replacedSql).append(" ");
        Collections.addAll(this.params, actualParams);

        return this;
    }

    public List<Map<String, Object>> selectRows() {
        String sql = sb.toString().trim();
        List<Map<String, Object>> rows = new ArrayList<>();
        Connection conn = null;
        try {
            conn = simpleDb.getConnection();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                bindParameters(stmt);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        rows.add(rowToMap(rs));
                    }
                }
            }
            return rows;
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnectionIfNotInTransaction(conn);
        }
    }

    public <T> List<T> selectRows(Class<T> cls) {
        String sql = sb.toString().trim();
        List<T> rows = new ArrayList<>();
        Connection conn = null;
        try {
            conn = simpleDb.getConnection();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                bindParameters(stmt);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        T row = mapRowToEntity(rs, cls);
                        rows.add(row);
                    }
                }
            }
            return rows;
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            closeConnectionIfNotInTransaction(conn);
        }
    }

    public Map<String, Object> selectRow() {
        List<Map<String, Object>> rows = selectRows();
        return rows.isEmpty() ? null : rows.get(0);
    }

    public <T> T selectRow(Class<T> cls) {
        List<T> rows = selectRows(cls);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public LocalDateTime selectDatetime() {
        return selectOne(LocalDateTime.class);
    }

    public Long selectLong() {
        return selectOne(Long.class);
    }

    public String selectString() {
        return selectOne(String.class);
    }

    public Boolean selectBoolean() {
        return selectOne(Boolean.class);
    }

    public List<Long> selectLongs() {
        return selectList(Long.class);
    }

    // 단일 행, 단일 열의 결과값을 지정한 타입(cls)으로 반환하는 범용조회 메서드
    public <T> T selectOne(Class<T> cls) {
        String sql = sb.toString().trim();
        Connection conn = null;
        try {
            conn = simpleDb.getConnection();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                bindParameters(stmt);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        Object value = rs.getObject(1);
                        if (value == null) return null;

                        if (cls.isInstance(value)) return cls.cast(value);
                        if (cls == Long.class || cls == long.class) {
                            if (value instanceof Number) return (T) Long.
                                    valueOf(((Number) value).longValue());
                        }
                        if (cls == Integer.class || cls == int.class) {
                            if (value instanceof Number) return (T)
                                    Integer.valueOf(((Number) value).intValue());
                        }
                        if (cls == Boolean.class || cls == boolean.class)
                        {
                            if (value instanceof Number) return (T)
                                    Boolean.valueOf(((Number) value).intValue() != 0);
                        }
                        return cls.cast(value);
                    }
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        } finally {
            closeConnectionIfNotInTransaction(conn);
        }
        return null;
    }

    // 단일 열 다중 행 조회 헬퍼
    public <T> List<T> selectList(Class<T> cls) {
        String sql = sb.toString().trim();
        List<T> list = new ArrayList<>();
        Connection conn = null;
        try {
            conn = simpleDb.getConnection();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                bindParameters(stmt);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        Object value = rs.getObject(1);
                        if (value == null) {
                            list.add(null);
                            continue;
                        }
                        if (cls.isInstance(value)) {
                            list.add(cls.cast(value));
                        } else if (cls == Long.class || cls == long.
                                class) {
                            list.add((T) Long.valueOf(((Number) value).
                                    longValue()));
                        } else if (cls == Integer.class || cls == int.
                                class) {
                            list.add((T) Integer.valueOf(((Number) value).
                                    intValue()));
                        } else if (cls == Boolean.class || cls == boolean.
                                class) {
                            list.add((T) Boolean.valueOf(((Number) value).
                                    intValue() != 0));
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
            closeConnectionIfNotInTransaction(conn);
        }
    }

    // --- 맵핑 헬퍼 로직 (기존 사용자가 작성한 리플렉션 코드와 완전동일) ---
    private <T> T mapRowToEntity(ResultSet rs, Class<T> cls) throws
            Exception {
        T instance = cls.getDeclaredConstructor().newInstance();
        ResultSetMetaData metaData = rs.getMetaData();
        int columnCount = metaData.getColumnCount();

        for (int i = 1; i <= columnCount; i++) {
            String columnName = metaData.getColumnLabel(i);
            Object value = rs.getObject(i);
            try {
                Field field = cls.getDeclaredField(columnName);
                field.setAccessible(true);

                if (value != null) {
                    Class<?> fieldType = field.getType();

                    if (value instanceof java.sql.Timestamp && fieldType
                            == LocalDateTime.class) {
                        value = ((java.sql.Timestamp) value).
                                toLocalDateTime();
                    }

                    if (value instanceof Number) {
                        Number num = (Number) value;
                        if (fieldType == Long.class || fieldType == long.
                                class) {
                            value = num.longValue();
                        } else if (fieldType == Integer.class ||
                                fieldType == int.class) {
                            value = num.intValue();
                        } else if (fieldType == Double.class || fieldType
                                == double.class) {
                            value = num.doubleValue();
                        }
                    }
                }
                field.set(instance, value);
            } catch (NoSuchFieldException e) {
                continue;
            }
        }
        return instance;
    }

    private Map<String, Object> rowToMap(ResultSet rs) throws
            SQLException {
        Map<String, Object> row = new LinkedHashMap<>();
        ResultSetMetaData metaData = rs.getMetaData();
        int columnCount = metaData.getColumnCount();

        for (int i = 1; i <= columnCount; i++) {
            row.put(metaData.getColumnLabel(i), rs.getObject(i));
        }
        return row;
    }

}
