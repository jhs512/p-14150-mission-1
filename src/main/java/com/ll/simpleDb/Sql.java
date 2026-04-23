package com.ll.simpleDb;

import java.lang.reflect.Field;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

public class Sql {
    private final StringBuilder sb = new StringBuilder();
    private final List<Object> params = new ArrayList<>();
    private final SimpleDb simpleDb;

    Sql(SimpleDb simpleDb) {
        this.simpleDb = simpleDb;
    }

    Sql append(String sql, Object... params) {
        sb.append(sql).append("\n");
        this.params.addAll(Arrays.asList(params));
        return this;
    }

    Sql appendIn(String sql, Object... params) {
        String placeholders = String.join(",", Collections.nCopies(params.length, "?"));
        sb.append(sql.replaceFirst("\\?", placeholders)).append("\n");
        this.params.addAll(Arrays.asList(params));
        return this;
    }

    private PreparedStatement prepare(Connection conn) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(sb.toString());
        for (int i = 0; i < params.size(); i++) {
            ps.setObject(i + 1, params.get(i));
        }
        return ps;
    }

    private PreparedStatement prepareWithKeys(Connection conn) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(
                sb.toString(), Statement.RETURN_GENERATED_KEYS);
        for (int i = 0; i < params.size(); i++) {
            ps.setObject(i + 1, params.get(i));
        }
        return ps;
    }

    long insert() {
        Connection conn = simpleDb.getConnection(this);
        long answer = 0;
        try (PreparedStatement ps = prepareWithKeys(conn)) {
            //삽입한 행 개수
            ps.executeUpdate();
            // 자동으로 생성된 키값
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                answer = rs.getLong(1);
            }
        } catch (SQLException e) {
            throw new RuntimeException("insert 실패", e);
        }
        finally {
            simpleDb.close(this);
        }
        return answer;
    }

    int update() {
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn)) {
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("update 실패", e);
        }finally {
            simpleDb.close(this);
        }
    }

    int delete() {
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn)) {
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("delete 실패", e);
        }
        finally {
            simpleDb.close(this);
        }
    }

    List<Map<String, Object>> selectRows() {
        List<Map<String, Object>> answer = new ArrayList<>();
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn);
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            int columnCount = meta.getColumnCount();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= columnCount; i++)
                    row.put(meta.getColumnLabel(i), rs.getObject(i));
                answer.add(row);
            }
        } catch (SQLException e) {
            throw new RuntimeException("selectRows 실패", e);
        }
        finally {
            simpleDb.close(this);
        }
        return answer;
    }

    <T> List<T> selectRows(Class<T> targetClass) {
        List<T> answer = new ArrayList<>();
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn);
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            int columnCount = meta.getColumnCount();
            while (rs.next()) {
                T obj = targetClass.getDeclaredConstructor().newInstance();
                for (int i = 1; i <= columnCount; i++) {
                    String fieldName = meta.getColumnName(i).toLowerCase();
                    Object value = rs.getObject(i);
                    try {
                        Field field = targetClass.getDeclaredField(fieldName);
                        field.setAccessible(true);
                        field.set(obj, value);
                    } catch (NoSuchFieldException e) {
                        // 매핑 안 되는 컬럼 무시
                    }
                }
                answer.add(obj);
            }
        } catch (SQLException | ReflectiveOperationException e) {
            throw new RuntimeException("selectRows(class) 실패", e);
        }
        finally {
            simpleDb.close(this);
        }
        return answer;
    }

    Map<String, Object> selectRow() {
        Map<String, Object> answer = new LinkedHashMap<>();
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn);
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            if (rs.next()) {
                for (int i = 1; i <= meta.getColumnCount(); i++)
                    answer.put(meta.getColumnName(i), rs.getObject(i));
            }
        } catch (SQLException e) {
            throw new RuntimeException("selectRow 실패", e);
        }
        finally{
            simpleDb.close(this);
        }
        return answer;
    }

    <T> T selectRow(Class<T> targetClass) {
        T answer = null;
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn);
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            if (rs.next()) { // ✅ while → if (단건 조회)
                T obj = targetClass.getDeclaredConstructor().newInstance();
                for (int i = 1; i <= meta.getColumnCount(); i++) { // ✅ <= 수정
                    String fieldName = meta.getColumnName(i).toLowerCase();
                    try {
                        Field field = targetClass.getDeclaredField(fieldName);
                        field.setAccessible(true);
                        field.set(obj, rs.getObject(i));
                    } catch (NoSuchFieldException e) { /* 무시 */ }
                }
                answer = obj;
            }
        } catch (SQLException | ReflectiveOperationException e) {
            throw new RuntimeException("selectRow(class) 실패", e);
        }
        finally {
            simpleDb.close(this);
        }
        return answer;
    }

    LocalDateTime selectDatetime() {
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getObject(1, LocalDateTime.class) : null; // ✅ 타입 안전
        } catch (SQLException e) {
            throw new RuntimeException("selectDatetime 실패", e);
        }
        finally
        {
            simpleDb.close(this);
        }
    }

    Long selectLong() {
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : null;
        } catch (SQLException e) {
            throw new RuntimeException("selectLong 실패", e);
        } finally {
            simpleDb.close(this);
        }
    }

    String selectString() {
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        } catch (SQLException e) {
            throw new RuntimeException("selectString 실패", e);
        } finally {
            simpleDb.close(this);
        }
    }

    Boolean selectBoolean() {
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getBoolean(1) : false;
        } catch (SQLException e) {
            throw new RuntimeException("selectBoolean 실패", e);
        } finally {
            simpleDb.close(this);
        }
    }

    List<Long> selectLongs() {
        List<Long> answer = new ArrayList<>();
        Connection conn = simpleDb.getConnection(this);
        try (PreparedStatement ps = prepare(conn);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) answer.add(rs.getLong(1));
        } catch (SQLException e) {
            throw new RuntimeException("selectLongs 실패", e);
        }finally {
            simpleDb.close(this);
        }
        return answer;
    }
}