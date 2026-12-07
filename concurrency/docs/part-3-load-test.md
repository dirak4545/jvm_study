# Part 3 부하 테스트 결과: 동기 발급(3-1) vs 인메모리 큐(3-2a) vs @Async 이벤트 리스너(3-2b)

쿠폰 발급 API의 DB 쓰기를 요청 스레드에서 떼어 내(디커플링) 응답 시간이 어떻게 바뀌는지 측정한 기록이다.
뒤쪽에는 결과를 해석하는 데 필요한 CS 지식을 정리했다.

- 측정일: 2026-12-07
- 비교 브랜치: `part-3-1-load-test`(동기) → `part-3-2a-inmemory-queue`(인메모리 큐 + 워커) → `part-3-2b-event-listener`(`@Async @EventListener`)
- 실행: `./scripts/load/part-3/run.sh` (워밍업 1회 + 본 측정 1회)

---

## 1. 측정 환경

| 항목 | 값 |
|---|---|
| OS | Windows 11 + Docker Desktop (WSL2 백엔드) |
| CPU / 메모리 | 16 코어 / 16 GB (Docker에 할당된 값) |
| 앱 | Spring Boot 4.2, Kotlin 2.4, JDK 25 (Temurin) 컨테이너, Jib으로 이미지 빌드 |
| 인프라 | MySQL 8.4, Redis 8.0 (같은 Docker Compose 네트워크) |
| 부하 도구 | k6, 호스트(Windows)에서 `localhost:8080`으로 요청 |

> **주의:** 원본 실습은 macOS 기준이다. Windows에서는 호스트 → 컨테이너 요청이 Docker Desktop의 포트 포워딩(`wslrelay`/`com.docker.backend`)을 거친다.
> 이 구간에서 대량의 연결이 강제로 끊겼다(아래 4절). 그래서 **절대 수치보다 같은 PC에서 낸 3-1 대비 변화**로 봐야 한다.
> Mac에서 측정한 값과 직접 비교하지 않는다.

## 2. 시나리오 (`scripts/load/part-3/issue_burst.js`)

| 항목 | 값 | 의미 |
|---|---|---|
| executor | `constant-arrival-rate` | 서버가 느려져도 초당 요청 수를 유지하는 **오픈 모델** (6.6절) |
| 목표 부하 | 5,000 req/s × 30초 = 150,000건 | |
| VU | 미리 2,000 / 최대 5,000 | 동시에 응답을 기다리는 가상 사용자 수 |
| 쿠폰 재고 | 5,000장 | |
| 사용자 풀 | 1 ~ 20,000 랜덤 | 재고보다 훨씬 많아 대부분 409(매진)를 받는다 |
| 임계값 | `issue_latency p(99) < 500ms` | 큐 디커플링이면 통과, 동기면 실패하는 것을 기대 |

회차마다 `reset.sh`로 MySQL `coupon`/`issuance` 테이블과 Redis(`FLUSHDB`)를 비우고, 앱 프로세스는 그대로 둔다.
그래서 2회차는 JIT 컴파일, 커넥션 풀이 데워진 정상 상태(steady-state)에서 측정된다.

## 3. 결과

### 3.1 본 측정(2/2) 비교

| 지표 | 3-1 동기 | 3-2a 인메모리 큐 | 3-2b @Async 리스너 | 비고 |
|---|---|---|---|---|
| 총 요청 | 148,577 | 147,427 | 147,826 | |
| 성공 (2xx) | 4,993 | **5,000** | **5,000** | 재고 전부 소진 |
| 409 (매진/중복) | 4,324 | **70,391** | **69,471** | 3-1 대비 약 16배 |
| 그 밖의 실패 | 139,260 | 72,036 | 73,355 | 3-1 대비 약 절반 |
| `http_req_failed` | 96.63% | 96.60% | 96.61% | (409도 실패로 집계됨, 4.2절) |
| 성공 응답 평균 | **8.27s** | **311ms** | **140ms** | 3-1 대비 27~59배 빠름 |
| 성공 응답 중앙값 | 9.25s | 218ms | 68ms | |
| 성공 응답 p(95) | 12.09s | 968ms | 237ms | |
| 전체 p(99) | 10.08s | 1.74s | 3.33s | 임계값(500ms)은 셋 다 실패 |
| `dropped_iterations` | 1,426 | 2,572 | 2,175 | VU 부족으로 못 보낸 요청 |
| 최대 VU | 2,238 | 2,372 | 2,304 | |
| 정합성 | PASS (4993 = 4993) | PASS (5000 = 5000) | PASS (5000 = 5000) | 초과 발급 없음 |

