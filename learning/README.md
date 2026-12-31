# 수강 신청 실습 기록

[커리큘럼](../CURRICULUM.md) · [학습 방식 합의](setup.md) · [실습 점검표](checks.md)

[다른 주제에서도 쓸 실습 진행안](practice-guide.md)

## 단계별 기록

- [00 · 학생 한 명이 수강 신청한다](00.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/8d7f7fc9dd23b780a872b6ed76f20b0d3ba8d464)
- [01 · 자리 차감 직후 예외가 발생한다](01.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/829bed458d538c3d156cdecf13ea9ffd8d63a692)
- [02 · 두 학생이 마지막 자리에 동시에 신청한다](02.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/66f46ef63052402920234804e7cf4ee642e14ada)
- [03 · 한 강좌의 마지막 자리를 보호한다](03.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/6a36d118e6848f3d3498991ea239411217aec042)
- [04 · 다른 강좌를 신청해도 기다릴까?](04.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/737ce865817c726830d336b4f6025824cc215259)
- [05 · 한 학생이 두 강좌에 신청한다](05.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/fbe89b44fa9aa641f92d1145c3695ec367aa623c)
- [06 · 두 요청이 서로를 기다린다](06.md) · [초안](https://github.com/alstj2384/db-lock-lab/commit/fba4043d0f4d5d5ecbebe0d54204e870807501a7) → [코드](https://github.com/alstj2384/db-lock-lab/commit/30e84817718517810138ce8048e1120dd4227fae)
- [07 · 같은 자리를 버전으로 보호해 본다](07.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/e00279d0daac98eff3a9962c44dd91e7eedfbac3)
- [08 · 충돌한 신청을 다시 시도할까?](08.md) · [초안](https://github.com/alstj2384/db-lock-lab/commit/f14cb53a5cb7e38f6bb8960d1dd0e59d9125d1ec) → [코드](https://github.com/alstj2384/db-lock-lab/commit/6bdf69099247d767c85eeeb6f98dda8ea5f3a3f0)
- [09 · 인기 강좌에 신청이 몰린다](09.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/5b421a1b03295c204681cf75fc4c54c0cad39241)
- [10 · 서버 두 대가 한 DB를 사용한다](10.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/90942ca9e0c18c8150f41a090fe1ef4fb9c3f22b)
- [11 · 두 서버에서 Redis로 신청을 조율한다](11.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/e0e13d1db570f12e9e6b95aca7a6420699337efa)
- [12 · 작업이 끝나기 전에 락이 사라진다](12.md) · [코드](https://github.com/alstj2384/db-lock-lab/commit/aa18216c12d7b463b6351b8414e35f7fb85beca0)

13단계는 계획에만 있다. 10단계에서 보류한 관찰은 [해당 실험](10.md#e03--서로-다른-서버에서-같은-강좌에-비관적-락-적용)에 구분해 두었다.

## 기록 방법

AI가 대화 중에 작성한다. 각 단계의 진행 상태는 시작 전, 진행 중, 보류, 마침 중 현재 상태로 갱신한다. 일정을 세운 것만으로는 시작하거나 마친 것으로 표시하지 않는다.

1. 사용자의 질문이나 막힌 지점마다 문답 한 건을 남긴다. 한 메시지에 별개 질문이 여럿이면 나눈다. 같은 질문이 다시 나오면 앞선 문답을 연결하고 무엇이 달라졌는지 남긴다. 사용자 가설과 AI 설명은 분리한다.
2. 그 답을 써 본 결과가 다음에 나오면 같은 건에 날짜와 함께 이어 쓴다. AI의 답이 틀린 경우 처음 설명, 반례, 정정을 보존한다. 답을 받았다는 사실만으로 해결됐다고 쓰지 않는다.
3. 아래 형식에서 실제로 해당하는 줄만 쓴다. 긴 로그 대신 재현 가능한 테스트 이름, 조건과 결정적인 값 한두 개를 남긴다. 누가 실행했는지 밝힌다. 단순 질문에는 질문과 답변 두 줄이면 충분하다.
4. 질문이 없는 실험은 E01처럼 별도로 기록한다. 단계 전환 시 다음 행동과 두 관점의 회고를 갱신한다. 학습 방법 자체에 관한 전반적인 합의는 [설계 기록](setup.md)에 둔다.

```md
### Q01

- 날짜 · 상황 — 어느 요청의 어느 지점에서 멈췄는가?
- 사용자 질문 — 어떤 점을 물었는가? 먼저 밝힌 예상과 이유가 있었는가?
- AI 답변 — 어떤 설명, 힌트, 확인 방법 또는 코드를 제공했는가? 어디까지 답했는가?
- 확인 — 누가 어떤 조건을 바꿨고, SQL이나 DB에서 무엇을 보았는가?
- 이후 — 관찰을 바탕으로 어떤 질문이나 다음 시도가 나왔는가? 누가 먼저 제안했고, 사용자는 무엇을 선택하고 실제로 해 봤는가?
- 미해결 · 정정 — 아직 가르지 못한 해석, 반례나 정정은 무엇인가?
```

같은 파일에서는 `[Q01](#q01)`, 다른 단계에서는 `[04 Q01](04.md#q01)`처럼 연결한다. 실제 기록이 생긴 뒤에만 링크한다.

## 다시 볼 질문

보류한 문답이 생기면 원래 문답 링크, 다시 볼 조건, 돌아갈 실습 위치를 한 줄로 남긴다. 재개한 뒤에는 답을 확인한 문답을 연결한다. 아직 돌아오지 않은 질문은 최종 회고에서 확인한다.

- [09 Q08](09.md#q08) · 5,000명 실험 해석은 사용자가 별도 주제로 다시 꺼낼 때 재개한다. [측정 자료](benchmarks/09-5000/README.md)를 보관하고 [10단계](10.md)로 이동했다.
