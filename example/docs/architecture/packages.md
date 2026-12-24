# 업무를 기준으로 파일 찾기

기본 패키지 뒤에 업무 이름을 먼저 둔다. 상담 초안 생성은 ticket 한 곳에서 시작한다. 각 행은 같은 소스 루트 아래에 있는 것처럼 보이지만 실제 모듈은 다르다.

| 모듈 | 기본 패키지 뒤의 경로 | 대표 타입 |
|---|---|---|
| application | ticket.application.command | TicketEnqueueUseCase, TicketQueue, TicketDraftCreateUseCase, TicketCustomerClient, TicketDraftClient, TicketReviewNotifier |
| client-customer | ticket.infra.customer | TicketCustomerHttpClient |
| client-ai | ticket.infra.ai | TicketDraftHttpClient |
| client-mail | ticket.infra.mail | TicketReviewHttpNotifier |
| messaging | ticket.infra.messaging | TicketMemoryQueue |
| batch | ticket.batch | TicketEnqueueBatch |
| worker | ticket.worker | TicketDraftCreateWorker |

고객 정보를 읽는 호출도 초안 생성 명령의 일부라면 command가 소유한다. 화면에 보여줄 고객 조회는 별도 application.query에 조회 모델과 Reader를 둔다. 두 경로는 서로 호출하지 않는다.

업무가 사용하는 포트는 기능 이름으로, 구현은 전송 방식이나 공급자 이름으로 구분한다. HTTP 응답 타입을 포트의 반환값에 노출하지 않는다. 예제에서 AI 구현을 infra.mail로 옮기면 sourcesCheck가 모듈과 패키지 불일치를 보고한다.

[모듈 선택 기준](modules.md)
