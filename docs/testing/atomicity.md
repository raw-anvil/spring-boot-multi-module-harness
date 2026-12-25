# 중간 실패와 롤백

[Scenarios](../../build-logic/src/main/java/harness/ops/Scenarios.java)는 verifyApp의 임시 MySQL에서 지정한 테이블 쓰기를 트리거로 거부한다. INSERT, UPDATE, DELETE 중 실제로 마지막에 실행되는 작업을 선택한다.

```java
var state = Scenarios.snapshot(app, "SELECT id, status FROM items ORDER BY id");
var events = Scenarios.snapshot(app, "SELECT id, item_id FROM events ORDER BY id");
Scenarios.duringFault(app, "events", Scenarios.Write.INSERT,
        () -> app.expect(500, "/items", input));
state.assertUnchanged(app);
events.assertUnchanged(app);
```

행 수가 같아도 값이 바뀔 수 있다. 결정적인 정렬과 실제 변경 대상 컬럼을 사용한다. 트리거는 콜백 동안 해당 테이블의 모든 쓰기에 적용되고 종료 시 삭제된다. 같은 요청을 장애 제거 후 다시 보내 성공까지 확인한다. 다른 이유로 실패한 경우를 구분하도록 정상 입력을 사용한다.

통합 테스트에서는 실패 직전과 직후에 별도 연결로 대상 행, 참조 행, 발행 대기 기록을 읽는다. 계약상 남겨야 하는 실패 이력은 예상한 내용과 건수를 따로 확인한다.