### 3.2 3-2a 회차별

| 지표 | 워밍업 1/2 | 본 측정 2/2 |
|---|---|---|
| 성공 (2xx) | 5,000 | 5,000 |
| 409 | 59,879 | 70,391 |
| 그 밖의 실패 | 81,433 | 72,036 |
| 성공 응답 평균 / p(95) | 287ms / 1.01s | 311ms / 968ms |
| 전체 p(99) | 3.19s | 1.74s |
| 드레인 후 DB | issuance 5,000 / issued_quantity 5,000 | 동일 |

### 3.3 3-2b 회차별

| 지표 | 워밍업 1/2 | 본 측정 2/2 |
|---|---|---|
| 성공 (2xx) | 5,000 | 5,000 |
| 409 | 59,711 | 69,471 |
| 그 밖의 실패 | 81,485 | 73,355 |
| 성공 응답 평균 / p(95) | 1.12s / 4.98s | 140ms / 237ms |
| 전체 p(99) | 3.66s | 3.33s |
| 드레인 후 DB | issuance 5,000 / issued_quantity 5,000 | 동일 |
| 앱 로그의 `QUEUE_FULL` / `TaskRejected` | 0건 | 0건 |

3-1의 워밍업 회차 수치는 기록하지 못했다(출력이 잘림).

### 3.4 정합성 검증 (`verify_burst.sh`)

워커가 큐를 다 비울 때까지(최대 60초, 3초간 행 수가 안 바뀌면 완료) 기다린 뒤 확인한다.

| issued_quantity | total_quantity | issuance_rows | over_issuance | count_match |
|---|---|---|---|---|
| 5000 | 5000 | 5000 | OK | OK |

- `issuance_rows ≤ total_quantity`: 초과 발급 없음
- `issued_quantity == issuance_rows`: 카운터 갱신 유실(lost update) 없음

## 4. 해석

### 4.1 왜 빨라졌나: 요청 경로에서 DB 쓰기가 빠졌다

```
3-1  요청 ─▶ 쿠폰 조회 ─▶ DB 중복 확인 ─▶ Redis Lua(재고) ─▶ UPDATE issued_quantity ─▶ INSERT issuance ─▶ COMMIT ─▶ 응답
3-2a 요청 ─▶ 쿠폰 조회 ─▶ Redis Lua(중복 + 재고) ─▶ queue.offer() ─▶ 응답
                                                       └─▶ [issuance-worker] INSERT + UPDATE + COMMIT (비동기)
```

- 3-1은 같은 쿠폰 행에 `UPDATE ... SET issued_quantity = issued_quantity + 1`이 몰린다.
  InnoDB는 같은 행을 수정하는 트랜잭션을 **행 잠금**으로 줄 세우므로, 이 구간이 사실상 직렬로 처리된다.
  여기에 커넥션 풀 대기까지 더해져 성공 응답이 평균 8초까지 늘어났다.
- 3-2a는 요청 스레드가 Redis와 메모리 큐까지만 다녀온다. DB 쓰기는 워커 스레드 1개가 뒤에서 순서대로 처리한다.
  그래서 성공 응답이 300ms대로 떨어졌다.

### 4.2 409가 많아진 건 좋은 신호다

- 3-2a에서는 재고 5,000장이 금방 바닥나고, 그 뒤 요청은 Redis Lua에서 곧바로 `0`(매진)을 받아 409로 끝난다. DB를 거치지 않는 **빠른 거절(fail-fast)** 이다.
- 3-1은 재고가 남아 있는 동안 요청 대부분이 DB 앞에서 줄을 서다가 연결이 끊겨, 409를 받기도 전에 실패했다.
- k6의 `http_req_failed`는 4xx도 실패로 센다. 이 시나리오에서 409는 예상된 거절이므로 `status_other`를 진짜 실패로 봐야 한다.

