# AI 초안을 검토함으로 보내기

TicketDraftCreateUseCase는 TicketDraftClient.draft에 고객 주제만 전달한다. TicketDraftHttpClient가 POST /draft로 받은 결과를 검사한다. 예제는 모델을 호출하지 않고 루프백 HTTP 서버가 정해진 문자열을 반환한다. 모델 품질이나 요금은 측정하지 않는다.

| 조건 | 결과 |
|---|---|
| 응답이 비었거나 공백뿐이다 | Invalid draft 오류로 중단한다. |
| 응답이 자바 String.length() 기준 500을 초과한다 | 검토함을 호출하지 않는다. |
| 검증을 통과한다 | [검토함](external-client.md)에 초안을 전달한다. 고객에게 자동 발송하지 않는다. |

`./gradlew exampleFastCheck`의 invalidModelOutputStopsDelivery에서 긴 응답을 재현한다. 실제 공급자를 붙일 때는 프롬프트 버전, 모델 이름, 출력 한도와 비용 한도를 어댑터에서 관리한다. 고객 원문과 비밀값을 로그에 남기지 않는다. 모델 출력은 신뢰하지 않으며 외부 작업을 실행하기 전에 권한과 승인 여부를 다시 확인한다.
