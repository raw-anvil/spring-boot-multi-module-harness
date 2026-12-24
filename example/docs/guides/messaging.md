# 큐를 통한 작업 전달

TicketEnqueueUseCase가 TicketQueue.publish로 상담 번호를 넣고 TicketDraftCreateUseCase가 take로 한 건을 꺼낸다. 실제 구현 TicketMemoryQueue는 프로세스 안에서 최대 100건을 보관한다. Spring 이벤트는 배치와 워커를 호출하는 동기 신호로만 쓴다.

`./gradlew exampleFastCheck`에서 큐에 두 건을 넣은 직후 발송 횟수는 0이다. TicketDraftRun 이벤트를 한 번에 2건 처리하도록 보내면 두 건이 순서대로 처리된다.

| 예제의 한계 | 영속 브로커 도입 시 결정할 것 |
|---|---|
| 재시작하면 큐가 사라지고 다른 서버와 공유되지 않는다 | 메시지 계약과 보존 기간, DB 변경과 함께 기록할 outbox |
| 꺼낸 뒤 실패하면 자동 복구가 없다 | 처리 성공 후 승인, 제한된 재시도와 실패 메시지 격리 |
| 큐가 가득 차면 추가 도중 실패할 수 있다 | 생산 속도 제한, 부분 성공 기록과 재개 지점 |
| 중복 이벤트를 허용한다 | 소비자와 [외부 발송](external-client.md)의 멱등 키 |

로컬 예제 전용이다. remove()로 먼저 꺼내므로 모델 호출이 실패해도 해당 건은 이미 큐에서 사라졌다. 재시도나 재등록은 없다.

Kafka를 쓰려면 전송 어댑터에서 직렬화와 소비 위치를 관리한다. application에는 Kafka 라이브러리 타입을 노출하지 않는다.
