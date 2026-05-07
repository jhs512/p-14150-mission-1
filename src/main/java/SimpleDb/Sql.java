package SimpleDb;

import com.back.simpleDb.Article;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

public class Sql {

    String cmd;
    Connection conn;
    List<Object> args;

    Sql(Connection conn) {
        this.conn = conn;
        cmd = "";
        args = new ArrayList<Object>();
    }

    public PreparedStatement getStatement(String cmd, Object... a) {
        PreparedStatement stmt;
        try {
            stmt = conn.prepareStatement(cmd);
            for (int i = 0; i < a.length; i++) {
                if (a[i].getClass() == String.class) {
                    stmt.setString(i + 1, a[i].toString());
                    continue;
                }
                if (a[i].getClass() == Integer.class) {
                    stmt.setInt(i + 1, (int) a[i]);
                    continue;
                }
                if (a[i].getClass() == Long.class) {
                    stmt.setLong(i + 1, (long) a[i]);
                    continue;

                }
                if (a[i].getClass() == Boolean.class) {
                    stmt.setBoolean(i + 1, (boolean) a[i]);
                    continue;
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
        return stmt;
    }

    public void run(String cmd, Object[] a) {

        try {
            getStatement(cmd, a).execute();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public Sql append(String insertIntoArticle) {
        cmd += insertIntoArticle + " ";
        return this;
    }

    public Sql append(String s, Object... a) {
        cmd += s + " ";
        args.addAll(toFlatten(a));

        return this;
    }

    public int execute() {
        try {
            return getStatement(cmd.trim(), args.toArray()).executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public int update() {
        return execute();
    }

    public int delete() {
        return execute();

    }

    public long insert() {
        return execute();
    }

    private ResultSet executeQuery() throws SQLException {
        Statement sql = getStatement(cmd, args.toArray());
        return getStatement(cmd, args.toArray()).executeQuery();
    }

    public List<Map<String, Object>> selectRows() {
        List<Map<String, Object>> selectRows;
        try (ResultSet queryRet = executeQuery()) {
            selectRows = new ArrayList<>();

            while (queryRet.next()) {
                Map<String, Object> selectRow = new HashMap<>();
                for (int j = 0; j < queryRet.getMetaData().getColumnCount(); j++) {
                    selectRow.put(queryRet.getMetaData().getColumnName(j + 1),
                            queryRet.getObject(j + 1));
                }
                selectRows.add(selectRow);
            }

            return selectRows;
        }
        catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public List<Article> selectRows(Class<Article> articleClass) {
        try (ResultSet queryRet = executeQuery()) {
            List<Article> ret = new ArrayList<>();

            while (queryRet.next()) {
                Article article;
                article = new Article();
                article.setId(queryRet.getLong(1));
                article.setTitle(queryRet.getString("title"));
                article.setBody(queryRet.getString("body"));
                article.setCreatedDate(queryRet.getTimestamp("createdDate").toLocalDateTime());
                article.setModifiedDate(queryRet.getTimestamp("modifiedDate").toLocalDateTime());
                article.setBlind(queryRet.getBoolean("isBlind"));
                ret.add(article);
            }

            return ret;
        }
        catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public Map<String, Object> selectRow() {
        return selectRows().getFirst();
    }

    public Article selectRow(Class<Article> articleClass) {
        return selectRows(articleClass).getFirst();
    }

    public LocalDateTime selectDatetime() {
        try (ResultSet queryRet = executeQuery()) {
            queryRet.next();
            return queryRet.getTimestamp(1).toLocalDateTime();
        }
        catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public Long selectLong() {
        try (ResultSet queryRet = executeQuery()) {
            queryRet.next();
            return queryRet.getLong(1);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public List<Long> selectLongs() {
        try (ResultSet queryRet = executeQuery()) {
            List<Long> selectLongs = new ArrayList<>();
            while (queryRet.next()) {
                selectLongs.add(queryRet.getLong(1));
            }
            return selectLongs;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }


    public String selectString() {
        try (ResultSet queryRet = executeQuery()) {
            queryRet.next();
            return queryRet.getString(1);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public Boolean selectBoolean() {

        try (ResultSet queryRet = executeQuery()) {
            queryRet.next();
            return queryRet.getBoolean(1);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private List<Object> toFlatten(Object... a) {

        List<Object> args = new ArrayList<>();
        for (Object object : a) {
            if (!object.getClass().isArray()) {
                args.add(object);
                continue;
            }
            Object[] arr = (Object[]) object;
            args.addAll(Arrays.asList(arr));

        }
        return args;
    }

    public Sql appendIn(String s, Object... a) {
        StringBuilder replace = new StringBuilder();
        List<Object> args = toFlatten(a);
        replace.append("?,".repeat(args.size()));
        replace.delete(replace.length() - 1, replace.length());
        s = s.replaceFirst("\\?", replace.toString());

        return this.append(s, args.toArray());
    }
}
