# 쿠폰 발급 동시성 실습

Part 1부터 쿠폰 과발급을 재현하고, 비관적 락과 Redis Lua로 각각 해결한 뒤, DB 쓰기를 인메모리 큐와 Spring 이벤트 리스너로 옮긴다. 마지막 실습 브랜치는 `part-3-2b-event-listener`다. 여기까지 관찰한 결과를 바탕으로 Kafka부터는 직접 구현한다.

이 저장소의 `part-2-3-redis-lua` 브랜치에서는 `concurrency/` 모듈로 Redis Lua와 Part 2 부하 시나리오를 실행할 수 있다. 아래 명령은 원본을 별도 폴더에 복제하고, 그 안에서 단계별 로컬 브랜치를 만들어 실행하는 기준이다. 원본에서는 `./gradlew jibDockerBuild`, 이 멀티 모듈 프로젝트에서는 `./gradlew :concurrency:jibDockerBuild`를 사용한다. [원본 쿠폰 저장소](https://github.com/apieceofcoding/coupon)

## 준비

Docker Desktop을 켜고, 필요하면 `brew install k6 jq`로 도구를 설치한다. macOS에서 이 실습 터미널의 JDK를 25로 지정한다. 기존 `jvm-study` 쿠폰 컨테이너가 실행 중이면 그 작업 폴더에서 먼저 `docker compose -f concurrency/docker-compose.yml down`을 실행한다. 원본도 호스트 포트 `8080`, `3306`, `6379`를 사용한다.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 25)"
export PATH="$JAVA_HOME/bin:$PATH"
java -version
docker info --format '{{.ServerVersion}}'
k6 version
jq --version

git clone --branch part-1 https://github.com/apieceofcoding/coupon.git "$HOME/Desktop/coupon-concurrency-lab"
cd "$HOME/Desktop/coupon-concurrency-lab"
export COMPOSE_PROJECT_NAME=coupon-concurrency-lab
```

원본 Gradle 설정은 Docker 이미지에 `linux/arm64`를 사용한다. 아래 함수는 브랜치를 바꿀 때마다 앱 이미지를 빌드하고 컨테이너를 다시 띄운다. 컨테이너가 시작된 뒤 발급 목록 API로 Spring과 DB의 준비 상태를 확인한다. 새 터미널에서는 위 JDK·Compose 환경 변수와 아래 함수 정의를 다시 실행한다.

```sh
lab_up() {
  ./gradlew --no-daemon jibDockerBuild &&
    docker compose up -d --wait --force-recreate &&
    curl -fsS --max-time 5 --retry 30 --retry-delay 1 --retry-max-time 60 \
      --retry-connrefused -o /dev/null -H 'X-User-Id: 1' \
      http://localhost:8080/api/users/me/issuances
}
```

`git switch`는 해당 이름의 로컬 브랜치가 없으면 이 복제본의 `origin` 브랜치를 추적하는 로컬 브랜치를 만든다. 브랜치를 바꾸기 전에 직접 수정한 내용이 있다면 `git status`로 확인하고 해당 단계에서 커밋해 둔다. 부하 스크립트는 **실습용 Compose 프로젝트에서만** 실행한다. 회차마다 MySQL의 `coupon`, `issuance` 테이블을 비우며, Part 3부터는 Redis의 현재 DB도 `FLUSHDB`로 비운다.

## 1. `part-1` · 발급 흐름 확인

```sh
git switch part-1 &&
  lab_up && ./scripts/api.sh
```

스크립트는 쿠폰 생성 → 사용자 1에게 발급 → 발급 ID로 사용 → 사용자 발급 목록 조회 순서로 호출한다. 마지막 목록에서 `USED`를 확인한다. `CouponController`에서 `CouponService.issue()`로 들어가 재고와 중복 여부를 조회하고, `issuedQuantity`를 증가시키고, `Issuance` 행을 저장하는 순서를 따라간다. 이때 `@Transactional`이 적용된 범위와 두 트랜잭션이 같은 쿠폰을 읽을 수 있는 지점을 표시해 둔다. [Part 1 발급 서비스](https://github.com/apieceofcoding/coupon/blob/part-1/src/main/kotlin/com/apiece/coupon/application/CouponService.kt)

## 2. `part-2-1-load-test` · 초과 발급과 갱신 유실 재현

```sh
git switch part-2-1-load-test &&
  lab_up && ./scripts/load/part-2/run.sh