### 4.3 그래도 임계값(p99 < 500ms)은 실패했다

- 전체 p(99)는 1.74초로 줄었지만 목표 500ms에는 못 미쳤다.
- 남은 실패 대부분은 `wsarecv: An existing connection was forcibly closed by the remote host`다(두 회차 합쳐 약 7.7만 건).
  응답 코드를 받기 전에 TCP 연결이 끊긴 경우다.
- 원인은 아직 확인하지 않았다. 후보는 아래와 같다.
  1. Docker Desktop(Windows) 포트 포워딩 프록시의 동시 연결 한계 (가장 유력)
  2. 서버 소켓의 accept backlog 초과 (6.5절)
  3. 톰캣 `max-connections`/스레드 수 한계
- 원본 실습 문서는 3-2a에서 임계값 통과를 기대한다. Mac이나 Linux에서 같은 측정을 하면 원인을 가를 수 있다.

### 4.4 정합성은 유지됐다

비동기로 바꾸면 "응답은 성공했는데 DB엔 없는" 시간이 생긴다. 그래도 드레인 후에는 5,000 = 5,000으로 맞았다.

- Redis Lua가 재고 차감과 중복 확인을 원자적으로 해서, 큐에는 **발급 확정된 요청만** 들어간다.
- 워커는 `INSERT`와 `UPDATE issued_quantity`를 한 트랜잭션으로 묶어 둘이 어긋나지 않는다.

### 4.5 3-2a와 3-2b는 같은 구조다

```
3-2a  issuanceQueue.enqueue(event)      ─▶ LinkedBlockingQueue(10,000) ─▶ 직접 만든 워커 스레드 1개
3-2b  eventPublisher.publishEvent(event) ─▶ ThreadPoolTaskExecutor 큐(10,000) ─▶ 실행기 스레드 1개 (core = max = 1)
```

- 3-2b는 3-2a에서 직접 만든 큐와 워커를 Spring 기능(`@EventListener` + `@Async` + 전용 `ThreadPoolTaskExecutor`)으로 바꾼 것이다.
  워커 수, 큐 크기, DB 쓰기 코드(`IssuanceWriter`)가 같으므로 큰 성능 차이는 기대하지 않는다.
- 성공 응답은 3-2b가 더 빨랐지만(평균 311ms → 140ms) 전체 p(99)는 오히려 나빠졌다(1.74s → 3.33s).
  두 지표가 반대로 움직였고, 회차마다 한 번씩만 측정했으므로 **구현 차이인지 실행할 때마다 생기는 편차인지 가를 수 없다.**
  전체 p(99)는 연결이 끊긴 요청의 대기 시간에 크게 흔들린다. 3-2b 실행에서는 연결 강제 종료가 두 회차 합쳐 약 10.1만 건으로, 3-2a(약 7.7만 건)보다 많았다.
- 3-2b 워밍업 회차의 성공 응답 평균은 1.12초로 본 측정(140ms)보다 훨씬 느렸다. 첫 회차에 JIT 컴파일, 커넥션 풀, 실행기 준비 비용이 몰린 것으로 보인다. 워밍업을 따로 두는 이유다.
- 실행기 큐 10,000개가 넘친 적은 없다(`QUEUE_FULL`, `TaskRejected` 로그 0건). 그래서 거절 → 503 경로는 이번 부하에서 실행되지 않았다.

**3-2b에서 달라진 점**

