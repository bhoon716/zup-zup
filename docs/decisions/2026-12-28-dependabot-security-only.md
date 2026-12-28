# 결정: Dependabot 보안 업데이트만 유지

- 상태: Accepted
- 결정일: 2026-12-28
- 범위: GitHub 의존성 관리
- 관련 자료: [GitHub 공식 설정 안내](https://docs.github.com/en/code-security/how-tos/secure-your-supply-chain/manage-your-dependency-security/customizing-dependabot-security-prs)

## 문제와 목표

보안과 무관한 정기 의존성 업데이트 PR이 쌓이는 부담을 줄이되, 보안 권고와 취약점 대응 PR은 유지한다.

## 결정

npm, Gradle, Docker, GitHub Actions의 `open-pull-requests-limit`를 0으로 설정한다. 보안 권고 및 Dependabot 보안 업데이트를 비활성화하지 않는다. 단순 최신 버전 반영은 필요할 때 별도로 검토한다.

## 근거 및 검증

GitHub 문서는 이 한도를 일반 버전 업데이트에만 적용한다. 기본 브랜치 설정 반영 후 보안 기능이 활성 상태인지 확인한다. 일반 버전의 업데이트 지연이 문제라면 업데이트 주기와 한도를 재검토한다.
