# spring-harness · Multi-module Spring Boot

**Java 25 · Spring Boot 4.1 · Gradle 9 · MySQL 8.0**

Codex와 Claude Code가 같은 규칙으로 코드를 작성하고 검증하는 Spring 멀티모듈 템플릿이다.
네 모듈은 업무 API와 업무 테이블 없이 시작한다. [Partner와 외부 연동 예제](example/README.md)는 임시 프로젝트에서만 실행한다.

[검사 흐름](#검사-흐름) · [코드 제한](#코드-제한) · [업무 검증](#실행과-행동-검증) · [MySQL 작업 큐](#mysql-작업-큐와-transactional-outbox) · [공유 캐시](#main-공유-캐시) · [로컬 실행](#로컬-실행) · [빌드 구조](#build-logic-적용-흐름) · [작업 지침](AGENTS.md)

<!-- template:start -->
[**이 템플릿으로 저장소 만들기 →**](https://github.com/new?template_name=spring-boot-multi-module-harness&template_owner=raw-anvil) · [초기화 방법](#새-프로젝트-시작) · [벤치마크](#벤치마크)
<!-- template:end -->

## 검사 흐름

**로컬에서는 변경한 코드를 검사하고, PR에서는 검사기 자체도 검증한다.** Codex와 Claude Code는 같은 Gradle 태스크를 호출한다. 오류가 있으면 Java 검사기가 규칙 ID와 수정 방법을 `build/reports/harness/check.json`에 기록한다.

```mermaid
flowchart TB
  hook["Codex · Claude Code<br/>Stop 훅"] --> diff["미커밋 파일 + 기준 커밋 이후 변경"]
  diff --> agent["agentCheck -Pstop"]
  agent -->|예제 변경| sampleCheck["exampleFastCheck"]
  agent -->|루트 Markdown만 변경| docs["docsCheck"]
  agent -->|루트 코드 변경| fast["fastCheck"]
  manual["직접 실행 · agentCheck"] --> fast
  docs & fast & sampleCheck --> result{"검사 결과"}
  result -->|실패| fix["진단 확인 후 수정"]
  fix --> hook
  result -->|통과| ready["PR 준비"]
  classDef task fill:#DBEAFE,stroke:#2563EB,color:#172554
  classDef retry fill:#FFEDD5,stroke:#EA580C,color:#7C2D12
  classDef done fill:#D1FAE5,stroke:#059669,color:#064E3B
  class agent,docs,fast,sampleCheck task
  class fix retry
  class ready done
```

Stop 훅은 변경이 없거나 이미 한 번 중단한 턴이면 검사를 건너뛴다. 도메인 코드와 문서가 함께 바뀌지 않았을 때의 [문서 알림](#문서-검증)은 검사 결과와 별도로 한 번만 표시한다.

### PR에서 병렬로 실행하는 11개 작업

```mermaid
flowchart TB
  pr["PR · 각 러너에서 Gradle 캐시 복원"] --> app["루트 Gradle · 1개<br/>check · prCheck · verifyApp"]
  pr --> java["JDK 25 · 각 작업에서 Verify.java 직접 실행"]
  java --> sample["예제 검사 · 1개<br/>check"]
  java --> smoke["예제 실행 · 1개<br/>verifyApp"]
  java --> regression["회귀 143건 · 5개<br/>regressionTest"]
  java --> tools["훅과 템플릿 · 3개<br/>harnessTest"]
  app --> a["빌드 · 검사 정책 변경 요약<br/>API 매핑 대조 · MySQL"]
  sample --> b["저장값 · 참조 대상 · 경계값<br/>확장 경계 6건"]
  smoke --> e["Partner API 호출<br/>MySQL 저장 확인"]
  regression --> c["rules 73 · architecture 51<br/>build 11 · db 5 · example 3"]
  tools --> d["Codex · Claude Code<br/>초기화 · 통합 테스트 검사 규칙"]
  a & b & e & c & d --> gate{"최종 check"}
  gate -->|모두 성공| pass["필수 검사 통과"]
  gate -->|실패| fail["병합 차단"]
  classDef job fill:#DBEAFE,stroke:#2563EB,color:#172554
  classDef ok fill:#D1FAE5,stroke:#059669,color:#064E3B
  classDef bad fill:#FFEDD5,stroke:#EA580C,color:#7C2D12
  class app,java,sample,smoke,regression,tools job
  class pass ok
  class fail bad
```

`./gradlew check`는 기본 앱의 정적 검사와 테스트를 실행한다. GitHub의 최종 `check`는 [워크플로](.github/workflows/check.yml)의 11개 작업 결과를 모아 병합 가능 여부를 판단한다.

기본 앱은 루트 Gradle 빌드로 검사한다. 나머지 10개 작업은 JDK 25로 [Verify.java](build-logic/src/main/java/harness/ops/Verify.java)를 실행한다. Gradle Wrapper가 준비한 배포판에서 Tooling API와 Groovy를 읽어 로컬과 같은 Java 검사기를 호출한다. 이렇게 하면 임시 프로젝트 준비 단계에서 루트 빌드를 한 번 더 실행할 필요가 없다. 예제의 `check`와 `verifyApp`은 각각 별도 임시 프로젝트에서 병렬로 실행한다. 예제 통합 테스트는 MySQL 컨테이너를 유지한 채 앱을 재시작해 미전송 요청이 남는지 확인한다. CI에서 프로젝트 이름을 바꾼 뒤에는 새 복사본의 Verify.java로 예제 fastCheck를 실행한다.

빌드 로직의 Kotlin 코드는 Gradle 프로세스 안에서 컴파일한다. API 통합 테스트는 기본 앱에서 최대 2개, 확장 예제에서 최대 3개의 JVM으로 병렬 실행한다.

### 어떤 실수를 어디서 잡나

| 변경 | 검사 | 개발자가 받는 피드백 |
|---|---|---|
| Controller에서 JPA Entity를 사용한다 | Java 컴파일 | API 모듈에서 저장 구현 타입을 볼 수 없다. |
| 컴파일을 통과시키려고 `runtimeOnly`를 `implementation`으로 바꾼다 | `modulesCheck` | 저장 구현을 런타임에만 연결하라는 진단이 나온다. |
| Controller가 RestClient로 외부 서버를 직접 호출한다 | ArchUnit | 외부 호출을 포트와 인프라 구현으로 분리하도록 안내한다. |
| UseCase 테스트가 대상 메서드를 호출하지 않는다 | `verifyTestExecution` | 테스트 바이트코드에 호출이 없는 대상을 알려준다. |
| API를 추가하고 실행 검증에서 빠뜨린다 | `verifyApp` | `API-001`과 함께 누락된 메서드와 경로를 표시한다. |
| 예제의 파트너 단건 조회에서 SQL이 두 번 실행된다 | MySQL 통합 테스트 | 예상한 SQL 1건과 실제 실행 건수가 다르다고 알려준다. |
| 검사기를 수정해 기존 위반이 허용된다 | 회귀 검사 | 기대한 진단이 나오지 않은 사례를 찾을 수 있다. |

> [!NOTE]
> 새 저장소에서는 브랜치 보호에 GitHub Actions의 최종 `check`를 필수로 지정해야 실패한 PR의 병합을 막을 수 있다.

## MySQL 작업 큐와 Transactional Outbox

[상담 초안 예제](example/docs/guides/messaging.md)는 초안 생성과 검토함 전송을 분리한다. **초안 저장과 전송 요청 기록은 함께 커밋한다.** 검토함이 일시적으로 응답하지 않아도 저장한 초안을 그대로 다시 보낼 수 있다. 두 테이블은 확장 예제에서만 생성하며 기본 네 모듈에는 추가하지 않는다.

```mermaid
sequenceDiagram
    participant B as 등록 배치
    participant DB as MySQL
    participant W as 초안 워커
    participant R as 전송 워커
    participant I as 검토함
    B->>DB: ticket_job 등록 (최대 100건)
    W->>DB: 실행 직전 한 건 선점 후 커밋
    W->>W: 트랜잭션 밖에서 고객 조회와 AI 호출
    rect rgb(226, 240, 253)
        Note over DB,W: 한 트랜잭션
        W->>DB: 초안 저장과 작업 완료
        W->>DB: ticket_outbox에 전송 요청 추가
        DB-->>W: 함께 커밋하거나 롤백
    end
    R->>DB: 미전송 요청 한 건 선점 후 커밋
    R->>I: 상담 번호를 멱등 키로 전송
    alt 성공 응답
        R->>DB: sent_at 기록
    else 응답 유실 또는 전송 오류
        R->>DB: 재시도 시각 또는 최종 실패 기록
    end
```

| 장애 상황 | 처리 방식 |
|---|---|
| 두 워커가 같은 작업을 요청한다 | `FOR UPDATE SKIP LOCKED`로 잠긴 행을 건너뛰고 한 건씩 선점한다. |
| 워커가 처리 중 멈춘다 | 60초 후 재선점할 수 있다. 완료와 실패는 유효한 선점 시각과 토큰이 모두 일치할 때만 반영한다. |
| 전송 후 응답이 유실된다 | 같은 키로 재전송한다. 예제 검토함은 상담당 초안 하나를 가정하고 중복 저장을 막는다. |
| 처리에 실패한다 | 30초 뒤부터 재시도할 수 있다. 최초 시도를 포함해 3회 실패하면 최종 실패로 남긴다. |

워커는 Spring 이벤트로 실행한다. 상시 폴링은 없으므로 재시도 시각이 지나면 다음 실행 신호에서 처리한다. `./gradlew exampleCheck`로 Docker에서 [MySQL 통합 테스트](example/extensions/spring-harness-api/src/integrationTest/java/com/rawanvil/harness/ticket/TicketOutboxIntegrationTest.java)를 실행할 수 있다.

## main 공유 캐시

새 PR은 첫 실행부터 `main`에 저장된 Gradle 배포판과 의존성을 복원할 수 있다. 캐시가 적중해도 **11개 작업과 회귀 143건을 모두 실행**한다.

```mermaid
flowchart TB
  push["main에 push · 수동 실행"] --> match{"캐시 키 일치?"}
  match -->|일치| keep["기존 캐시 유지"]
  match -->|부분 일치 또는 없음| build["기본 앱 빌드<br/>check · verifyApp"]
  build -->|성공 시 저장| shared[("main 공유 캐시<br/>Gradle 배포판 · 의존성")]
  keep --> shared
  shared -->|복원| first["새 PR · 첫 실행"]
  shared -->|복원| next["다른 PR · 첫 실행"]
  first & next --> jobs["PR마다 11개 작업 실행<br/>회귀 143건 포함"]
  classDef source fill:#DBEAFE,stroke:#2563EB,color:#172554
  classDef cache fill:#D1FAE5,stroke:#059669,color:#064E3B
  classDef work fill:#FEF3C7,stroke:#D97706,color:#78350F
  class push,first,next source
  class shared cache
  class build,jobs work
```

[공통 액션](.github/actions/gradle/action.yml)은 러너 OS·아키텍처와 Gradle 빌드 파일, 버전 카탈로그, Wrapper 설정의 해시로 키를 만든다. **README만 바꾸면 키가 유지된다.** 각 작업의 GitHub Actions 요약에서 `hit`(정확히 일치), `fallback`(이전 캐시 복원), `miss`(복원 실패)를 확인할 수 있다.

[main 캐시 준비 워크플로](.github/workflows/gradle-cache.yml)는 키가 정확히 일치하지 않을 때만 빌드하고 성공한 결과를 저장한다. 새 저장소나 캐시 만료 직후에는 다운로드 시간이 추가될 수 있다. 이때 PR의 기본 앱 작업이 저장한 캐시는 해당 PR의 재실행에만 쓰인다.

<!-- template:start -->
## 새 프로젝트 시작

1. [Use this template](https://github.com/new?template_name=spring-boot-multi-module-harness&template_owner=raw-anvil)에서 새 저장소를 만들고 기본 브랜치를 복제한다.
2. 새 저장소 루트에서 프로젝트명과 Java 기본 패키지를 지정한다. JDK 25와 Git이 필요하다.

   ```bash
   ./gradlew initProject -PprojectName=order-service -PbasePackage=com.example.orders
   ```

3. JDK 25와 Docker를 준비하고 `./gradlew check`, `./gradlew verifyApp`, `./gradlew regressionTest`로 확인한다. 변경을 검토한 뒤 새 저장소에 커밋한다.

프로젝트명은 영문 소문자로 시작하고 소문자, 숫자와 단어 사이 하이픈을 쓴다. 패키지는 소문자와 숫자로 된 세그먼트를 점으로 잇는다. 기본 예제의 120자 줄 제한에 맞춰 패키지는 61자까지 허용한다.

초기화는 변경 사항이 없는 복사본에서 한 번 실행한다. 네 모듈, 패키지, 테스트, 빌드 규칙과 실행 JAR을 바꾸고 이 안내를 제거한다. 자동 커밋이나 push는 하지 않는다. GitHub origin에서 CODEOWNERS 소유자를 가져온다. 소유자를 확인할 수 없으면 파일을 제거한다. 조직 저장소라면 쓰기 권한이 있는 팀이나 사용자로 변경한다. 브랜치 보호와 훅 승인은 새 저장소에서 따로 설정한다.

## 벤치마크

[PR #24](https://github.com/raw-anvil/spring-boot-multi-module-harness/pull/24)에서 **회귀 143건의 로컬 중앙값은 기본 설정 14.46초, CI와 같은 JVM 옵션 13.28초**였다. 전체 GitHub Actions는 **1분 53초**에 통과했다. 로컬 7회와 CI 로그에서 [규칙 목록](config/rules.tsv)의 143개 ID를 중복이나 누락 없이 확인했다.

### 로컬 회귀 143건

Apple M4 Pro와 JDK 25에서 `/usr/bin/time -p ./gradlew regressionTest`로 프로세스 시작부터 종료까지 측정했다. 마지막 세 번은 명령 앞에 `JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1`을 붙였다.

| 실행 조건 | 측정값 | 15초 이내 |
|---|---:|---:|
| 최종 커밋 첫 실행 | 36.40초 | 0/1 |
| 캐시 준비 후 · 기본 설정 | 14.46초 · 14.27초 · 15.43초 | 2/3 |
| 캐시 준비 후 · CI JVM 옵션 | 13.97초 · 13.28초 · 13.09초 | 3/3 |

기본 설정에서는 한 번 15초를 넘었다. 옵션을 바꾼 실행이 뒤에 이어져 캐시와 JVM 예열 효과를 분리할 수 없다. 이 시간에는 전체 `check`, `verifyApp`, 선택 실행하는 `exampleTestProof`가 포함되지 않는다.

### GitHub Actions 전체 CI

| 실행 | Gradle 캐시 복원 | 회귀 검사 | 확장 경계 검사 | 전체 시간 |
|---|---:|---:|---:|---:|
| [PR #24](https://github.com/raw-anvil/spring-boot-multi-module-harness/actions/runs/51722988473) | 11/11 부분 일치 | 143/143 | 6/6 | **1분 53초** |
| [PR #22](https://github.com/raw-anvil/spring-boot-multi-module-harness/actions/runs/51602170060) | 11/11 | 143/143 | 6/6 | 1분 48초 |
| [PR #19](https://github.com/raw-anvil/spring-boot-multi-module-harness/actions/runs/51542464722) | 11/11 | 143/143 | 6/6 | 1분 52초 |

전체 시간은 워크플로 시작부터 최종 `check` 완료까지 러너 대기를 포함한다. 아래 11개 작업은 병렬로 실행하며, 확장 경계 6건은 회귀 143건과 별도로 검증한다. 새 통합 테스트 검사기의 허용·차단 사례는 `Template and contracts`에서 확인한다.

<details>
<summary>PR #24 병렬 작업 11개와 최종 검사별 소요 시간</summary>

| GitHub Actions 작업 | 소요 시간 |
|---|---:|
| Regression example (3) | 97초 |
| Build and integration tests | 91초 |
| Regression build (11) | 84초 |
| Example checks and integration | 78초 |
| Codex Stop | 74초 |
| Claude Stop | 71초 |
| Example API and MySQL | 63초 |
| Template and contracts | 59초 |
| Regression rules (73) | 57초 |
| Regression db (5) | 49초 |
| Regression architecture (51) | 47초 |
| check | 3초 |

</details>

[에이전트 구현 벤치마크](docs/agent-benchmark.md)는 여섯 과제로 첫 시도 성공률과 자기 교정률을 따로 집계한다. 위 측정은 검사 실행 시간이며 실제 모델의 과제 수행 결과는 포함하지 않는다.

<!-- template:end -->

## 로컬 실행

JDK 25, Docker, Git, Bash를 준비한다.

| 목적 | 명령 |
|---|---|
| Docker 없이 정적 검사와 단위 테스트 실행 | `./gradlew fastCheck` |
| 실제 MySQL에서 앱 기동과 스키마 검사까지 실행 | `./gradlew check` |
| 임시 앱의 404 응답, 요청 ID, 구조화 로그와 MySQL 연결 확인 | `./gradlew verifyApp` |
| 회귀 사례 143건 재현과 진단 대조 | `./gradlew regressionTest` |
| Codex·Claude Code 훅과 템플릿 검증 | `./gradlew harnessTest` |
| 예제의 전체 검사와 실행 검증 | `./gradlew exampleCi` |
| 예제의 잘못된 Outbox 연결 탐지 확인 | `./gradlew exampleTestProof` |
| 예제의 등록·조회와 DB 저장 확인 | `./gradlew exampleVerify` |

[업무 검증 가이드](docs/testing/README.md)에서 기능에 맞는 시나리오를 선택한다. 정상 요청은 `app.verify`로 결과를 비교하고 오류 요청은 `app.expect`로 보낸다. 쓰기는 DB 상태를 함께 확인한다. 예제는 쓰기 실패, 롤백, 동일 작업의 동시 실행, 재시작 뒤 조회까지 검증한다.

첫 업무는 루트 네 모듈의 동일한 업무 패키지에 작성한다. 첫 Flyway 마이그레이션은 `spring-harness-storage-db/src/main/resources/db/migration/V1__<설명>.sql`부터 시작한다. HTTP와 저장 검증은 `verifyApp`이 불러오는 `build-logic/src/main/java/harness/ops/Requests.java`에 추가한다.

직접 실행할 때는 로컬 DB의 `DB_URL`, `DB_USER`, `DB_PASSWORD`를 설정하고 `./gradlew :spring-harness-api:bootRun`을 실행한다.
MySQL 8.0은 지원이 종료된 호환성 대상이다. 운영 채택 전 지원 버전을 별도로 검토한다.

## 코드 제한

하나의 작업을 읽기 쉬운 길이로 유지하면서 검증과 저장 흐름을 한 메서드에서 따라갈 수 있도록 한도를 조정했다. 모듈 의존 방향과 업무 간 접근 규칙은 유지한다.

| 검사 | 이전 | 현재 |
|---|---:|---:|
| 실행문 수 · 운영 / 테스트 | 5 / 15 | **10 / 25** |
| 제어문 중첩 · 운영 / 테스트 | 1 / 1 | **2 / 3** |
| 메서드 순환 복잡도 | 3 | **5** |
| 메서드 인자 수 | 3 | **4** |
| `Optional` 허용 위치 | 반환값 | **반환값과 지역 변수** |

생성자에는 메서드 인자 제한을 적용하지 않는다. 주입받는 의존성은 최대 4개다. Controller의 분기 금지와 `Optional` 필드·파라미터 금지도 유지한다.

## Codex와 Claude Code

공통 명령은 `./gradlew agentCheck`다. 카탈로그와 Gradle fastCheck를 실행하고 진단을 `build/reports/harness/check.json`에 저장한다. 동일한 메시지와 수정 방법에 해당하는 다른 사례 ID는 related에 표시한다. 원본 Gradle 오류도 유지한다.

- [Codex](https://learn.chatgpt.com/docs/hooks)는 신뢰한 프로젝트의 `.codex/hooks.json`에서 Stop을 읽는다. 세션에서 훅을 검토하고 필요한 경우 승인한다.
- [Claude Code](https://code.claude.com/docs/en/hooks)는 `.claude/settings.json`에서 같은 검사기로 연결된다.
- 두 훅 모두 Git에 잡히는 변경을 확인한다. `example/` 변경에는 `exampleFastCheck`를 실행한다. 루트도 함께 변경하면 루트 검사도 실행한다. 루트 Markdown만 바뀌면 `docsCheck`, 그 밖에는 문서 검사를 포함한 `fastCheck`를 실행한다. 마지막으로 깨끗한 상태에서 검증한 커밋 이후의 변경도 검사한다. 기록이 없으면 origin/main과의 공통 조상을 사용하며 원격이 없는 저장소에서는 첫 커밋을 기준으로 삼는다.
- 실패하면 종료 코드 2로 수정을 요청한다. 이미 연장된 턴에서는 반복을 막기 위해 통과한다. 이 경우에도 PR 검사는 모두 필수다.
- `./gradlew harnessTest`는 임시 Git 저장소에서 두 설정의 실제 명령에 Stop 입력을 전달한다. 모델 호출이나 사용자 설정 변경은 없다.

## 실행과 행동 검증

### 통합 테스트가 잘못된 저장 결과를 잡는지 확인하기

[Partner 예제](example/spring-harness-api/src/integrationTest/java/com/rawanvil/harness/PartnerApiIntegrationTest.java)는 서로 다른 두 대상을 등록하고 별도 DB 연결로 각 ID의 저장값을 읽는다. 잘못된 요청을 거부한 뒤에는 두 대상의 값이 그대로인지 확인한다. [작업 큐 예제](example/extensions/spring-harness-api/src/integrationTest/java/com/rawanvil/harness/ticket/TicketOutboxIntegrationTest.java)는 100건을 허용하고 101건은 한 건도 저장하지 않는지 검사한다.

```mermaid
flowchart TB
  start["exampleTestProof · 임시 프로젝트"] --> clean["정상 구현에서 통합 테스트 실행"]
  clean -->|통과| change["Outbox에 두 번째 대상의 ID 기록"]
  clean -->|실패| stop["검증 실패"]
  change --> repeatTest["같은 테스트 재실행"]
  repeatTest --> count{"첫 번째 작업과 올바르게 연결된 행이<br/>예상 1건 · 실제 0건으로 실패했나?"}
  count -->|예| detected["잘못된 연결 탐지 확인"]
  count -->|통과 또는 다른 오류| stop
  classDef ok fill:#D1FAE5,stroke:#059669,color:#064E3B
  classDef bad fill:#FEE2E2,stroke:#DC2626,color:#7F1D1D
  class detected ok
  class stop bad
```

**행이 한 건 있어도 연결 대상이 틀릴 수 있다.** `./gradlew exampleTestProof`는 이 오류를 임시 복사본에만 주입한다. Docker가 필요하며 PR에서 자동 실행하지 않는다. [검증 절차](docs/testing/test-effectiveness.md)를 참고해 다른 기능에도 적용할 수 있다.

전체 `check`에서는 통합 테스트를 다시 실행하고 [실행 검사](build-logic/src/main/java/harness/IntegrationProof.java)로 필터 사용, 실행 생략, H2와 저장소 Mock, HTTP 테스트의 트랜잭션 사용 패턴을 확인한다. [업무별 기대값](docs/testing/state-verification.md)은 테스트에서 직접 정한다.

### verifyApp으로 실행 중인 앱 검증하기

**정상 요청은 응답 내용까지 확인해야 API 검증에 포함된다.** `app.verify`에 업무별 성공 조건을 작성한다. 예를 들어 등록 시 응답의 ID로 DB를 조회하고 저장값을 입력과 비교한다. 어떤 값이 올바른지는 기능별로 정의한다.

```mermaid
flowchart TB
  app["verifyApp · 서버와 MySQL 기동"] --> routes["Spring MVC 등록 목록"]
  app --> calls["Requests.java · 실제 HTTP 호출"]
  calls --> logs["요청 ID로 상태와 로그 대조"]
  logs --> verify{"2xx와 결과 조건을<br/>모두 확인했나?"}
  verify -->|예| covered["검증한 메서드 · 경로 · 핸들러"]
  verify -->|오류 응답 또는 상태만 확인| extra["보조 호출 · 범위에서 제외"]
  verify -->|조건 불일치| fail["즉시 실패"]
  routes & covered --> compare{"누락된 핸들러가 있나?"}
  compare -->|없음| ok["API 범위 검사 통과"]
  compare -->|있음| missing["API-001 · 누락 목록"]
  classDef pass fill:#D1FAE5,stroke:#059669,color:#064E3B
  classDef error fill:#FEE2E2,stroke:#DC2626,color:#7F1D1D
  class covered,ok pass
  class fail,missing error
```

### 장애가 발생하면 무엇을 확인하나

`./gradlew exampleVerify`는 임시 프로젝트에서 두 시나리오를 실행한다. 기본 네 모듈에는 예제 테이블이나 API를 추가하지 않는다.

```mermaid
flowchart LR
  subgraph http["Partner API"]
    A["잘못된 요청과<br/>INSERT 장애"] --> B["DB 변경 없음"]
    B --> C["정상 등록 · 조회"]
    C --> D["서버 재시작 후<br/>같은 값 조회"]
  end
  subgraph db["MySQL 트랜잭션"]
    E["두 번째 쓰기 실패"] --> F["첫 쓰기도 롤백"]
    F --> G["같은 키로 4개 동시 실행"]
    G --> H["추가 재시도 후에도<br/>반영은 한 번"]
  end
  style D fill:#D1FAE5,stroke:#059669,color:#064E3B
  style H fill:#D1FAE5,stroke:#059669,color:#064E3B
```

[HTTP 예제](example/build-logic/src/main/java/harness/ops/Requests.java)와 [트랜잭션 예제](example/build-logic/src/main/java/harness/ops/ScenarioProof.java)는 [공용 도구](build-logic/src/main/java/harness/ops/Scenarios.java)를 사용한다. 새 기능에서는 [업무 검증 가이드](docs/testing/README.md)에 따라 필요한 실패 조건을 선택한다.

- `verifyApp`은 local 프로필에서 Spring MVC가 등록한 업무 경로 패턴, HTTP 메서드와 핸들러 메서드를 수집한다. Requests의 결과 검증을 통과한 2xx 응답 로그와 대조해 누락된 조합을 API-001로 보고한다. 같은 핸들러 내부의 조건 분기나 다른 프로필은 별도 테스트가 필요하다.
- 요청 로그에는 요청 ID, 메서드, 경로 패턴, 상태, 소요 시간, 전파된 예외 타입을 남긴다. 작업 로그는 작업 번호·단계·시도·처리 결과·소요 시간을 남긴다. 상담 본문과 URL 쿼리는 기록하지 않는다.
- JUnit 테스트에서 같은 클래스의 도우미와 람다를 따라가며 업무 객체 호출을 확인하고 상수끼리의 비교를 차단한다. 정적 호출 경로가 실행 중 실제로 선택되는지, 결과를 올바르게 검증하는지는 별도로 확인한다.
- PR 요약과 build/reports/harness/policy.md에 검사 관련 변경 파일과 규칙 ID 증감, 검사 한도 변경 줄을 표시한다. 변경 의도와 완화 여부는 사람이 판정한다.
- [에이전트 구현 벤치마크](docs/agent-benchmark.md)는 실제 작업 기록을 회귀 검사 결과와 구분해 집계한다.

## 문서 검증

`./gradlew docsCheck`는 `AGENTS.md`와 `docs/**/*.md`의 로컬 링크를 확인한다. 문서 안의 앵커는 검사하지 않는다. `docs/domain`에서 관련 코드는 `클래스` 또는 `클래스.메서드`처럼 백틱으로 감싼다. 예시는 [파트너 문서](example/docs/domain/partner.md)를 참고한다. 같은 업무의 운영 코드와 테스트의 Java 선언을 대조하며, 링크나 선언이 없으면 문서 경로와 누락된 이름을 출력하고 검사를 실패시킨다.

도메인 운영 코드가 바뀌었지만 같은 업무 문서가 없거나 그대로라면 Stop 훅은 검사 결과와 함께 업무별로 한 번만 수정을 요청한다. 업무 규칙이 그대로라면 답변에 이유를 남긴다. CI에서는 이 알림만 경고로 처리한다. 실제로 깨진 링크나 코드 참조는 계속 오류로 처리한다.

## 주석은 코드에서 알 수 없는 이유에만 쓴다

네 모듈의 운영·테스트 Java 코드는 기본적으로 주석 없이 작성한다. 동작은 이름으로 드러내고, 깨지면 안 되는 조건은 타입이나 테스트로 표현한다. 외부 시스템의 제약처럼 코드만 읽어서는 알 수 없는 이유가 남을 때만 `// WHY:` 한 줄을 쓴다.

| 상황 | 처리 |
|---|---|
| `// 파트너를 등록한다` | 주석을 지우고 `PartnerRegisterUseCase`처럼 의도가 드러나는 이름을 쓴다. |
| `// WHY: 이름을 저장한다` | 형식 검사는 통과하지만 동작을 반복하므로 리뷰에서 제거한다. |
| `// WHY: 결제사가 원 단위 정수만 허용한다.` | 실제 외부 계약이라면 이유를 남기고 정수 조건도 타입이나 테스트로 검증한다. |

[`sourcesCheck`](build-logic/src/main/java/harness/SourceRules.java)는 일반 주석, 블록 주석, Javadoc, TODO·FIXME, 검사 억제 문구와 일부 주석 처리된 코드 패턴을 차단한다. 설명이 사실인지, 코드로 대체할 수 있는지는 리뷰에서 판단한다.

같은 지적이 반복되면 먼저 타입이나 자동 검사로 막을 수 있는지 살핀다. 검사로 만들 때는 정상 사례가 통과하고 위반 사례가 의도한 이유로 실패하는지 함께 확인한다.

## 규칙 관리와 진단

[카탈로그](config/rules.tsv) 한 행은 회귀 사례 하나다. 한 규칙을 여러 사례가 검사할 수 있다. 정상 대조군은 검사별로 공유한다. 변경 전 실제 프로젝트의 fastCheck, 정상 스키마의 schemaContract, 두 Stop 훅의 cleanStop이다. [허용 사례](config/regression/fixtures/allowed/)와 [위반 사례](config/regression/rules.json)를 함께 검사한다. 예를 들어 운영 메서드의 실행문 10개는 통과하고 11개는 RULE-002로 실패해야 한다.

`./gradlew catalogCheck -PbaseCommit=HEAD`로 기존 ID와 검사 연결을 비교한다. CI는 PR 대상 커밋을 기준으로 삭제와 진단 변경을 차단한다. 최초 등록 전에는 비교할 카탈로그가 없어 명단과 실행 결과로 검증한다. 새 규칙은 검사 구현, 정상 대조군, 위반 사례, 카탈로그, 명단과 건수 검증을 함께 갱신한다. Checkstyle과 PMD의 활성 검사 목록도 대조한다. 카탈로그와 CI 자체를 함께 바꾸는 변경에는 사람의 검토가 필요하다.

HTTP 응답의 `X-Request-ID`를 ECS JSON 로그의 requestId와 대조한다. Partner 예제의 통합 테스트는 등록과 조회의 Hibernate prepared statement 수를 각각 1개로 검증한다. 통계는 테스트 전용이며 같은 SessionFactory의 동시 요청을 합산하므로 격리된 환경에서 실행한다.
`./gradlew verifyApp`이 실패하면 `build/reports/harness/verify-failure.json`과 표준 오류에서 실패 단계, HTTP 상태, 응답 크기, DB 집계 값과 최근 로그 요약을 확인한다. 본문과 DB 비밀번호는 보고서에 저장하지 않는다.

## build-logic 적용 흐름

[settings.gradle.kts](settings.gradle.kts)가 `build-logic`을 별도 빌드로 연결한다. [공통 플러그인](build-logic/src/main/kotlin/harness.java.gradle.kts)은 네 모듈에 같은 검사를 적용하고, [루트 빌드](build.gradle.kts)는 프로젝트 전체를 다루는 태스크를 등록한다. 이 빌드 도구들은 서버 JAR에 포함되지 않는다.

```mermaid
flowchart TB
  logic["build-logic · includeBuild"] --> plugin["harness.java<br/>네 모듈의 공통 플러그인"]
  logic --> ops["harness.ops<br/>Java 실행 코드"]
  plugin --> lint["Checkstyle · PMD<br/>sourcesCheck · typedCheck"]
  plugin --> tests["JUnit · ArchUnit<br/>verifyTestExecution"]
  tests --> proof["JUnit 진입점에서 도우미·람다를 거쳐<br/>업무 객체 호출에 도달하는지 확인"]
  plugin --> integration["API 통합 테스트 · MySQL<br/>verifyIntegrationExecution"]
  ops --> catalog["catalogCheck"]
  project["루트 build.gradle.kts"] --> root["docsCheck · modulesCheck"]
  ops --> commands["독립 실행 태스크<br/>회귀 · 훅 · 예제 · 초기화"]
  lint & proof & root & catalog --> fast["fastCheck · Docker 불필요"]
  fast & integration --> full["Gradle check"]
  classDef shared fill:#DBEAFE,stroke:#2563EB,color:#172554
  classDef result fill:#D1FAE5,stroke:#059669,color:#064E3B
  class plugin,ops shared
  class fast,full result
```

| 변경하려는 동작 | Java 구현 |
|---|---|
| Stop 훅의 검사 선택과 진단 | [Agent](build-logic/src/main/java/harness/ops/Agent.java) · [Catalog](build-logic/src/main/java/harness/ops/Catalog.java) |
| 회귀 그룹 실행과 Gradle 연결 재사용 | [Regression](build-logic/src/main/java/harness/ops/Regression.java) · [FixtureBuild](build-logic/src/main/java/harness/ops/FixtureBuild.java) |
| 위반 코드 적용과 진단 검증 | [Mutation](build-logic/src/main/java/harness/ops/Mutation.java) · [ProbeBatch](build-logic/src/main/java/harness/ops/ProbeBatch.java) |
| 앱 기동과 HTTP·DB 검증 | [Smoke](build-logic/src/main/java/harness/ops/Smoke.java) · [Requests](build-logic/src/main/java/harness/ops/Requests.java) |
| 새 프로젝트 초기화와 예제 격리 | [Initialize](build-logic/src/main/java/harness/ops/Initialize.java) · [Workspace](build-logic/src/main/java/harness/ops/Workspace.java) |

## 회귀 검사

```mermaid
flowchart LR
  source["격리된 복사본 5개"] --> rules["코드 규칙 73건<br/>상수식 비교 등"]
  source --> arch["아키텍처 51건<br/>직접 URL 호출 · 미호출 도우미 등"]
  source --> build["빌드 11건<br/>모듈 의존성 · 커밋 후 Stop 훅"]
  source --> db["DB 5건<br/>MySQL 스키마"]
  source --> example["확장 예제 3건<br/>트랜잭션 · 건수 상한 · 문법 오류"]
  rules & arch & build & db & example --> proof["위반별 실패와 기대 진단 대조"]
  proof --> match["카탈로그와 실행 ID 일치<br/>143 / 143"]
  style match fill:#D1FAE5,stroke:#059669,color:#064E3B
```

`./gradlew regressionTest`는 Partner 예제의 임시 복사본 다섯 개에서 위반을 재현한다. [Gradle Tooling API](build-logic/src/main/java/harness/ops/FixtureBuild.java)로 그룹 안에서 연결을 재사용해 검사마다 새 Gradle 클라이언트를 시작하는 비용을 줄인다. 각 사례는 지정한 진단이 나와야 통과한다.

| 그룹 | 건수 | 검출하는 위반 예시 |
|---|---:|---|
| `rules` | 73 | 상수끼리의 비교, 금지된 주석, 중첩 제어문, 컴파일 경계 위반 |
| `architecture` | 51 | command와 query 간 직접 참조, Controller의 직접 저장소 호출 |
| `build` | 11 | 잘못된 모듈 의존성, 커밋 후 Stop 훅이 놓친 문서 오류 |
| `example` | 3 | 초안 트랜잭션, 101건만 거절하는 조건, 예제 문법 오류를 놓치는 Stop 훅 |
| `db` | 5 | 시간 정밀도 오류, 실수형 원화 금액, 잘못된 DDL 설정 |

각 작업은 [사례 명단](config/regression/expected.json)과 실행 결과를 대조한다.
개별 재현은 `./gradlew regressionTest -Plane=db`처럼 실행한다. PR에서는 다섯 그룹을 모두 실행한다.
각 그룹은 독립된 임시 디렉터리를 사용한다. 예제 그룹은 실제 Stop 훅의 종료 코드와 보고서, 세 가지 오류의 개별 진단을 대조한다. 회귀 검사 JVM은 CPU 수를 3으로 지정한다. 회귀 검사와 CI의 단기 실행 작업은 JIT 컴파일을 1단계로 제한한다.
CI와 로컬 회귀 검사에서 Gradle 빌드 로직과 Java 컴파일은 캐시를 활용한다. 모듈 검사와 테스트 결과는 빌드 캐시에서 가져오지 않는다.

동시 실행 시 Gradle 캐시 잠금 경합을 줄이기 위해 build는 기본 Gradle 홈을 사용하고 나머지 네 그룹은 `.gradle/regression/<그룹>`에 캐시와 데몬을 따로 둔다.
기존 Gradle 배포판, JDK, 사용자 설정은 심볼릭 링크로 공유한다. 단일 그룹 실행과 CI는 기본 Gradle 홈을 사용한다.
임시 복사본은 실행 후 삭제하므로 Gradle 파일 감시를 끈다. 회귀 검사 전용 Gradle 데몬은 각각 최대 1 GiB 힙과 병렬 GC를 쓴다. 첫 실행에는 의존성 다운로드와 빌드 준비가 필요하다.
Git과 Docker가 필요하다. 회귀 검사는 임시 복사본에만 위반 코드를 쓰고 원복한다.

- `config/regression/`에 초기 80건, 리뷰 13건, 이름과 시작점 규칙 34건, 예제 회귀 3건, 우회 방지 13건의 변경 내용과 기대 위치를 둔다. 소스 검사와 Checkstyle은 묶어서 실행하고 진단을 개별 대조한다.
- Java 러너는 각 그룹의 ID를 카탈로그와 대조한다.
- 새 사례에는 고유한 식별자와 기대 진단을 지정하고 해당 묶음의 기대 개수도 갱신한다.
- 예상과 다른 오류, 차단 누락, 중복 사례, 개수 불일치는 모두 작업 실패로 처리한다.

### 위반 사례를 격리하는 방법

- ArchUnit은 변형마다 운영 소스를 별도 디렉터리에 컴파일하고 같은 아키텍처 규칙을 다시 적용한다. 컴파일 실패는 규칙 검출로 인정하지 않는다.
- 스키마 위반은 마이그레이션을 마친 임시 MySQL 한 대에서 하나씩 만든다. 각 위반 전후에 정상 스키마를 확인한다. ddl-auto 변경은 앱을 따로 시작한다.
- 소스와 컴파일 검사에서 오류를 묶을 때는 파일과 진단을 함께 비교한다. 설정을 바꾸는 Gradle 검사와 Stop 훅은 실제 명령으로 따로 실행한다.
