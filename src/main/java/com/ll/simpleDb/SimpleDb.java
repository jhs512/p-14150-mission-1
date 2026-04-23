package com.ll.simpleDb;


import java.net.CookieHandler;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.Queue;

public class SimpleDb {

    private final String user;
    private final String url;
    private final String password;
    private final String dbName;
    private boolean devMode;
    private HashMap<Sql,Connection> connectionMap;

    private Connection transactionCon;
    private boolean checkTransaction;
    private boolean checkUsed;
    SimpleDb(String host, String user, String password, String dbName )
    {
        this.user = user;
        this.password = password;
        this.dbName = dbName;
        this.url = String.format("jdbc:mysql://%s:3306/%s?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Seoul", host, dbName);

        this.connectionMap = new HashMap<>();
        this.checkTransaction =false;
        this.checkUsed = false;
    }

    Connection getConnection()
    {
        try{
            if(this.transactionCon!=null && checkTransaction && !checkUsed)
            {
                checkUsed = true;
                return this.transactionCon;
            }
            return DriverManager.getConnection(url, user, password);
        }
        catch(SQLException e)
        {
            throw new RuntimeException(e.getMessage().toString());
        }
    }


    Connection getConnection(Sql sqlInst)
    {
        connectionMap.put(sqlInst, getConnection());
        return connectionMap.get(sqlInst);
    }


    void run(String sql, Object... params)
    {
        try (Connection conn =getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            for(int i=0; i<params.length; i++)
            {
                ps.setObject(i+1, params[i]);
            }
            ps.execute();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    void setDevMode(boolean mode)
    {
        this.devMode = mode;
    }

    Sql genSql()  {
        Sql answer = new Sql(this);
        return answer;
    }

    void startTransaction() {
        checkTransaction = true;
        this.transactionCon = getConnection();
        try {
            // Auto Commit 끄기
            transactionCon.setAutoCommit(false);// ← 이게 트랜잭션 시작
            // 격리 수준 설정
            transactionCon.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    void rollback()
    {
        try{
            transactionCon.rollback();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
        finally{
            checkUsed = false;
            checkTransaction = false;
            close();
        }
    }

    void commit()
    {
        try{
            transactionCon.commit();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
        finally {
            checkUsed = false;
            checkTransaction = false;
            close();
        }
    }

    void close()
    {
        try{
            if(transactionCon!=null && !transactionCon.isClosed() && !checkUsed && !checkTransaction){
                transactionCon.setAutoCommit(true);
                transactionCon.close();
                transactionCon = null;
            }
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    void close(Sql sqlInst)
    {
        try
        {
            Connection curConn = connectionMap.get(sqlInst);
            if(curConn.equals(this.transactionCon))close();
            else if(curConn!=null&&!curConn.isClosed())curConn.close();
            connectionMap.remove(sqlInst);
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }
}
