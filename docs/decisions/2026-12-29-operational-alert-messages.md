# 결정: 운영 경보 공통 형식과 독립 감시 검토

- 상태: Accepted
- 결정일: 2026-12-29
- 범위: 운영 Slack 경보·대응 절차·독립 감시 검토
- 관련 자료: [#128](https://github.com/bhoon716/zup-zup/issues/128)

## 문제와 목표

운영자가 어떤 대상의 어떤 기준 위반인지, 실제 측정값 및 첫 대응을 한 메시지에서 확인하도록 한다. 경보 해제는 성공한 복구와 구분한다. 기존 최초 상세 진단, 전송 경로, OCI 경보는 유지한다.

## 결정

- Prometheus 운영 구성의 외부 환경 라벨은 PROD, 합성 수신 점검은 TEST로 명시한다. 별도 환경에서 운영 구성을 재사용할 때 실제 환경 라벨을 적용한다. 누락 또는 허용되지 않은 환경은 미확인으로 표시한다.
- 제목·등급·환경, 개별 대상/채널/제공자/작업, 관측값과 단위·기준, 영향, 첫 대응, KST 감지/해제 시각을 표시한다. 경보 표현식이 서로 다른 계수·조건을 결합하면 개별 지표의 고정 범위 조회로 각 수치를 분리한다. 유효한 최근 표본이 없는 항목을 미확인으로 표시하며 실제 0건은 0으로 표시한다. 수집 실패·누락과 실제 0은 구분한다.
- 해제 메시지는 마지막 경보 관측값과 해제 후 실제 측정값 미확인을 구분한다. 복구 성공·추가 피해 없음·전체 서비스 정상이라고 단정하지 않는다.
- 경보 텍스트는 코드 관리되는 등록 경보만 사용한다. 알려진 고정 대상 라벨만 표시하고 사용자·outbox·delivery 식별자, 원시 instance/URL·예외 전문을 추가하지 않는다. 민감 형태의 주석은 미확인 표시로 대체한다. 링크는 고정 승인 운영 Grafana와 이 대응 문서만 사용한다. 신뢰된 규칙과 사전 검증된 합성 입력이 전제이며 임의 외부 입력에 대한 완전한 비밀 탐지기는 아니다.
- 앱 최초 상세 진단은 실제 개별 실패 1회와 지속 경보의 별도 역할을 설명하고 기존 추적 ID·안전한 진단 정보 및 재시도 안내를 유지한다. 기존 전송 큐·중복 제한·웹훅과 Alertmanager 경보 라우팅/억제는 변경하지 않는다.
- 경보 규칙과 Alertmanager 설정은 코드로 관리하며 Grafana 대시보드는 기존대로 웹 관리한다. 저트래픽 p95와 장기 5xx는 표본과 운영 실측이 확보된 뒤 별도 결정한다.

## 첫 대응 (운영 Runbook)

| 경보 범위 | 확인 순서 |
| --- | --- |
| 공개 HTTPS | 공개 웹/API 각각의 HTTP·TLS·DNS → Nginx upstream·앱 상태 |
| 강의 최신성 | 마지막 성공 시각, 학교 API 수집·해석·저장 오류 → 다음 정상 수집 기록 |
| 알림 지연·DLQ·제공자 | 가장 오래된 작업, 선점·생성 상태, 채널별 DLQ 및 제공자 오류 → 실제 사용자 영향 |
| 저장소·백업 | df -h / df -i, 검증된 마지막 사본·사용량·작업 로그 → 기존 사본 보존 |
| 로그 유실·지연 | Alloy 파일 및 Docker 읽기·전송, Loki 거부·실제 로그 조회 |
| 경보 전달 및 감시 공백 | Prometheus 대상·큐·평가 오류, Alertmanager 응답·전송 실패, 기존 앱 직접 상세 진단 |

Grafana: https://grafana.zup-zup.com/d/zup-zup-operations (권한 필요). 조회·로그 확인은 읽기 전용으로 시작한다. 실제 복구나 운영 경보 수신 여부는 별도로 확인하고, 무단 재실행·데이터 삭제·웹훅 재설정은 하지 않는다.

자원 포화·응답 지연 경보는 [판정 기준과 복구 확인 절차](../../infra/prometheus/resource-alerts.md)를 따른다.

## 독립 감시 검토

- 기존 Zup OCI 인프라 경보 6개 및 Flow Logs와 기존 운영 Slack 수신자를 유지한다. 새 OCI 경보·네트워크 자원·유료 서비스는 생성하지 않는다.
- 동일 VM의 probe와 Prometheus/Alertmanager는 VM 전체 또는 동일 전달 경로 장애에서 함께 멈출 수 있다. Slack 경보 전달 실패 경보 자체도 같은 경로에서는 도착하지 않을 수 있다.
- 독립 외부 무료 검사의 후보는 운영자 Mac에서의 저빈도 읽기 전용 공개 HTTPS 검사, 기존 GitHub Actions 환경에서의 제한된 정기 공개 검사, OCI의 이용 가능한 외부 헬스 검사이다. Mac은 꺼질 수 있고, Actions는 예약 지연·사용량 한도가 있으며, OCI 검사는 계정의 실제 무료 한도와 허용 권한 확인이 필요하다. 별도 전달 수단도 실제 무료 한도·권한·수신처 승인이 먼저 필요하다. 이번에는 계정 비용과 권한 확인이 완료되지 않았으므로 후보 평가만 기록하고 신규 스케줄·OCI 자원·전달 경로를 생성하지 않는다.
- 외부 검사는 공개 웹과 API를 각자 검사해야 하며 기존 내부 검사나 OCI 경보를 대체하지 않는다.

## 안전한 검증·배포·롤백

PR에서 Prometheus 규칙, 실제 고정 이미지의 Alertmanager 템플릿 발생/해제·혼합 상태·KST·민감 정보 대체·링크 및 라우팅을 검증한다. 운영 적용은 별도 승인 이후 진행한다. 기존 Alertmanager Compose 오버라이드에서 리뷰된 템플릿과 설정을 함께 배포한다. 기존 수신처 비밀 파일과 Grafana 정의를 변경하지 않는다. 이상 시 직전 검증된 observability 설정으로 되돌리고 Alertmanager 설정과 규칙을 함께 복원한다.

실제 Slack 점검은 별도 승인 후 운영 서비스와 분리된 임시 Alertmanager에서만 진행한다. 기존 승인된 Alertmanager 고정 이미지, 검증된 새 설정과 템플릿, 기존 승인 웹훅 파일의 읽기 전용 마운트 및 기존 egress 네트워크를 사용한다. 실제 웹훅 값을 조회·출력하지 않는다. 임시 컨테이너는 별도 이름, Compose 운영 프로젝트 라벨 없음, 사용 가능한 별도 127.0.0.1 loopback 포트, 별도 임시 저장소, cluster 비활성 상태로 시작한다. 운영 컨테이너나 포트는 변경하지 않는다. 운영자 승인 후 리뷰된 커밋의 `alertmanager.yml`, `operations.tmpl`, `test-alert-receiver.py`만 운영 호스트의 별도 임시 디렉터리에 복사한다. 현재 승인 이미지와 네트워크는 읽기 전용 확인 결과 아래와 같다. 운영 수신자를 바꾸지 않고 기존 마운트 소스만 사용한다. 파일의 내용을 읽거나 출력하지 않는다. 아래는 승인 이후 운영 호스트에서 임시 디렉터리를 현재 디렉터리로 설정한 예시이며 이 작업에서는 실행하지 않았다.

```sh
set -eu
name="zup-ops-smoke-$(date -u +%Y%m%dT%H%M%SZ)"
webhook_source="$(docker inspect --format '{{range .Mounts}}{{if eq .Destination "/run/secrets/alertmanager_slack_webhook"}}{{.Source}}{{end}}{{end}}' sugang-helper-alertmanager)"
test -f "$webhook_source" || exit 1
cid="$(docker run -d --rm --pull=never --name "$name" --network sugang-helper-egress \
  --user 65534:65534 --read-only --cap-drop ALL --security-opt no-new-privileges:true \
  --tmpfs /alertmanager:rw,uid=65534,gid=65534 --tmpfs /tmp:mode=1777 \
  -p 127.0.0.1:19093:9093 \
  -v "$PWD/alertmanager.yml:/etc/alertmanager/alertmanager.yml:ro" \
  -v "$PWD/operations.tmpl:/etc/alertmanager/operations.tmpl:ro" \
  -v "$webhook_source:/run/secrets/alertmanager_slack_webhook:ro" \
  prom/alertmanager@sha256:39d8bb3966c694a124428a3a88fbcffd40bd069129ecd47c059f8a3f17c55f3b \
  --config.file=/etc/alertmanager/alertmanager.yml --storage.path=/alertmanager --cluster.listen-address=)" || exit 1
test "$(docker inspect --type container --format '{{.Id}}' "$cid")" = "$cid" || exit 1
test "$(docker port "$cid" 9093/tcp)" = "127.0.0.1:19093" || exit 1
docker exec "$cid" wget -qO /dev/null -T 3 http://127.0.0.1:9093/-/ready || exit 1
```

위 명령은 별도 셸에서 실패 즉시 중단한다. 포트가 이미 사용 중이거나 컨테이너 ID·포트·내부 준비 상태가 맞지 않으면 기존 서비스를 중단하지 않고 점검을 중단한다. 호스트 loopback URL의 응답만으로 격리 여부를 판단하지 않는다. 준비 확인 이후 검증된 임시 Alertmanager에만 다음 도구를 사용한다(임시 디렉터리에 복사한 파일 경로 기준):

```sh
python3 test-alert-receiver.py --receiver http://127.0.0.1:19093 --container-id "$cid" --test-id zup-ops-fixture
```

위 명령은 미리보기이며 전송하지 않는다. 실제 제출 시 도구가 전체 컨테이너 ID·이름·고정 이미지·실행 상태·운영 Compose 프로젝트 미소속 및 정확한 포트 바인딩·컨테이너 내부 준비 상태를 다시 검증한다. 운영 포트 9093 또는 수신자·ID 미지정은 거부한다. HTTP 요청은 확인한 컨테이너 내부에서 직접 한 번만 보내므로 다른 호스트 포트 수신자나 리다이렉트로 전송하지 않는다. 명시적인 승인 후 같은 명령에 `--send --confirm-send`를 추가해 TEST 경보 한 건을 제출한다. 응답의 `startsAt` 값을 기록하며 Slack에서 점검 ID를 직접 확인한다. 해제도 동일 점검 ID와 기존 `startsAt`를 사용하여 `--phase resolved --starts-at <기록한 UTC 시각> --send --confirm-send`로 제출한다. 실제 Slack에서 발생과 해제 메시지 모두 확인한 뒤 임시 컨테이너(`docker rm -f "$cid"`)와 임시 설정 사본만 정리한다. API 수락 응답만으로 수신 확인을 주장하지 않는다. 이 단계는 아직 실행하지 않았다.