| 항목 | 3-2a | 3-2b |
|---|---|---|
| 큐와 스레드 관리 | `@PostConstruct`로 직접 시작, `@PreDestroy`에서 `interrupt()` | Spring이 실행기 생명주기를 관리 |
| 정상 종료 시 남은 이벤트 | 데몬 스레드라 버려짐 | `setWaitForTasksToCompleteOnShutdown(true)`로 최대 30초 처리 후 종료 |
| 큐가 가득 찼을 때 | `offer()` 실패 → `QueueFullException`(503) | `TaskRejectedException` → `CouponService`에서 `QueueFullException`(503)으로 변환 |
| 처리 중 예외 | 워커의 `catch`에서 `log.error` | `AsyncUncaughtExceptionHandler`가 로그로 남김 |
| 발행자와 처리자의 결합 | `CouponService`가 큐 클래스를 직접 앎 | `CouponService`는 이벤트만 발행하고 누가 처리하는지 모름 |

## 5. 3-2a / 3-2b의 한계 (다음 단계로 가는 이유)

| 한계 | 설명 | 다음 단계 |
|---|---|---|
| **유실** | 큐가 JVM 메모리에 있어서, 앱이 죽으면 아직 DB에 안 쓴 발급이 사라진다. Redis 재고는 이미 줄었으므로 쿠폰이 증발한다. 3-2b는 정상 종료 때만 남은 작업을 처리하고, 강제 종료(`kill -9`, OOM)에는 똑같이 유실된다 | 3-2c Kafka (디스크에 남는 브로커) |
| **거절 시 재고 증발** | 큐가 가득 차 503으로 거절할 때는 이미 Redis 재고가 줄고 사용자도 발급 Set에 들어간 뒤다 | Redis 재고 보상(되돌리기), Part 5 정합성 복구 |
| **단일 인스턴스** | 큐가 프로세스 안에 있어 앱을 여러 대로 늘리면 큐도 나뉜다 | 외부 메시지 브로커 |
| **쓰기 처리량** | 워커 1개가 한 건씩 커밋한다. 유입이 처리량보다 많으면 큐가 계속 쌓인다 | 배치 INSERT, 워커 병렬화 |
| **바로 조회 불가** | 응답 직후 `GET /api/users/me/issuances`에는 아직 안 보일 수 있다 | 결과적 일관성 수용 또는 상태 조회 API |
| **응답 id 없음** | 응답 시점엔 DB id가 없어 `IssuanceResponse.id`가 `null`이다 | 요청 ID(멱등 키) 발급 |

---

## 6. 관련 CS 지식

### 6.1 동기 vs 비동기, 그리고 디커플링

- **동기:** 호출한 쪽이 작업이 끝날 때까지 기다린다. 응답 시간 = 모든 하위 작업 시간의 합.
- **비동기:** 작업을 맡겨 두고 바로 돌아온다. 결과는 나중에 다른 경로로 확인한다.
- **디커플링:** 생산자(요청 스레드)와 소비자(워커)를 큐로 분리한다. 두 쪽이 서로의 속도에 묶이지 않는다.
  유입이 순간적으로 처리량을 넘어도 큐가 완충(buffer) 역할을 해서 피크를 평탄화한다(load leveling).
- 대가는 **결과적 일관성(eventual consistency)** 이다. 응답 시점과 DB 반영 시점 사이에 틈이 생긴다.

### 6.2 생산자-소비자 패턴과 `BlockingQueue`

```kotlin
LinkedBlockingQueue<IssuanceRequested>(10_000)
queue.offer(event)                  // 생산자: 꽉 차면 기다리지 않고 false 반환 → 503
queue.poll(100, TimeUnit.MILLISECONDS) // 소비자: 비어 있으면 최대 100ms 기다림
```

| 메서드 | 꽉 찼을 때(넣기) / 비었을 때(꺼내기) |
|---|---|
| `add` / `remove` | 예외 |
| `offer` / `poll` | 즉시 `false` / `null` |
| `put` / `take` | 무한정 대기 (블로킹) |
| `offer(t, unit)` / `poll(t, unit)` | 정해진 시간만 대기 |

- `LinkedBlockingQueue`는 넣는 쪽과 꺼내는 쪽에 **락을 따로**(putLock / takeLock) 둬서 생산자와 소비자가 서로를 덜 막는다.
- 요청 스레드에서 `put`을 쓰면, 큐가 찼을 때 톰캣 스레드가 줄줄이 막혀 서버 전체가 멈출 수 있다.
  그래서 `offer`로 즉시 실패시키고 503을 돌려준다.
