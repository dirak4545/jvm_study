# 쿠폰 서비스 Part 1

MySQL을 사용하는 쿠폰 생성, 발급, 사용 예제입니다. 애플리케이션과 테스트는 [apieceofcoding/coupon의 part-1 커밋](https://github.com/apieceofcoding/coupon/commit/650edd7eefad64604b57db6a8433abe84ba5221c)에서 가져왔습니다. [Apache 2.0 라이선스](LICENSE)가 적용됩니다.

## 실행

Docker Desktop을 시작하고 JDK 25가 설치된 상태에서 `jvm-study` 루트에서 실행합니다.

```sh
./gradlew --no-daemon :concurrency:jibDockerBuild
docker compose -f concurrency/docker-compose.yml up -d
```

앱은 `http://localhost:8080`, MySQL은 `localhost:3306`에서 접근할 수 있습니다. 앱이 기동한 뒤 아래 명령으로 쿠폰 생성, 발급, 사용, 발급 목록 조회를 실행합니다. 스크립트에는 `jq`가 필요합니다.

```sh
./concurrency/scripts/api.sh
```

MySQL이 실행 중일 때 `./gradlew :concurrency:test`로 테스트를 실행할 수 있습니다. 종료할 때는 다음 명령을 사용합니다.

```sh
docker compose -f concurrency/docker-compose.yml down
```