```

실습 스크립트는 5,000장짜리 쿠폰을 만들고, 서로 다른 사용자 ID로 30초간 초당 5,000건을 목표로 요청한다. A와 B가 같은 `issuedQuantity`를 읽으면 둘 다 `isSoldOut()`을 통과할 수 있다. 발급 행은 두 개가 저장되어도 카운터 갱신이 서로를 덮어써 한 번만 증가할 수 있다. `issuance_rows > total_quantity`면 **초과 발급**, `issued_quantity != issuance_rows`면 **갱신 유실로 인한 카운터 불일치**를 관찰한 것이다. 결과는 스레드 실행 순서와 실제 도달한 요청량에 따라 달라진다. [Part 1에서 재현 단계까지 변경 사항](https://github.com/apieceofcoding/coupon/compare/part-1...part-2-1-load-test) · [원본 README의 결과 해석](https://github.com/apieceofcoding/coupon/blob/d521e1252b0329191dc4ec828bbfa1cdd884fda5/scripts/load/README.md#L26-L46)

## 3. `part-2-2-pessimistic-lock` · MySQL에서 직렬화

```sh
git switch part-2-2-pessimistic-lock &&
  lab_up && ./scripts/load/part-2/run.sh
```

`CouponRepository.findByIdForUpdate()`의 `PESSIMISTIC_WRITE`와 `CouponService.issue()`의 트랜잭션 범위를 함께 읽는다. 같은 쿠폰에 대한 두 번째 요청은 행 락이 풀릴 때까지 기다린 뒤 갱신된 카운터로 재고를 판단한다. 앞 단계와 같은 부하로 `over_issuance=OK`, `count_match=OK`를 확인하고, 락을 기다리는 동안 응답 시간이 어떻게 달라졌는지 기록한다. [비관적 락 변경 사항](https://github.com/apieceofcoding/coupon/compare/part-2-1-load-test...part-2-2-pessimistic-lock)

## 4. `part-2-3-redis-lua` · Redis에서 재고를 원자적으로 차감

```sh
git switch part-2-3-redis-lua &&
  lab_up && ./scripts/load/part-2/run.sh
```

원본에서 비관적 락과 Redis Lua는 둘 다 `part-2-1-load-test`에서 갈라진다. 이 단계의 변경을 읽을 때도 그 재현 브랜치를 기준으로 비교한다. [Redis Lua 변경 사항](https://github.com/apieceofcoding/coupon/compare/part-2-1-load-test...part-2-3-redis-lua)

1. `CouponService.createCoupon()` → `CouponIssuer.initStock()`에서 쿠폰을 만들 때 Redis 재고 키를 초기화한다. 브랜치 변경 전에 만든 쿠폰 대신 이 브랜치에서 새로 만든 쿠폰으로 발급을 실험한다.
2. 발급 요청에서 서비스가 MySQL로 쿠폰과 중복 여부를 조회한 뒤 `CouponIssuer.tryIssue()`를 부른다. `lua/issue.lua`는 Redis에서 `GET` → 재고 검사 → `DECR`을 한 번의 스크립트로 실행한다.
3. 재고 확보에 성공하면 MySQL 트랜잭션에서 `issued_quantity = issued_quantity + 1`과 발급 행 저장을 처리한다. 발급 응답은 여전히 이 쓰기 경로를 기다린다.
4. 같은 테스트로 초과 발급과 카운터 불일치가 사라지는지 확인한다. 동시 중복 요청이나 DB 오류로 MySQL 쓰기가 롤백되면 이미 차감한 Redis 재고는 복구되지 않을 수 있다. DB의 `UNIQUE (user_id, coupon_id)`가 지키는 발급 행과 Redis가 지키는 재고를 각각 추적한다.

## 5. `part-3-1-load-test` · 동기 DB 쓰기의 응답 시간 측정

```sh
git switch part-3-1-load-test &&
  lab_up && K6_SUMMARY_TREND_STATS='avg,med,p(95),p(99),max' ./scripts/load/part-3/run.sh
