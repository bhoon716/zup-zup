---
name: zup-zup-repo-management
description: 줍줍(bhoon716/zup-zup) 저장소의 이슈, 브랜치, 커밋, PR, GitHub 설정 및 릴리스를 관리할 때 사용한다. 다른 저장소의 일반 개발 작업에는 적용하지 않는다.
---

# 줍줍 저장소 운영

- 신규 작업은 최신 `origin/main` 기반의 짧은 브랜치에서 진행한다. 기존 `dev`의 미반영 작업은 사용자의 범위를 확인하여 별도 PR로 정리한다. 기존 변경이나 브랜치는 임의 삭제하지 않는다.
- 작업 브랜치는 `feat/123-seat-alert`, `fix/145-session`, `chore/deps` 형태를 사용한다. Codex 브랜치에는 상위 `codex/` 접두사를 붙인다.
- 커밋과 PR 제목은 [한국어 커밋 메시지 스킬](../korean-commit-messages/SKILL.md)의 Conventional Commits 형식을 따른다.
- GitHub 이슈에는 Type(`type:feature`, `type:bug`, `type:refactor`, `type:docs`, `type:chore`, `type:security`), Priority(`priority:P0`부터 `priority:P3`), 필요한 Area(`area:web`, `area:server`, `area:db`, `area:infra`, `area:ci`, `area:observability`)를 지정한다. P0는 운영 중단·데이터 손실, P1은 핵심 기능 장애, P2는 일반 작업, P3는 낮은 영향이다. 기존 이슈가 있으면 연결한다.
- PR 작성은 `.github/pull_request_template.md`를 따른다. 최종 해결 PR만 `Closes #123`, 중간 PR은 `Refs #123`을 사용한다. 실제 실행한 검증과 DB·환경변수·배포·롤백 영향을 기록한다. UI 변경에는 필요한 화면을 첨부한다.
- `main`은 Squash Merge, 필수 `CI`, 대화 해결, 선형 이력이 적용된다. 병합 이후 브랜치 자동 삭제가 활성화되어 있다. 실제 병합이나 Auto-merge 예약은 사용자가 요청한 범위 안에서 진행한다.
- 영역별 검증은 `.github/workflows/ci.yml`을 기준으로 한다. OCI 운영 배포와 Vercel 웹 배포의 성공 여부를 별도로 확인한다. 배포나 운영 데이터 변경은 사용자 요청의 범위를 확인한 뒤 수행한다.
- 중요한 배포는 검증된 `main` 커밋을 기준으로 `vMAJOR.MINOR.PATCH` GitHub Release를 만든다. 첫 버전을 임의로 만들지 않는다. 릴리스 노트는 `.github/release.yml`을 활용하고 사용자 영향과 마이그레이션 주의사항을 검토한다.
- Dependabot은 `.github/dependabot.yml`의 자동 업데이트 정책을 따른다. 개별 PR의 변경 내용과 CI 결과를 확인하고 버전 갱신을 무조건 병합하지 않는다.
- 저장소 운영 설정이나 정책을 바꿀 때는 GitHub 실제 설정을 먼저 확인하고 기존 CI/CD 계약을 유지한다. 작업 관리는 GitHub 이슈와 PR을 사용한다. GitHub Projects 보드는 운영하지 않는다.
