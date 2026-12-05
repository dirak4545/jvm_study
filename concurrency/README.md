# 쿠폰 서비스 Part 2-3

쿠폰을 만들 때 MySQL에 행사 정보를 저장하고 Redis에 재고를 초기화합니다. 발급 시에는 Lua로 재고를 확인하고 차감한 뒤, MySQL에서 발급 수량 증가와 이력 저장을 한 트랜잭션으로 처리합니다. [원본 Part 2-3](https://github.com/apieceofcoding/coupon/tree/part-2-3-redis-lua) · [Apache 2.0 라이선스](LICENSE)

Part 1에서 만든 쿠폰은 첫 발급 요청 때 Redis 키가 없으면 MySQL의 총수량에서 발급 카운터를 뺀 값으로 초기화합니다. Redis에서 차감한 뒤 MySQL 트랜잭션이 실패하면 두 저장소의 수량이 어긋날 수 있습니다.

## 실행

Docker Desktop을 시작하고 JDK 25가 설치된 상태에서 `jvm-study` 루트에서 실행합니다.

```sh
./gradlew --no-daemon :concurrency:jibDockerBuild
docker compose -f concurrency/docker-compose.yml up -d
```

앱은 `http://localhost:8080`, MySQL은 `localhost:3306`, Redis는 `localhost:6379`에서 접근할 수 있습니다. 앱이 기동한 뒤 아래 명령으로 쿠폰 생성, 발급, 사용, 발급 목록 조회를 실행합니다. 스크립트에는 `jq`가 필요합니다.

```sh
./concurrency/scripts/api.sh
```

`k6`와 `jq`를 설치한 뒤 부하 시나리오를 실행할 수 있습니다. **실습용 Compose에서만 실행하세요.** 실행할 때마다 MySQL의 `coupon`과 `issuance` 테이블을 비웁니다.

```sh
./concurrency/scripts/load/part-2/run.sh
```

Docker 없이 서비스 단위 테스트를 실행할 수 있습니다.

```sh
./gradlew :concurrency:test --tests 'com.apiece.coupon.application.*'
```

실습을 마치면 다음 명령으로 종료합니다.

```sh
docker compose -f concurrency/docker-compose.yml down
```
