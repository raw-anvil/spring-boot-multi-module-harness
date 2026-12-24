# 상담 초안 예제

| 조건 | 결과 |
|---|---|
| 빈 큐에 100건을 요청한다 | 100건을 모두 등록한다. |
| 한 번에 100건을 초과한다 | 큐에 넣기 전에 배치를 거절한다. |
| 고객 조회가 실패하거나 모델 응답이 유효하지 않다 | 검토함에 발송하지 않는다. 30초 뒤부터 다시 시도할 수 있고 세 번째 실패는 최종 실패로 남긴다. |
| 유효한 초안이 생성된다 | 초안과 검토 요청을 함께 저장한다. 이후 별도 워커가 전송한다. |
| 동일한 상담 번호가 두 번 전달된다 | 검토함은 키 하나에 한 건만 저장한다. |

## 관련 코드

`TicketEnqueueBatch.enqueue`, `TicketDraftCreateWorker.process`, `TicketDraftCreateUseCase.execute`, `TicketDraftHttpClient.draft`, `TicketJdbcQueue.complete`, `TicketReviewSendUseCase.execute`, `ExtensionFlowTest.duplicateDeliveryUsesOneReviewKey`
