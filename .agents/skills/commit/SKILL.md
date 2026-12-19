---
name: commit
description: 줍줍 저장소의 변경사항을 검토하고 한국어 Conventional Commits 형식으로 커밋할 때 사용한다.
---

# 커밋

1. `git status --short`, staged·unstaged diff, 최근 커밋을 확인한다. 사용자가 요청한 변경만 포함하고 다른 작업은 보존한다.
2. 변경 목적에 맞는 검증 결과를 확인하고 `git diff --check`를 실행한다. 논리적으로 독립적인 변경은 별도 커밋으로 나눈다.
3. 필요한 경로만 stage하고 staged diff를 확인한 뒤 커밋한다. 사용자가 커밋만 요청했다면 푸시를 하지 않는다.
4. 커밋 해시, 제목과 남은 변경사항을 확인해 보고한다.

## 메시지 형식

```text
<type>(<scope>): <한국어 요약>

[필요한 세부 설명]
```

- `type`: `feat`, `fix`, `refactor`, `perf`, `docs`, `test`, `style`, `build`, `ci`, `chore`, `revert`
- Scope는 실제 변경 영역을 사용하며 명확하지 않으면 생략한다.
- 제목은 한국어 작업 표현으로 간결하게 작성하고 마침표를 붙이지 않는다. 코드 식별자와 고정 표기는 원문을 유지한다. 제목과 본문 각 줄은 100자 이내로 작성한다.
- 본문은 변경 이유나 중요한 영향, 세부 변경이 필요할 때 작성한다. 호환성이 깨지는 변경은 `!` 또는 `BREAKING CHANGE:`로 표시한다.

예: `fix(notification): 구독 해제 후 알림 발송 방지`
