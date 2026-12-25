# Spring Harness

## 구조와 읽을 곳
- 기능 하나는 네 모듈에 같은 업무 패키지 이름으로 나뉜다. 작업 전에 업무 이름으로 전체를 검색한다.
- API가 HTTP를 처리하고 application이 흐름을 조율한다. domain은 업무 규칙을, storage-db는 저장과 조회를 맡는다.
- 업무 변경 전에 `docs/domain/<업무>.md`를 읽는다. 첫 기능을 추가할 때 해당 문서를 만든다.
- 모듈이나 의존 방향을 바꾸려 할 때 [모듈 결정](docs/decisions/0001-modules.md)을 읽는다.
- [예제](example/README.md)는 임시 프로젝트에서만 실행한다. 실제 업무 코드는 루트의 네 모듈에 둔다.

## 작업 순서
1. 변경된 동작을 보여주는 테스트를 작성한다.
2. 업무 규칙과 상태 변경은 domain 객체의 메서드에 둔다. 숫자를 맞추려고 의미 없이 나누지 않는다.
3. 메서드 이름으로 의도를 설명한다. private 메서드가 늘면 다른 타입에 속하는 책임인지 검토한다.
4. 새 API를 추가하면 verifyApp가 호출하는 build-logic/src/main/java/harness/ops/Requests.java에 app.verify로 정상 응답과 최종 상태를 검증한다.
5. 업무 규칙을 바꾸면 docs/domain의 해당 문서도 같은 PR에서 현재 동작으로 갱신한다.
6. 개발 중 `./gradlew agentCheck`를 실행한다. 완료 전 `./gradlew check`와 `./gradlew verifyApp`를 실행한다.

검사 변경 시 `./gradlew harnessTest`와 전체 검사 후 `./gradlew regressionTest`로 임시 복사본에서 우회 사례를 재현한다.

## 업무 검증
- [검증 가이드](docs/testing/README.md)에서 변경에 해당하는 시나리오를 고른다.
- 여러 데이터를 바꾸면 중간 실패 후 전체 상태를, 동시 변경은 경합 후 최종 상태를 확인한다.
- 재시도를 지원하면 실패 직후와 성공 이후의 재요청을 구분한다.
- 외부 호출이 있으면 타임아웃과 실패 이후의 상태를 확인한다.
- 통합 테스트에서 상태 코드, 저장값, 참조 대상과 변경되지 않아야 할 데이터를 독립적으로 확인한다.
- 외부 계약의 대표 경계값과 거부 후 상태를 확인한다. 기대값을 운영 코드로 계산하지 않는다.
- 중요한 변경은 수정 전 실패 기록이나 임시 복사본의 결함 주입으로 테스트가 오류를 잡는지 확인한다.

## 문서 기준
- 동작이 바뀌지 않는 리팩터링은 이름이나 경로가 바뀐 경우에만 문서를 고친다.
- docs/domain의 업무 조건은 `조건 | 결과` 표로 쓴다.

## 클래스 이름
1. 역할이 있는 타입은 업무명으로 시작한다. inboundforwarding은 InboundForwarding으로 쓴다.
2. 행동은 대상 + 동사 + 역할로 짓고 PartnerRegisterUseCase, PartnerRegisterCommand, PartnerRegisterRequest처럼 맞춘다.
3. 데이터에는 동사를 빼고 단건은 PartnerView·PartnerResponse, 목록 항목은 PartnerSummaryView·PartnerSummaryResponse로 쓴다.
4. 구현체는 PartnerReader → PartnerJpaReader처럼 역할 앞에 기술명을 넣는다. Adapter와 Impl은 쓰지 않는다.
5. 도메인 객체와 값 타입은 Partner, BusinessNumber처럼 업무 용어를 그대로 쓴다.

## 판단이 필요한 규칙
- 검사는 단어의 품사를 구분하지 못한다. PartnerSummaryUseCase처럼 행동이 드러나지 않는 이름은 직접 고친다.
- 외부 API를 트랜잭션 안에서 호출하지 않는다. 조회나 호출 실패를 빈 결과로 바꾸지 않는다.
- ID로 조회하거나 수정하기 전에 현재 사용자의 권한을 확인한다. 정책이 미정이면 외부에 공개하지 않는다.
- 목록 조회에는 건수 상한을 둔다. 잘못된 요청 형식에는 400을 반환한다.
- 주석에는 외부 제약처럼 코드에서 알 수 없는 이유만 남긴다.
- 같은 지적을 두 번 받으면 이 파일에 문장을 추가하기 전에 타입, ArchUnit, 정적 검사로 막을 방법을 찾는다.
- 새 우회 사례는 config/regression/에 추가하고 의도한 실패 메시지까지 검증한다. 검사를 느슨하게 바꾸려면 사람 승인을 받는다.
- 규칙을 지킬 수 없으면 해당 코드를 보여주고 질문한다.
