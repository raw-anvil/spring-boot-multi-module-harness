# 동시 요청

[Scenarios.race](../../build-logic/src/main/java/harness/ops/Scenarios.java)는 가상 스레드 2~64개를 같은 시작점에서 출발시킨다. 동일 요청의 결과가 같아야 하는 계약이라면 다음처럼 검증한다.

```java
var replies = Scenarios.race(4, () -> app.exchange(200, "POST", path, input,
        java.util.Map.of("Idempotency-Key", key), body -> !body.isBlank()));
Workspace.require(replies.stream().distinct().count() == 1, "Compare replay responses");
Workspace.require("1".equals(app.sql("SELECT COUNT(*) FROM items")), "Check duplicate writes");
```

응답에 요청별 값이 있으면 업무 식별자만 비교한다. 한 요청만 성공하고 나머지는 충돌해야 하는 계약은 통합 테스트에서 각 상태 코드를 수집해 허용된 분포와 최종 DB 상태를 모두 확인한다. 동시 출발만으로 특정 잠금 순서가 보장되지는 않는다. 필요한 경우 두 연결로 잠금과 해제 순서를 제어한다.
