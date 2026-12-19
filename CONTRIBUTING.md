# 줍줍 저장소 운영 규칙

## 작업 흐름

- 운영 기준 브랜치는 `main`이다. 새로운 작업은 최신 `origin/main`에서 시작한다.
- 기능·버그·성능·기술 부채 등 사용자나 운영에 영향을 주는 작업은 GitHub 이슈를 먼저 만들고 Type, Priority, 관련 Area 라벨을 지정한다. 작은 문서 수정은 이슈를 생략할 수 있다.
- 같은 목적의 변경을 하나의 브랜치와 PR에 담는다. `feat/123-seat-alert`, `fix/145-session`, `chore/deps`처럼 작업 종류와 이슈 번호를 포함한다. Codex가 만드는 브랜치는 `codex/` 아래에 같은 규칙을 적용할 수 있다.
- PR을 `main`으로 열고 관련 이슈에 `Closes #123`을 연결한다. 여러 PR로 나뉘는 이슈는 최종 PR에서만 `Closes`를 사용한다.
- CI 및 리뷰 대화 해결을 확인한 뒤 Squash Merge로 병합한다. 병합된 작업 브랜치는 삭제한다.
- 기존 `dev`에 남은 작업은 이력을 보존하며 별도 PR로 정리한 뒤 신규 작업부터 GitHub Flow를 사용한다.

## 커밋과 PR 제목

Conventional Commits 형식을 한국어로 작성한다.

```text
<type>(<scope>): <한국어 요약>

fix(notification): 구독 해제 후 알림 발송 방지
ci(server): 복구 스키마 검증 실행 조건 개선
```

Type은 `feat`, `fix`, `refactor`, `perf`, `docs`, `test`, `style`, `build`, `ci`, `chore`, `revert`를 사용한다. Scope는 변경 영역에 맞게 정하고 생략할 수 있다. 제목은 간결하게 작성하고 마침표를 붙이지 않는다. 호환성이 깨지는 변경은 제목의 `!`와 `BREAKING CHANGE:` 본문으로 영향과 이전 방법을 설명한다.

PR에서도 같은 제목 형식을 사용하고 주요 변경, 검증 명령 및 결과, DB migration·환경변수·배포 영향을 본문에 기록한다. UI 변경에는 필요한 경우 화면을 첨부한다. Dependabot 등 자동화 도구의 영어 제목은 허용한다.

## 이슈 라벨과 우선순위

| 분류 | 라벨 | 적용 기준 |
| --- | --- | --- |
| 유형 | `type:feature`, `type:bug`, `type:refactor`, `type:docs`, `type:chore`, `type:security` | 작업의 주요 목적 |
| 우선순위 | `priority:P0` | 운영 중단, 데이터 손실, 심각한 보안 문제 |
| 우선순위 | `priority:P1` | 핵심 기능 장애, 빠른 해결 필요 |
| 우선순위 | `priority:P2` | 일반 개선 또는 버그 |
| 우선순위 | `priority:P3` | 영향이 작은 개선 |
| 영역 | `area:web`, `area:server`, `area:db`, `area:infra`, `area:ci`, `area:observability` | 영향을 받는 기술 영역 |

PR에는 이슈와 동일한 유형·영역을 지정하고, 필요한 경우 `breaking-change`를 표시한다. GitHub Projects를 쓰는 경우 상태는 Inbox → Ready → In Progress → In Review → Done으로 관리하고, 보류 작업은 Backlog에 둔다.

## CI와 배포

PR CI의 `CI` 결과를 기준으로 병합한다. 해당 영역의 검증이 실패하면 수정한 뒤 다시 실행한다.

- Web: `cd apps/web && npm ci --legacy-peer-deps && npm run lint && npm run test -- --run && npm run build`
- Server: `cd apps/server && ./gradlew clean check migrationTest modulithE2e sessionTest bootJar --no-daemon` (CI에 구성된 MySQL·Redis 및 환경변수 필요)
- Infra: [운영 인프라 가이드](infra/README.md)의 계약 검증과 해당 스크립트 테스트를 실행한다.

Vercel은 웹을, Production CD는 `main`의 서버·인프라 변경을 OCI에 배포한다. 운영 배포 성공 여부는 Actions의 실행 결과와 readiness를 확인한다. DB·환경변수·이미지·배포 스크립트 변경은 이전 버전 복구 방법까지 PR에 기록한다.

## 릴리스

중요한 배포는 검증이 끝난 `main` 커밋을 대상으로 `vMAJOR.MINOR.PATCH` GitHub Release를 발행한다. 호환되지 않는 변경은 MAJOR, 기능 추가는 MINOR, 호환되는 버그 수정은 PATCH를 올린다. 첫 버전은 기존 운영 상태를 고려해 정한다.

GitHub의 자동 릴리스 노트를 생성하고 사용자 영향과 migration·배포 주의사항을 확인해 다듬는다. 실제 배포 성공을 확인하기 전에 릴리스 내용을 운영에 반영됐다고 기록하지 않는다. 운영 복구는 [인프라 가이드](infra/README.md)의 배포·복구 절차를 따른다.

의존성 갱신은 Dependabot PR에서 확인하며, CI와 변경 내역 검토 후 병합한다.
