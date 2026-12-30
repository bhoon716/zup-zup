# 트러블슈팅 — 여석 이메일 링크 변경 후 발송 실패 통합 테스트 오류

- 발생일 — 2026-12-29
- 상태 — 수정 완료
- 해결일 — 2026-12-30
- 영향 범위 — 서버 CI의 여석 이메일 재시도 통합 테스트
- 관련 자료 — [이슈 #167](https://github.com/bhoon716/zup-zup/issues/167), [PR #158 서버 검증 로그](https://github.com/bhoon716/zup-zup/actions/runs/52531176030/job/162524870176)

## 문제 현상

서버 통합 테스트 15건 중 이메일 제공자 장애를 모의하는 1건이 실패했다. 강의 수집 결과가 유지되고 재시도 작업이 1건 예약되는지 확인하기 전에 Mockito 호출 검증에서 중단됐다.

## 재현 방법

1. 커밋 `eb11ad566`의 `apps/server`에서 다음 명령을 실행한다.

   ```sh
   ./gradlew modulithIntegrationTest --tests '*ModulithEventIntegrationTest.providerFailureDoesNotRollbackTheCommittedCatalogAndSchedulesRetry'
   ```

2. 테스트 결과에서 `emailSender.sendDelivery`의 마지막 인자를 비교한다. 기대값은 `/`이고 실제 값은 `/notifications?seat_alert=email`이다.

## 원인 분석

- 확인한 증거 — CI 로그에 `ModulithEventIntegrationTest.java:572`의 `ArgumentsAreDifferent`가 기록됐다. 로컬 테스트 결과 XML에서도 다섯 번째 인자만 달랐다.
- 근본 원인 — [이메일 링크 변경](https://github.com/bhoon716/zup-zup/commit/7e1c12c27) 이후 통합 테스트의 예외 설정과 호출 검증에 이전 경로가 남았다. 실제 호출이 예외 설정과 일치하지 않아 모의 발송기가 503 오류를 발생시키지 않았다.

## 해결 방법

테스트에 여석 이메일의 기대 경로를 상수로 정의하고 503 예외 설정과 호출 검증에서 함께 사용한다. 실제 발송 코드와 독립적으로 경로를 검사하고, 수집 결과와 재시도 작업 수에 대한 검증을 유지한다.

## 검증

| 검증 항목 | 방법 | 결과 |
| --- | --- | --- |
| 재현 시나리오 | 이메일 제공자 503 오류 후 강의 정보와 재시도 작업 수 확인 | 통과, 강의 정보 유지 및 재시도 1건 확인 |
| 서버 회귀 검사 | `./gradlew check modulithIntegrationTest sessionTest bootJar --no-daemon` | 기본 571건, 통합 15건, 세션 7건 통과 및 빌드 성공 |