```

Part 3의 기준선이다. Redis Lua 발급 로직을 유지한 채 새 부하 스크립트를 붙이고, 측정에 영향을 주는 SQL 상세 로그를 줄인다. 스크립트는 기본으로 워밍업 후 본 측정을 한 번씩 실행한다. 환경부터 확인할 때는 `run.sh --once`로 한 회차만 돌릴 수 있다. `issue_latency`의 P99와 500ms 임계값, `status_2xx`, `status_409_sold_out_or_dup`, `status_other`, `dropped_iterations`를 기록한다. 409는 예상된 매진·중복 응답이므로 5xx나 타임아웃은 `status_other`에서 따로 확인한다. 스크립트는 k6가 임계값을 넘겨도 DB 검증을 계속하므로 k6 요약까지 읽어야 한다. [동기 기준선 변경 사항](https://github.com/apieceofcoding/coupon/compare/part-2-3-redis-lua...part-3-1-load-test)

## 6. `part-3-2a-inmemory-queue` · 응답 경로에서 DB 쓰기를 분리

```sh
git switch part-3-2a-inmemory-queue &&
  lab_up && K6_SUMMARY_TREND_STATS='avg,med,p(95),p(99),max' ./scripts/load/part-3/run.sh
```

`CouponService.issue()` → `CouponIssuer`와 Lua → `InMemoryIssuanceQueue` → `InMemoryIssuanceWorker` → `IssuanceTransactionalWriter` 순서로 읽는다. Redis Lua의 `SISMEMBER`·재고 검사·`DECR`·`SADD`가 중복 예약과 재고 확인을 함께 처리한다. 서비스는 발급 요청을 최대 10,000개짜리 `LinkedBlockingQueue`에 넣고 응답한다. 단일 워커가 꺼내 MySQL의 발급 행과 카운터를 한 트랜잭션에서 기록한다. [인메모리 큐 변경 사항](https://github.com/apieceofcoding/coupon/compare/part-3-1-load-test...part-3-2a-inmemory-queue)

동기 기준선과 P99를 비교하고, 워커 처리가 끝난 뒤 DB 행을 센다. 응답은 이미 성공했어도 아직 발급 ID가 없을 수 있다. Redis 예약 후 큐가 가득 차거나, 프로세스가 종료되거나, 워커 쓰기가 실패하면 Redis 예약과 DB 기록이 갈라질 수 있다. 기본 시나리오는 쿠폰 한 개에 5,000장이라 큐 포화를 직접 재현하기 어렵다. `enqueue()`의 `offer()` 실패 경로와 워커의 오류 처리를 코드에서 찾아본다.

## 7. `part-3-2b-event-listener` · Spring 이벤트로 전달하고 비동기 저장

```sh
git switch part-3-2b-event-listener &&
  lab_up && K6_SUMMARY_TREND_STATS='avg,med,p(95),p(99),max' ./scripts/load/part-3/run.sh
