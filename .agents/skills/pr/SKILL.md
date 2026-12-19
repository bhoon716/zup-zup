---
name: pr
description: 줍줍(bhoon716/zup-zup)의 GitHub 풀 리퀘스트를 생성·수정하거나 병합할 때 사용한다.
---

# Pull Request

## 생성·수정

1. `dev`는 개발 통합, `main`은 운영 기준 브랜치다. 일반 작업은 최신 `origin/dev`에서 `feat/<작업명>`, `fix/<작업명>`, `docs/<작업명>` 같은 브랜치를 만들어 `dev`에 PR을 연다. 도구 이름 접두사는 붙이지 않고, 관련 이슈가 있으면 번호를 포함한다. PR의 대상 브랜치를 기준으로 변경 범위를 확인한다. 추가 Git 워크트리는 만들거나 사용하지 않는다.
2. 커밋 제목·본문은 [커밋 지침](../commit/SKILL.md)을 따른다. PR 제목은 한국어 Conventional Commits로, PR 본문은 한국어로 작성한다. 코드 식별자·명령·버전 등 고정 표기는 원문을 유지한다. 한국어와 작성 형식은 CI가 아니라 작성자가 확인한다. Squash 커밋 제목은 기본적으로 PR 제목을 사용하되 최종 제목과 본문을 병합 전에 확인한다.
3. PR을 만들거나 수정하기 전에 현재 로컬 브랜치의 [.github/pull_request_template.md](../../../.github/pull_request_template.md)를 읽고 이 양식으로 본문을 작성한다.
   - 기본 항목은 **변경 요약**(왜 바꾸고 무엇이 달라지는지)과 **검증 결과**(실행한 검사·결과 또는 미실행 사유)다.
   - 이슈, 배포·롤백, 의존성, 화면 증빙은 해당할 때만 추가한다. 가이드 주석이나 빈 항목을 본문에 남기지 않는다.
   - 이슈 최종 해결은 `Closes #123`, 일부만 해결하면 `Refs #123`을 사용한다. CI 통과는 GitHub에서 확인한 뒤 기록한다.
   - CLI로 PR을 만들거나 수정할 때는 완성한 본문을 `--body-file`로 전달한다.
4. 유형(`type:feature`, `type:bug`, `type:refactor`, `type:docs`, `type:chore`, `type:security`)과 필요한 영역(`area:web`, `area:server`, `area:db`, `area:infra`, `area:ci`, `area:observability`) 라벨을 적용한다. 필요하면 이슈에 `priority:P0`~`priority:P3`를 부여한다.
5. 사용자 요청 범위에서 브랜치를 push하고 기존 PR이 있으면 업데이트한다. 새 PR은 일반 PR로 열고 URL을 보고한다. GitHub Projects 보드는 사용하지 않는다.

## 검증과 병합

- PR CI의 최종 `CI` 검사를 확인하고, 변경 영역별 검증은 [.github/workflows/ci.yml](../../../.github/workflows/ci.yml)을 따른다.
- 일반 변경은 `dev`로, 배포할 변경은 `dev → main` 릴리스 PR로 스쿼시 병합한다. 긴급 운영 수정은 `origin/main`에서 시작해 `main`에 PR을 연 뒤 해당 변경을 `dev`에도 반영한다.
- 릴리스나 긴급 수정이 `main`에 들어가면 최신 `origin/main`을 `dev`에 병합해 두 브랜치의 기준점을 맞춘다. `dev`의 기존 커밋을 버리거나 강제 푸시하지 않는다. 운영 이력 동기화만 일반 작업 PR과 별도로 처리한다. 병합 커밋이 필요하면 메시지는 한국어로 작성한다.
- `main`의 보호 규칙은 Squash Merge, `CI` 통과, 리뷰 대화 해결, 선형 이력을 요구한다. 병합 요청을 받은 경우 최신 head의 체크와 충돌 상태를 확인한 뒤 처리한다.
- 병합·Auto-merge·운영 배포는 사용자 승인 범위에서만 실행한다. 병합된 임시 작업 브랜치는 GitHub 자동 삭제 설정을 이용한다. 상시 브랜치인 `main`과 `dev`는 삭제하지 않는다.
- 배포 확인이 요청되면 Vercel Preview·Production과 OCI Production CD를 구별하고 실제 실행 결과와 readiness를 확인한다.