- 워커가 `take` 대신 `poll(100ms)`를 쓰는 이유는 주기적으로 깨어나 인터럽트(종료 신호)를 확인하기 위해서다.

### 6.3 백프레셔(Backpressure)와 유계 큐

- **백프레셔:** 소비자가 감당하지 못할 때 생산자에게 "그만 보내"라고 신호를 보내는 장치다.
- 크기 제한이 없는 큐는 유입 > 처리량이 계속되면 메모리를 다 먹고 `OutOfMemoryError`로 죽는다. 그리고 큐가 길수록 대기 시간도 길어진다.
- 크기 제한(10,000)이 있는 큐는 넘치는 요청을 503(`QUEUE_FULL`)으로 거절한다. 클라이언트는 재시도하거나 포기한다.
  **"느리게 다 받기"보다 "빠르게 일부 거절하기"** 가 시스템 전체를 지킨다.

### 6.4 리틀의 법칙 (Little's Law)

```
L = λ × W
L: 시스템 안에 있는 평균 요청 수(동시 처리 수)
λ: 도착률(초당 요청 수)
W: 요청 하나가 시스템에 머무는 평균 시간
```

- 3-1: λ ≈ 5,000/s, W ≈ 0.43s(전체 평균) → L ≈ 2,150. 실제 최대 VU 2,238과 거의 같다.
  응답이 느려지면 동시에 열려 있어야 하는 연결과 스레드가 비례해서 늘어난다.
- 반대로 동시성 한도(스레드, 커넥션 풀, VU)가 고정돼 있으면 처리량 상한은 `λ_max = L / W`다.
  **응답 시간을 줄이는 것이 곧 처리량을 늘리는 것**이다.
- 큐에도 똑같이 적용된다. 워커 처리량이 μ, 유입이 λ일 때 λ > μ이면 큐 길이가 끝없이 늘어난다.

### 6.5 TCP 연결 수락과 백로그

- 서버 소켓은 3-way handshake를 마친 연결을 **accept 큐(backlog)** 에 넣고, 애플리케이션이 `accept()`로 꺼내 간다.
- 애플리케이션이 꺼내는 속도보다 연결이 빨리 쌓이면 큐가 넘친다. 그러면 OS가 새 연결을 버리거나 RST(리셋)로 끊는다.
  클라이언트는 이것을 `connection reset` / `forcibly closed`로 본다.
- 관련 설정
  - 톰캣: `server.tomcat.accept-count`(기본 100), `max-connections`(기본 8,192), `threads.max`(기본 200)
  - Linux: `net.core.somaxconn`
- 중간에 프록시(이번 경우 Docker Desktop 포트 포워딩)가 있으면 그 프록시의 연결 한계가 먼저 걸릴 수 있다.

### 6.6 부하 모델: 오픈 vs 클로즈드, 그리고 Coordinated Omission

- **클로즈드 모델:** 사용자 N명이 응답을 받아야 다음 요청을 보낸다(`constant-vus`). 서버가 느려지면 요청 속도도 저절로 줄어 문제가 가려진다.
- **오픈 모델:** 서버 상태와 상관없이 정해진 속도로 요청이 도착한다(`constant-arrival-rate`). 실제 트래픽(이벤트 오픈 순간)에 가깝다.
- **Coordinated Omission:** 클로즈드 모델에서 느린 응답 때문에 "보냈어야 할 요청"을 안 보내, 지연 통계가 실제보다 좋게 나오는 측정 오류다. 오픈 모델은 이를 줄인다.
- `dropped_iterations`: 오픈 모델에서도 VU가 모자라 제때 못 보낸 요청 수다. 이 값이 크면 부하 도구 쪽이 병목이라는 뜻이다.

### 6.7 백분위수 지연 (p50 / p95 / p99)

- 평균은 소수의 극단값에 끌려가고, 대다수 사용자의 체감을 숨긴다. 그래서 분포를 백분위로 본다.
- **p99 = 1.74s:** 요청 100개 중 1개는 1.74초 이상 걸렸다는 뜻이다.
- 사용자 한 명이 페이지 하나에서 요청을 여러 번 보내면, 그중 하나라도 느릴 확률이 커진다. 그래서 꼬리 지연(tail latency)을 SLO로 관리한다.

