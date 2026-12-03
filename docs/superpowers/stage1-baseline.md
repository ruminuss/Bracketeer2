# 1단계 (Core) 기준표

구조를 바꾸기 전(옛 코드: 손으로 만든 `ProcessingThread`)과 바꾼 뒤(새 코드: 문서별 `Job`)의 동작 테스트·측정·수동 점검 결과를 같은 방법으로 기록해 비교한다. 계획: [plans/2026-12-03-stage1-core.md](plans/2026-12-03-stage1-core.md) Task 2·3·9. 결함 번호(Core-1 …)는 [../REVIEW.md](../REVIEW.md) "BracketeerCore" 절.

## 동작 테스트

- 테스트: `BracketeerCore.tests/src/bracketeer3/core/DocumentProcessingTest.java`(1~8a), `UnmatchedBracketMarkersTest.java`(8b). 진입점 `DocumentProcessingFactory`만 쓰므로 구현이 바뀌어도 테스트는 그대로다.
- 실행: 저장소 루트에서 `mvn -B clean verify -Dstage1.excludedGroups=none` (태그 붙은 테스트까지 모두 실행). 기본 `mvn -B clean verify`는 `@Tag("old-code-fails")`가 붙은 테스트를 건너뛴다.
- 옛 코드 기준: 커밋 32d9c25(진입점 추가) 위의 이 테스트 커밋. 같은 명령으로 4번 실행해 4번 모두 결과가 같았다(흔들림 없음).
- 옛 코드에서 실패한 테스트에는 `@Tag("old-code-fails")`를 붙였다. 결함을 고쳐 통과하게 되면 그 Task에서 태그를 지운다(Task 4: 1, 2, 3, 5, 8a / Task 6: 8b).

| 번호 | 테스트 | 옛 코드 | 새 코드 | 관련 결함 |
| --- | --- | --- | --- | --- |
| 1 | `listenerNotifiedOnUiThread` | 실패 — `notified on ProcessingThread ==> expected: <Thread[#3,main,5,main]> but was: <Thread[#135,ProcessingThread,5,]>` | 통과 | Core-1 |
| 2 | `throwingProcessorRunsOnceAndClears` | 실패 — `runs after the edit ==> expected: <1> but was: <8>` (2초 동안 8번 재실행, 처리 예외 로그도 8건) | 통과 | Core-3 |
| 3 | `selfCancelingProcessorRunsAtMostTwice` | 실패 — `runs without any edit: 9 ==> expected: <true> but was: <false>` (실행마다 8~9회) | 통과 (두 번째 취소는 실패로 처리해 로그 1건을 기대하도록 테스트를 맞춤) | Core-3 |
| 4 | `editDuringProcessingRerunsOnce` | 통과 | 통과 | (세대 번호) |
| 5 | `disposeDuringProcessingIsQuiet` | 실패 — `notifications after dispose ==> expected: <0> but was: <1>`, `position categories ==> expected: <1> but was: <2>`, `position updaters ==> expected: <1> but was: <2>` | 통과 | Core-2, Core-5 |
| 6 | `pairsFollowEditsBetweenRuns` | 통과 | 통과 | (체감 동일성) |
| 7 | `noEmptyStateDuringUnrelatedEdits` | 통과 | 통과 | (체감 동일성) |
| 8a | `openDisposeFiftyTimesDoesNotLeak` | 실패 — `position categories ==> expected: <1> but was: <2>`, `position updaters ==> expected: <1> but was: <51>` | 통과 | Core-5 |
| 8b | `markerCountEqualsUnmatchedAfterFiftyUpdates` | 실패 — `expected: <1> but was: <50>` | | Core-9 |
| 8b | `disposeRemovesAnnotations` | 실패 — `after dispose ==> expected: <0> but was: <1>` | | Core-9 |

참고:

- 2, 5의 "ERROR"는 `ErrorLogGuard`가 센 이 번들(`bracketeer3.core`)의 WARNING·ERROR 로그 수다. `Activator.log(Throwable)`이 예외를 WARNING으로 남기기 때문에 둘 다 센다.
- 4: 가짜 처리기는 진입할 때 문서 글자를 복사해 그것을 분석한다(실제 처리기가 시작 시점의 AST를 쓰는 것과 같음). 그래서 편집에 추월당한 첫 실행은 낡은 짝 (0,2)를 만든다. 옛 코드는 취소된 실행 뒤 리스너에 알리지 않고 다시 실행해 정리하므로 통과한다.
- 8a: 옛 코드는 카테고리 이름이 고정(`bracketeer3.position`)이라 카테고리는 1개만 늘지만, 위치 보정기는 열 때마다 하나씩 늘어난다.
- 8b: `BracketsHighlighter.addPaintableObjectsSingles`의 마커·주석 부분을 동작 변화 없이 `UnmatchedBracketAnnotations`로 옮겨 테스트한다.

