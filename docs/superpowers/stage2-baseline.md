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
| 전체 처리 (`full`, 괄호 + AST 방문) | 22 / 23 / 22 → 22 | 6 / 4 / 6 → 6 (0017ef0) — 통과 | ≤ 기준 × 1.1 |
| 괄호만 (`brackets`) | 12 / 10 / 10 → 10 | 1 / 1 / 1 → 1 (0017ef0) — 통과 | ≤ 기준 × 1.1 |

참고:

- 값이 작아(수십 ms) 흔들림이 있어 측정 횟수를 10회에서 30회로 늘렸다. 관문을 비교할 때는 같은 방법으로 3번 재어 중간값을 쓴다.
- 실제 Eclipse의 `Big.java` T1→T2 평균 ≤ 168ms 관문은 수동 측정으로 따로 확인한다(1단계 [stage1-baseline.md](stage1-baseline.md) 방식).

## 실제 Eclipse 측정 (2026-12-07)

- 환경: 테스트용 Eclipse(`E:\opt\eclipse-bracketeer-test\eclipse`), 새 작업 공간 `E:\tmp\ws-stage2`, 새 코드 빌드(`1.0.0.202612040927`, 커밋 0017ef0), eclipse.ini `-Dbracketeer3.timing=E:\tmp\timing-stage2.csv`.
- 파일: 1단계와 같은 `Big.java`(9,502줄). 한 글자씩 입력 + 연속 입력 한 번.
- 정리: `pwsh -File tools/stage1/Summarize-Timing.ps1 -Csv E:\tmp\timing-stage2.csv`. 이번에 `RunN`·`RunMedian_ms`·`RunMean_ms` 열(처리 한 번의 T1→T2)을 추가했다.

| 항목 | 2단계 | 1단계 새 코드 | 관문 |
| --- | --- | --- | --- |
| T1→T2 (처리 한 번) | 평균 41.3ms, 중앙값 35ms (75회) | — | 평균 ≤ 168ms — 통과 |
| 단일 입력 지연 T0→T3 | 중앙값 422.5ms, p95 553.8ms (51개) | 중앙값 420 / 443ms | (참고) 같은 수준 |
| 반영 U | 중앙값 7.3ms, p95 13.8ms | p95 4.8ms | (참고) |
| 연속 입력 중 처리 횟수 | 1 (6.6초, 46타) | 1 | (참고) 같음 |

참고:

- 연속 입력 끝의 지연은 `noT3`(반영 기록 없음)였다. (정정) 처음에는 "바뀐 게 없어 다시 그리지 않은 것"으로 적었으나, 실제로는 결과가 UI 스레드를 기다리는 동안 다음 입력이 와서 버려진 것이다. 원인은 아래 "그리기 지연"의 느린 `paintControl`이다. 관문 항목은 아니다.
- 지연 422ms 중 250ms는 입력이 멈추기를 기다리는 지연이고, 처리 자체는 약 40ms다.

## 수동 점검 (2026-12-07)

| # | 항목 | 결과 |
| --- | --- | --- |
| 1 | `for` 본문에 `int x = ;`를 치는 동안 `for` 힌트 유지 (JDT-2) | 정상 |
| 2 | 텍스트 블록 안 `(`에 짝 없는 괄호 표시 없음 (JDT-3) | 정상 |
| 3 | `return switch (x) { … };`의 닫는 `}`에 switch 힌트 (JDT-5) | 정상 |
| 4 | record·enum의 닫는 `}`에 type 힌트 (JDT-7) | 정상 |
| 5 | 1단계 항목(깜박임, 처리 중 닫기, Clone 편집기) | 동작 정상. 체감: 괄호 강조·힌트가 다시 뜨기까지와 편집기를 처음 열 때 "좀 느리다" → 원인을 찾아 고침(아래 "그리기 지연") |
| 6 | Error Log에 `bracketeer3.jdt` 경고·오류 없음 | 정상 (다른 플러그인 항목만 있음) |
| 7 | `java.lang.String`(클래스 파일 편집기)에 괄호·힌트, 멈춤 없음 | 정상 |
| 8 | 큰 JDK 클래스(`ConcurrentHashMap`) 열기, 멈춤 없음 | 정상 |
| 9 | 소스 없는 클래스(`lib/nosrc.jar`) 열기, 오류 없음 | 정상 |

## 그리기 지연 (2026-12-07, 2단계 뒤 후속)

수동 점검 5의 "느리다"를 [speed-review.md](speed-review.md)(분석)에 따라 쟀다. 측정용으로 `-Dbracketeer3.timing`일 때 P(`paintControl` 한 번의 시간)와 H(하이라이터 연결)를 기록하고, `Summarize-Timing.ps1`에 그리기·UI 대기(T3−T2)·열기 표를 더했다. 입력 대기 250ms는 바꾸지 않았다.

- 원인: `paintControl`이 그릴 때마다 문서 전체 힌트(수천 개)의 위치와 글자 폭을 계산했다. `Big.java`에서 한 번 그리기 중앙값 806ms(최대 1.4초), 측정 83초 중 49초가 그리기였다. 글자를 칠 때마다 그리므로 UI 스레드가 막혀 결과 반영이 밀렸다. UI Responsiveness Monitoring(80ms)은 그리기 이벤트를 잡지 못해 스택에 거의 나오지 않았다.
- 수정: 다시 그릴 영역(줄 단위)에 괄호가 있는 힌트만 계산한다(괄호 쌍·짝 없는 괄호는 이미 그렇게 걸렀다). 데이터는 지금처럼 문서 전체를 유지하므로 스크롤하면 바로 그려진다. 테스트 `ApplyPerformanceTest.paintOfLargeDocumentIsFast`: 옛 코드 중앙값 681ms(실패) → 2ms.

| 항목 (실제 Eclipse, `Big.java` 한 글자씩) | 고치기 전 | 고친 뒤 |
| --- | --- | --- |
| 한 번 그리기 중앙값 | 806ms | 4.3ms (p95 11.5ms) |
| UI 대기 T3−T2 중앙값 | 585ms | 10ms |
| 입력 → 반영 T0→T3 중앙값 | 911ms | 330ms (p95 521ms) |
| 다음 입력에 밀려 버려진 결과 | 38번 중 28번 | 28번 중 2번 |

- 330ms 중 250ms는 입력 대기, 처리 약 35ms, UI 대기 약 10ms다.
- 처음 열 때: Bracketeer 처리는 H 뒤 0.13초에 끝나지만 글자는 약 2초, 강조는 약 4.3초 뒤에 보인다. 그 사이 UI 스레드 멈춤 스택은 Eclipse 자신의 코드다. Bracketeer가 줄일 부분은 아니다.
- 표의 `Vis_ms`(반영 뒤 첫 그리기까지)는 반영 결과가 같아 다시 그리지 않으면 다음 입력의 그리기까지 재므로 부풀려진다. 판단에 쓰지 않는다.
- CSV: 고치기 전 `E:\tmp\timing-perf-before.csv`, 고친 뒤 `E:\tmp\timing-perf.csv`.
