# 상담 초안 예제

| 조건 | 결과 |
|---|---|
| 한 번에 100건을 초과한다 | 큐에 넣기 전에 배치를 거절한다. |
| 고객 조회가 실패하거나 모델 응답이 유효하지 않다 | 검토함에 발송하지 않는다. |
| 동일한 상담 번호가 두 번 전달된다 | 검토함은 키 하나에 한 건만 저장한다. |

## 관련 코드

`TicketEnqueueBatch.enqueue`, `TicketDraftCreateWorker.processOne`, `TicketDraftCreateUseCase.execute`, `TicketDraftHttpClient.draft`, `ExtensionFlowTest.duplicateDeliveryUsesOneReviewKey`
