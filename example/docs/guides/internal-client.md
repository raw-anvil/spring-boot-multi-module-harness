# 내부 고객 시스템 호출

상담 번호로 주제를 가져오는 계약은 TicketCustomerClient.topic이다. TicketCustomerHttpClient가 GET /tickets/{id}로 호출한다. 응답은 예제용 일반 텍스트다. 루트에서 `./gradlew exampleFastCheck`를 실행하면 로컬 HTTP 서버가 T1에 refund를 반환한다.

| 상황 | 예제의 동작 |
|---|---|
| 정상 응답 | 주제만 다음 단계에 전달한다. |
| 등록되지 않은 번호 | 404 예외가 호출자에게 전파되고 검토함 요청은 0건이다. |
| 빈 응답 | Missing ticket topic 오류로 중단한다. |

실제 연동에서는 고객 접근 권한과 서비스 인증을 분리해 확인한다. HTTP 또는 gRPC의 요청·응답 매핑은 클라이언트 안에 둔다. 예제는 세 경로가 한 로컬 서버를 공유한다. 운영 전에는 대상마다 주소, 인증, 연결 및 응답 제한 시간을 분리한다. DB 트랜잭션을 유지한 채 응답을 기다리지 않는다.

[다음 단계인 AI 초안 생성](ai-client.md)
