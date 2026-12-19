---
name: issue
description: 줍줍(bhoon716/zup-zup)의 GitHub 이슈를 작성할 때 유형별 양식, 제목과 라벨 규칙을 적용한다.
---

# 이슈 작성

- 동일한 문제를 기록한 이슈가 있는지 확인하고, 새 이슈는 하나의 목적에 한정한다.
- 제목은 어떤 문제를 해결하거나 어떤 동작을 개선할지 한국어로 구체적으로 작성한다.
- 작성 시 저장소의 `.github/ISSUE_TEMPLATE/`에서 해당 유형의 양식을 사용한다.
- 버그에는 발생 조건, 기대·실제 동작, 재현 절차, 사용자 영향을 기록한다. 발생 빈도나 영향은 확인한 근거 범위에서 설명한다.
- 기능 제안에는 해결할 문제, 제안하는 변경, 관찰 가능한 완료 기준을 작성한다.
- 기술 부채·운영 작업에는 코드·로그 근거, 영향, 작업 범위 및 검증 방법을 기록한다.
- Type 라벨 하나, Priority 라벨 하나, 관련 Area 라벨을 지정한다. 공개 이슈에 민감정보를 포함하지 않으며 보안 취약점은 비공개 보안 제보로 처리한다.

## 라벨

| 분류 | 라벨 |
| --- | --- |
| Type | `type:feature`, `type:bug`, `type:refactor`, `type:docs`, `type:chore`, `type:security` |
| Priority | `priority:P0` 운영 중단·데이터 손실, `priority:P1` 핵심 기능 장애, `priority:P2` 일반 작업, `priority:P3` 낮은 영향 |
| Area | `area:web`, `area:server`, `area:db`, `area:infra`, `area:ci`, `area:observability` |
