# DB Lock Lab

마지막 한 자리에 두 명이 등록됐는데 잔여석은 0이었다. 수강 신청 예제에서 두 요청이 읽고 쓰는 순서를 고정하고, JPA와 MySQL, Redis로 같은 문제를 다시 실험했다.

[실험별 예측과 관찰](learning/README.md) · [AI와 역할을 나눈 과정](learning/setup.md) · [커리큘럼](CURRICULUM.md) · [실습 진행 지침](AGENTS.md)

AI가 두 요청을 멈추고 재개하는 코드를 준비했다. 나는 핵심 로직을 직접 작성하고, 예상과 다른 결과가 나오면 어떤 SQL과 데이터를 비교할지 정했다. 예를 들어 [MySQL 연결 두 개로 UPDATE가 잡는 잠금을 확인했고](learning/04.md#q01), [한 학생이 두 강좌에 동시에 신청하면 학점 상한을 넘을 수 있다고 예상했다](learning/05.md#e01). 단계별 기록에서 내가 직접 확인한 결과와 AI가 따로 검증한 결과를 구분했다. 이 과정에서 정리한 학습 방식은 [Learning Scaffold](https://github.com/alstj2384/learning-scaffold)에 있다.

## 실험 기록과 구현 이력

단계 번호를 누르면 문답과 실험 기록이 열린다. 오른쪽 링크는 그 단계에서 바꾼 코드를 보여 준다.

| 기록 | 실행 명령 (`./gradlew` 뒤에 입력) | 코드 변경 |
| --- | --- | --- |
| [00 · 학생 한 명이 수강 신청한다](learning/00.md) | `enroll -Pstudent=101` | [코드](https://github.com/alstj2384/db-lock-lab/commit/8d7f7fc9dd23b780a872b6ed76f20b0d3ba8d464) |
| [01 · 자리 차감 직후 예외가 발생한다](learning/01.md) | `enroll -Pstudent=101 -PfailBeforeInsert` | [코드](https://github.com/alstj2384/db-lock-lab/commit/829bed458d538c3d156cdecf13ea9ffd8d63a692) |
| [02 · 두 학생이 마지막 자리에 동시에 신청한다](learning/02.md) | `race` | [코드](https://github.com/alstj2384/db-lock-lab/commit/66f46ef63052402920234804e7cf4ee642e14ada) |
| [03 · 한 강좌의 마지막 자리를 보호한다](learning/03.md) | `lockSeat` | [코드](https://github.com/alstj2384/db-lock-lab/commit/6a36d118e6848f3d3498991ea239411217aec042) |
| [04 · 다른 강좌를 신청해도 기다릴까?](learning/04.md) | `compareRows -Ptarget=student` | [코드](https://github.com/alstj2384/db-lock-lab/commit/737ce865817c726830d336b4f6025824cc215259) |
| [05 · 한 학생이 두 강좌에 신청한다](learning/05.md) | `creditLimit` | [코드](https://github.com/alstj2384/db-lock-lab/commit/fbe89b44fa9aa641f92d1145c3695ec367aa623c) |
| [06 · 두 요청이 서로를 기다린다](learning/06.md) | `lockOrder` | [순환 대기](https://github.com/alstj2384/db-lock-lab/commit/fba4043d0f4d5d5ecbebe0d54204e870807501a7) → [순서 통일](https://github.com/alstj2384/db-lock-lab/commit/30e84817718517810138ce8048e1120dd4227fae) |
| [07 · 같은 자리를 버전으로 보호해 본다](learning/07.md) | `optimisticSeat` | [코드](https://github.com/alstj2384/db-lock-lab/commit/e00279d0daac98eff3a9962c44dd91e7eedfbac3) |
| [08 · 충돌한 신청을 다시 시도할까?](learning/08.md) | `retrySeat` | [초안](https://github.com/alstj2384/db-lock-lab/commit/f14cb53a5cb7e38f6bb8960d1dd0e59d9125d1ec) → [수정본](https://github.com/alstj2384/db-lock-lab/commit/6bdf69099247d767c85eeeb6f98dda8ea5f3a3f0) |
| [09 · 인기 강좌에 신청이 몰린다](learning/09.md) | `popularSeat -Pcompare` | [코드](https://github.com/alstj2384/db-lock-lab/commit/5b421a1b03295c204681cf75fc4c54c0cad39241) |
| [10 · 서버 두 대가 한 DB를 사용한다](learning/10.md) | `twoServers -Psplit` | [코드](https://github.com/alstj2384/db-lock-lab/commit/90942ca9e0c18c8150f41a090fe1ef4fb9c3f22b) |
| [11 · 두 서버에서 Redis로 신청을 조율한다](learning/11.md) | `redisSeat` | [코드](https://github.com/alstj2384/db-lock-lab/commit/e0e13d1db570f12e9e6b95aca7a6420699337efa) |
| [12 · 작업이 끝나기 전에 락이 사라진다](learning/12.md) | `leaseSeat -PearlyUnlock -Pconditional` | [코드](https://github.com/alstj2384/db-lock-lab/commit/aa18216c12d7b463b6351b8414e35f7fb85beca0) |

[추가 실험 · 5,000명이 10석에 신청한 경우](learning/benchmarks/09-5000/README.md)에는 AI가 측정한 조건, 회차별 결과와 원자료를 따로 보관했다.

**이력의 범위**

실습 후에 당시 코드와 기록을 바탕으로 단계별 커밋을 재구성했다. 실습 커밋의 작성 시각과 커밋 시각은 테스트 결과, Gradle 실행 로그, 소스 파일의 수정 시각을 기준으로 복원했다(KST). 00~09의 보존된 파일은 해당 커밋에서 원문 그대로 볼 수 있다. 사본이 없는 공통 코드와 실행 설정은 최종본에서 가져왔다. 06의 교착 상태는 실험 기록에 따라 B의 호출 순서를 복원했다. 10~12는 최종 코드를 실험별로 나눴다. 10의 일부 관찰은 보류 중이며 13은 계획 단계다.

## 실행 준비

JDK 21과 Docker Compose를 사용한다. MySQL은 127.0.0.1의 3307 포트, Redis는 6381 포트를 쓴다. 먼저 프로젝트 루트에서 다음 명령으로 환경을 확인한다.

```sh
docker compose up -d --wait mysql redis
./gradlew test
./gradlew redisKeys
```

`test`는 실습 데이터가 읽히는지 확인한다. 각 동시성 실험은 표에 있는 명령으로 따로 실행한다. **00~05의 새 실험 전에는 이전 결과를 확인한 뒤 `./gradlew resetLab`으로 초기화한다.** 이 명령은 기존 신청 내역을 지운다. 순차 신청 두 건 사이에는 초기화하지 않는다. 07~12는 각 실험이 전용 데이터를 준비한다. 실험은 하나씩 실행한다.

`main`에는 12단계까지 진행한 코드가 들어 있다. 아래의 TODO는 실습 당시 직접 바꾼 곳을 가리킨다. `race`는 정원 위반을 드러내도록 의도적으로 검증에 실패하는 실험이다. Gradle 종료 상태와 별도로 [MySQL에서 최종 상태](#mysql에서-확인하기)를 확인한다.

## 00 · 한 자리 남은 강좌에 순서대로 신청하기

강좌 1에 학생 101이 먼저 신청한다. 첫 요청이 끝난 뒤 102가 같은 강좌에 신청한다. 두 번째 요청이 무엇을 바꿨는지 직접 확인하는 게 이번 목표다.

IntelliJ에서 이 디렉터리를 Gradle 프로젝트로 열고 JDK 21을 사용한다. [00단계에서 작성한 신청 코드](https://github.com/alstj2384/db-lock-lab/blob/8d7f7fc9dd23b780a872b6ed76f20b0d3ba8d464/src/main/java/lab/EnrollmentService.java)는 해당 단계 커밋에서 확인할 수 있다. 강좌는 [Course](src/main/java/lab/Course.java), 신청 한 건은 [Enrollment](src/main/java/lab/Enrollment.java)다. 같은 학생이 다시 신청하는 경우는 이번에 다루지 않는다.

### MySQL에서 확인하기

DB가 꺼져 있으면 프로젝트 폴더에서 `docker compose up -d --wait`로 시작한다. 터미널 하나에서 아래 명령을 실행하고 암호로 `lab`을 입력한다. IntelliJ의 Database 창에서도 같은 접속 정보를 쓸 수 있다.

```sh
mysql -h 127.0.0.1 -P 3307 -u lab -p lock_lab
```

신청 전과 각 요청이 끝난 뒤에 같은 쿼리를 실행한다. 학생으로 등록된 사람과 실제 신청한 사람을 구별해 보자.

```sql
SELECT id FROM student ORDER BY id;
SELECT id, remaining FROM course WHERE id = 1;
SELECT course_id, student_id FROM enrollment WHERE course_id = 1 ORDER BY id;
```

### 한 건씩 실행하기

다른 터미널에서 각 요청을 보내기 전에 남은 자리와 명단을 예상한다. 먼저 아래 한 줄을 실행하고 MySQL에서 확인한다.

```sh
./gradlew enroll -Pstudent=101
```

첫 요청의 결과를 유지한 채 두 번째 요청을 실행하고 다시 확인한다.

```sh
./gradlew enroll -Pstudent=102
```

- `./gradlew test`는 MySQL 연결과 조회만 확인한다. 02단계 동시 신청은 별도로 실행한다.
- `docker compose stop`으로 DB를 멈춰도 데이터는 남는다. 처음부터 다시 실험할 때만 DB를 켠 상태로 `./gradlew resetLab`을 실행한다. 실습 DB의 신청 내역을 지우고 학생 101·102와 강좌 1의 한 자리를 복원한다.

[학습 계획](CURRICULUM.md) · [00단계 문답](learning/00.md) · [단계별 회고](learning/README.md) · [실습 점검표](learning/checks.md)

## 01 · 자리 차감 직후 예외가 발생한다

[EnrollmentService.register](src/main/java/lab/EnrollmentService.java#L68)의 `courses.flush()` 호출 유무를 바꾼다. 잔여석 변경을 신청 저장 전에 MySQL로 보내되 `@Transactional`은 유지한다. `-PfailBeforeInsert`를 붙이면 신청을 저장하기 직전 실험용 예외가 발생한다. [호출자](src/main/java/lab/LabApplication.java)가 이 예외를 처리하므로 Gradle의 성공 표시는 신청 결과를 알려 주지 않는다.

1. `./gradlew resetLab`으로 이전 실습의 신청 내역을 비우고 잔여석을 1로 복원한다. 아래 [MySQL 조회](#mysql에서-확인하기)로 시작 상태를 확인한다.
2. `flush()`를 주석 처리했을 때와 복원했을 때 각각 `./gradlew enroll -Pstudent=101 -PfailBeforeInsert`를 실행한다. 잔여석 UPDATE, 트랜잭션 종료 로그, 신청 INSERT 유무를 살핀 뒤 매번 별도 MySQL 연결에서 같은 쿼리를 실행한다. UPDATE가 없다면 아직 이번 가설을 검증하지 못했다.
3. 실패 결과를 확인하고 기록한 뒤 같은 초기 상태에서 `./gradlew enroll -Pstudent=101`로 성공 경로를 비교한다. 두 실행 사이에는 예외 옵션만 바꾼다.

[01단계 가설과 관찰](learning/01.md)

## 02 · 두 학생이 마지막 자리에 동시에 신청한다

정원은 한 명이다. 101과 102는 각자 트랜잭션을 열고, 둘 다 강좌 1을 읽은 뒤 신청을 계속한다. 두 요청이 끝난 뒤 정원이 지켜졌는지 판정하는 게 목표다.

1. 두 학생이 모두 잔여석 1을 읽은 뒤 각 신청의 반환값, 최종 잔여석과 명단을 예상한다. [verifyCapacity](src/test/java/lab/ConcurrentEnrollmentTest.java#L30)가 통과할지도 생각해 본다.
2. 이전 실험 결과를 확인한 뒤 `./gradlew resetLab`으로 실습 신청 내역을 비운다. [별도 MySQL 연결](#mysql에서-확인하기)에서 강좌 1의 잔여석 1과 빈 명단을 확인한다.
3. `./gradlew race`를 실행한다. 두 연결 번호와 최초 조회값, 학생별 응답을 보고 별도 연결에서 잔여석과 명단을 다시 조회한다. 검증이 실패해도 이미 커밋된 신청은 남는다. 다시 실행하려면 2번부터 시작한다.

03을 구현한 뒤에도 `race` 테스트에서만 기존 일반 조회를 사용해 02를 재현한다. 일반 `./gradlew test`와 기본 IDE 테스트 실행에서는 두 동시 신청 실험을 건너뛴다.

[02단계 실험 기록](learning/02.md)

## 03 · 한 강좌의 마지막 자리를 보호한다

[CourseRepository](src/main/java/lab/CourseRepository.java)의 신청용 조회에 선언한 `@Lock`을 확인한다. [신청 서비스](src/main/java/lab/EnrollmentService.java)는 이미 그 메서드를 호출한다. 목표는 A가 조회한 직후 B가 어느 SQL에서 대기하는지 찾고 A의 종료 방식에 따라 B의 조회값과 최종 명단을 비교하는 것이다.

1. [별도 MySQL 연결](#mysql에서-확인하기)에서 이전 실험의 잔여석과 명단을 먼저 확인한다. `./gradlew resetLab`은 이전 신청 내역을 지우고 한 자리를 복원한다.
2. 초기화한 뒤 `./gradlew lockSeat`를 실행한다. A(101)가 강좌 1을 읽고 UPDATE 전에 멈춘다. 일반 SELECT 결과, B(102)의 실행 중인 SQL과 조회 반환값을 구분해 본다. 두 요청이 끝나면 별도 연결에서 잔여석과 명단을 조회한다.
3. 같은 초기 상태를 다시 준비한 뒤 `./gradlew lockSeat -ProllbackA`로 비교한다. 테스트에서 각 신청을 독립 트랜잭션으로 감싸고 A의 서비스 메서드가 반환한 뒤 A의 트랜잭션만 롤백한다. 메서드 반환값과 실제 확정된 신청을 구분한다.

[테스트](src/test/java/lab/LockSeatTest.java)는 실습 DB에 다른 쓰기 요청이 없는 상태를 가정한다. A 전후에 관찰용 연결로 강좌 1의 잠금을 즉시 시도하고, B가 시작하면 `SHOW FULL PROCESSLIST`에서 B의 연결 번호로 실행 중인 SQL을 찾는다. 관찰용 조회에는 `NOWAIT`가 붙고 신청용 조회는 기다릴 수 있어야 한다. 이 계정으로는 MySQL의 전체 락 대기 관계를 직접 조회할 수 없다. A의 완료 로그는 DB에서 트랜잭션이 끝난 뒤 자바가 출력하므로 B 조회 반환 로그보다 늦게 찍힐 수 있다.

[03단계 실험 기록](learning/03.md)

## 04 · 잠금 대상과 강좌 번호를 바꿔 비교한다

각 실행 전에 `./gradlew resetLab`으로 초기화한다. `./gradlew compareRows -Ptarget=student`로 학생을 잠그고, `./gradlew compareRows -Ptarget=course -PcourseB=1`로 같은 강좌를 잠근다. 마지막으로 `-PcourseB=2`로 B의 강좌만 바꾼다. [04 기록](learning/04.md)에서 조회가 반환되는 시점과 UPDATE가 대기하는 시점을 비교할 수 있다.

## 05 · 학생의 학점과 강좌의 정원

[TODO 05](src/main/java/lab/EnrollmentService.java#L41)에는 학생 잠금까지 적용돼 있다. 강좌만 잠그던 조건과 비교하려면 학생을 잠그는 호출만 생략해 본다. 05에서만 모든 강좌가 3학점이며 학생당 상한은 18학점이다. 101과 102는 강좌 11~15에 이미 신청했다. 강좌 1과 2에는 한 자리씩 남았다.

아래 초기화는 이전 신청 내역을 지운다. 필요한 결과를 확인한 뒤 실행한다. 매번 먼저 초기화하고 한 번만 신청 실험을 실행한다.

```sh
./gradlew resetLab
./gradlew creditLimit
```

A는 101이 강좌 1에 신청한 뒤 커밋 전에 멈춘다. B는 101이 강좌 2에 신청한다. 로그에서 각 연결의 격리 수준, 잠금 조회가 반환된 시점, 학점 검사 값을 찾는다. [테스트](src/test/java/lab/CreditLimitTest.java)의 검증은 두 요청의 트랜잭션이 끝난 뒤 실행된다. 학점 상한 검증이 실패해도 결과는 MySQL에 남는다.

별도 MySQL 연결에서 아래 두 결과를 대조한다. 이미 트랜잭션이 열려 있었다면 새 연결을 사용한다.

```sql
SELECT student_id, COUNT(*) * 3 AS credits
FROM enrollment
GROUP BY student_id;

SELECT c.id, c.remaining, GROUP_CONCAT(e.student_id ORDER BY e.student_id) AS student_ids
FROM course c LEFT JOIN enrollment e ON e.course_id = c.id
WHERE c.id IN (1, 2)
GROUP BY c.id, c.remaining;
```

수정 후 같은 조건을 다시 확인한다. 그다음 다시 초기화하고 `./gradlew creditLimit -PsameCourse`로 B만 학생 102의 강좌 1 신청으로 바꿔 정원도 검증한다.

## 06 · 두 요청의 잠금 순서 비교

강좌 1과 학생 101이 있으면 된다. 05의 신청 결과를 유지한 채 `./gradlew lockOrder`를 실행한다. 이번에는 신청 데이터를 변경하지 않고 [두 요청](src/test/java/lab/LockOrderTest.java#L22)의 잠금 조회만 실행한다.

A가 첫 잠금을 얻은 뒤 멈춘 동안 B가 어느 행을 잠갔는지 살핀다. A가 재개되면 어느 행이 필요한지도 짚어 본다. Gradle 성공은 관찰을 마쳤다는 뜻이다. 각 요청의 결과는 로그 마지막의 `결과` 줄과 MySQL 오류 유무로 확인한다.

현재 코드는 두 요청이 같은 순서로 잠근다. [반대 순서 실험](https://github.com/alstj2384/db-lock-lab/commit/fba4043d0f4d5d5ecbebe0d54204e870807501a7)처럼 `requestB()`의 두 호출만 바꿔 같은 명령으로 비교한다.

## 07 · 같은 버전을 읽은 두 요청

`./gradlew optimisticSeat`로 B가 읽은 버전과 A의 커밋 후 B가 보낸 UPDATE 조건을 비교한다. [07 기록](learning/07.md)에서 비관적 락과 달라진 대기 위치를 확인한다.

## 08 · 충돌이 매진을 뜻할까?

`./gradlew retrySeat -Pbaseline`과 `./gradlew retrySeat`를 비교한 뒤 `./gradlew retrySeat -Pseats=1`로 초기 좌석 수만 줄인다. `-PcheckLimit`은 [구현과 정책의 시도 횟수 차이](learning/08.md)를 드러내는 별도 검증으로, 현재 구현에서는 실패가 예상된다.

## 09 · 같은 10석을 두고 경쟁하는 세 방식

`./gradlew popularSeat`는 조건부 차감을 실행한다. `./gradlew popularSeat -Pcompare`는 비관적 락과 재시도 한도가 다른 낙관적 락을 함께 측정한다. [09 기록](learning/09.md)에서 최종 명단과 응답 시간, 충돌로 끝난 요청 수를 살펴본다.

## 10 · 서버 두 대가 한 DB를 사용한다

[TODO 10](src/test/java/twoservers/SeatService.java#L23)의 `synchronized` 범위를 확인한 뒤 `./gradlew twoServers`를 실행한다. 실행기가 두 서버를 서로 다른 JVM과 로컬 포트로 시작하고 끝나면 종료한다. 첫 실험은 두 학생 모두 A에 신청한다. `-Psplit`으로 두 번째 요청을 B에 보내고, `-Psplit -PdbLock`으로 같은 DB 행을 잠그는 조건과 비교한다.

매번 `course_10`, `enrollment_10`의 강좌 1만 초기화한다. 다음 실행 전에 [학습 기록의 SQL](learning/10.md#이어서-할-일)로 결과를 확인한다. 별도의 resetLab 실행은 필요 없다. Gradle 성공은 관찰을 마쳤다는 뜻이다. 정원은 응답과 명단, 잔여석으로 판단한다.

## 11 · 두 서버에서 Redis로 신청을 조율한다

먼저 [TODO 11-1](src/test/java/redislock/RedisEnrollment.java#L12)의 키를 확인하고 `./gradlew redisKeys`로 비교한다. A는 학생 101의 강좌 1 신청을 받는다. B는 학생 102의 신청을 받으며 실험마다 강좌만 1 또는 2로 바뀐다. 미리보기는 Redis나 MySQL에 접속하지 않는다.

<details>
<summary>키를 정한 뒤 실제 두 서버로 비교하기</summary>

같은 파일의 TODO 11-2와 11-3에서 잠금 획득과 해제 조건을 확인한 뒤 실행한다. `docker compose up -d --wait mysql redis`로 로컬 MySQL과 Redis를 준비한다. Redis 주소는 `127.0.0.1:6381`이다. 두 서버가 같은 Redis를 읽는지 점검한 뒤 신청을 시작한다.

| 실행 | B의 강좌 | 신청 시 Redis 잠금 |
| --- | --- | --- |
| `./gradlew redisSeat` | 1 | 사용 |
| `./gradlew redisSeat -PcourseB=2` | 2 | 사용 |
| `./gradlew redisSeat -PnoLock` | 1 | 생략 |

매 실행 시 `course_11`과 `enrollment_11`에서 강좌 1, 2의 잔여석을 각각 1로 되돌리고 두 강좌의 신청 내역을 지운다. 10단계 데이터는 유지된다. A가 강좌를 읽은 직후 멈춘 동안 B가 어디까지 진행하는지 예상해 보자. 로그에서 두 키와 소유 여부, B의 조회 시점, 두 응답을 찾아 다음 실행 전에 별도 MySQL 연결에서 대조한다.

```sql
SELECT id, remaining FROM course_11 WHERE id IN (1,2) ORDER BY id;
SELECT course_id, student_id FROM enrollment_11 WHERE course_id IN (1,2) ORDER BY course_id, student_id;
```

</details>

## 12 · DB 작업이 끝나기 전에 Redis 잠금이 사라진다

[신청 코드](src/test/java/lease/LeaseEnrollment.java#L36) · [실험 순서](src/test/java/twoservers/LeaseExperiment.java) · [기록](learning/12.md)

강좌 1의 마지막 한 자리를 두고 A(101)와 B(102)가 서로 다른 JVM에서 신청한다. 두 요청이 같은 잔여석을 읽었는지, 마지막에 몇 명이 실제로 등록됐는지를 따로 살핀다. **매 실행 전에 `course_12`와 `enrollment_12`의 강좌 1만 초기화한다.** 동시에 여러 실험을 실행하지 않는다.

1. MySQL과 Redis가 꺼져 있다면 `docker compose up -d --wait mysql redis`로 준비한다.
2. TODO 12-1에서 최초 획득 결과 `acquired`와 엔티티의 잔여석을 확인한다. 재개 시점의 실제 소유 여부는 바로 앞 로그에서 비교한다. A가 잔여석을 읽고 멈춘 동안 잠금이 만료된다고 가정한다. B가 신청을 끝낸 직후와 A가 재개된 뒤의 응답, 잔여석, 신청 명단을 예상한다.
3. `./gradlew -q leaseSeat`를 실행한다. A의 `tryLock(10, 3, TimeUnit.SECONDS)`에서 10초는 획득 대기 한도, 3초는 자동 연장 없이 잠금을 보유하는 시간이다. B는 같은 키의 남은 시간(TTL)이 양수에서 -2(키 없음)로 바뀐 뒤 신청한다.
4. ①~⑥은 한 실행기가 두 서버의 응답을 확인한 순서다. 서버별 로그에서는 조회한 값, 재개 직후 소유 여부와 COMMIT을 찾아 대조한다. Gradle 성공은 실험이 끝났다는 뜻이다.
5. 다음 실험 전에 별도 MySQL 연결에서 아래 두 결과를 확인한다.

```sql
SELECT id, remaining FROM course_12 WHERE id = 1;
SELECT student_id FROM enrollment_12 WHERE course_id = 1 ORDER BY student_id;
```

<details>
<summary>첫 결과를 확인한 뒤 비교하기</summary>

- `./gradlew -q leaseSeat -Pconditional`로 같은 만료 조건에서 09단계의 조건부 차감을 적용한다. 두 경로의 최초 조회는 동일하다. 두 요청이 각각 읽은 값과 UPDATE의 `changed`를 함께 확인한다.
- `./gradlew -q leaseSeat -PearlyUnlock`은 별도 실험이다. A가 변경을 flush한 뒤 커밋 전에 직접 잠금을 푼다. B가 일반 조회를 끝내면 A를 먼저 커밋시키고 B의 쓰기를 재개한다. 만료 실험과 정지 위치 및 커밋 순서가 다르다.
- `./gradlew -q leaseSeat -PearlyUnlock -Pconditional`로 직접 해제 실험에서 차감 방식만 바꾼다.

</details>
