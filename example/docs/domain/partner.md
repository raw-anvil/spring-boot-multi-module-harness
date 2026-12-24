파트너 등록·조회 예제를 변경할 때 읽는다.

# 파트너 예제

Partner는 새 서비스의 쓰기와 읽기를 연결해 보는 예제다. 이름 정규화, 중복, 상태 전이 정책을 전제하지 않는다.

| 조건 | 결과 |
|---|---|
| 등록이 반환한 UUID로 단건을 조회한다 | 등록한 파트너의 ID와 이름이 반환된다. |
| 존재하지 않는 UUID로 조회한다 | HTTP 404를 반환한다. |
| local 프로필을 사용하지 않는다 | 예제 API를 노출하지 않는다. |

등록의 저장 계약과 조회의 프로젝션은 독립적이므로 두 경로가 일치하는지 확인한다.
관련 코드는 `PartnerRegisterUseCase`, `PartnerGetUseCase`, `com.rawanvil.harness.PartnerApiIntegrationTest.roundTrip`이다.

권한 정책이 결정되지 않아 예제는 local 프로필과 루프백에서만 사용한다.
다른 환경으로 옮기기 전 접근 정책을 결정하고 미인증 및 타인 조회 테스트를 추가한다.
관련 코드는 `PartnerController`와 `com.rawanvil.harness.PartnerApiIntegrationTest.exampleIsUnavailableOutsideLocal`이다.
