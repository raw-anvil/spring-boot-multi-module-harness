모듈을 추가하거나 컴파일 의존 방향을 변경하기 전에 읽는다.

# 0001. 실행과 업무, 저장의 변경 범위를 분리한다

업무마다 하위 프로젝트를 만들면 첫 기능부터 빌드 설정이 반복된다. 기술 경계를 네 프로젝트로 고정하고 업무별 탐색에는 같은 패키지 경로를 사용한다.

저장 구현은 실행 시 Spring이 조립한다. 컴파일 시에도 API에서 저장 구현을 볼 수 있게 하면 HTTP 응답에 JPA 타입이 섞여도 발견이 늦어진다.
읽기 포트는 조회 모델을 소유하는 application에 두고, 저장 계약은 업무 모델을 소유하는 domain에 둔다.
이 결정의 영향을 확인할 때 `PartnerController`, `PartnerReaderAdapter`, `PartnerRepositoryAdapter`, `ArchitectureTest`와 루트의 `modulesCheck`를 함께 본다.

결정이 바뀌면 새 번호의 문서를 작성하고 이 문서 첫 줄에 대체 경로를 추가한다.
