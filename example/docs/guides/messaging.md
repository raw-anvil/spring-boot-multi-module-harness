# MySQL 작업 큐와 Transactional Outbox

상담 초안을 만들고 검토함으로 전달하는 두 단계는 MySQL 8.0만 공유한다. 예제 messaging 모듈의 Flyway V2가 두 테이블을 만든다. Spring 이벤트는 실행 신호다. 서버를 다시 띄운 뒤 신호를 보내면 남은 행부터 처리한다.

| 단계 | 트랜잭션 범위 |
|---|---|
| TicketSelection | TicketJdbcQueue.publish가 요청당 최대 100건을 ticket_job에 모두 등록하거나 롤백한다. |
| TicketDraftRun | 한 건을 선점해 커밋하고 고객 조회와 AI 호출을 한다. TicketJdbcQueue.complete가 초안 저장, 작업 완료, ticket_outbox 한 행 추가를 함께 커밋한다. |
| TicketReviewRun | TicketOutboxJdbcQueue가 한 건을 선점해 커밋한다. HTTP 전송이 성공하면 별도 트랜잭션으로 sent_at을 기록한다. |

두 테이블 모두 실행 직전에 `LIMIT 1 FOR UPDATE SKIP LOCKED`로 가져온다. 선점 시도마다 attempts를 올린다. DB의 UTC 시각을 사용하며 60초가 지나면 다음 실행에서 재선점할 수 있다. 완료와 실패는 job_id, claimed_at, lease_token이 일치하고 기한 내인 경우에만 반영한다.

실패하면 30초 뒤부터 다시 선점할 수 있다. 최초 시도를 포함해 3회 실패하면 failed_at을 남긴다. 마지막 시도에서 프로세스가 죽으면 기한이 지난 뒤 다음 선점 호출에서 최종 실패로 바뀐다. 예제에는 자동 폴링이나 최종 실패 재등록이 없다. [워커 실행](worker-batch.md)을 참고한다.

전송 직후 서버가 멈추면 같은 초안을 다시 보낼 수 있다. [검토함의 멱등 키](external-client.md)가 중복 저장을 막는다. 선점 만료 후 AI 호출 자체가 반복될 수도 있다. 운영 시 외부 호출의 총 제한 시간을 선점 기한보다 짧게 잡고 영구 오류 분류, 실패 건 알림, 초안 보존 기간을 정한다.

`./gradlew exampleFastCheck`는 테스트 대역으로 흐름을 검사한다. `./gradlew exampleCheck`는 Docker에서 MySQL을 띄워 동시 선점, 재선점, 최종 실패, 롤백, 앱 재시작과 중복 전송까지 확인한다.
