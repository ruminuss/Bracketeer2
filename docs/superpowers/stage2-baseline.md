# 2단계 (JDT) 기준표

처리기를 바꾸기 전(옛 코드)과 바꾼 뒤(새 코드)의 처리 시간을 같은 방법으로 재어 비교한다. 계획: [plans/2026-12-04-stage2-jdt.md](plans/2026-12-04-stage2-jdt.md) Task 1. 결함 번호(JDT-1 …)는 [../REVIEW.md](../REVIEW.md) "BracketeerJDT" 절.

## 측정 방법

- 테스트: `BracketeerJDT.tests/src/bracketeer3/jdt/JdtProcessingBenchmarkTest.java`. `LargeJavaSource.generate(500)`(메서드 500개, 약 9,500줄)로 문서와 AST(문법 오류 복구 켬)를 한 번 만들고, AST는 매번 새로 파싱하지 않고 같은 것을 공급한다. 그래서 잰 시간은 처리기 자신의 일(괄호 스캔 + 방문)이다. 워밍업 3회 뒤 30회 `process` 시간(ms)의 중앙값을 `BENCHMARK` 줄로 출력한다. `full`은 AST 포함, `brackets`는 AST 공급자가 null이라 괄호만 처리한다.
- 명령: 저장소 루트에서 `mvn -B clean verify -Dstage1.excludedGroups=none`을 3번 실행하고, 매번 `BracketeerJDT.tests/target/surefire-reports/`의 `BENCHMARK` 줄을 읽었다.
- 기계: Windows 11 개발 PC, Java 21, Eclipse 2026-09(Tycho 5.0.4, UI 하네스).
- 옛 코드: 커밋 직전의 처리기(글자마다 `JavaPairMatcher.match`, 시작 시 구한 `ITypeRoot`로 직접 파싱). 이 Task는 처리 동작을 바꾸지 않았다.

## 처리 시간 (ms, 30회 중앙값)

| 항목 | 옛 코드 (1회 / 2회 / 3회 → 중간값) | 새 코드 | 관문 |
| --- | --- | --- | --- |
| 전체 처리 (`full`, 괄호 + AST 방문) | 22 / 23 / 22 → 22 | | ≤ 기준 × 1.1 |
| 괄호만 (`brackets`) | 12 / 10 / 10 → 10 | | ≤ 기준 × 1.1 |

참고:

- 값이 작아(수십 ms) 흔들림이 있어 측정 횟수를 10회에서 30회로 늘렸다. 관문을 비교할 때는 같은 방법으로 3번 재어 중간값을 쓴다.
- 실제 Eclipse의 `Big.java` T1→T2 평균 ≤ 168ms 관문은 수동 측정으로 따로 확인한다(1단계 [stage1-baseline.md](stage1-baseline.md) 방식).
