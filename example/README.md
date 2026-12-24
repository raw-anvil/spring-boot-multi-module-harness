# 실행 가능한 예제

## Partner 등록과 단건 조회

네 모듈에서 같은 업무를 따라가는 예제다. 루트 프로젝트에는 이 디렉터리를 소스 경로나 Flyway 경로로 등록하지 않는다.

| 모듈 | 살펴볼 코드 |
|---|---|
| [api](spring-harness-api/src) | HTTP 변환, 통합 테스트와 SQL 실행 횟수 |
| [application](spring-harness-application/src) | 등록과 조회 UseCase, 조회 포트 |
| [domain](spring-harness-domain/src) | Partner, 식별자, 저장 계약 |
| [storage-db](spring-harness-storage-db/src) | JPA 매핑, 포트 구현과 첫 마이그레이션 |

[업무 조건과 관련 코드](docs/domain/partner.md) · [HTTP 및 저장 검증](build-logic/src/main/java/harness/ops/Requests.java)

저장소 루트에서 실행한다. 각 명령은 임시 디렉터리에 공통 빌드 설정, 앱 진입점, 공통 검사와 이 예제만 조립하고 종료 시 복사본을 정리한다.

- `./gradlew exampleCheck`로 정적 검사, 단위 테스트, Testcontainers 통합 테스트를 실행한다.
- `./gradlew exampleVerify`로 임시 MySQL과 앱을 띄우고 등록, 조회, 오류 응답, DB 행을 확인한다.
- 직접 호출하려면 **예제 전용 빈 로컬 DB**를 준비한다. `DB_URL`, `DB_USER`, `DB_PASSWORD`를 설정하고 `./gradlew exampleRun`을 실행한다. Flyway가 해당 DB에 테이블을 만들며 종료 후에도 남는다.

`POST /partners`에 JSON `{"name":"Sample"}`을 보내고 반환된 UUID로 `GET /partners/{id}`를 호출한다. 권한 정책이 없는 예제이므로 local 프로필과 루프백에서만 사용한다.

회귀 검사 130건 중 127건은 이 예제를 변형한다. 새 업무를 만들 때 이 폴더를 삭제하거나 실제 서비스 코드로 덮어쓰지 않는다.

## 내부 고객 조회부터 AI 초안 검토까지

루트에서 **`./gradlew exampleFastCheck`** 를 실행한다. Docker, API 키, 외부 계정이 필요 없다. 의존성은 첫 실행 때 다운로드한다. [ExtensionFlowTest](extensions/spring-harness-api/src/test/java/com/rawanvil/harness/ticket/ExtensionFlowTest.java)가 임시 포트에서 HTTP 서버를 열고 Spring 빈을 조립한다.

```mermaid
flowchart LR
  batch[TicketEnqueueBatch] --> enqueue[TicketEnqueueUseCase] --> queue[(ticket_job)]
  worker[TicketDraftCreateWorker] --> uc[TicketDraftCreateUseCase]
  uc -->|한 건 선점| queue
  uc -->|1. 주제 조회| customer[client-customer]
  uc -->|2. 초안 생성| ai[client-ai]
  uc -->|3. 초안 저장과 함께 기록| events[(ticket_outbox)]
  relay[TicketReviewSendWorker] --> send[TicketReviewSendUseCase]
  send -->|한 건 선점 및 승인| events
  send -->|검토 요청| mail[client-mail]
  customer & ai & mail --> server[로컬 HTTP 서버]
```

**확장 가이드 7개**

| 설계 | 연동 | 실행 |
|---|---|---|
| [모듈 선택과 의존 방향](docs/architecture/modules.md) | [내부 고객 서비스](docs/guides/internal-client.md) | [메시지와 큐](docs/guides/messaging.md) |
| [업무별 패키지 배치](docs/architecture/packages.md) | [외부 발송과 멱등성](docs/guides/external-client.md) | [워커와 배치](docs/guides/worker-batch.md) |
| | [AI 입력과 출력 검증](docs/guides/ai-client.md) | |

[확장 예제](extensions)는 임시 복사본에만 6개 모듈을 더한다. extension-demo 프로필은 테스트 컨텍스트에서만 활성화한다. 고객·모델·메일 서버는 로컬 대역이며 작업과 검토 요청은 [MySQL 큐와 Outbox](docs/guides/messaging.md)에 저장한다. [상담 조건](extensions/docs/domain/ticket.md)을 참고한다.

`exampleFastCheck`, `exampleCheck`, `exampleCi`는 정상 흐름과 실패 처리를 실행한 뒤 복사본에 잘못된 API 의존성과 잘못된 클라이언트 패키지를 넣는다. Batch와 Worker의 행동 누락과 잘못된 역할도 각각 검사한다. 여섯 진단이 모두 나오면 `Extension flow and six negative boundary checks verified`가 표시된다. `regressionTest`는 Partner 복사본에서 기존 127건과 추가 13건을 검증한다. 별도 예제 복사본에서 트랜잭션 추가, 101건만 거절하는 조건, 배치 문법 오류를 주입하고 실제 Stop 훅의 진단 3개를 대조한다.
