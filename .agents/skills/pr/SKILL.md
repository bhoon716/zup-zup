---
name: pr
description: 줍줍(bhoon716/zup-zup)의 GitHub 풀 리퀘스트를 생성·수정하거나 병합할 때 사용한다.
---

# Pull Request

## 생성·수정

1. 최신 `origin/main`과 작업 브랜치의 diff·커밋 범위를 확인한다. 새 작업은 `main`에서 시작한다. 기존 `dev`의 변경은 사용자 요청에 맞는 범위로 정리한다. Codex 작업 브랜치는 `codex/<type>/<작업명>` 형식을 사용하고 관련 이슈가 있으면 번호를 포함한다.
2. 커밋과 PR 제목은 [commit](../commit/SKILL.md) 스킬의 한국어 Conventional Commits 형식을 따른다. PR 제목은 Squash Merge 후 `main`의 커밋 제목이 된다.
3. PR을 만들거나 수정하기 전에 현재 로컬 브랜치의 [.github/pull_request_template.md](../../../.github/pull_request_template.md)를 읽고 이 양식으로 본문을 작성한다.
   - 기본 항목은 **변경 요약**(왜 바꾸고 무엇이 달라지는지)과 **검증 결과**(실행한 검사·결과 또는 미실행 사유)다.
   - 이슈, 리뷰 요청, 배포·롤백, 의존성, 화면 증빙은 해당할 때만 추가한다. 가이드 주석이나 빈 항목을 본문에 남기지 않는다.
   - 이슈 최종 해결은 `Closes #123`, 일부만 해결하면 `Refs #123`을 사용한다. CI 통과는 GitHub에서 확인한 뒤 기록한다.
   - CLI로 PR을 만들거나 수정할 때는 완성한 본문을 `--body-file`로 전달한다.
4. 유형(`type:feature`, `type:bug`, `type:refactor`, `type:docs`, `type:chore`, `type:security`)과 필요한 영역(`area:web`, `area:server`, `area:db`, `area:infra`, `area:ci`, `area:observability`) 라벨을 적용한다. 필요하면 이슈에 `priority:P0`~`priority:P3`를 부여한다.
5. 사용자 요청 범위에서 브랜치를 push하고 기존 PR이 있으면 업데이트한다. 새 PR은 기본적으로 Draft로 열고 URL을 보고한다. GitHub Projects 보드는 사용하지 않는다.

## 검증과 병합

- PR CI의 최종 `CI` 검사를 확인하고, 변경 영역별 검증은 [.github/workflows/ci.yml](../../../.github/workflows/ci.yml)을 따른다.
- `main`의 보호 규칙은 Squash Merge, `CI` 통과, 리뷰 대화 해결, 선형 이력을 요구한다. 병합 요청을 받은 경우 최신 head의 체크와 충돌 상태를 확인한 뒤 처리한다.
- 병합·Auto-merge·운영 배포는 사용자 승인 범위에서만 실행한다. 병합된 작업 브랜치는 GitHub 자동 삭제 설정을 이용한다.
- 배포 확인이 요청되면 Vercel Preview·Production과 OCI Production CD를 구별하고 실제 실행 결과와 readiness를 확인한다.
