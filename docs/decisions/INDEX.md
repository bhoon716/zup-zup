# 결정 기록 인덱스

## 결정 기록

| 결정 | 상태 | 범위 |
| --- | --- | --- |
| [백엔드 전체 재설계의 진행 방식](2026-10-01-backend-redesign-approach.md) | Withdrawn | 사용자와 논의 전에 정한 구조·CRUD 중심의 첫 구현 제안 철회 |
| [여석 발생 사실 발송과 상태 차이 안내](2026-10-01-seat-alert-occurrence-notification.md) | Accepted | 발송 전 강의 재조회 없이 발생 사실 전달, 수집·전달 시차 안내 |
| [채널별 발송 결과 관리](2026-10-01-notification-channel-policy.md) | Accepted | 알림함 상시 저장, 채널·기기별 결과 관리, 삭제 기기 미발송 작업 제거 및 재등록 소급 발송 제외 |
| [중복 알림 허용과 감지 시각 표시](2026-10-01-notification-duplicate-and-mq-policy.md) | Accepted | outbox 유지, 재발송 우선·중복 허용, 원래 감지 시각 표시, 중복 방지 목적의 MQ 보류 |
| [at-least-once 전달 목표와 완료 기준](2026-10-01-notification-at-least-once-delivery.md) | Accepted | 외부 서비스의 발송 요청 수락·처리 응답과 DB 성공 기록을 기준으로 완료, 불확실한 발송 재시도 |
| [지연된 여석 알림의 발송 대상 유지](2026-10-01-delayed-seat-alert-delivery.md) | Accepted | 늦게라도 발생 사실 전달, 지연만을 이유로 미발송 작업 취소·만료·삭제하지 않음 |
| [영구 알림함 요구와 후속 논의](2026-10-01-persistent-notification-inbox.md) | Accepted | DB 저장·읽음/안읽음 확인이 가능한 알림함 방향, 상세 설계는 추후 논의 |
| [강의 수집 실패 처리](2026-10-04-course-collection-policy.md) | Accepted | 마지막 정상 정보 유지, 실패 자체로 여석 알림 생성하지 않음, 다음 주기 재시도, 사용자 갱신 지연 표시 제외 |
| [다중 기기 로그인 유지](2026-10-04-authentication-policy.md) | Accepted | 여러 기기에서 동시 로그인 유지, 새 로그인으로 기존 기기의 유효한 로그인 종료하지 않음 |
| [찜과 여석 구독의 별도 유지](2026-10-05-course-interest-policy.md) | Accepted | 관심 강의 저장과 여석 알림 신청을 독립적으로 유지 |
| [강의 검색·상세의 익명 조회](2026-10-05-course-search-policy.md) | Accepted | 로그인 없이 공개 강의 정보를 조회하고 개인 상태 변경에는 로그인 요구 |
| [시간표의 시간 충돌 안내와 추가 허용](2026-10-05-timetable-policy.md) | Accepted | 겹치는 강의·개인 일정도 저장하고 충돌 항목 표시 |
| [별점·이모지의 과목코드·교수별 집계](2026-10-05-course-evaluation-policy.md) | Accepted | 학기·분반을 넘어 같은 과목·교수 평가 합산, 임시 교수명 예외는 후속 논의 |
| [문의·피드백의 작성자·운영자 조회](2026-10-07-feedback-policy.md) | Accepted | 문의·답변·첨부의 접근을 작성자와 운영자로 제한, 공개 공유 기능은 필요 시 검토 |
| [공지의 수동 공개·비공개](2026-10-08-announcement-policy.md) | Accepted | 운영자가 공개 여부를 직접 변경하고 예약 게시는 필요 시 검토 |
| [일정·D-day 통합과 대표 위젯 대상 선택](2026-10-10-campus-schedule-policy.md) | Accepted | 일정 데이터를 한 곳에서 관리하고 운영자가 선택한 일정을 대표 D-Day 위젯에 표시 |
| [대시보드 영역별 조회 실패 처리](2026-10-10-dashboard-policy.md) | Accepted | 정상 영역은 표시하고 조회 실패와 정상 빈 상태를 구분 |
| [학교 서버·알림 서비스를 포함한 헬스체크](2026-10-10-health-check-policy.md) | Accepted | 앱·DB·Redis와 외부 수집·알림 서비스까지 상태 확인 범위에 포함 |

