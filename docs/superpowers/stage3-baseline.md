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
| 전체 처리 (`full`, 괄호 + AST 방문) | 59 / 41 / 44 → 44 | 16 / 10 / 11 → 11 | ≤ 48.4 — 통과 |
| 괄호만 (`brackets`) | 37 / 32 / 30 → 32 | 3 / 2 / 2 → 2 | ≤ 35.2 — 통과 |

참고:

- 새 코드는 2026-12-08에 3단계 끝 코드(5559d85 + 설명 주석 복원)로 쟀다. 3번 중 한 번은 PC 메모리 부족으로 Maven이 시작하지 못해(테스트 코드와 무관) 한 번 더 돌린 값을 썼다.
- 첫 회(59)는 빌드 직후 첫 실행이라 높게 나왔다. 관문을 비교할 때는 같은 방법으로 3번 재어 중간값을 쓴다.
- 테스트의 단언은 회귀 감지용으로 둘 다 10,000ms 미만만 확인한다.
- 벤치마크는 미리 파싱한 AST를 쓰므로 파싱 시간이 빠져 있다. 파싱까지 포함한 시간은 아래 실제 Eclipse 측정으로 확인한다.

## 실제 Eclipse 측정 (2026-12-08)

- 환경: 테스트용 Eclipse(`E:\opt\eclipse-bracketeer-test\eclipse`), 새 작업 공간 `E:\tmp\ws-stage3`, 새 코드 빌드(`1.0.0.202612070812`, 커밋 5559d85와 같은 코드), eclipse.ini `-Dbracketeer3.timing=E:\tmp\timing-stage3.csv`.
- 파일: `New-LargeSources.ps1`로 만든 `big.cpp`(9,502줄)를 Core Makefile 프로젝트에 넣고, 색인기를 켜 색인이 끝난 뒤 한 글자씩 입력 + 연속 입력 한 번.
- 정리: `pwsh -File tools/stage1/Summarize-Timing.ps1 -Csv E:\tmp\timing-stage3.csv`.

| 항목 | 3단계 (`big.cpp`) | 2단계 (`Big.java`, 참고) | 관문 |
| --- | --- | --- | --- |
| T1→T2 (처리 한 번, 파싱 포함) | 평균 33.7ms, 중앙값 28.8ms (35회) | 평균 41.3ms | 평균 ≤ 168ms — 통과 |
| 단일 입력 지연 T0→T3 | 중앙값 284.9ms, p95 349.1ms (33개) | 중앙값 422.5ms | (참고) |
| 반영 U | 중앙값 3.4ms, p95 7.6ms | 중앙값 7.3ms | (참고) |
| 연속 입력 중 처리 횟수 | 1 (2.6초, 79타) | 1 | (참고) |
| 그리기 P | 중앙값 1.2ms, p95 2.6ms, 최대 4.1ms (145회) | — | (참고) |
| 열기: 첫 반영 / 그 뒤 첫 그리기 | 921ms / 944ms | — | (참고) |

참고:

- 지연 285ms 중 250ms는 입력이 멈추기를 기다리는 지연이다.
- `Vis_ms`(중앙값 1,028ms)는 반영 결과가 같아 다시 그리지 않으면 다음 입력의 그리기까지 재므로 부풀려진다([stage2-baseline.md](stage2-baseline.md) 참고). 판단에 쓰지 않는다.

## 수동 점검 (2026-12-08)

점검 소스: `checks.cpp`, `config.h`(`#define FOO_VERSION 3`), `plain.c`. 힌트 최소 줄 수를 0으로 낮춰 확인했다.

| # | 항목 | 결과 |
| --- | --- | --- |
| 1 | 헤더 매크로 `#if FOO_VERSION >= 3` 영역에 괄호·힌트, CDT 에디터도 회색으로 칠하지 않음. `#if FOO_VERSION < 3` 영역의 `(n;`에 짝 없는 괄호 표시 없음 | 정상 |
| 2 | 범위 기반 for: `break;` 뒤와 닫는 `}` 뒤에 `for( auto& x : v )` 힌트 | 정상 |
| 3 | `switch (int k = next())`: `break;` 뒤 `switch( int k...() ) - default`, `}` 뒤 `switch( int k = next() )` 힌트 | 정상 |
| 4 | `map< int, double >`, `map<int, map<int, int>>`의 `<>`가 실제 글자 위치에서 짝 | 정상 |
| 5 | 편집 중 괄호 강조가 CDT 기본 동작과 겹치거나 깨지지 않음 | 정상 |
| 6 | `plain.c`: for·if 괄호 짝과 힌트, 비교 연산자 `<`·`>`는 짝짓지 않음 | 정상 |
| 추가 | 색인기를 끈 경우: 오류 없이 동작. 헤더 매크로를 몰라 `#if FOO_VERSION >= 3` 영역이 비활성, `< 3` 영역이 활성으로 바뀌고 CDT 에디터도 같게 칠함. 활성이 된 `(n;`은 짝 없는 괄호로 표시 | 예상대로 |
