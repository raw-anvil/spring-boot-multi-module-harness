# 업무를 기준으로 파일 찾기

기본 패키지 뒤에 업무 이름을 먼저 둔다. 상담 초안 생성은 ticket 한 곳에서 시작한다. 각 행은 같은 소스 루트 아래에 있는 것처럼 보이지만 실제 모듈은 다르다.

| 모듈 | 기본 패키지 뒤의 경로 | 대표 타입 |
|---|---|---|
| application | ticket.application.command | TicketEnqueueUseCase, TicketQueue, TicketDraftCreateUseCase, TicketCustomerClient, TicketDraftClient, TicketReviewNotifier, TicketReviewSendUseCase, TicketOutboxQueue |
| client-customer | ticket.infra.customer | TicketCustomerHttpClient |
| client-ai | ticket.infra.ai | TicketDraftHttpClient |
| client-mail | ticket.infra.mail | TicketReviewHttpNotifier |
| messaging | ticket.infra | TicketJdbcQueue, TicketOutboxJdbcQueue |
| batch | ticket.batch | TicketEnqueueBatch |
| worker | ticket.worker | TicketDraftCreateWorker, TicketReviewSendWorker |

고객 정보를 읽는 호출도 초안 생성 명령의 일부라면 command가 소유한다. 화면에 보여줄 고객 조회는 별도 application.query에 조회 모델과 Reader를 둔다. 두 경로는 서로 호출하지 않는다.

업무가 사용하는 포트는 기능 이름으로, 구현은 전송 방식이나 공급자 이름으로 구분한다. HTTP 응답 타입을 포트의 반환값에 노출하지 않는다. 예제에서 AI 구현을 infra.mail로 옮기면 sourcesCheck가 모듈과 패키지 불일치를 보고한다.

[모듈 선택 기준](modules.md)

## 이름을 바꿀 때 함께 볼 것

| 계층 | 허용 역할 |
|---|---|
| presentation | Controller, Request, Response |
| application.command | UseCase, Command, Client, Notifier, Queue |
| application.query | UseCase, Query, Reader, View, Client, Notifier |
| infra 및 그 하위 연동 패키지 | Entity, Reader, Repository, Client, Notifier, Queue |
| batch | Batch |
| worker | Worker |

PartnerRegisterRequest, PartnerRegisterCommand, PartnerRegisterUseCase는 PartnerRegister를 공유한다. PartnerGetQuery와 PartnerGetUseCase도 같은 규칙을 따른다. 단건 데이터는 PartnerView와 PartnerResponse, 목록 항목은 PartnerSummaryView와 PartnerSummaryResponse로 쓴다. 역할 없는 record와 enum은 TicketSelection처럼 업무명으로 시작한다. 도메인의 값 타입에는 업무 용어를 쓴다.

구현은 포트 이름의 역할 바로 앞에 Jpa, Http, Memory 중 실제 기술을 넣는다. PartnerSummaryReader의 JPA 구현은 PartnerSummaryJpaReader다. 새 기술을 도입할 때는 ArchitectureTest의 기술 이름과 허용·실패 사례를 함께 변경한다. 허용 목록에 없는 역할은 먼저 논의한다.
