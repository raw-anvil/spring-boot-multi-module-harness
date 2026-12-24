# 모듈을 나누는 기준

새 프로젝트의 기본값은 api, application, domain, storage-db 네 개다. 저장소 루트에서 `./gradlew exampleFastCheck`를 실행하면 임시 프로젝트에만 다음 여섯 개를 추가한다. 아래 표에서는 프로젝트 이름 접두사를 생략했다.

| 모듈 | 변경될 수 있는 계약 | 시작 지점 |
|---|---|---|
| client-customer | 사내 고객 시스템의 경로와 응답 | [내부 호출](../guides/internal-client.md) |
| client-ai | 모델에 전달할 입력과 응답 형식 | [AI](../guides/ai-client.md) |
| client-mail | 검토함 발송과 중복 처리 | [외부 호출](../guides/external-client.md) |
| messaging | 메시지 저장 및 전달 방식 | [메시지](../guides/messaging.md) |
| batch, worker | 한 번에 선택하는 양과 한 건을 처리하는 방식 | [실행 역할](../guides/worker-batch.md) |

## 실제 서비스에 하나만 도입하려면

1. 새 업무의 포트를 [업무별 패키지](packages.md)에 정의한다. 같은 시스템의 API가 하나 늘면 기존 클라이언트를 먼저 살핀다.
2. 모듈 결정 문서를 추가하고 settings.gradle.kts에 필요한 모듈 하나를 등록한다. 예제의 클라이언트 빌드처럼 harness.java를 적용하고 application을 implementation으로 참조한다.
3. ExtensionLayout에 모듈 역할과 패키지 접미사를 명시한다. modulesCheck는 각 확장 모듈이 application만 컴파일 경로에서 보고 API는 확장 모듈을 runtimeOnly로 조립하는지 검사한다.
4. API의 runtimeOnly 선언과 Workspace의 복사·초기화 목록을 함께 갱신한다. 예제 복사본은 자체 모듈 목록을 사용하므로 실제 서비스용 모듈이 섞이지 않는지 확인한다.
5. 새 프로젝트명으로 initProject를 실행한 복사본에서 검사한다. 구현을 직접 참조하거나 클라이언트끼리 연결했을 때 실패하는 테스트도 남긴다.

예제는 단일 프로세스 안에서 동작한다. 별도 배포가 필요하면 실행 모듈의 의존 그래프와 기동 검사를 별도로 설계한다.