2026-10-10 변경 안내: 위 헬스체크 항목의 최초 선택은 사용자 정정으로 대체되었다. 현행 결정은 [앱 상태와 DB·Redis 연결 상태를 분리하여 확인](2026-10-10-health-check-policy.md#변경-결정-앱-상태와-dbredis-연결-상태를-분리하여-확인한다)하는 방식이며, 학교 서버·외부 알림 서비스는 헬스체크 대상에서 제외한다. 과거 기록은 이력으로 보존한다.

## 추가 결정 기록

| 결정 | 상태 | 범위 |
| --- | --- | --- |
| [운영 경보 공통 형식과 독립 감시 검토](2026-12-29-operational-alert-messages.md) | Accepted | 운영 메시지·대응 절차·독립 감시 (#128), 자원 포화·응답 지연 경보 (#145) |
| [로그 유실과 경보 전달 경로의 독립 감시](2026-12-29-observability-delivery-reliability.md) | Accepted | 로그 유실·지연·전송 실패·경보 경로와 억제 (#127) |
| [알림 대기 시간과 강의 최신성의 단계별 감시](2026-12-29-notification-freshness-alerts.md) | Accepted | 준비·생성 지연, DLQ, 제공자 및 강의 최신성 경보 (#126) |
| [공개 HTTPS와 실제 호스트 저장 공간의 독립 감시](2026-10-10-health-check-policy.md#추가-결정-공개-https와-실제-호스트-저장-공간을-독립적으로-감시한다) | Accepted | 30초 probe, 지속 실패·계측 불가 및 5xx·파일시스템 경보 구분 (12/29) |
| [DB 구조 변경의 Flyway 관리](2026-10-10-database-migration-policy.md) | Accepted | Flyway 사용 유지, 실행 시점·계정·배포 순서는 후속 논의 |
| [DB 백업의 서버 보관·외부 수동 복사](2026-10-10-database-backup-policy.md) | Accepted | 서버에 백업을 보관하고 필요할 때 본인 PC 등으로 직접 다운로드 |
| [백업 성공 증거와 저장소 용량 감시](2026-10-10-database-backup-policy.md#추가-결정-백업-성공-증거와-저장소-용량을-경보로-감시한다) | Accepted | 일일 백업 검증·OCI 사용량 경보 및 검증 후 활성화 (12/29) |
| [최근 로그 조회와 과거 로그 압축 보관](2026-10-10-log-retention-policy.md) | Accepted | 일반 30일·중요 사본 180일·복구 14일, Docker 로그 재전송 방지(12/29 변경) |
| [Swagger UI 문서 화면 제외](2026-10-11-api-documentation-policy.md) | Accepted | API 문서 화면 제공 제외, 명세 생성·주석·의존성 정리는 사용 관계 확인 후 상세 설계 |
| [성공 데이터 직접 반환과 공통 오류 응답](2026-10-12-api-response-policy.md) | Accepted | 성공 공통 포장 제거, 오류 공통 형식 유지, 서버·프론트 응답 해석 함께 전환 |
| [백엔드 정적 검사 도구는 PMD만 유지](2026-10-12-static-analysis-policy.md) | Accepted | Checkstyle 제거 방향, PMD 규칙 재선정, 기존 세부 형식 검사 일부 제외 |
| [Lombok은 getter·생성자·로거·빌더에 한정](2026-10-12-lombok-usage-policy.md) | Accepted | 네 기능만 허용하고 그 밖의 Lombok 기능은 재설계 범위에서 제외 |
| [Springdoc 전체 제거 추가 결정](2026-10-11-api-documentation-policy.md#추가-결정-springdoc-전체를-제거한다) | Accepted | Swagger UI·OpenAPI 자동 생성·문서용 애너테이션 제거 방향 확정 |
| [테스트용 dotenv 제거와 환경변수 통일](2026-10-12-test-environment-policy.md) | Accepted | Java 테스트의 dotenv 의존성 제거 방향, 배포용 .env 파일은 별도 유지 |
| [중복된 저장소 계약과 Spring Data 인터페이스 통합](2026-10-13-repository-interface-policy.md) | Accepted | 강의·찜 등 동일 책임의 저장소 인터페이스를 통합하고 기존 쿼리·잠금·트랜잭션 유지 |

## 2026-10-13 클린 아키텍처 적용에 따른 변경

| 결정 | 상태 | 범위 |
| --- | --- | --- |
| [클린 아키텍처 적용과 기존 결정 점검](2026-10-13-clean-architecture-policy.md) | Accepted | 업무 코어의 외부 기술 독립, 기존 의사결정 27개 점검과 관련 문서의 변경·보완 |
| [저장소 통합 선택을 대체하는 변경 결정](2026-10-13-repository-interface-policy.md#변경-결정-클린-아키텍처에-맞춰-저장소-계약과-영속성-구현을-분리한다) | Accepted | Spring Data 직접 의존 선택을 대체하고 순수 저장소 계약·영속성 어댑터 분리 |

위의 초기 저장소 통합 행과 원문은 이력으로 보존한다. 현재 정책은 관련 문서 끝의 변경 결정과 클린 아키텍처 기준을 적용한다. 직전의 강의 조회 계약 제거 안은 확정된 결정이 아니며, 현재는 기능 간 강의 조회 계약을 유지한다. 각 관련 문서 끝에도 기술 배치·의존성 보완을 추가했다.

## 2026-10-13 아키텍처 정정: MVC 레이어드 구조

| 결정 | 상태 | 범위 |
| --- | --- | --- |
| [기능별 MVC 레이어드 구조와 실행 순서](2026-10-13-mvc-layered-architecture-policy.md) | Accepted | 미커밋 클린 아키텍처 구현 취소, 역할별 폴더 정리 후 기능 코드 전환 |

위의 클린 아키텍처 Accepted 기록은 과거 이력이다. 현재 아키텍처는 MVC 레이어드 구조이며, 관련 문서 끝의 변경 내용과 새 MVC 결정을 우선 적용한다. 기능 정책은 유지한다.

### 후속 요청 반영: 저장소 통합

[중복 저장소 통합의 최신 결정](2026-10-13-repository-interface-policy.md#추가-결정-및-구현-중복-저장소-인터페이스를-현재-단계에서-통합한다)에 따라 JPA 저장소 25쌍과 단일 구현의 조회 계약 두 곳을 통합했다. 저장소 통합을 후속 기능 구현까지 미루던 실행 순서는 이 추가 요청으로 대체한다.

## 2026-12-28 운영 결정

| 결정 | 상태 | 범위 |
| --- | --- | --- |
| [Dependabot 보안 업데이트만 유지](2026-12-28-dependabot-security-only.md) | Accepted | 일반 버전 업데이트 PR 중단, 보안 권고 및 PR 유지 |
| [운영 배포 이력 기반 버전 관리](2026-12-28-release-versioning.md) | Accepted | 실제 운영 배포 기준 Semantic Versioning, 앱 빌드 버전 일치 |
| [전체 앱 HTTP 회귀 테스트 중복 정리](2026-11-05-spring-modulith.md#변경-결정-전체-앱-http-회귀-테스트-중복-정리) | Accepted | 독립적인 인증·롤백·모듈 연동 유지, 중복 검증 통합 |
| [표준 테스트 소스 디렉터리와 JUnit 태그 사용](2026-11-05-spring-modulith.md#변경-결정-표준-테스트-소스-디렉터리와-junit-태그-사용) | Accepted | 표준 테스트 소스에 통합, 태그별 실행 경로와 격리 설정 유지 |
| [시간표 생성·대표 변경·삭제의 사용자 단위 직렬화](2026-12-28-timetable-user-invariants.md) | Accepted | 사용자 행 잠금·READ_COMMITTED, 시간표 최대 10개 및 대표 최대 1개 유지 |
| [서버 회귀 병렬 실행과 브라우저 검증 시점](2026-12-29-ci-validation.md) | Accepted | PR CI와 주간 E2E |
| [테스트 중복과 유지 범위 축소](2026-12-29-test-scope.md) | Accepted | 서버·웹·인프라 테스트 정리, [서버와 웹 추가 점검](2026-12-29-test-scope.md#서버와-웹-추가-점검) |
| [웹 화면 상태와 기능별 데이터 처리 분리](2026-12-29-web-structure.md) | Accepted | 기존 화면 유지, 기능별 타입·쿼리·화면 로직 분리와 형식 통일 |
| [화면과 기능 API의 의존 방향](2026-12-29-web-structure.md#추가-결정-화면과-기능-api의-의존-방향) | Accepted | 화면 데이터 요청과 캐시 처리를 기능 훅에 배치하고 직접 참조 검사 |