### 6.8 Redis 단일 스레드와 Lua 스크립트의 원자성

- Redis는 명령을 **하나의 스레드에서 순서대로** 실행한다. 명령 하나하나는 원자적이다.
- 하지만 `GET` → (앱에서 판단) → `DECR`처럼 여러 명령을 나눠 보내면 그 사이에 다른 클라이언트가 끼어든다(check-then-act 경쟁).
- **Lua 스크립트(`EVAL`)는 스크립트 전체가 한 번에 실행**되고, 실행 중에는 다른 명령이 끼어들지 못한다.
  그래서 `SISMEMBER`(중복 확인) → `GET`(재고 확인) → `DECR` + `SADD`를 하나의 원자 연산으로 묶을 수 있다.
- 대가: 스크립트가 길면 그동안 Redis 전체가 멈춘다. 스크립트는 짧게 유지한다.
- 이번 스크립트 반환값: `1` 성공, `0` 매진, `-1` 이미 발급.

### 6.9 트랜잭션 경계와 Spring `@Transactional`

- 워커는 `issuance INSERT`와 `coupon.issued_quantity UPDATE`를 **한 트랜잭션**으로 묶는다(원자성). 하나만 반영되는 일이 없다.
- `@Transactional`은 Spring AOP 프록시로 동작한다.
  - **같은 클래스 안에서 자기 메서드를 호출(self-invocation)하면 프록시를 안 거쳐 트랜잭션이 안 걸린다.**
    그래서 `IssuanceWriter`(바깥)와 `IssuanceTransactionalWriter`(트랜잭션)를 다른 빈으로 나눴다.
  - 트랜잭션 메서드 안에서 런타임 예외를 잡아 삼켜도, 트랜잭션은 이미 rollback-only로 표시된다.
    커밋 시점에 `UnexpectedRollbackException`이 난다. 그래서 예외는 트랜잭션 **밖**에서 잡는다.
- `org.springframework.transaction.annotation.Transactional`(Spring)과 `jakarta.transaction.Transactional`(JTA)은 다른 어노테이션이다.
  Spring은 둘 다 인식하지만 `readOnly`, `propagation` 같은 세부 옵션은 Spring 쪽에만 있다.

### 6.10 멱등성과 전달 보장

- **멱등(idempotent):** 같은 작업을 여러 번 해도 결과가 한 번 한 것과 같다.
- 메시지 처리에서 "정확히 한 번(exactly-once)"은 어렵다. 보통 **최소 한 번(at-least-once) 전달 + 멱등 처리**로 결과를 정확히 한 번처럼 만든다.
- 이번 구현은 `issuance(user_id, coupon_id)` **UNIQUE 제약**이 최종 방어선이다. 같은 요청이 두 번 쓰이면 `DataIntegrityViolationException`이 나고, 이를 무시(로그만 남김)해 멱등하게 처리한다.
- 반대로 인메모리 큐는 프로세스가 죽으면 메시지가 사라지는 **최대 한 번(at-most-once)** 에 가깝다. 5절의 유실 문제가 이것이다.

### 6.11 워커 스레드 생명주기

- `@PostConstruct`: 빈 생성과 의존성 주입이 끝난 직후 한 번 실행된다. 여기서 워커 스레드를 시작한다.
- `@PreDestroy`: 앱 종료 직전에 실행된다. `interrupt()`로 워커에게 종료를 알린다.
- `isDaemon = true`: JVM은 데몬이 아닌 스레드가 남아 있으면 종료하지 않는다. 데몬 스레드는 JVM 종료를 막지 않는다.
  대신 종료 시점에 큐에 남은 이벤트는 처리되지 않고 사라진다(5절 유실과 연결).
- `lateinit var workerThread`: 생성자 시점에는 스레드가 없으므로 선언만 하고, `@PostConstruct`에서 넣는다.
  `::workerThread.isInitialized`로 초기화 여부를 확인한다.
