---
name: korean-commit-messages
description: 줍줍 저장소에서 Conventional Commits 형식의 한국어 커밋 메시지를 작성할 때 사용한다.
---

# 커밋 메시지 작성

줍줍의 커밋 메시지는 [Conventional Commits](https://www.conventionalcommits.org/ko/v1.0.0/) 형식을 사용한다.

- 형식: <type>(<scope>): <한국어 요약>
- type은 feat, fix, docs, style, refactor, perf, test, build, ci, chore, revert 중에서 고른다.
- scope는 변경 영역이며, 필요 없으면 생략한다.
- 제목, 본문, 하위 목록, footer 설명은 한국어로 쓴다. 고정 표기와 코드 식별자는 유지한다.
- 제목은 간결한 작업 표현으로 쓰고 마침표를 붙이지 않는다. 제목과 본문 각 줄은 100자 이내로 쓴다.
- 본문은 필요할 때 변경 이유나 세부 내용을 적는다. 호환성이 깨지면 제목에 `!`를 넣거나 `BREAKING CHANGE: <내용>`을 footer에 적는다.

예시:

~~~text
feat(notification): 알림 재시도 기능 추가

- 일시적인 전송 실패 재처리
- 최대 재시도 초과 시 실패 기록
~~~
