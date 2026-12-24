# 재시작과 외부 장애

[Smoke](../../build-logic/src/main/java/harness/ops/Smoke.java)의 app.restart()는 임시 DB를 유지하고 서버 JVM을 정상 종료한 뒤 새 포트로 시작한다. 생성 응답의 식별자를 보관하고 재시작 후 조회 결과와 DB 값을 다시 비교한다. 강제 중단이나 다중 서버 간 경합은 별도 통합 테스트가 필요하다.

외부 호출은 로컬 대역을 사용한다. 연결 실패, 503, 처리 후 응답 유실을 구분한다. 호출 횟수와 외부에서 실제 반영된 건수를 각각 기록한다. 재시도 시 중복 반영되지 않는지 확인하고, 작업을 선점하는 경우 만료된 작업자가 새 결과를 변경하지 못하는지 확인한다.

[실행 가능한 확장 테스트](../../example/extensions/spring-harness-api/src/integrationTest/java/com/rawanvil/harness/ticket/TicketOutboxIntegrationTest.java)는 ./gradlew exampleCheck로 실행한다.