- 인터럽트 처리: `InterruptedException`을 잡으면 인터럽트 플래그가 지워진다. 그래서 `Thread.currentThread().interrupt()`로 플래그를 다시 세우고 루프를 빠져나간다.

---

### 6.12 Spring 이벤트와 `@Async` (3-2b)

- **`ApplicationEventPublisher.publishEvent()`:** 같은 JVM 안에서 객체를 이벤트로 발행한다. `@EventListener`가 붙은 메서드 중 파라미터 타입이 맞는 것이 호출된다.
  발행하는 쪽은 받는 쪽을 몰라도 되므로 결합도가 낮아진다(옵서버 패턴).
- **`@EventListener`는 기본이 동기다.** 리스너는 `publishEvent()`를 호출한 스레드에서 바로 실행된다. 리스너에서 난 예외도 발행한 쪽으로 올라온다.
  `@Async`를 붙여야 비로소 다른 스레드에서 실행된다.
- **`@Async`는 프록시로 동작한다.** `@Transactional`처럼, 같은 클래스 안에서 자기 메서드를 부르면 프록시를 거치지 않아 비동기가 되지 않는다. 그래서 리스너를 별도 빈(`IssuanceEventHandler`)으로 둔다.
  `@EnableAsync`가 있어야 `@Async` 프록시가 만들어진다.
- **작업이 실행기에 들어가는 시점은 호출한 스레드다.** `@Async` 프록시는 요청 스레드에서 `executor.execute()`를 호출한다.
  그래서 실행기가 작업을 거절하면 `TaskRejectedException`이 `publishEvent()`를 부른 요청 스레드까지 올라온다. 이를 잡지 않으면 500이 된다.
- **실행기 이름을 지정한다.** `@Async`만 쓰면 Spring Boot 기본 실행기(`applicationTaskExecutor`)를 쓴다.
  가상 스레드를 켜 두면 스레드가 제한 없이 늘어나 동시에 여러 건이 DB에 쓰인다. `@Async(ISSUANCE_TASK_EXECUTOR)`로 전용 풀을 지정해야 3-2a와 같은 조건으로 비교할 수 있다.
- **`ThreadPoolTaskExecutor`가 스레드를 늘리는 순서:** core 스레드까지 채움 → 그다음은 큐에 쌓음 → 큐가 꽉 찬 뒤에야 max까지 스레드를 늘림 → 그래도 넘치면 거절(`RejectedExecutionHandler`, 기본은 `AbortPolicy`).
  "스레드부터 max까지 늘리고 나서 큐에 쌓는다"로 착각하기 쉽다. 이번 설정은 core = max = 1이라 3-2a와 똑같이 동작한다.
- **반환값이 없는 `@Async` 메서드의 예외**는 호출한 쪽으로 돌아가지 않는다. `AsyncUncaughtExceptionHandler`(기본: 로그만 남김)가 처리한다.
  반환값이 `CompletableFuture`라면 예외가 그 Future에 담긴다.
- **`@TransactionalEventListener`:** 발행한 트랜잭션이 커밋된 뒤에 리스너를 실행한다. "DB에 저장한 뒤 메일 발송"처럼 커밋 성공이 전제인 후속 작업에 쓴다.
  이번 `issue()`는 트랜잭션이 없으므로 `@EventListener`를 쓴다.

## 7. 재현 방법

```bash
# 저장소 루트 (비교할 브랜치로 바꾼 뒤)
git switch part-3-2b-event-listener
./gradlew --no-daemon :concurrency:jibDockerBuild
docker compose -f concurrency/docker-compose.yml up -d --force-recreate coupon-service

# concurrency 폴더 (Windows는 Git Bash)
./scripts/load/part-3/run.sh          # 워밍업 + 본 측정
./scripts/load/part-3/run.sh --once   # 본 측정 1회
```

- Windows에서는 로컬 MySQL 서비스가 3306 포트를 쓰고 있으면 MySQL 컨테이너가 뜨지 않는다. 로컬 MySQL을 먼저 끈다.
- Windows에서 `.sh`는 PowerShell이 아니라 Git Bash로 실행한다.
