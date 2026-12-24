# spring-harness

**Java 25 · Spring Boot 4.1 · Gradle 9 · MySQL 8.0**

Codex와 Claude Code가 같은 규칙으로 코드를 작성하고 검증하는 Spring 멀티모듈 템플릿이다.
네 모듈은 업무 API와 업무 테이블 없이 시작한다. [Partner 예제](example/README.md)는 임시 프로젝트에서만 실행한다.

[검사 흐름](#검사-흐름) · [로컬 실행](#로컬-실행) · [빌드 구조](#build-logic-적용-흐름) · [작업 지침](AGENTS.md)

<!-- template:start -->
[**이 템플릿으로 저장소 만들기 →**](https://github.com/new?template_name=spring-harness&template_owner=raw-anvil) · [초기화 방법](#새-프로젝트-시작) · [벤치마크](#벤치마크)
<!-- template:end -->

## 검사 흐름

로컬에서는 코드를 고치는 동안 오류를 찾는다. PR에서는 실제 앱을 실행하고, 알려진 위반 93건을 다시 만들어 **검사기 자체가 여전히 그 오류를 잡는지** 확인한다.

```mermaid
flowchart TB
  edit["코드 변경"] -->|Stop 훅 또는 직접 실행| local["scripts/check.py<br/>카탈로그 · fastCheck"]
  local -->|실패| fix["진단 확인 후 수정"]
  fix --> edit
  local -->|통과 후 PR 생성| pr["GitHub Actions"]
  pr --> build["빌드 · 테스트<br/>컴파일과 모듈 경계"]
  pr --> api["실행 검증<br/>HTTP와 MySQL"]
  pr --> rules["검사기 검증<br/>회귀 93건과 훅"]
  build --> gate{"최종 check"}
  api --> gate
  rules --> gate
  gate -->|실패| fix
  gate -->|통과| review["설계와 업무 규칙을 검토하고 병합 판단"]
  classDef dev fill:#DBEAFE,stroke:#2563EB,color:#172554
  classDef retry fill:#FFEDD5,stroke:#EA580C,color:#7C2D12
  classDef done fill:#D1FAE5,stroke:#059669,color:#064E3B
  class edit,local dev
  class fix retry
  class gate,review done
```

### 어떤 실수를 어디서 잡나

| 변경 | 검사 | 개발자가 받는 피드백 |
|---|---|---|
| Controller에서 JPA Entity를 사용한다 | Java 컴파일 | API 모듈에서 저장 구현 타입을 볼 수 없다. |
| 컴파일을 통과시키려고 `runtimeOnly`를 `implementation`으로 바꾼다 | `modulesCheck` | 저장 구현을 런타임에만 연결하라는 진단이 나온다. |
| 예제의 파트너 단건 조회에서 SQL이 두 번 실행된다 | MySQL 통합 테스트 | 예상한 SQL 1건과 실제 실행 건수가 다르다고 알려준다. |
| 검사기를 수정해 기존 위반이 허용된다 | 회귀 검사 | 기대한 진단이 나오지 않은 사례를 찾을 수 있다. |

> [!NOTE]
> 새 저장소에서는 브랜치 보호에 GitHub Actions의 최종 `check`를 필수로 지정해야 실패한 PR의 병합을 막을 수 있다.

<!-- template:start -->
## 새 프로젝트 시작

1. [Use this template](https://github.com/new?template_name=spring-harness&template_owner=raw-anvil)에서 새 저장소를 만들고 기본 브랜치를 복제한다.
2. 새 저장소 루트에서 프로젝트명과 Java 기본 패키지를 지정한다. Python 3.9 이상과 Git이 필요하다.

   ```bash
   python3 scripts/init.py order-service com.example.orders
   ```

3. JDK 25와 Docker를 준비하고 `./gradlew check`, `./scripts/verify.sh`, `python3 scripts/regression.py`로 확인한다. 변경을 검토한 뒤 새 저장소에 커밋한다.

프로젝트명은 영문 소문자로 시작하고 소문자, 숫자와 단어 사이 하이픈을 쓴다. 패키지는 소문자와 숫자로 된 세그먼트를 점으로 잇는다. 기본 예제의 120자 줄 제한에 맞춰 패키지는 61자까지 허용한다.

초기화는 변경 사항이 없는 복사본에서 한 번 실행한다. 네 모듈, 패키지, 테스트, 빌드 규칙과 실행 JAR을 바꾸고 이 안내와 초기화 스크립트를 제거한다. 자동 커밋이나 push는 하지 않는다. GitHub origin에서 CODEOWNERS 소유자를 가져온다. 소유자를 확인할 수 없으면 파일을 제거한다. 조직 저장소라면 쓰기 권한이 있는 팀이나 사용자로 변경한다. 브랜치 보호와 훅 승인은 새 저장소에서 따로 설정한다.

## 벤치마크

예제를 분리하기 전 측정한 기록이다.

| 측정 범위 | 조건 | 실측 시간 |
|---|---|---:|
| 로컬 회귀 검사 93건 | Apple M4 Pro · 캐시 준비 후 3회 중앙값 | **12.54초** |
| PR 전체 · [실행 기록](https://github.com/raw-anvil/spring-harness/actions/runs/51498883155) | Gradle 캐시 적중 · `4b72345` | **1분 55초** |
| PR 전체 · [실행 기록](https://github.com/raw-anvil/spring-harness/actions/runs/51499964484) | Gradle 캐시 없음 · `dad6494` | **3분 31초** |

로컬은 `d9e9e75`에서 `python3 scripts/regression.py`의 시작부터 종료까지 측정했다. 세 번 모두 93건을 검출했고 각각 14.76초, 12.54초, 11.64초가 걸렸다. 이 시간에는 별도 명령으로 실행하는 API 검증과 훅 테스트가 포함되지 않는다.

PR 시간은 워크플로 시작부터 최종 `check`가 끝날 때까지다. 커밋과 러너 상태도 달라 두 기록의 차이를 캐시 효과만으로 해석할 수 없다. 새 프로젝트의 첫 실행에는 의존성 다운로드와 초기 빌드 시간이 추가된다.
<!-- template:end -->

## 로컬 실행

JDK 25, Docker, Bash, curl, Python 3, OpenSSL을 준비한다.

| 목적 | 명령 |
|---|---|
| Docker 없이 정적 검사와 단위 테스트 실행 | `./gradlew fastCheck` |
| 실제 MySQL에서 앱 기동과 스키마 검사까지 실행 | `./gradlew check` |
| 임시 앱의 404 응답, 요청 ID, 구조화 로그와 MySQL 연결 확인 | `./scripts/verify.sh` |
| 예제의 등록·조회와 DB 저장 확인 | `python3 scripts/sample.py verify` |

첫 업무는 루트 네 모듈의 동일한 업무 패키지에 작성한다. 첫 Flyway 마이그레이션은 `spring-harness-storage-db/src/main/resources/db/migration/V1__<설명>.sql`부터 시작한다. HTTP와 저장 검증은 `scripts/verify.sh`가 불러오는 `scripts/requests.sh`에 추가한다.

직접 실행할 때는 로컬 DB의 `DB_URL`, `DB_USER`, `DB_PASSWORD`를 설정하고 `./gradlew :spring-harness-api:bootRun`을 실행한다.
MySQL 8.0은 지원이 종료된 호환성 대상이다. 운영 채택 전 지원 버전을 별도로 검토한다.

## Codex와 Claude Code

공통 명령은 `python3 scripts/check.py`다. 카탈로그와 Gradle fastCheck를 실행하고 진단을 `build/reports/harness/check.json`에 저장한다. 동일한 메시지와 수정 방법에 해당하는 다른 사례 ID는 related에 표시한다. 원본 Gradle 오류도 유지한다.

- [Codex](https://learn.chatgpt.com/docs/hooks)는 신뢰한 프로젝트의 `.codex/hooks.json`에서 Stop을 읽는다. 세션에서 훅을 검토하고 필요한 경우 승인한다.
- [Claude Code](https://code.claude.com/docs/en/hooks)는 `.claude/settings.json`에서 같은 검사기로 연결된다.
- 두 훅 모두 Git에 잡히는 변경을 확인한다. Markdown만 바뀌면 `docsCheck`, 그 밖에는 문서 검사를 포함한 `fastCheck`를 실행한다. 이미 커밋한 변경만 있으면 수동 명령이나 PR 검사를 사용한다.
- 실패하면 종료 코드 2로 수정을 요청한다. 이미 연장된 턴에서는 반복을 막기 위해 통과한다. 이 경우에도 PR 검사는 모두 필수다.
- `python3 scripts/test_harness.py -v`는 임시 Git 저장소에서 두 설정의 실제 명령에 Stop 입력을 전달한다. 모델 호출이나 사용자 설정 변경은 없다.

## 문서 검증

`./gradlew docsCheck`는 `AGENTS.md`와 `docs/**/*.md`의 로컬 링크를 확인한다. 문서 안의 앵커는 검사하지 않는다. `docs/domain`에서 관련 코드는 `클래스` 또는 `클래스.메서드`처럼 백틱으로 감싼다. 예시는 [파트너 문서](example/docs/domain/partner.md)를 참고한다. 운영 코드와 테스트의 Java 선언을 대조하며, 링크나 선언이 없으면 문서 경로와 누락된 이름을 출력하고 검사를 실패시킨다.

도메인 운영 코드가 바뀌었지만 같은 업무 문서가 없거나 그대로라면 Stop 훅은 검사 결과와 함께 업무별로 한 번만 수정을 요청한다. 업무 규칙이 그대로라면 답변에 이유를 남긴다. CI에서는 이 알림만 경고로 처리한다. 실제로 깨진 링크나 코드 참조는 계속 오류로 처리한다.

## 주석은 코드에서 알 수 없는 이유에만 쓴다

네 모듈의 운영·테스트 Java 코드는 기본적으로 주석 없이 작성한다. 동작은 이름으로 드러내고, 깨지면 안 되는 조건은 타입이나 테스트로 표현한다. 외부 시스템의 제약처럼 코드만 읽어서는 알 수 없는 이유가 남을 때만 `// WHY:` 한 줄을 쓴다.

| 상황 | 처리 |
|---|---|
| `// 파트너를 등록한다` | 주석을 지우고 `RegisterPartnerUseCase`처럼 의도가 드러나는 이름을 쓴다. |
| `// WHY: 이름을 저장한다` | 형식 검사는 통과하지만 동작을 반복하므로 리뷰에서 제거한다. |
| `// WHY: 결제사가 원 단위 정수만 허용한다.` | 실제 외부 계약이라면 이유를 남기고 정수 조건도 타입이나 테스트로 검증한다. |

[`sourcesCheck`](build-logic/src/main/java/harness/SourceRules.java)는 일반 주석, 블록 주석, Javadoc, TODO·FIXME, 검사 억제 문구와 일부 주석 처리된 코드 패턴을 차단한다. 설명이 사실인지, 코드로 대체할 수 있는지는 리뷰에서 판단한다.

같은 지적이 반복되면 먼저 타입이나 자동 검사로 막을 수 있는지 살핀다. 검사로 만들 때는 정상 사례가 통과하고 위반 사례가 의도한 이유로 실패하는지 함께 확인한다.

## 규칙 관리와 진단

[카탈로그](config/rules.tsv) 한 행은 회귀 사례 하나다. 한 규칙을 여러 사례가 검사할 수 있다. 정상 대조군은 검사별로 공유한다. 변경 전 실제 프로젝트의 fastCheck, 정상 스키마의 schemaContract, 두 Stop 훅의 cleanStop이다. [경계값 예제](scripts/fixtures/ValidBoundary.java)로 실행문 5개, 인자 3개, 복잡도 3, 스트림 연산 4개 등 허용되는 코드도 검사한다.

`python3 scripts/catalog.py HEAD`로 기존 ID와 검사 연결을 비교한다. CI는 PR 대상 커밋을 기준으로 삭제와 진단 변경을 차단한다. 최초 등록 전에는 비교할 카탈로그가 없어 명단과 실행 결과로 검증한다. 새 규칙은 검사 구현, 정상 대조군, 위반 사례, 카탈로그, 명단과 건수 검증을 함께 갱신한다. Checkstyle과 PMD의 활성 검사 목록도 대조한다. 카탈로그와 CI 자체를 함께 바꾸는 변경에는 사람의 검토가 필요하다.

HTTP 응답의 X-Request-ID를 ECS JSON 로그의 requestId와 대조한다. 통합 테스트는 등록과 조회의 Hibernate prepared statement 수를 각각 1개로 검증한다. 통계는 테스트 전용이며 같은 SessionFactory의 동시 요청을 합산하므로 격리된 환경에서 실행한다.
`./scripts/verify.sh`가 실패하면 `build/reports/harness/verify-failure.json`과 표준 오류에서 실패 단계, HTTP 상태, 응답 크기, DB 집계 값와 최근 로그 요약을 확인한다. 본문과 DB 비밀번호는 보고서에 저장하지 않는다.

## build-logic 적용 흐름

`build-logic`은 Gradle이 빌드할 때 사용하는 별도 프로젝트다. 네 모듈의 `build.gradle.kts`가 각각 `id("harness.java")`를 선언한다. 서버 실행 파일에는 이 플러그인을 포함하지 않는다.

```mermaid
flowchart TB
  settings["settings.gradle.kts"] -->|includeBuild| logic["build-logic"]
  logic --> plugin["harness.java.gradle.kts<br/>공통 플러그인"]
  plugin -->|각 모듈에 적용| modules["api · application · domain · storage-db"]
  modules --> java["Java 25 · JUnit"]
  modules --> lint["Checkstyle · PMD"]
  modules --> source["sourcesCheck<br/>SourceRules · Layout · Expressions"]
  modules --> typed["typedCheck<br/>TypedRules"]
  java --> test["단위 테스트 · API 모듈의 ArchUnit"]
  test --> guard["verifyTestExecution<br/>테스트 누락 확인"]
  lint & source & typed & guard --> fast["fastCheck"]
  docs["docsCheck · 로컬 링크와 Java 선언"] --> fast
  root["루트 build.gradle.kts<br/>modulesCheck · 모듈 의존 방향"] --> fast
  fast --> check["check"]
  api["API 모듈의 integrationTest<br/>Testcontainers MySQL"] --> verify["verifyIntegrationExecution"]
  plugin -.->|API 모듈에만 등록| verify
  verify --> check
  classDef shared fill:#DBEAFE,stroke:#2563EB,color:#172554
  classDef result fill:#D1FAE5,stroke:#059669,color:#064E3B
  class plugin,modules shared
  class fast,check result
```

## 회귀 검사

[GitHub Actions](.github/workflows/check.yml)는 여섯 작업을 병렬로 실행한다. 별도 러너에서 예제의 check와 verify를 실행한다. Gradle check, API 검증, 빌드 회귀 검사는 각각 한 러너를 사용한다. DB 회귀 검사와 에이전트 훅 검사는 한 러너를 공유한다. 나머지 러너에서는 rules와 architecture를 순서대로 실행해 Gradle 데몬을 재사용한다. rules가 실패해도 architecture를 실행한다.

| 그룹 | 건수 | 검출하는 위반 예시 |
|---|---:|---|
| `rules` | 54 | 금지된 주석, 중첩 제어문, 컴파일 경계 위반 |
| `architecture` | 25 | command와 query 간 직접 참조, Controller의 직접 저장소 호출 |
| `build` | 9 | 잘못된 모듈 의존성, Stop 훅 차단 실패 |
| `db` | 5 | 시간 정밀도 오류, 실수형 원화 금액, 잘못된 DDL 설정 |

각 작업은 [사례 명단](scripts/expected.json)과 실행 결과를 대조한다.
개별 재현은 `python3 scripts/regression.py --lane db`처럼 실행한다. PR에서는 네 그룹을 모두 실행한다.
각 그룹은 독립된 임시 디렉터리를 사용한다. 회귀 검사 JVM은 CPU 수를 3으로 지정한다. 회귀 검사와 CI의 단기 실행 작업은 JIT 컴파일을 1단계로 제한한다.
Gradle 빌드 로직과 Java 컴파일은 캐시를 활용한다. 모듈 검사와 테스트 결과는 빌드 캐시에서 가져오지 않는다.
로컬에서는 `python3 scripts/regression.py`로 회귀 검사만 독립 실행할 수 있다.
동시 실행 시 Gradle 캐시 잠금 경합을 줄이기 위해 build는 기본 Gradle 홈을 사용하고 나머지 세 그룹은 `.gradle/regression/<그룹>`에 캐시와 데몬을 따로 둔다.
기존 Gradle 배포판, JDK, 사용자 설정은 심볼릭 링크로 공유한다. 단일 그룹 실행과 CI는 기본 Gradle 홈을 사용한다.
최초 실행에는 의존성 다운로드와 빌드 준비가 필요하다. 로컬 측정에서 추가 캐시 크기는 약 2.6GB였다.
Git과 Docker가 필요하다. 회귀 검사는 임시 복사본에만 위반 코드를 쓰고 원복한다.

- `scripts/original_cases.py`에 초기 80건을 둔다. 소스 검사와 Checkstyle은 묶어서 실행하고 진단을 개별 대조한다.
- `scripts/regression.py`에 리뷰에서 발견한 13건과 실행 순서를 둔다.
- 새 사례에는 고유한 식별자와 기대 진단을 지정하고 해당 묶음의 기대 개수도 갱신한다.
- 예상과 다른 오류, 차단 누락, 중복 사례, 개수 불일치는 모두 작업 실패로 처리한다.

### 위반 사례를 격리하는 방법

- ArchUnit은 변형마다 운영 소스를 별도 디렉터리에 컴파일하고 같은 아키텍처 규칙을 다시 적용한다. 컴파일 실패는 규칙 검출로 인정하지 않는다.
- 스키마 위반은 마이그레이션을 마친 임시 MySQL 한 대에서 하나씩 만든다. 각 위반 전후에 정상 스키마를 확인한다. ddl-auto 변경은 앱을 따로 시작한다.
- 소스와 컴파일 검사에서 오류를 묶을 때는 파일과 진단을 함께 비교한다. 설정을 바꾸는 Gradle 검사와 Stop 훅은 실제 명령으로 따로 실행한다.