## 측정

- 환경: 테스트용 Eclipse(`E:\opt\eclipse-bracketeer-test\eclipse`), 새 작업 공간 `E:\tmp\ws-stage1-old`, 옛 코드 빌드(코어 `1.0.0.202612030644`, 커밋 4c731f9), eclipse.ini `-Dbracketeer3.timing=E:\tmp\timing-old.csv`.
- 파일: `tools/stage1/New-LargeSources.ps1`로 만든 `Big.java`, `big.cpp`(각 9,502줄). 파일마다 (a) 한 글자씩 30번 입력(실제 간격 약 0.5~0.7초), (b) 3~6초 연속 입력.
- 정리: `pwsh -File tools/stage1/Summarize-Timing.ps1 -Csv E:\tmp\timing-old.csv` (처음 5개 버림, 500ms 넘는 간격으로 입력 묶음을 나눔, 20타 이상 묶음 = 연속 입력).

| 항목 | 옛 코드 (먼저 연 파일 / 나중 파일) | 새 코드 | 관문 |
| --- | --- | --- | --- |
| 한 글자 입력 → 화면 반영(T0→T3) 중앙값 | 957ms (5개) / 1026ms (4개) | | ≤ 기준 + 50ms |
| 같은 항목 p95 | 1360ms / 1047ms | | 참고 |
| 반영 없이 다음 입력이 온 묶음(NoT3) | 54/64 / 47/56 | | 참고 |
| 연속 입력 끝 → 화면 반영 | 1309ms (54타, 3.1초) / 1136ms (91타, 6.4초) | | ≤ 기준 + 50ms |
| 연속 입력 중 처리 횟수(T1Run) | 1 / 1 | | ≤ 1 |
| UI 스레드 반영 시간 U p95 | 표본 없음(옛 코드는 반영을 처리 스레드에서 하고, UI 스레드는 다시 그리기 요청만 함) | | ≤ 10ms |
| 처리 1회 시간(T1→T2) | 평균 약 430ms, 끝까지 간 처리는 약 600~800ms, 최대 약 2초 | | 참고 |

관찰:

- 처리 한 번(약 0.6~0.8초)보다 빨리 입력하면 진행 중이던 처리가 문서 변경으로 곧바로(약 15ms 안에) 취소되고 250ms 뒤 다시 시작된다. 그래서 입력하는 동안에는 화면 반영이 없고, 손을 멈춘 뒤에야 반영된다. NoT3 비율이 높은 이유다. 이것이 옛 코드의 실제 동작이다.
- 한 글자 측정 표본이 4~5개로 적다. 새 코드는 같은 사람이 같은 방식으로 다시 측정해 비교한다.
- 첫 측정(`E:\tmp\timing-old-1.csv`)은 T3가 다시 그릴 때만 기록되는 장치 결함으로 지연 값을 못 냈다(4c731f9에서 수정). 그 측정에서도 연속 입력 중 처리 횟수는 1이었다.

## 수동 점검

옛 코드, 같은 Eclipse·작업 공간에서 사용자가 확인.

| 항목 | 옛 코드 | 새 코드 |
| --- | --- | --- |
| 1만 줄 파일에서 타이핑하며 깜박임·지연 | 정상(깜박임 없음) | |
| 처리 중 에디터 닫고 Error Log | Bracketeer3 Core 오류 없음 | |
| 같은 파일을 에디터 두 개로(Window → Editor → Clone) 열어 편집 | 정상(강조 어긋남 안 보임) | |
| 영역 접고 `}`에 마우스 | 오류 없음 | |
| 늘 실패하는 파일을 연 채 1분, CPU | 거의 0. `fail.cpp`(`switch (int k = next())`)는 `bracketeer3.cdt` 경고(CDT-6, `getControllerExpression()` null)를 열 때 한 번 남기고 반복하지 않음 → 무한 재실행은 재현 안 됨 | |

참고: 같은 파일 두 에디터(Core-5)는 눈으로는 어긋남이 보이지 않았지만, 동작 테스트 8a는 보정기가 열 때마다 늘어나는 것을 확인한다. 접힌 줄 팝업(Core-8)도 이번 수동 점검에서는 재현되지 않았다 — Task 7의 테스트가 확인한다.
