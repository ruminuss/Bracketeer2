# 1단계 (Core) 기준표

구조를 바꾸기 전(옛 코드: 손으로 만든 `ProcessingThread`)과 바꾼 뒤(새 코드: 문서별 `Job`)의 동작 테스트·측정·수동 점검 결과를 같은 방법으로 기록해 비교한다. 계획: [plans/2026-12-03-stage1-core.md](plans/2026-12-03-stage1-core.md) Task 2·3·9. 결함 번호(Core-1 …)는 [../REVIEW.md](../REVIEW.md) "BracketeerCore" 절.

## 동작 테스트

- 테스트: `BracketeerCore.tests/src/bracketeer3/core/DocumentProcessingTest.java`(1~8a), `UnmatchedBracketMarkersTest.java`(8b). 진입점 `DocumentProcessingFactory`만 쓰므로 구현이 바뀌어도 테스트는 그대로다.
- 실행: 저장소 루트에서 `mvn -B clean verify -Dstage1.excludedGroups=none` (태그 붙은 테스트까지 모두 실행). 기본 `mvn -B clean verify`는 `@Tag("old-code-fails")`가 붙은 테스트를 건너뛴다.
- 옛 코드 기준: 커밋 32d9c25(진입점 추가) 위의 이 테스트 커밋. 같은 명령으로 4번 실행해 4번 모두 결과가 같았다(흔들림 없음).
- 옛 코드에서 실패한 테스트에는 `@Tag("old-code-fails")`를 붙였다. 결함을 고쳐 통과하게 되면 그 Task에서 태그를 지운다(Task 4: 1, 2, 3, 5, 8a / Task 6: 8b).

| 번호 | 테스트 | 옛 코드 | 새 코드 | 관련 결함 |
| --- | --- | --- | --- | --- |
| 1 | `listenerNotifiedOnUiThread` | 실패 — `notified on ProcessingThread ==> expected: <Thread[#3,main,5,main]> but was: <Thread[#135,ProcessingThread,5,]>` | | Core-1 |
| 2 | `throwingProcessorRunsOnceAndClears` | 실패 — `runs after the edit ==> expected: <1> but was: <8>` (2초 동안 8번 재실행, 처리 예외 로그도 8건) | | Core-3 |
| 3 | `selfCancelingProcessorRunsAtMostTwice` | 실패 — `runs without any edit: 9 ==> expected: <true> but was: <false>` (실행마다 8~9회) | | Core-3 |
| 4 | `editDuringProcessingRerunsOnce` | 통과 | | (세대 번호) |
| 5 | `disposeDuringProcessingIsQuiet` | 실패 — `notifications after dispose ==> expected: <0> but was: <1>`, `position categories ==> expected: <1> but was: <2>`, `position updaters ==> expected: <1> but was: <2>` | | Core-2, Core-5 |
| 6 | `pairsFollowEditsBetweenRuns` | 통과 | | (체감 동일성) |
| 7 | `noEmptyStateDuringUnrelatedEdits` | 통과 | | (체감 동일성) |
| 8a | `openDisposeFiftyTimesDoesNotLeak` | 실패 — `position categories ==> expected: <1> but was: <2>`, `position updaters ==> expected: <1> but was: <51>` | | Core-5 |
| 8b | `markerCountEqualsUnmatchedAfterFiftyUpdates` | 실패 — `expected: <1> but was: <50>` | | Core-9 |
| 8b | `disposeRemovesAnnotations` | 실패 — `after dispose ==> expected: <0> but was: <1>` | | Core-9 |

참고:

- 2, 5의 "ERROR"는 `ErrorLogGuard`가 센 이 번들(`bracketeer3.core`)의 WARNING·ERROR 로그 수다. `Activator.log(Throwable)`이 예외를 WARNING으로 남기기 때문에 둘 다 센다.
- 4: 가짜 처리기는 진입할 때 문서 글자를 복사해 그것을 분석한다(실제 처리기가 시작 시점의 AST를 쓰는 것과 같음). 그래서 편집에 추월당한 첫 실행은 낡은 짝 (0,2)를 만든다. 옛 코드는 취소된 실행 뒤 리스너에 알리지 않고 다시 실행해 정리하므로 통과한다.
- 8a: 옛 코드는 카테고리 이름이 고정(`bracketeer3.position`)이라 카테고리는 1개만 늘지만, 위치 보정기는 열 때마다 하나씩 늘어난다.
- 8b: `BracketsHighlighter.addPaintableObjectsSingles`의 마커·주석 부분을 동작 변화 없이 `UnmatchedBracketAnnotations`로 옮겨 테스트한다.

## 측정

## 수동 점검
