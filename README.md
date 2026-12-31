# DB Lock Lab

## 프로젝트 목표

동시성 제어 학습 프로젝트입니다. 수강 신청 시스템을 예로 들어 강좌 정원 초과와 학생별 학점 한도 초과를 방지하는 여러 방법을 비교하고, 각 방법이 어떤 조건에서 유효한지 실험으로 검증합니다.

## 수행 방법

Codex의 [`wild-learning` 스킬](learning/setup.md)을 활용해 AI와 함께 실험을 설계했습니다. 이때 사용한 학습 원칙을 다른 주제에도 적용할 수 있도록 [Learning Scaffold](https://github.com/alstj2384/learning-scaffold)로 정리했습니다.

1. **구현** — AI는 실험 환경과 요청 순서를 제어하는 테스트를 준비합니다. 학습자는 로컬에서 서버와 MySQL을 띄우고 Spring Data JPA로 핵심 로직을 직접 구현합니다.
2. **예측** — 실행 전에 각 요청이 어디서 기다릴지, 누가 신청에 성공할지, 최종 잔여석과 신청 명단이 어떻게 될지 예상합니다.
3. **검증** — SQL 로그와 MySQL에서 직접 조회한 데이터를 예상과 대조합니다. 차이가 생기면 원인을 확인할 다음 실험을 정합니다.

## 실험 및 구현 이력

| 단계 | 학습 주제 | 핵심 질문 | 구현 이력 |
| --- | --- | --- | --- |
| 00 | [JPA 변경 감지](learning/00.md) | 강좌를 다시 저장하지 않아도 잔여석 변경이 DB에 반영되는 이유는 무엇일까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/8d7f7fc9dd23b780a872b6ed76f20b0d3ba8d464) |
| 01 | [트랜잭션의 원자성](learning/01.md) | `flush()`로 UPDATE가 실행돼도 롤백하면 왜 잔여석이 그대로일까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/829bed458d538c3d156cdecf13ea9ffd8d63a692) |
| 02 | [갱신 손실과 정원 검증](learning/02.md) | 잔여석이 0인데도 마지막 한 자리에 두 명이 등록될 수 있는 이유는 무엇일까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/66f46ef63052402920234804e7cf4ee642e14ada) |
| 03 | [비관적 락의 대기와 해제](learning/03.md) | 먼저 잠근 요청의 커밋과 롤백에 따라 대기하던 요청이 읽는 값은 어떻게 달라질까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/6a36d118e6848f3d3498991ea239411217aec042) |
| 04 | [행 잠금의 대상과 시점](learning/04.md) | 잔여석을 조회할 때 잠그는 것과 UPDATE 시점에 잠그는 것은 어떤 차이가 있을까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/737ce865817c726830d336b4f6025824cc215259) |
| 05 | [정원과 학점 한도의 보호 대상](learning/05.md) | 강좌별 정원을 지켜도 한 학생의 총학점이 한도를 넘을 수 있는 이유는 무엇일까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/fbe89b44fa9aa641f92d1145c3695ec367aa623c) |
| 06 | [교착 상태와 잠금 순서](learning/06.md) | 단순 대기가 언제 순환 대기로 바뀌고, 잠금 순서를 통일하면 왜 해결될까? | [순환 대기](https://github.com/alstj2384/db-lock-lab/commit/fba4043d0f4d5d5ecbebe0d54204e870807501a7) → [순서 통일](https://github.com/alstj2384/db-lock-lab/commit/30e84817718517810138ce8048e1120dd4227fae) |
| 07 | [낙관적 락의 충돌 감지](learning/07.md) | Hibernate는 `@Version`과 UPDATE 결과로 동시 변경을 어떻게 감지할까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/e00279d0daac98eff3a9962c44dd91e7eedfbac3) |
| 08 | [재시도 조건과 한도](learning/08.md) | 버전 충돌과 정원 마감을 어떻게 구분하고, 언제 재시도를 멈춰야 할까? | [초안](https://github.com/alstj2384/db-lock-lab/commit/f14cb53a5cb7e38f6bb8960d1dd0e59d9125d1ec) → [수정본](https://github.com/alstj2384/db-lock-lab/commit/6bdf69099247d767c85eeeb6f98dda8ea5f3a3f0) |
| 09 | [경쟁이 잦을 때의 제어 방식 선택](learning/09.md) | 비관적 락, 낙관적 락, 조건부 UPDATE는 대기와 재시도 비용이 어떻게 다를까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/5b421a1b03295c204681cf75fc4c54c0cad39241) |
| 10 | [JVM 잠금과 DB 잠금의 범위](learning/10.md) | 서버가 두 대일 때 `synchronized`와 DB 잠금이 각각 보호하는 범위는 어디까지일까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/90942ca9e0c18c8150f41a090fe1ef4fb9c3f22b) |
| 11 | [Redis 분산 락과 키 설계](learning/11.md) | 어떤 요청끼리 같은 키를 써야 하며, 잠금을 기다리는 동안 DB 연결을 점유할까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/e0e13d1db570f12e9e6b95aca7a6420699337efa) |
| 12 | [분산 락의 유효 기간과 DB 정합성](learning/12.md) | 커밋 전에 Redis 잠금이 풀려도 조건부 UPDATE로 정원 초과를 막을 수 있을까? | [코드](https://github.com/alstj2384/db-lock-lab/commit/aa18216c12d7b463b6351b8414e35f7fb85beca0) |

[09 추가 실험 · 동시성 제어 방식별 응답 시간과 재시도 횟수](learning/benchmarks/09-5000/README.md)에서 5,000명이 10석에 신청하는 조건으로 AI가 측정한 결과를 확인할 수 있습니다.

00~12단계의 커밋은 실습 후 재구성했습니다. 작성 시각과 커밋 시각은 당시 테스트 결과, Gradle 실행 로그, 소스 파일의 수정 시각을 기준으로 정했습니다(한국 시간). 각 커밋 본문에 근거를 남겼습니다. 06의 교착 상태는 실험 기록에서 복원했고, 10~12는 최종 코드를 실험별로 나눴습니다.
