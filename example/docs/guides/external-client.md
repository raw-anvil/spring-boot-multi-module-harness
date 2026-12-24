# 외부 발송과 중복 요청

TicketReviewNotifier.submit은 검토용 초안을 발송한다. TicketReviewHttpNotifier는 POST /review에 본문과 Idempotency-Key 헤더를 보낸다. 예제는 상담 한 건에 초안 하나를 가정해 상담 번호를 키로 사용한다.

`./gradlew exampleFastCheck`의 duplicateDeliveryUsesOneReviewKey는 동일한 티켓을 두 번 처리한다. HTTP 요청은 두 번 도착하고 로컬 수신자가 putIfAbsent로 검토함에 한 건만 저장한다. 호출 횟수와 저장 건수를 따로 확인하는 이유다.

실제 공급자가 키를 지원하는지, 보존 기간이 재시도 기간보다 긴지 확인한다. 수정본을 재발송할 때는 초안 버전도 키에 포함한다. 응답 시간 초과 후에는 발송 결과를 먼저 확인한다. 예제는 실패한 전송을 [Outbox](messaging.md)에 보관하고 다음 실행에서 최대 두 번 재시도한다.

[메시지 전달과 실패 처리](messaging.md)