```

`CouponService.issue()`의 `publishEvent(IssuanceRequested)`부터 `IssuanceEventHandler`의 `@EventListener`와 `@Async`, `AsyncIssuanceConfig`의 단일 스레드 실행기, 공통 `IssuanceTransactionalWriter`까지 따라간다. 큐가 실행기 내부로 이동했고 용량은 10,000이다. 요청 중에도 쿠폰 정보 조회는 MySQL에서 수행한다. 이벤트와 실행기 큐는 앱 프로세스 메모리에 있으므로 프로세스가 갑자기 종료되면 아직 저장하지 않은 요청을 잃을 수 있다. [이벤트 리스너 변경 사항](https://github.com/apieceofcoding/coupon/compare/part-3-2a-inmemory-queue...part-3-2b-event-listener)

Part 3-2a와 3-2b에서는 아래처럼 발급 접수 응답, 중복 발급 거절, DB 조회를 직접 확인할 수 있다. 첫 응답에서 `id`가 `null`인 상태를 확인하고, 목록이 비어 있으면 마지막 조회를 잠시 뒤에 다시 실행한다.

```sh
coupon_id=$(curl -fsS -X POST http://localhost:8080/api/coupons \
  -H 'Content-Type: application/json' \
  -d '{"name":"async smoke","totalQuantity":3,"validityDays":7}' | jq -er '.id')

curl -fsS -X POST "http://localhost:8080/api/coupons/$coupon_id/issue" \
  -H 'X-User-Id: 424242' | jq .
curl -sS -o /dev/null -w '%{http_code}\n' \
  -X POST "http://localhost:8080/api/coupons/$coupon_id/issue" \
  -H 'X-User-Id: 424242'
curl -fsS -H 'X-User-Id: 424242' http://localhost:8080/api/users/me/issuances \
  | jq --argjson id "$coupon_id" '[.[] | select(.couponId == $id)]'
```

## 결과를 남기고 Kafka 손코딩으로 이어가기

| 브랜치 | 실제 발급 행 / 총량 | DB 카운터 / 실제 행 | `issue_latency` P99 | 2xx / 409 / 기타 / 미실행 |
| --- | --- | --- | --- | --- |
| `part-2-1-load-test` | | | — | — |
| `part-2-2-pessimistic-lock` | | | — | — |
| `part-2-3-redis-lua` | | | — | — |
| `part-3-1-load-test` | | | | |
| `part-3-2a-inmemory-queue` | | | | |
| `part-3-2b-event-listener` | | | | |

- Part 2는 `over_issuance`와 `count_match`를 둘 다 본다. 스크립트의 `PASS`는 초과 발급이 없고 DB 카운터가 행 수와 같다는 뜻이다. 실제 발급 행이 0이어도 이 조건은 만족하므로, 요청이 들어갔고 발급이 실제로 됐는지도 확인한다. Part 2 브랜치끼리 응답 시간을 비교할 때는 k6의 `http_req_duration` P95를 기록한다.
- Part 3는 세 브랜치 모두 본 측정끼리 비교한다. P99에는 409 응답도 포함되며, `dropped_iterations`가 많을수록 목표 부하와 실측 부하의 차이가 크다. `verify_burst.sh`는 DB 행 수가 일정 시간 그대로인지 폴링하므로, 2xx 건수보다 DB 행이 적다면 한 번 더 조회하고 애플리케이션 로그에서 워커 실패나 남은 작업을 확인한다. [Part 3 부하 시나리오](https://github.com/apieceofcoding/coupon/blob/part-3-2b-event-listener/scripts/load/part-3/issue_burst.js) · [DB 검증 스크립트](https://github.com/apieceofcoding/coupon/blob/part-3-2b-event-listener/scripts/load/part-3/verify_burst.sh)
- Kafka를 손코딩할 때는 이 실습 복제본의 `part-3-2b-event-listener`를 출발점으로 삼는다. `IssuanceRequested`가 요청 처리에서 DB 저장까지 어떻게 전달되는지 그려보고, **접수 응답 후 프로세스 종료**, **동일 요청 재처리**, **MySQL 저장 실패** 때 각각 어떤 상태가 남는지 먼저 적어둔다. 이 세 상황과 Part 3-2b 본 측정 결과를 다음 단계의 비교 기준으로 쓴다.

실습을 마치면 복제본에서 `docker compose down`으로 컨테이너를 종료한다. DB나 앱 연결 오류가 나면 복제본에서 `docker compose ps`와 `docker compose logs --tail=80 coupon-service`로 시작 상태를 확인한다.
