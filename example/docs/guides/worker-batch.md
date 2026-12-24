# 배치와 워커의 차이

배치는 이번 실행에서 처리할 범위를 정한다. 워커는 전달받은 작업 하나를 처리한다. 예제에서는 둘 다 Spring 빈이다. 스케줄러나 독립 실행 프로세스는 띄우지 않는다.

| 구분 | TicketEnqueueBatch | TicketDraftCreateWorker |
|---|---|---|
| 트리거 | TicketSelection | TicketDraftRun |
| 처리 단위 | 전달받은 상담 번호 최대 100개 | 지정 횟수 반복, 호출당 한 건 |
| 책임 | TicketEnqueueCommand 생성 후 TicketEnqueueUseCase 호출 | TicketDraftCreateUseCase 호출 |
| 실패 시 확인 | 부분 등록 여부 | 꺼낸 작업의 재처리와 중복 발송 여부 |

`./gradlew exampleFastCheck`에서 ExtensionFlowTest가 트리거 순서를 제어한다. 빈 큐에서 꺼내면 예외가 발생하므로 상시 실행하려면 대기 및 종료 신호을 구현해야 한다.

100건 상한은 TicketEnqueueCommand 생성자가 검사한다. TicketDraftCreateWorker는 TicketDraftRun.count만큼 동기 호출하며 예외가 발생하면 그 시점에 반복을 중단한다. TicketDraftCreateUseCase는 트랜잭션 없이 큐에서 한 건을 꺼내 외부 요청을 보낸다. 초안과 검토 요청을 한 트랜잭션으로 저장한다. TicketReviewRun 신호를 받은 TicketReviewSendWorker가 TicketReviewSendUseCase를 호출해 [Outbox](messaging.md)에서 검토 요청을 하나씩 전송한다.

정기 집계라면 배치만으로 충분할 수 있다. 이벤트별 지연 시간과 처리량을 따로 관리해야 할 때 워커를 도입한다. 독립 배포가 필요해지면 API와 다른 실행 진입점을 만들고 [모듈 경계](../architecture/modules.md)를 다시 검토한다.
