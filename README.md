<p align="center">
  <img src="docs/images/hero.svg" alt="줍줍 · Zup-zup" width="100%" />
</p>

<p align="center">
  <strong>듣고 싶은 강의, 놓치지 않도록.</strong><br />
  전북대학교 학생을 위한 수강신청 빈자리 알림 · 강의 검색 · 시간표 서비스
</p>

<p align="center">
  <a href="https://zup-zup.com"><strong>줍줍 바로가기 ↗</strong></a>
</p>

---

## 서비스 소개

줍줍은 전북대학교 학생들이 원하는 강의를 찾고 수강 계획을 세울 수 있도록 만든 수강신청 도우미 서비스입니다. 전북대학교 오아시스의 강의 정보를 주기적으로 동기화하여 강의별 신청 인원과 빈자리 현황을 제공합니다.

학생들은 강의명·교수명·학과 등으로 강의를 검색하고, 원하는 강의를 찜하거나 시간표에 담을 수 있습니다. 마감된 강의도 알림을 신청해 두면 빈자리가 감지될 때 이메일·웹 푸시·Discord DM으로 확인할 수 있습니다.

강의 리뷰, 학사 일정, 공지 및 알림함까지 제공하여 수강신청 준비에 필요한 정보와 기능을 한곳에서 이용할 수 있습니다.

## 주요 기능

### 🔔 빈자리 알림

원하는 강의의 알림을 신청하면 빈자리가 감지될 때 이메일·웹 푸시·Discord DM으로 받아볼 수 있습니다.

<p align="center">
  <img src="docs/images/feature-alert.gif" alt="강의 검색부터 알림 구독, 빈자리 발생까지의 이용 방법" width="100%" />
</p>

### 🔍 강의 탐색

강의명·교수명·학과와 다양한 필터로 검색하고, 강의 상세 정보와 리뷰를 확인할 수 있습니다.

<p align="center">
  <img src="docs/images/feature-search.png" alt="줍줍 강의 검색 및 필터와 강의 목록 화면" width="100%" />
</p>

### 📅 시간표 관리

검색 결과에서 강의를 시간표에 바로 추가하고, 개인 일정과 함께 수강 계획을 세울 수 있습니다.

<p align="center">
  <img src="docs/images/feature-timetable.png" alt="줍줍 내 시간표 화면" width="100%" />
</p>

학사 일정과 공지, 수신한 알림도 한 곳에서 확인할 수 있습니다. 줍줍은 전북대학교 학생을 위한 비영리 서비스이며 수강신청 자체를 대행하지 않습니다.

## 시스템 아키텍처

<p align="center">
  <img src="docs/images/system-architecture.png" alt="줍줍 시스템 아키텍처: Vercel의 Next.js, OCI의 Nginx·Spring Boot·MySQL·Redis, 알림 채널 및 관측 도구" width="100%" />
</p>


## 기술 스택

| 구분 | 기술 |
| :--- | :--- |
| **Frontend** | <img src="docs/images/tech/nextjs.svg" width="18" alt="" /> Next.js 16 &nbsp;&nbsp; <img src="docs/images/tech/react.svg" width="18" alt="" /> React 19 &nbsp;&nbsp; <img src="docs/images/tech/typescript.svg" width="18" alt="" /> TypeScript 5 &nbsp;&nbsp; <img src="docs/images/tech/tailwind.svg" width="18" alt="" /> Tailwind CSS 4 &nbsp;&nbsp; <img src="docs/images/tech/react-query.svg" width="18" alt="" /> TanStack Query &nbsp;&nbsp; <img src="docs/images/tech/axios.svg" width="18" alt="" /> Axios &nbsp;&nbsp; <img src="docs/images/tech/zustand.svg" width="18" alt="" /> Zustand &nbsp;&nbsp; <img src="docs/images/tech/react-hook-form.svg" width="18" alt="" /> React Hook Form &nbsp;&nbsp; <img src="docs/images/tech/zod.svg" width="18" alt="" /> Zod |
| **Backend** | <img src="docs/images/tech/java.svg" width="18" alt="" /> Java 21 &nbsp;&nbsp; <img src="docs/images/tech/spring-boot.svg" width="18" alt="" /> Spring Boot 3 &nbsp;&nbsp; <img src="docs/images/tech/spring.svg" width="18" alt="" /> Spring Modulith &nbsp;&nbsp; <img src="docs/images/tech/spring-security.svg" width="18" alt="" /> Spring Security &nbsp;&nbsp; <img src="docs/images/tech/spring.svg" width="18" alt="" /> Spring Data JPA &nbsp;&nbsp; <img src="docs/images/tech/spring.svg" width="18" alt="" /> Spring Session &nbsp;&nbsp; <img src="docs/images/tech/querydsl.svg" width="18" alt="" /> Querydsl |
| **Data** | <img src="docs/images/tech/mysql.svg" width="18" alt="" /> MySQL 8 &nbsp;&nbsp; <img src="docs/images/tech/redis.svg" width="18" alt="" /> Redis 6 &nbsp;&nbsp; <img src="docs/images/tech/flyway.svg" width="18" alt="" /> Flyway |
| **Infrastructure** | <img src="docs/images/tech/docker.svg" width="18" alt="" /> Docker Compose &nbsp;&nbsp; <img src="docs/images/tech/nginx-proxy-manager.svg" width="18" alt="" /> Nginx Proxy Manager |
| **Observability** | <img src="docs/images/tech/prometheus.svg" width="18" alt="" /> Prometheus &nbsp;&nbsp; <img src="docs/images/tech/grafana.svg" width="18" alt="" /> Grafana &nbsp;&nbsp; <img src="docs/images/tech/grafana.svg" width="18" alt="" /> Loki &nbsp;&nbsp; <img src="docs/images/tech/grafana.svg" width="18" alt="" /> Grafana Alloy &nbsp;&nbsp; <img src="docs/images/tech/micrometer.svg" width="18" alt="" /> Micrometer &nbsp;&nbsp; <img src="docs/images/tech/prometheus.svg" width="18" alt="" /> Alertmanager |
| **Test & CI** | <img src="docs/images/tech/junit.svg" width="18" alt="" /> JUnit &nbsp;&nbsp; <img src="docs/images/tech/testcontainers.png" width="18" alt="" /> Testcontainers &nbsp;&nbsp; <img src="docs/images/tech/vitest.svg" width="18" alt="" /> Vitest &nbsp;&nbsp; <img src="docs/images/tech/playwright.svg" width="18" alt="" /> Playwright &nbsp;&nbsp; <img src="docs/images/tech/github-actions.svg" width="18" alt="" /> GitHub Actions |
| **Notification** | <img src="docs/images/tech/amazon-ses.png" width="18" alt="" /> Amazon SES &nbsp;&nbsp; <img src="docs/images/tech/web-push.svg" width="18" alt="" /> Web Push (VAPID) &nbsp;&nbsp; <img src="docs/images/tech/discord.svg" width="18" alt="" /> Discord API |
