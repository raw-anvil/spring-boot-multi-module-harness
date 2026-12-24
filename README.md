# spring-harness

Java 25와 Spring Boot 4.1로 시작하는 서비스 템플릿이다. [작업 지침](AGENTS.md)과 [예제 범위](docs/domain/partner.md)를 먼저 읽는다.

JDK 25와 Docker를 준비한다. 로컬 검증에는 Bash, curl, Python 3, OpenSSL도 필요하다.
`./scripts/verify.sh`는 임시 MySQL 8.0.46과 앱을 시작하고 실제 요청과 저장 결과를 확인한 뒤 종료한다.
MySQL 8.0은 지원이 종료된 호환성 대상이다. 운영 채택 전 지원 버전을 별도로 검토한다.

직접 실행하려면 로컬 DB의 DB_URL, DB_USER, DB_PASSWORD를 환경 변수로 넣고
`./gradlew :spring-harness-api:bootRun --args='--spring.profiles.active=local'`을 실행한다.
등록은 `POST /partners`에 `{"name":"Sample"}`을 보내고 반환된 UUID를 `GET /partners/{id}`에 사용한다.
권한 검증이 없는 로컬 예제를 외부에 공개하지 않는다.

## 회귀 검사

PR마다 Gradle check, 실제 API 검증, 회귀 검사 4개를 별도 러너에서 병렬 실행한다. 6개 모두 성공해야 최종 check가 통과한다.
회귀 검사는 db 5건, architecture 25건, rules 54건, build 9건이다. 각 작업은 scripts/expected.json의 사례 이름과 실행 결과를 대조한다.
개별 재현은 `python3 scripts/regression.py --lane db`처럼 실행한다. PR에서는 네 그룹을 모두 실행한다.
각 그룹은 독립된 임시 디렉터리를 사용한다. 회귀 검사 JVM에만 CPU 수를 3으로 지정하고 JIT 컴파일을 1단계로 제한한다.
Gradle 빌드 로직과 Java 컴파일은 캐시를 활용한다. 모듈 검사와 테스트 결과는 빌드 캐시에서 가져오지 않는다.
로컬에서는 `python3 scripts/regression.py`로 회귀 검사만 독립 실행할 수 있다.
동시 실행 시 Gradle 캐시 잠금 경합을 줄이기 위해 build는 기본 Gradle 홈을 사용하고 나머지 세 그룹은 `.gradle/regression/<그룹>`에 캐시와 데몬을 따로 둔다.
기존 Gradle 배포판, JDK, 사용자 설정은 심볼릭 링크로 공유한다. 단일 그룹 실행과 CI는 기본 Gradle 홈을 사용한다.
최초 실행에는 의존성 다운로드와 빌드 준비가 필요하다. 로컬 측정에서 추가 캐시 크기는 약 2.6GB였다.
Git과 Docker가 필요하다. 회귀 검사는 임시 복사본에만 위반 코드를 쓰고 원복한다.

- `scripts/original_cases.py`에 초기 80건을 둔다. 소스 검사와 Checkstyle은 묶어서 실행하고 진단을 개별 대조한다.
- `scripts/regression.py`에 리뷰에서 발견한 13건과 실행 순서를 둔다.
- 새 사례에는 고유한 식별자와 기대 진단을 지정하고 해당 묶음의 기대 개수도 갱신한다.
- 예상과 다른 오류, 차단 누락, 중복 사례, 개수 불일치는 모두 작업 실패로 처리한다.

## 검증 격리

- ArchUnit은 변형마다 운영 소스를 별도 디렉터리에 컴파일하고 같은 아키텍처 규칙을 다시 적용한다. 컴파일 실패는 규칙 검출로 인정하지 않는다.
- 스키마 위반은 마이그레이션을 마친 임시 MySQL 한 대에서 하나씩 만든다. 각 위반 전후에 정상 스키마를 확인한다. ddl-auto 변경은 앱을 따로 시작한다.
- 소스와 컴파일 검사에서 오류를 묶을 때는 파일과 진단을 함께 비교한다. 설정을 바꾸는 Gradle 검사와 Stop 훅은 실제 명령으로 따로 실행한다.
