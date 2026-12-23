# OGV 백엔드 개발 환경

## IntelliJ에서 실행하기

1. Docker Desktop을 실행하고 엔진이 준비될 때까지 기다린다.
2. IntelliJ에서 이 저장소의 최상위 OGV 폴더를 연다. Gradle 프로젝트가 표시되지 않으면 Gradle 창에서 `backend/build.gradle`을 연결한다. Gradle JVM은 JDK 25를 사용한다.
3. `OgvApplication.java`의 `main` 옆 ▶ 또는 상단의 **OgvApplication** ▶를 누른다. 이 실행 구성은 `backend` 폴더에서 개발용 설정(`local`)으로 시작한다. 운영에 배포할 때는 같은 코드를 사용하고 서버에서 별도의 DB 접속 정보를 지정한다.
4. [상태 확인](http://127.0.0.1:8080/actuator/health)에서 `UP`을 확인한다. [Swagger UI](http://127.0.0.1:8080/swagger-ui.html)와 [OpenAPI 문서](http://127.0.0.1:8080/v3/api-docs)는 로컬에서만 공개한다. 업무 API는 아직 없으므로 목록이 비어 있다. 루트 경로의 401은 기본 접근 차단 결과다.

명령줄을 사용할 때는 `backend`에서 `./gradlew bootRun`으로 같은 구성을 실행한다. 개발 서버는 127.0.0.1의 8080 포트에만 연결한다.

## 데이터와 비밀번호

| 구분 | 개발용 | 테스트용 |
| --- | --- | --- |
| PostgreSQL | Compose 프로젝트 `ogv-local` | Testcontainers가 별도 생성 |
| 접속 | `127.0.0.1:55432` | 임의 포트 |
| DB와 계정 | 둘 다 `ogv_local` | 테스트 전용 |
| 저장 | Docker 볼륨 `ogv-local_pgdata` | 테스트 종료 후 폐기 |

개발용 비밀번호는 `backend/.env`의 `OGV_LOCAL_DB_PASSWORD` 한 항목으로 보관한다. 새 개발 환경에서는 이 파일을 별도로 준비한다. 기존 볼륨이 있다면 파일만 바꿔도 DB에 등록된 비밀번호는 바뀌지 않는다. 접속에 실패하면 먼저 Docker Desktop과 포트, 기존 계정 정보를 확인한다. 기존 데이터를 보존하려면 볼륨을 삭제하지 않는다.

Spring Boot가 Compose에서 DB 접속 정보를 가져온다. 개발 서버를 종료해도 DB는 유지된다. 필요할 때 `backend`에서 `docker compose stop postgres`로 중지할 수 있다. 다시 OgvApplication을 실행하면 같은 볼륨으로 시작한다.

## 검증과 변경

- `./gradlew test`로 격리된 PostgreSQL에서 초기화, 세션 저장, 문서 접근 범위, 기본 접근 차단을 확인한다. Docker가 필요하며 개발용 비밀번호는 사용하지 않는다.
- `./gradlew build`는 테스트와 실행 파일 생성을 함께 수행한다.
- Flyway가 `src/main/resources/db/migration`의 SQL을 적용한다. V1은 Spring Session JDBC 테이블 전용이다. 이미 적용한 SQL은 보존하고 다음 번호로 변경을 추가한다. Hibernate는 구조를 검증한다.
- 로컬 이외에는 Compose와 Swagger가 꺼져 있다. 실행 JAR에 개발용 비밀번호를 포함하지 않는다. 실제 배포와 소셜 로그인 제공자 등록은 별도 작업이다.
