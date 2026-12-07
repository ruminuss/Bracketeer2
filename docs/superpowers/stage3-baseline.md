# 3단계 (CDT) 기준표

처리기를 바꾸기 전(옛 코드)과 바꾼 뒤(새 코드)의 처리 시간을 같은 방법으로 재어 비교한다. 계획: [plans/2026-12-07-stage3-cdt.md](plans/2026-12-07-stage3-cdt.md) Task 1. 결함 번호(CDT-1 …)는 [../REVIEW.md](../REVIEW.md) "BracketeerCDT" 절.

## 측정 방법

- 테스트: `BracketeerCDT.tests/src/bracketeer3/cdt/CdtProcessingBenchmarkTest.java`. `LargeCppSource.generate(500)`(함수 500개, 약 9,500줄)로 문서와 AST(`GPPLanguage`)를 한 번 만들고, AST는 매번 새로 파싱하지 않고 같은 것을 공급한다. 그래서 잰 시간은 처리기 자신의 일(괄호 스캔 + 방문)이다. 워밍업 3회 뒤 30회 `process` 시간(ms)의 중앙값을 `BENCHMARK` 줄로 출력한다. `full`은 AST 포함, `brackets`는 AST 공급자가 null을 주므로 괄호만 처리한다.
- 명령: 저장소 루트에서 `mvn -B clean verify -Dstage1.excludedGroups=none`을 3번 실행하고, 매번 `BracketeerCDT.tests/target/surefire-reports/`의 `BENCHMARK` 줄을 읽었다.
- 기계: Windows 11 개발 PC, Java 21, Eclipse 2026-09(Tycho 5.0.4, UI 하네스).
- 옛 코드: 이 Task 직후의 처리기. 처리 동작은 바꾸지 않고 AST 공급 이음매(`AstSupplier`)만 넣었다(글자마다 `CPairMatcher.match`, 생성 시 구한 `ICElement`로 직접 파싱하는 방식은 그대로).

## 처리 시간 (ms, 30회 중앙값)

| 항목 | 옛 코드 (1회 / 2회 / 3회 → 중간값) | 새 코드 | 관문 |
| --- | --- | --- | --- |
| 전체 처리 (`full`, 괄호 + AST 방문) | 59 / 41 / 44 → 44 | (3단계 끝에 기록) | ≤ 기준 × 1.1 |
| 괄호만 (`brackets`) | 37 / 32 / 30 → 32 | (3단계 끝에 기록) | ≤ 기준 × 1.1 |

참고:

- 첫 회(59)는 빌드 직후 첫 실행이라 높게 나왔다. 관문을 비교할 때는 같은 방법으로 3번 재어 중간값을 쓴다.
- 테스트의 단언은 회귀 감지용으로 둘 다 10,000ms 미만만 확인한다.
