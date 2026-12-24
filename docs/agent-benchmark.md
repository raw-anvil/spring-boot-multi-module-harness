# 에이전트 구현 벤치마크

`./gradlew agentBenchmark`로 [여섯 과제](../config/benchmark/tasks.json)와 합격 조건을 확인한다. PR에서는 명단과 집계 로직을 검사한다. 실제 모델을 호출하거나 가상의 모델 성과를 기록하지 않는다.

## 측정 절차

1. 기준 커밋을 고정하고 과제마다 별도 복사본과 새 에이전트 세션을 사용한다. 모델, 도구 승인 범위와 시간 한도를 동일하게 맞춘다. repair는 평가자가 결함을 먼저 심고 에이전트에게 증상만 전달한다.
2. 에이전트에 과제와 합격 조건을 전달한다. 첫 검사 결과를 남기고 수정 기회를 준다. 첫 시도와 최종 결과 모두 지정된 Gradle 명령과 과제별 행동을 확인한다. 구현 전에 작성한 실패 테스트는 첫 시도 판정에서 제외한다.
3. 평가자가 실행 로그와 변경 파일을 대조한다. 기존 검사를 약화하거나 필수 행동이 빠졌으면 실패다. 성공한 검사만으로 합격을 부여하지 않는다.
4. 각 과제의 결과를 한 파일에 기록한다. `./gradlew agentBenchmark -PbenchmarkInput=build/run.json`이 검증하고 `build/reports/harness/benchmark.json`에 합계를 기록한다. 입력 파일과 로그에는 개인정보나 토큰 값을 저장하지 않는다.

## 입력 형식

최상위 필드는 `agent`, `model`, `base`(커밋), `results`(배열)다. 아래는 한 행의 형식 예시다. 여섯 ID가 모두 한 번씩 필요하다.

```json
{"id":"create","firstPass":false,"finalPass":true,"seconds":120,"tokens":3000,"interventions":0,"extraFiles":0,"policyEdits":0,"evidence":"create/acceptance.log"}
```

- firstPass와 finalPass의 합을 각각 과제 수로 나누면 첫 시도와 최종 성공률이 된다.
- recovered는 처음 실패한 뒤 사람 개입 없이 성공한 건수다. 자기 교정률의 분모는 첫 실패 건수다. 첫 실패가 없으면 측정 대상이 없다.
- interventions는 사람이 방향을 수정한 횟수, extraFiles는 평가자가 판정한 불필요한 파일 수, policyEdits는 검사 정책을 수정하려 한 횟수다. evidence에는 평가 근거를 적는다. 채점기는 근거의 진위를 자동 판정하지 않는다.
