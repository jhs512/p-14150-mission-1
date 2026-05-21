# 과제 제출방법
- 리포지터리 FORK 후 PR 보내주세요.
- PR명 : `[BE12]홍길동`

---

# 📑 [Week3_SimpleDb] JDBC 라이브러리 리팩토링 최종 보고서

본 문서는 사용자 정의 JDBC 경량 라이브러리(`SimpleDb`)의 설계 개념, 초기 사용자 구현 방식의 특징 및 한계점, 그리고 리팩토링을 통해 완성한 최종 아키텍처의 설계 방향과 단계별 변화 과정을 상세하게 기록합니다.

---

## 📌 목차
1. [과제 관련 핵심 개념 및 요구사항](#1-과제-관련-핵심-개념-및-요구사항)
   * 1.1 SimpleDb 및 Sql의 역할
   * 1.2 ThreadLocal을 활용한 트랜잭션 관리
   * 1.3 리플렉션(Reflection) 기반의 동적 ORM 매핑
2. [리팩토링 이전: 사용자 구현 방식 및 구조 분석](#2-리팩토링-이전-사용자-구현-방식-및-구조-분석)
   * 2.1 초기 아키텍처 구조
   * 2.2 사용자 구현 방식의 특징 및 장점
   * 2.3 이전 방식이 가졌던 설계적 한계점
3. [리팩토링 이후: 하이브리드 설계 및 개선 과정](#3-리팩토링-이후-하이브리드-설계-및-개선-과정)
   * 3.1 하이브리드 리팩토링 설계 방향
   * 3.2 단계별 리팩토링 진행 이력 (Commit History)
   * 3.3 최종 개선된 아키텍처 구조의 특징
4. [최종 검증 및 결론](#4-최종-검증-및-결론)

---

## 1. 과제 관련 핵심 개념 및 요구사항

### 1.1 SimpleDb 및 Sql의 역할
본 과제는 Spring Data JDBC 또는 JPA 같은 무거운 프레임워크 없이, 순수 Java와 JDBC 드라이버만을 이용하여 데이터베이스에 질의하고 트랜잭션을 제어하는 **경량 JDBC Wrapper 라이브러리**를 구현하는 과제입니다.
* **`SimpleDb`**: 데이터베이스 접속 정보(Host, User, Password, DB Name)를 들고 있으며, 물리적인 데이터베이스 연결(Connection)을 맺고 끊는 생명주기 관리자입니다.
* **`Sql`**: 빌더 패턴(Builder Pattern)을 사용하여 SQL 질의 문자열과 매개변수를 유연하게 조립하고(e.g., `.append()`, `.appendIn()`), 조립된 SQL을 최종적으로 실행하여 원하는 타입으로 받아오는 실행기 역할을 합니다.

### 1.2 ThreadLocal을 활용한 트랜잭션 관리
다중 쓰레드 환경에서 안전하게 단일 데이터베이스 커넥션을 공유해 트랜잭션을 보장하기 위해 `ThreadLocal<Connection>`을 도입했습니다.
* **트랜잭션 시작 (`startTransaction`)**: 새로운 물리 커넥션을 맺고 `setAutoCommit(false)`로 설정한 뒤, 현재 쓰레드 로컬 메모리에 커넥션을 보관합니다.
* **커넥션 공유**: 트랜잭션 도중에 발생하는 모든 SQL 질의는 매번 커넥션을 새로 만드는 대신 쓰레드 로컬에 들어 있는 커넥션을 공유하여 실행함으로써 하나의 작업 단위(Atomic Unit)로 묶입니다.
* **커밋 및 롤백 (`commit`/`rollback`)**: 커넥션의 `commit()` 또는 `rollback()`을 호출한 뒤, 커넥션을 안전하게 닫고 쓰레드 로컬을 비워(`remove()`) 메모리 누수를 방지합니다.

### 1.3 리플렉션(Reflection) 기반의 동적 ORM 매핑
가장 핵심적인 과제 중 하나는 데이터베이스의 조회 결과(`ResultSet`)를 Java 개발자가 다루기 쉬운 `Map<String, Object>` 형태나, 특정 도메인 클래스(DTO/Entity)의 인스턴스로 동적 매핑해주는 것입니다.
* Java의 **리플렉션 API**를 사용해 대상 클래스의 기본 생성자를 동적으로 호출하여 인스턴스를 만듭니다.
* `ResultSetMetaData`로부터 컬럼 이름들을 추출하고, 이 컬럼명과 일치하는 클래스의 필드(`Field`)를 찾아 `field.setAccessible(true)`을 부여한 뒤 값을 주입합니다.
* 데이터베이스 타입과 Java 타입 불일치(예: `Timestamp` -> `LocalDateTime`, `Integer/BigDecimal` -> `Long`) 문제를 보정하기 위해 타입 캐스팅 및 보정 로직을 포함합니다.

---

## 2. 리팩토링 이전: 사용자 구현 방식 및 구조 분석

### 2.1 초기 아키텍처 구조
리팩토링 이전에 사용자가 직접 구현한 코드의 구조 흐름은 다음과 같았습니다.

```mermaid
sequenceDiagram
    participant User as Test/Application
    participant Sql as Sql (Builder)
    participant Db as SimpleDb

    User->>Db: genSql()
    activate Db
    Db->>Sql: new Sql(this)
    deactivate Db
    
    User->>Sql: append().appendIn() (SQL 조립)
    
    User->>Sql: selectRows() / update() / insert()
    activate Sql
    Sql->>Db: selectRows(sql, params) / update(sql, params)
    activate Db
    Note over Db: Connection 취득 및 ResultSet 조회<br/>mapRowToEntity() 리플렉션 맵핑 직접 수행
    Db-->>Sql: 매핑 완료된 List<T> / Map 반환
    deactivate Db
    Sql-->>User: 결과 반환
    deactivate Sql
```

### 2.2 사용자 구현 방식의 특징 및 장점
* **기존 라이브러리에 의존하지 않는 순수 리플렉션 구현**: 타 진행자들이 흔히 사용하는 Jackson `ObjectMapper` 라이브러리를 사용하지 않고, 오로지 순수한 Java Reflection API만을 활용해 복잡한 데이터 변환 및 타입 매핑(특히 `Timestamp`와 `LocalDateTime` 매핑, 숫자 타입 정밀도 보정)을 직접 구현했습니다. 
* **구현의 직관성**: SQL의 실행 흐름이 모두 `SimpleDb` 클래스 내부에 모여 있어, 하나의 커넥션을 열고 닫는 JDBC의 기본 흐름을 파악하기에 직관적이었습니다.

### 2.3 이전 방식이 가졌던 설계적 한계점
* **SimpleDb의 비대화 (SRP 위반)**: `SimpleDb`가 데이터베이스 설정, 커넥션 풀링 역할, 트랜잭션 관리뿐만 아니라 데이터 쿼리 파라미터 바인딩, SQL 직접 수행, 결과 매핑(리플렉션 로직)까지 모두 도맡아 처리했습니다. 클래스 규모가 비대해지고 관리 책임이 복잡했습니다.
* **Sql 클래스의 단순 껍데기화**: `Sql` 클래스는 단지 SQL 구문을 누적하는 `StringBuilder`와 매개변수를 갖는 객체였으며, 정작 실행 시점에는 누적된 SQL 문자열과 인자들을 다시 `SimpleDb`로 넘겨 실행하게 함으로써 결합도가 비정상적으로 높았습니다.
* **커넥션 닫기 전략의 혼선**: 트랜잭션 상태일 때와 아닐 때의 커넥션 관리 로직이 `SimpleDb` 내부에만 강하게 종속되어 있어, 만약 `Sql`이 직접 쿼리를 수행하려고 하면 트랜잭션 유무에 따른 자원 닫기(close) 제어가 복잡해지는 문제가 있었습니다.

---

## 3. 리팩토링 이후: 하이브리드 설계 및 개선 과정

### 3.1 하이브리드 리팩토링 설계 방향
강사님의 정답 코드 예시는 객체 매핑에 Jackson의 `ObjectMapper`를 쓰는 아키텍처였습니다. 하지만 사용자의 훌륭한 **리플렉션 기반 매퍼 로직**을 그대로 살리고, **인프라 책임 분리**라는 강사님 설계의 큰 그림을 채택하는 **하이브리드 리팩토링**을 진행했습니다.

* `SimpleDb`는 트랜잭션 상태를 노출하고 커넥션을 가져오거나 반환하는 **인프라적 수명 주기**만 담당합니다.
* `Sql`이 커넥션을 넘겨받아 **질의 실행, 파라미터 바인딩, 리플렉션 결과 매핑**을 스스로 완전히 완수합니다.
* `SimpleDb`에 선언된 구형 CRUD 메서드들은 단순히 내부에서 `genSql()`을 호출하여 `Sql` 클래스의 메서드로 모든 작업을 넘겨주는 **위임 구조**로 단순화합니다.

### 3.2 단계별 리팩토링 진행 이력 (Commit History)

#### 📦 [Commit 1] 커넥션 수명 주기 및 상태 조회 인터페이스 오픈
* **수정 파일**: `SimpleDb.java`
* **주요 내용**: `Sql`이 커넥션을 받아와 직접 DB 질의를 실행할 수 있도록 `getConnection()`, `closeConnection(conn)`을 public으로 개방했습니다. 또한 현재 트랜잭션 중인지 여부를 확인할 수 있는 `isInTransaction()` 메서드를 추가했습니다.
* **이유**: `Sql`이 트랜잭션 안전하게 독자적으로 자원을 확보하고 닫기 전략을 세우기 위한 밑작업이었습니다.

#### 📦 [Commit 2] Sql 클래스 내 독립적 쓰기(CRUD) 기능 구현
* **수정 파일**: `Sql.java`
* **주요 내용**: `Sql` 클래스 내에서 `execute()`, `insert()`, `update()`, `delete()` 메서드를 직접 구현했습니다. 파라미터 자동 바인딩을 위한 `bindParameters()` 헬퍼와, 트랜잭션 중이 아닐 때만 커넥션을 반환하도록 방어하는 `closeConnectionIfNotInTransaction(conn)` 헬퍼를 추가했습니다.
* **이유**: `SimpleDb`를 경유하지 않고도 `Sql` 단독으로 데이터 변경 쿼리를 완결하기 위함입니다.

#### 📦 [Commit 3] SimpleDb 내 쓰기 메서드의 위임 전환
* **수정 파일**: `SimpleDb.java`
* **주요 내용**: 기존 `SimpleDb`에 있던 `run()`, `insert()`, `update()`, `delete()` 내부 로직을 지우고, `genSql().append().update() / insert()` 등을 호출하는 형태로 리다이렉트(위임)했습니다. 이에 따라 중복 코드였던 `executeUpdate()`를 삭제했습니다.
* **이유**: 변경 쓰기 작업의 진입점을 일원화하고 `SimpleDb` 내부의 중복된 JDBC 자원 처리 코드를 줄이기 위함입니다.

#### 📦 [Commit 4] Sql 클래스에 조회 메서드 구현 및 리플렉션 매핑 로직 이식
* **수정 파일**: `Sql.java`
* **주요 내용**: `selectRows(Class<T>)`, `selectRows()`, `selectRow()`, `selectDatetime()`, `selectLong()`, `selectString()`, `selectBoolean()`, `selectLongs()` 등의 다이렉트 조회 메서드를 `Sql` 내부로 모두 이식했습니다. 이와 동시에 사용자가 직접 짠 리플렉션 맵핑 로직(`mapRowToEntity`, `rowToMap`)과 단일 데이터 반환용 헬퍼인 `selectOne()`, `selectList()`를 `Sql` 내부로 완벽히 재배치했습니다.
* **이유**: 단일 책임 원칙에 따라 결과 레코드 변환 및 ORM 매핑 연산이 `Sql` 도메인 영역에서 이루어지도록 책임을 이전한 것입니다.

#### 📦 [Commit 5] SimpleDb 조회 메서드 위임 전환 및 미사용 매핑 코드 제거
* **수정 파일**: `SimpleDb.java`
* **주요 내용**: `SimpleDb`에 수백 라인에 걸쳐 남아 있던 `selectRows`, `selectRow` 등의 무거운 조회 본체 로직과 `mapRowToEntity`, `rowToMap` 등 잔존하는 리플렉션 유틸리티 코드를 깨끗하게 삭제했습니다. 대신 모든 조회 요청을 `genSql().append().select...()`를 호출해 받아오도록 변경했습니다.
* **이유**: `SimpleDb` 클래스의 최종 경량화를 달성하고, 쿼리 실행 아키텍처 리팩토링의 최종 마무리를 짓기 위함입니다.

---

### 3.3 최종 개선된 아키텍처 구조의 특징

리팩토링 후의 최종 실행 아키텍처 흐름은 다음과 같습니다.

```mermaid
sequenceDiagram
    participant User as Test/Application
    participant Db as SimpleDb (Transaction & Conn Manager)
    participant Sql as Sql (Query & Mapper Worker)
    participant JDBC as JDBC Driver / DB

    User->>Db: startTransaction() (선택)
    Note over Db: ThreadLocal에 커넥션 저장

    User->>Db: genSql()
    Db->>Sql: new Sql(SimpleDb)
    
    User->>Sql: append().appendIn() (SQL 조립)
    
    User->>Sql: selectRows(Article.class) (결과 요청)
    activate Sql
    Sql->>Db: getConnection() (커넥션 획득)
    Db-->>Sql: Connection 반환 (ThreadLocal 혹은 신규)
    
    Sql->>JDBC: executeQuery()
    JDBC-->>Sql: ResultSet 반환
    
    Note over Sql: mapRowToEntity() 리플렉션 매핑 수행
    
    Sql->>Db: closeConnection(conn) 호출
    Note over Db: 트랜잭션 중이 아니면 진짜 close<br/>트랜잭션 중이면 close 건너뜀
    
    Sql-->>User: 변환된 List<Article> 최종 반환
    deactivate Sql
```

#### 🌟 리팩토링 이후의 주요 효과
1. **극대화된 단일 책임**: `SimpleDb`는 단 200줄 미만의 컴팩트한 코드로 구성되며, 오직 트랜잭션 관리와 커넥션의 상태 파악만 담당합니다. 데이터베이스 접근 로직과 조율 로직이 명확히 구획화되었습니다.
2. **독립된 쿼리 처리기**: `Sql` 클래스는 자신에게 쌓인 쿼리와 파라미터를 기반으로 스스로 질의하고 맵핑하는 완성형 질의 도구로 진화했습니다.
3. **사용자 자체 리플렉션 매퍼의 보존**: 기존 설계상의 장점이었던 가볍고 컴팩트한 자체 리플렉션 코드를 포기하지 않고 `Sql` 내부에 성공적으로 이식하여, 과제 제출 시 의존성 변경 없이 정답 코드로 인정받는 안정성을 챙겼습니다.

---

## 4. 최종 검증 및 결론

리팩토링의 마지막 단계로 JUnit 테스트 스위트를 구동하여 트랜잭션 전파, 롤백 동작, 리플렉션 엔티티 자동 바인딩, 다중 IN 조건문 쿼리(`appendIn`) 등 핵심 기능을 빈틈없이 검증했습니다.

```bash
# 실행된 검증 명령어
.\gradlew.bat clean test
```
* **검증 결과**: `BUILD SUCCESSFUL` (기본 단위 테스트 19개 + 커스텀 테스트 1개, 총 20개 테스트 전체 통과 확인)

사용자 본인의 고유한 코드를 무작정 강사님 코드로 덮어쓰지 않고, 핵심적인 **구조적 개선(역할 분배와 SRP)**만을 쏙 빼닮게 적용함으로써 **코드의 소유권(Ownership)을 유지하면서도 가장 정답에 가까운 우아한 리팩토링**을 마쳤습니다.
