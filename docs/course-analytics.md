# 수강신청 행동과 재방문 측정

## 집계 기준

| 이벤트 | 집계 시점 | 매개변수 |
| --- | --- | --- |
| `course_search_submit` | 모바일·데스크톱 검색 제출. 초기 조회, 초기화, 정렬, 더보기 제외 | `filter_count`는 검색어를 포함한 활성 필터 종류 수, `has_free_time_filter`는 선택 시간대 존재 여부 |
| `course_detail_open` | 모달을 열 때마다 한 번 또는 공개 상세 데이터 표시 시 한 번 | `surface` |
| `wishlist_add_success`, `wishlist_remove_success` | 찜 추가·해제 요청 성공 | `surface` |
| `seat_alert_subscription_success`, `seat_alert_subscription_remove` | 구독·취소 요청 성공. 전체 취소는 요청 한 건 | `surface` |
| `seat_alert_open` | 빈자리 알림의 줍줍 알림함 링크로 진입 | `channel`은 email, discord, web_push 중 하나 |
| `timetable_create_success` | 시간표 생성 요청 성공 | 추가 값 없음 |

`surface`는 search, wishlist(찜 필터 또는 시간표 찜 목록), timetable, subscriptions, notifications, link(공개 상세)로 구분한다. popular는 향후 인기 강의 화면용이다. 상세 경로는 `/courses/detail`로 합치고 쿼리·해시·원본 제목·참조 URL을 전송하지 않는다. 계정·기기·강의 식별자, 입력값, 메시지 본문은 행동 이벤트에 넣지 않는다.

## 배포 후 확인

1. 운영 이벤트 목록에서 최초 수집일과 주요 이벤트 지정 상태를 확인한다. 찜 추가와 알림 등록을 주요 이벤트 후보로 검토한다. 콘솔 설정은 별도 결정 후 변경한다.
2. 검색 제출 → 상세 열기 → 찜 추가 → 알림 등록 순서의 사용자 퍼널을 만든다. 동일 세션 전환과 기간 내 전환을 분리한다. 목록에서 바로 찜하거나 구독할 수 있으므로 상세 단계를 생략한 경로도 비교한다. 강의키가 없어 같은 강의에 대한 전환인지는 확인할 수 없다.
3. 학기별 수강신청 일정에 맞춰 첫 방문일로 신규 사용자 집단을 나눈다. 최초 방문 후 7~13일, 14~20일, 다음 수강신청 기간의 재방문과 행동 재발생을 각각 집계한다. 관찰 기간이 끝난 집단만 비교한다. 기기·브라우저 변경과 쿠키 삭제로 사용자가 분리될 수 있다. 배포 전 페이지 조회에서 상세 모달 열기나 API 성공을 추정하지 않는다.
4. 채널별 알림 유입 후 상세 열기, 찜, 구독 관리 페이지 조회를 비교한다. 표시가 있는 링크를 공유하면 유입으로 잡힐 수 있다. 제공자 발송 성공, 실제 수신, 링크 진입은 각각 다르다. 인기 강의·대체 분반·변동 요약은 노출 계측이 마련된 뒤 클릭률을 계산한다.
5. 브라우저 자동 테스트는 가짜 측정 ID와 외부 요청 차단을 사용한다. 부하 시험은 API를 직접 호출하고 브라우저가 필요하면 페이지 진입 전 해당 측정 ID의 `ga-disable-<ID>`를 설정한다. 시험 시간대를 기록하고 운영 유입 혼입 시 분석에서 구분한다. 운영 계정으로 테스트 전환을 만들지 않는다.

검증은 `apps/web`에서 `npm test -- --run`과 [CI의 가짜 ID 환경](../.github/workflows/e2e.yml)으로 빌드한 뒤 `npm run e2e -- analytics-loader-queue onboarding-analytics clarity-public-course`를 실행한다. 브라우저 검증은 전송 대기열까지 확인한다.
