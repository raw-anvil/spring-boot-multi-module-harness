# 업무 동작 검증

먼저 성공 전후의 상태와 실패해도 변하지 않아야 할 값을 정한다. 아래 표에서 변경에 해당하는 검증만 고른다. 외부 인프라가 없어도 도메인 규칙은 단위 테스트로 검증할 수 있다.

[저장 결과 확인](state-verification.md)과 [테스트의 결함 탐지 확인](test-effectiveness.md)을 참고한다. 통합 테스트가 독립적으로 결과를 검증하도록 하고 verifyApp에서 앱 실행과 API 계약을 별도로 점검한다.

| 적용 조건 | 검증할 결과 |
|---|---|
| 데이터나 연관 관계가 바뀐다 | 두 대상을 구분하고 저장값과 참조 ID를 직접 확인한다. |
| 입력 경계가 외부 계약에 영향을 준다 | 허용 끝값과 바로 바깥값을 통합 테스트에서도 확인한다. |
| 여러 테이블을 변경한다 | [마지막 쓰기 실패 시 앞선 쓰기도 취소](atomicity.md) |
| 같은 자원을 동시에 바꿀 수 있다 | [최종 상태와 성공 횟수](concurrency.md) |
| 요청 키를 제공한다 | [중복 및 다른 내용의 키 재사용](idempotency.md) |
| 재시도를 지원한다 | [실패 후 같은 요청을 다시 처리](idempotency.md) |
| 재시작을 견뎌야 한다 | [새 프로세스에서 동일한 상태를 조회](recovery.md) |
| 접근 범위가 다르다 | 다른 사용자와 권한 회수 후 접근을 시도한다. 응답에 보호 필드가 없고 DB가 그대로인지 확인한다. 재전송에도 반복한다. |
| 상태 전이와 값 제약이 있다 | 도메인 단위 테스트로 최솟값 직전·경계·직후, 잘못된 전이, 거부 후 불변 상태를 검증한다. |
| 외부 의존성이 있다 | [타임아웃, 응답 유실과 재처리](recovery.md) |

## 첫 HTTP 시나리오

[Requests.java](../../build-logic/src/main/java/harness/ops/Requests.java)의 verify에 정상 요청과 오류 요청을 작성한다. 아래 예시는 경로와 예상 응답을 실제 계약에 맞춰 바꾼다.

```java
app.verify(200, "GET", "/items/1", null, body ->
        new groovy.json.JsonSlurper().parseText(body).equals(java.util.Map.of("id", 1)));
app.expect(404, "/items/999", null);
```

verify는 상태, 요청 ID, 구조화 로그와 결과 조건을 확인한다. 2xx 응답의 검증이 성공해야 해당 경로와 핸들러를 실행한 것으로 센다. expect는 오류 경로 등 보조 호출용이다. 쓰기 요청은 응답뿐 아니라 저장 결과도 비교한다. 204는 본문이 비었는지와 실제 삭제 여부를 검사한다. 조건식의 의미와 업무상 올바른 정답은 사람이 검토한다.

[실행 예제](../../example/build-logic/src/main/java/harness/ops/Requests.java)와 [동시성·롤백 실험](../../example/build-logic/src/main/java/harness/ops/ScenarioProof.java)은 ./gradlew exampleVerify로 실행한다. 이 도구들은 로컬 검증용 임시 MySQL에서만 사용한다. 운영 모듈에 의존성을 추가하지 않는다.
