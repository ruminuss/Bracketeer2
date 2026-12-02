# Bracketeer2 전체 코드 리뷰

- 날짜: 2026-12-02
- 대상: 작업 트리 전체 (BracketeerCore 44파일, BracketeerCDT 10파일, BracketeerJDT 8파일, 약 1만 줄) + 빌드 설정
- 방법: 모듈별 코드 읽기 리뷰. 테스트가 없고 실제 Eclipse에서 실행해 보지 않았으므로 모든 지적은 코드를 읽어 내린 판단이다.
- 신뢰도 표기: **확인** = 코드를 따라가 직접 확인함, **추정** = JDT/CDT/JFace 동작에 기대며 원본으로 재확인하지 않음
- 경로는 각 모듈의 `src/me/glindholm/plugin/bracketeer2/` 아래 기준이다.

## 요약

| 모듈 | 높음 | 중간 | 낮음 |
| --- | --- | --- | --- |
| Core | 4 | 6 | 5 |
| CDT | 3 | 5 | 4 |
| JDT | 2 | 6 | 4 |
| 빌드 | 0 | 0 | 5 |

결론: 세 모듈 모두 수정 필요. 가장 큰 문제는 처리기가 실패할 때 처리 스레드가 250ms마다 끝없이 다시 도는 것(Core-3)이고, CDT·JDT의 여러 버그가 이 상태를 일으킨다.

### 권장 수정 순서

1. 무한 재실행 차단 (Core-3, CDT-4, JDT-1)
2. 화면 갱신을 UI 스레드로 이동, 해제된 위젯 확인, 리스너·플래그 스레드 안전 (Core-1, 2, 4, 6)
3. JDT 문법 오류 복구 켜기 (JDT-2), CDT 범위 기반 for (CDT-1)
4. 마커·위치 보정기 누수 (Core-5, 9), 텍스트 블록 (JDT-3), switch 식 (JDT-5), CDT switch NPE (CDT-6)
5. 나머지

---

## BracketeerCore

### Core-1 [높음, 확인] 화면 갱신(`rebuild`)이 백그라운드 스레드에서 실행됨

- 위치: `core/BracketsHighlighter.java:442-444, 514-537` (호출: `ProcessingThread.java:89` → `BracketeerProcessingContainer.updateComplete()`)
- 내용: `containerUpdated`가 처리 스레드에서 바로 `rebuild()`를 부른다. 이 메서드는 `_surroundingPairsToPaint`, `_singleBracketsToPaint`, `_hoveredPairsToPaint`, `_hintsToPaint` 등을 바꾸는데, UI 스레드의 `paintControl`(380, 394, 402), `mousePointingAt`(628)은 같은 목록을 잠금 없이 읽는다.
  - `synchronized (_hintsToPaint) { _hintsToPaint = ... }`(786)처럼 곧 교체될 객체를 잠그는 블록은 아무것도 보호하지 못한다.
  - `addPaintableObjectsSingles`는 백그라운드 스레드에서 에디터의 `IAnnotationModel`을 바꾸고 `IMarker`를 만든다.
- 증상: 입력 중 `paintControl`에서 `ConcurrentModificationException`, 반쯤 만들어진 힌트 목록이 그려짐.
- 수정: `Init`에서 `Display`를 잡아 두고 `containerUpdated`에서 `display.asyncExec(() -> { if (_textWidget == null || _textWidget.isDisposed()) return; rebuild(...); })`. 그 뒤 그리기 목록은 UI 스레드 전용이 되어 `synchronized`를 없앨 수 있다.

### Core-2 [높음, 확인] 해제된 위젯에 다시 그리기를 예약함

- 위치: `core/BracketsHighlighter.java:531-535`
- 내용: 백그라운드 스레드에서 `_textWidget.getDisplay()`를 부른다. 에디터가 닫힌 뒤라면 `_textWidget`이 null(NPE)이거나 해제됨(`SWTException`). 람다 안은 null만 보고 `isDisposed()`는 보지 않는다.
- 증상: 처리 중에 에디터를 닫거나 Eclipse를 끄면 처리 스레드가 예외로 죽거나 오류 로그가 남는다.
- 수정: `Display` 참조를 따로 보관해 `!display.isDisposed()` 확인 후 `asyncExec`, 람다 안에서 `_textWidget != null && !_textWidget.isDisposed()` 확인. Core-1과 함께 고친다.

### Core-3 [높음, 확인] 처리기가 실패하면 250ms마다 끝없이 다시 실행

- 위치: `core/ProcessingThread.java:71-82`, `extensionpoint/BracketeerProcessor.java:38-48` (`removeDocumentListener`는 46행)
- 내용: `process()`가 예외를 던지면 `reRun`이 초깃값 `true`로 남아 `_documentChanged = true`로 루프를 다시 돈다. `BadLocationException`으로 취소 플래그가 켜져 `false`를 반환해도 같다. `deleteAllMarked()`, `updateComplete()`는 루프가 끝나야 실행된다. 또 `BracketeerProcessor.process`의 `removeDocumentListener`가 `finally`에 없어 예외 시 리스너가 남는다.
- 증상: 항상 같은 이유로 실패하는 파일 하나만 있어도, 에디터를 열어 두는 동안 전체 파싱 + 오류 로그를 250ms마다 반복. 오래된 강조도 지워지지 않는다.
- 수정: "문서가 바뀌어 취소됨"과 "처리 실패"를 구분해 전자만 다시 실행. 예외는 로그 한 번 남기고 끝내거나 재시도 횟수 상한을 둔다. `processDocument`/`postProcess`를 `try/finally { _doc.removeDocumentListener(this); }`로 감싼다.

### Core-4 [높음, 확인] 리스너 목록을 여러 스레드가 함께 쓰고, 등록 전에 스레드가 시작됨

- 위치: `core/BracketeerProcessingContainer.java:78, 118-126, 328-330`, `core/ProcessingThread.java:49`, `core/BracketsHighlighter.java:184-185`
- 내용: `_listeners`가 일반 `LinkedList`인데 UI 스레드가 추가·삭제하고 처리 스레드가 순회한다. 또 `ProcessingThread` 생성자가 `documentChanged(null)`로 스레드를 먼저 시작하고, 하이라이터는 그 뒤에 리스너로 등록된다.
- 증상: 작은 문서는 등록 전에 처리가 끝나 다음 편집 전까지 짝 없는 괄호·힌트가 안 보임. 순회 중 에디터를 닫으면 `ConcurrentModificationException`.
- 수정: `_listeners`(와 `ProcessorConfiguration._listeners`)를 `CopyOnWriteArrayList`로. 스레드는 `addListener` 뒤에 명시적 `start()`로 시작.

### Core-5 [중간, 확인] 위치 카테고리와 위치 보정기를 제거하지 않음

- 위치: `core/ProcessingThread.java:53-56`. `BracketeerProcessingContainer.dispose()`(108)를 부르는 곳이 없다.
- 내용: 컨테이너마다 공유될 수 있는 문서에 `addPositionCategory("bracketeerPosition")`, `addPositionUpdater(...)`를 하고 되돌리지 않는다.
- 증상: 같은 파일을 에디터 두 개로 열면(Window > New Editor) 한 카테고리에 보정기가 두 개라 편집할 때마다 위치가 두 번 밀려 강조가 어긋난다. 다시 열 때마다 보정기가 늘어난다(메모리 누수).
- 수정: `ProcessingThread.dispose()`에서 스레드 종료 후 `_bracketContainer.dispose()` 호출. 카테고리 이름을 컨테이너마다 다르게(`"bracketeerPosition@" + System.identityHashCode(this)`).

### Core-6 [중간, 확인] 처리 스레드 두 개가 겹칠 수 있고, 공유 플래그가 `volatile`이 아님

- 위치: `core/ProcessingThread.java:28-35, 60-90`, `common/MutableBool.java:4`
- 내용: `_thread = null`은 잠금 안(83)에서 하지만 `deleteAllMarked()`, `updateComplete()`는 잠금 밖에서 실행된다. 그 사이 편집이 오면 두 번째 스레드가 시작되어 서로 섞인다. `_documentChanged`, `_docIsChanging`, `_disposing`, `MutableBool._val`(취소 플래그)이 `volatile`이 아니라 다른 스레드에서 바뀐 값을 못 볼 수 있다.
- 수정: 위 필드를 `volatile`(또는 `AtomicBoolean`)로. `_thread = null`은 `updateComplete()` 뒤 잠금 안에서. 더 나아가 손으로 만든 스레드 대신 스케줄링 규칙이 있는 `Job` 하나나 단일 스레드 실행기로 교체.

### Core-7 [중간, 확인] `ProjectionViewer` 등으로의 확인 없는 형변환

- 위치: `core/BracketsHighlighter.java:332, 347, 1234` (그리고 140, 163, 188)
- 증상: 뷰어가 `ProjectionViewer`가 아닌 에디터에 처리기가 붙으면 캐럿 이동마다 `ClassCastException`(캐럿 리스너에서 잡지 않음).
- 수정: `TextUtils`처럼 `if (_sourceViewer instanceof ITextViewerExtension5 ext) ...` 사용, `Init`에서 형 확인.

### Core-8 [중간, 확인(시나리오는 추정)] 팝업에서 NPE와 Shell 누수

- 위치: `core/Popup.java:118-120`, 생성자 45-74
- 내용: 줄이 접혀 있으면 `TextUtils.getWidgetRange`가 null을 반환해 `region.getOffset()`에서 NPE. `BadLocationException`만 잡으므로 45행에서 만든 `Shell`이 해제되지 않는다.
- 증상: 메서드 Javadoc을 접어 두고 `{`가 화면 밖인 상태에서 `}`에 마우스를 올리면 매번 NPE + 보이지 않는 Shell 하나 누수.
- 수정: 위젯 범위가 null인 줄은 건너뛰고, 생성자 본문을 `try { ... } catch (RuntimeException | BadLocationException e) { _shell.dispose(); throw e; }`로.

### Core-9 [중간, 확인] 짝 없는 괄호 마커가 계속 쌓이고, 해제 시 주석이 남음

- 위치: `core/BracketsHighlighter.java:1012-1044`, `dispose()` 129-151
- 내용: 짝 없는 괄호 집합이 바뀔 때마다 `_resource.createMarker(...)`. 예전 주석은 교체되지만 예전 `IMarker`는 삭제되지 않는다. `dispose()`는 `_annotationMap`의 주석을 주석 모델에서 빼지 않는다. `_annotationModel`이 null이면(176-182) 1029에서 NPE.
- 증상: 입력하는 동안 리소스의 마커 수가 끝없이 늘고, 생성마다 리소스 변경 이벤트 발생. 입력 대상이 바뀐 뒤에도 예전 표시가 눈금자에 남는다.
- 수정: 주석 교체 시 `marker.delete()`, 또는 `IMarker` 없이 일반 `Annotation` 사용. `dispose()`에서 주석 제거. `_annotationModel` null 확인.

### Core-10 [중간, 확인] 힌트 최대 길이를 3 미만으로 하면 화면 갱신이 멈춤

- 위치: `core/ProcessorConfiguration.java:281-298`, 스피너 `preferences/HintsPrefPage.java:319`
- 내용: 스피너 최솟값이 SWT 기본 0. 0~2로 두면 `substring(0, maxLen - 3)` 등에서 `StringIndexOutOfBoundsException`이 `rebuild` 안에서 발생.
- 증상: 그 언어의 모든 에디터에서 강조가 더 이상 갱신되지 않음.
- 수정: `performEllipsis`에서 `maxLen = Math.max(maxLen, 4)`, 스피너 `setMinimum(4)`. 설정이 없는 힌트 종류의 `elip == null`(288)도 확인.

### Core-11 [낮음, 확인] 힌트 정규식이 `|`를 줄바꿈으로 취급

- 위치: `common/Hint.java:25` (`"\\s*[\r|\n]+\\s*"`)
- 증상: `if (a || b) {`의 힌트가 `if (a b)`가 된다.
- 수정: `"\\s*[\\r\\n]+\\s*"`

### Core-12 [낮음, 확인] "Default" 강조 항목의 배경 스타일 기본값 없음

- 위치: `preferences/PreferencesInitializer.java:102-122`(1..MAX+1만 설정), `core/ProcessorConfiguration.java:495`
- 증상: 쌍 배경에 "Use default"를 켜고 Default에 색을 주면 스타일이 `""`라 배경이 안 그려지고 콤보가 빈칸.
- 수정: `store.setDefault(base + getAttrPath(0,false) + HighlightTypeAttr, HighlightTypeValSolid)`. 또 `ProcessorConfiguration.java:508-514`는 `pairIdx + 1`(MAX+2)을 쓰고 색은 MAX+1을 쓰는데, `getAttrPath`가 MAX+1 이상을 모두 MissingPair로 접어서 우연히 동작한다. 같은 인덱스로 통일.

### Core-13 [낮음, 확인] `PartListener.uninstall()`이 순회 중인 집합을 변경

- 위치: `core/PartListener.java:89-93` → `unregister` → `fWindows.remove(wnd)`
- 증상: 워크벤치 창이 두 개 이상일 때 번들을 멈추면 `ConcurrentModificationException`. 또 창 리스너를 제거하지 않고 `_activeMap`의 하이라이터도 해제하지 않는다(스레드·페인터 누수).
- 수정: `new ArrayList<>(fWindows)`로 순회, `removeWindowListener(this)`, `_activeMap` 항목 전부 해제.

### Core-14 [낮음, 확인] 예외 처리·로그

- `PartListener.java:197, 210`: `Activator.log` 대신 `printStackTrace()`
- `BracketsHighlighter.java:235`: 빈 catch
- `Activator.java:80-89`: `stop()` 뒤 `getDefault()`가 null이라 처리 스레드의 늦은 로그 호출이 NPE
- `Activator.java:27`: `PLUGIN_ID`가 `me.glindholm.plugin.bracketeer2.Braketeer`로, 번들 이름 `me.glindholm.plugin.bracketeer2.core`와 달라 오류 로그에 엉뚱한 플러그인으로 기록
- `Activator.java:49`: `start()`의 `Display.getDefault()`가 UI가 아닌 스레드에서 Display를 만들 수 있음. `PlatformUI.isWorkbenchRunning()` 확인 후 `PlatformUI.getWorkbench().getDisplay()` 권장

### Core-15 [낮음, 확인] 도움말 ID, 팝업 스타일 위치, 죽은 코드

- 도움말 ID: `MainPrefPage.java:56`, `HighlightingBracketsPrefPage.java:314`, `HintsPrefPage.java:342`가 `"com.choockapp.org.bracketeer.*_pref"`를 쓰는데 `context.xml`은 `me.glindholm.plugin.bracketeer2.core`로 등록 → 설정 화면 F1 도움말이 깨짐
- 팝업 스타일: `Popup.java:121-124`가 스타일 범위를 빈틈없이 이어 붙여, 스타일 없는 구간이 사라지고 색이 밀린다. `start = newDocOffset + (styleRange.start - widgetRegion.getOffset())`로
- 죽은 코드: `ProcessingThread` 93-131, `BracketsHighlighter` 557-576의 주석 처리 블록
- `ObjectContainer`, `Hint`, `PaintableObject`가 `equals()`만 재정의하고 `hashCode()`는 없음

### Core 미확인 의문

- [중간/낮은 신뢰] 처리 스레드가 `synchronized(_singleBracketsToPaint)`를 쥔 채 마커를 만들고(744-746 → 1014), UI 스레드가 `clearSingleBracketsToPaint()`에서 기다리는 동안 작업공간 잠금을 쥔 빌드가 UI로 `syncExec`하면 교착 가능. Core-1, 9를 고치면 사라진다.
- [낮음] 에디터를 닫을 때 `dispose()`가 두 번 불릴 수 있음(PaintManager, `PartListener.unhook`). `_sourceViewer == null` 확인으로 안전해 보이나 JFace 원본 확인 필요.
- [낮음/중간 신뢰] `getMatchingPairs`/`getPairsSurrounding`이 `isToDelete()` 항목을 건너뛰지 않아, 처리 중 예전·새 쌍이 같은 위치를 가지면 `mousePointingAt`의 `Assert.isTrue(pairs.size() <= 1)`(644)이 실패할 수 있음.

---

## BracketeerCDT

### CDT-1 [높음, 확인] 범위 기반 for문을 추적하지 않음

- 위치: `cdt/ClosingBracketHintVisitor.java:94-95, 132-134, 170-180`
- 내용: `ICPPASTRangeBasedForStatement`는 `IASTForStatement`를 상속하지 않아 범위 스택에 들어가지 않고, 닫는 "for" 힌트도 없으며, 안쪽 `break`가 바깥 범위에 연결된다.
- 증상: `switch(k){ case 1: for(auto& x : v){ if(x) break; } }`의 `break`가 `"switch( k ) - case: 1"` 힌트를 받는다. 바깥 범위가 없으면 `ScopeTraceException`이 조용히 삼켜진다.
- 수정: `visit()`, `leave()`, `visitBreak()`에서 `ICPPASTRangeBasedForStatement` 처리. `for( <선언> : <초기화식> )` 힌트로 범위를 넣고, 본문이 복합문이면 "for" 힌트 추가.

### CDT-2 [높음, 확인] switch 안의 `continue`를 "break-case"로 보고

- 위치: `cdt/ClosingBracketHintVisitor.java:148-149, 162-184`
- 내용: `visitBreak`가 `break`와 `continue`를 똑같이 `_scopeStack.peek()`로 처리한다. `continue`는 가장 가까운 루프에 묶인다.
- 증상: `while(run){ switch(c){ case A: continue; } }`의 `continue`가 `case A`를 가리킨다.
- 수정: `IASTContinueStatement`는 스택을 위에서부터 내려가 첫 for/while/do/범위 for를 찾는다.

### CDT-3 [높음, 확인(영향 정도는 추정)] 인덱스 없이 헤더를 건너뛰어 파싱 → 헤더의 매크로를 모름

- 위치: `cdt/BracketeerCdtProcessor.java:219-220`
- 내용: `tu.getAST(null, AST_SKIP_ALL_HEADERS | ...)`는 인덱스 없이, 포함 파일 내용도 없이 파싱하므로 헤더의 매크로가 하나도 정의되지 않는다. `AST_CONFIGURE_USING_SOURCE_CONTEXT`도 인덱스가 null이면 사실상 아무것도 안 한다.
- 증상:
  - `TEST(Suite, Name) { ... }`(gtest), `class DLL_EXPORT Foo {`, `Q_OBJECT` 같은 코드가 문제 노드로 파싱되어 함수·타입 힌트가 없거나 틀림
  - 헤더에 정의된 `FOO_VERSION`을 쓰는 `#if FOO_VERSION >= 3`을 거짓으로 평가해 `collectInactiveCodePositions`(236)가 살아 있는 코드를 비활성으로 표시. CDT 에디터의 회색 처리와 어긋난다.
- 수정: 에디터가 공유하는 인덱스 기반 AST 사용. 공개 API로는 `SharedASTJob`, 또는 `CCorePlugin.getIndexManager().getIndex(cproject)` → `index.acquireReadLock()` → `tu.getAST(index, AST_SKIP_INDEXED_HEADERS | AST_CONFIGURE_USING_SOURCE_CONTEXT)` → `finally`에서 `releaseReadLock()`. 방문자는 잠금 안에서 실행. **CDT-7과 CDT-4의 null·범위 확인을 같이 하지 않으면 다른 파일의 노드가 섞여 무한 재실행을 일으킨다.**

### CDT-4 [중간, 확인] 항상 같은 이유로 실패하면 무한 재실행 (Core-3의 CDT 쪽 원인)

- 위치: `cdt/BracketeerCdtProcessor.java:150-157`, `cdt/ClosingBracketHintVisitor.java:152-153`
- 원인 예:
  - 문서 끝을 넘는 AST 위치(오래된 TU — CDT-5, 다른 파일 노드 — CDT-7) → `doc.addPosition`에서 `BadLocationException`
  - `PreprocessorVisitor.java:75, 97, 119, 134`의 `getFileLocation()` null 미확인 → NPE
  - 스캔 중 문서가 줄면 `BracketeerCharacterPairMatcher.java:273`의 `Assert.isTrue` 실패
- 수정: `processDocument`에서 `RuntimeException`을 잡아 한 번 로그하고 취소 플래그는 켜지 않는다. 취소는 시작 시 받은 `IDocumentExtension4.getModificationStamp()`와 비교해 문서가 실제로 바뀐 경우만. `getFileLocation()`이 null이거나 위치+길이가 `_doc.getLength()`를 넘는 노드는 건너뛴다.

### CDT-5 [중간, 추정] 번역 단위를 생성 시 한 번만 구해, 에디터의 작업 사본이 아닐 수 있음

- 위치: `cdt/BracketeerCdtProcessor.java:92, 217`
- 내용: `CDTUITools.getEditorInputCElement`는 CEditor가 작업 사본을 연결한 뒤에만 작업 사본을 준다. 결과가 `final` 필드에 고정된다. `(ITranslationUnit) _celem` 형변환도 확인 없음.
- 증상: 연결 전에 팩토리가 돌면 이후 저장된 파일을 파싱해서, 저장하지 않은 편집에서 힌트 위치가 어긋나거나 CDT-4의 루프로 이어진다.
- 수정: `updateAst()`에서 매번 `CUIPlugin.getDefault().getWorkingCopyManager().getWorkingCopy(part.getEditorInput())`를 구하고, null일 때만 대체. `instanceof ITranslationUnit` 확인.

### CDT-6 [중간, 확인] `switch (int k = next())`에서 NPE, 범위 스택이 깨짐

- 위치: `cdt/ClosingBracketHintVisitor.java:283-284`, `leave()` 97-104
- 내용: 선언형 조건이면 `getControllerExpression()`이 null(조건은 `ICPPASTSwitchStatement.getControllerDeclaration()`에 있음). 입력 중에는 `getBody()`도 null일 수 있다. NPE는 154에서 잡혀 경고로 매번 로그되고, 범위는 들어가지 않았는데 `leave()`는 꺼내서 그 함수의 이후 break 힌트가 틀어진다. `visitIf`(250)도 `elseClause`, `thenClause.getFileLocation()`을 확인 없이 쓴다.
- 수정: 선언형 조건으로 대체하고 `getBody()` null 확인. 실제로 넣은 문장만 꺼내도록(`IdentityHashMap` 등으로 기록) 넣기/꺼내기를 대칭으로. `visit(IASTDeclaration)`(341-342)이 모든 예외를 무조건 로그하는 것도 DEBUG일 때만으로.

### CDT-7 [중간, 추정] 노드가 어느 파일에서 왔는지 확인하지 않음

- 위치: `ClosingBracketHintVisitor.java`의 모든 `getFileLocation()` 사용, `PreprocessorVisitor.java:64-139`
- 내용: `collectInactiveCodePositions`는 `floc.getFileName()`으로 거르지만(`BracketeerCdtProcessor.java:253`) 두 방문자는 거르지 않는다. 지금은 `AST_SKIP_ALL_HEADERS` 덕에 드러나지 않지만 CDT-3을 고치면 바로 문제가 된다. 본문 안의 `#include "x.inc"`도 해당.
- 수정: `!node.isPartOfTranslationUnitFile()`이거나 `getFileLocation() == null`인 노드 건너뛰기. 전처리 지시문도 같은 확인.

### CDT-8 [중간, 확인] 템플릿 인자 `<>` 위치를 주변 노드에서 계산

- 위치: `cdt/ClosingBracketHintVisitor.java:425-428`
- 내용: `<`는 첫 인자 시작 -1, `>`는 마지막 인자 끝이라고 가정한다.
- 증상: `std::map< K, V > m;`이면 공백 위치에 괄호가 그려진다. 휴리스틱 매처가 같은 `<`/`>`를 다른 짝과 맞추면 "괄호 하나는 한 쌍에만" 계약이 깨진다. 또 단순 선언의 바깥 템플릿 ID만 처리하고 `map<string, vector<int>>`의 안쪽은 재귀하지 않는다.
- 수정: 문서에서 공백·주석을 건너뛰며 실제 `<`, `>`를 찾거나, 템플릿 ID 자체 위치(이름 끝 뒤 첫 `<`, 위치 마지막 글자 `>`) 사용.

### CDT-9 [낮음, 확인(영향은 추정)] 편집이 멈출 때마다 전체 재파싱 + 글자마다 짝 찾기

- 위치: `cdt/BracketeerCdtProcessor.java:164-186, 210-226`, `cdt/BracketeerCharacterPairMatcher.java:139-155`
- 내용: CEditor 조정기가 이미 한 파싱을 다시 한다. `AST_PARSE_INACTIVE_CODE`로 무겁게 파싱하지만 방문자는 비활성 노드를 보지 않는다(`includeInactiveNodes` false). 모든 위치에서 `match()`를 불러 각 쌍을 양쪽에서 두 번 찾고, 짝 없는 괄호는 파일 끝까지 훑는다. 비활성 목록도 선형 탐색. `_ast`(65)가 열린 에디터마다 AST 전체를 붙잡고 있다.
- 수정: 공유 AST 사용(CDT-3), `AST_PARSE_INACTIVE_CODE` 제거, 영역별 한 번의 스택 기반 순방향 스캔, 사용 후 AST 해제.

### CDT-10 [낮음, 확인] 짝 없는 괄호의 비활성 영역 확인이 한 글자 어긋남

- 위치: `cdt/BracketeerCdtProcessor.java:130-139`
- 내용: `pos.includes(offset)`의 `offset`은 괄호 위치 +1이다. `charOffset`을 써야 한다. 비활성 루프가 영역 이름 루프 안에 있어 괄호마다 약 7번 돈다.
- 증상: 비활성 `#if` 영역 바로 앞의 짝 없는 괄호가 표시되지 않는다.
- 수정: `pos.includes(charOffset)`, 루프를 밖으로.

### CDT-11 [낮음, 확인] 중첩 선언자·K&R C에서 함수 힌트가 틀림

- 위치: `cdt/ClosingBracketHintVisitor.java:359-376`
- 내용: 가장 바깥 선언자의 이름을 읽어 `void f(int (*cb)(int))`의 힌트가 `f(  )`가 된다. K&R 선언자에는 매개변수 노드가 없다.
- 기능 공백: namespace, enum, `extern "C" {}`, 람다에 힌트 없음. `if consteval`, 선언형 조건 while/for는 빈 `(  )` 힌트.
- 수정: `getNestedDeclarator()`로 가장 안쪽까지 내려가고 `IASTStandardFunctionDeclarator.getParameters()` 사용. `ICPPASTNamespaceDefinition`, `IASTEnumerationSpecifier`, `ICPPASTLambdaExpression` 처리 추가.

### CDT-12 [낮음, 확인] 에디터 인식, 플러그인 ID, 매니페스트 버전 범위

- `cdt/BracketeerProcessorsFactory.java:27`: 클래스 이름이 `org.eclipse.cdt.internal.ui.editor.CEditor`와 정확히 같을 때만 인식 → CEditor 하위 클래스, CDT-LSP 에디터에서 동작 안 함. `ITextEditor` + `CDTUITools.getEditorInputCElement(...) instanceof ITranslationUnit`로.
- `cdt/Activator.java:22`: `PLUGIN_ID`가 `...bracketeer2.Braketeer.CDT`로 번들 이름 `me.glindholm.plugin.bracketeer2.CDT`와 다름. `log()`가 `context` null을 확인하지 않음.
- `MANIFEST.MF`: `Require-Bundle`에 최소 버전 없음. `org.eclipse.cdt.core`, `org.eclipse.cdt.ui`에 하한 추가 권장.
- `CPairMatcher.configure()`(249)를 부르는 곳이 없어 C 파일에서도 `<>` 짝 찾기가 돈다.

### CDT 미확인 의문

- [중간/낮은 신뢰] 작업 사본의 `getAST`가 처리 스레드에서 `IDocument`를 읽는 동안 UI 스레드가 편집할 수 있다. 취소 플래그로 완화되지만 끝까지 확인하지 않음.
- 휴리스틱 매처와 `addBrackets`가 같은 `<`/`>`에 대해 다른 짝을 보고할 때 `findExistingObj`가 어떻게 처리하는지 미확인.

---

## BracketeerJDT

### JDT-1 [높음, 확인] 이 모듈의 실패가 무한 재실행을 일으킴 (Core-3의 JDT 쪽 원인)

- 위치: `jdt/BracketeerJdtProcessor.java:64-66, 143`, `jdt/ClosingBracketHintVisitor.java`의 모든 `catch (BadLocationException) { _cancelProcessing.set(true); }`
- 원인 예: 복구된 노드의 시작 위치가 -1이면 `startLoc = -2`(118). AST 위치가 문서와 맞지 않을 때. 143의 "length is less than 1" `RuntimeException`.
- 수정: 방문자에서 위치가 잘못된 노드(`start < 0`, `end > doc.getLength()`)는 취소하지 말고 건너뛰기. 143은 예외 대신 `return null`.

### JDT-2 [높음, 코드 확인 / 기본값은 추정] 문법 오류 복구가 꺼진 파서

- 위치: `jdt/BracketeerJdtProcessor.java:87-90`
- 내용: `setStatementsRecovery`를 부르지 않는다(기본 false).
- 증상: 입력 중 메서드 본문에 잠깐 문법 오류가 있으면 그 메서드의 문장이 통째로 빠져 for/while/if/switch/break 힌트가 사라졌다 돌아온다(깜박임).
- 수정: `astp.setStatementsRecovery(true)`. 더 나은 방법은 `SharedASTProvider.getAST(_typeRoot, SharedASTProvider.WAIT_ACTIVE_ONLY, null)`로 에디터가 이미 만든 AST 재사용.
- 참고: `setSource(ITypeRoot)`는 프로젝트의 소스·컴플라이언스 수준을 가져오므로 Java 21+ 문법은 프로젝트 설정만 맞으면 파싱된다.

### JDT-3 [중간, 확인] 텍스트 블록 안의 괄호를 짝 없음으로 표시

- 위치: `jdt/BracketeerJdtProcessor.java:43-44`
- 내용: 제외 영역 목록 `ALL_JPARTITIONS`에 텍스트 블록 영역 `IJavaPartitions.JAVA_MULTI_LINE_STRING`이 없다. 새 Markdown Javadoc(`///`) 영역도 없을 가능성(추정).
- 증상: `"""\n  f(x\n"""` 안의 `(`가 짝 없는 괄호로 표시된다.
- 수정: 거꾸로, `IDocument.DEFAULT_CONTENT_TYPE.equals(partition)`일 때만 짝 없는 괄호로 보고. 앞으로 추가될 영역도 자동 대응.

### JDT-4 [중간, 확인] 메서드 선언마다 범위 스택을 통째로 비움

- 위치: `jdt/ClosingBracketHintVisitor.java:274`
- 내용: 모든 `MethodDeclaration`에서 `_scopeStack.clear()`하고, 짝이 되는 `endVisit`에서 되돌리지 않는다.
- 증상: 다음 루프의 `break`는 힌트가 없고, `endVisit`에서 `EmptyStackException`이 조용히 삼켜진다. 루프 안의 로컬 클래스·record도 같다.

  ```java
  for (String s : list) {
      Runnable r = new Runnable() { public void run() {} };
      if (s.isEmpty()) break;
  }
  ```

- 수정: `visit(MethodDeclaration)`에서 새 `Stack`을 넣고 `endVisit`에서 꺼낸다. `LambdaExpression`, `Initializer`도 같게.

### JDT-5 [중간, 확인] switch 식을 처리하지 않고, 그 case가 바깥 switch 범위를 망가뜨림

- 위치: `jdt/ClosingBracketHintVisitor.java:147-187` (`visit(SwitchExpression)` 없음)
- 증상: `return switch (x) { ... };`에 "switch" 힌트가 없다. 아래 코드의 `break`는 `"switch( a ) - default"`라는 틀린 힌트를 받는다. 루프 안에서는 case마다 `ScopeTraceException`이 삼켜져 아무것도 안 나온다.

  ```java
  switch (a) {
      case 1:
          int y = switch (b) { case 2 -> 3; default -> 4; };
          break;
  }
  ```

- 수정: `visit`/`endVisit(SwitchExpression)` 추가(새 힌트 종류는 plugin.xml에). `visit(SwitchCase)`에서 스택 꼭대기 대신 `node.getParent()`가 `SwitchStatement`인지 `SwitchExpression`인지 본다. `YieldStatement` 힌트는 선택.

### JDT-6 [중간, 확인] `continue`가 엉뚱한 구조에 연결됨

- 위치: `jdt/ClosingBracketHintVisitor.java:222-239`
- 내용: 레이블 있는 `BreakStatement`만 건너뛰어 `continue outer;`가 가장 안쪽 루프에 연결된다. 루프 안 switch의 `continue`는 스택 꼭대기의 `SwitchCase`를 만나 "break-case" 힌트를 받는다.
- 수정: 레이블 있는 `ContinueStatement`도 건너뛰기. `continue`는 `SwitchCase`/`SwitchStatement`를 무시하고 가장 가까운 루프까지 내려간다.

### JDT-7 [중간, 확인] record, enum, 어노테이션 타입, 제네릭 메서드에 힌트·괄호 짝 없음

- 위치: `jdt/ClosingBracketHintVisitor.java:257-297`
- 내용: `TypeDeclaration`만 방문한다. `RecordDeclaration`, `EnumDeclaration`, `AnnotationTypeDeclaration`은 `AbstractTypeDeclaration` 계열이라 "type" 힌트가 없다. `record Pair<A,B>`의 타입 매개변수, `public <T extends Comparable<T>> T max(...)`의 바깥 `<...>`도 짝이 없다.
- 수정: `AbstractTypeDeclaration` 하위 클래스 방문, record는 `RecordDeclaration.typeParameters()`, 메서드 방문자에서 `addBrackets(node.typeParameters())`. 람다 블록, 익명 클래스, try 블록 힌트는 기능 추가(새 힌트 종류 필요).

### JDT-8 [중간, 확인] `<>` 위치를 실제 글자가 아닌 주변 노드에서 계산

- 위치: `jdt/ClosingBracketHintVisitor.java:118-120, 131-133`
- 증상: `List< String >`, `Map<K, /*c*/ V >`, 여러 줄에 걸친 타입 목록에서 공백·주석에 괄호가 그려진다. 시작 위치가 잘못된 복구 노드는 예외 → JDT-1.
- 수정: `ParameterizedType`은 `node.getStartPosition() + node.getLength() - 1`을 `>`로, `<`는 `node.getType()` 끝부터 공백·주석을 건너뛰며 찾는다. 두 글자가 실제로 `<`, `>`인지 확인 후 추가.

### JDT-9 [낮음, 확인] 텍스트 매처의 `<>` 짝 찾기가 죽은 코드

- 위치: `jdt/core/internal/JavaPairMatcher.java:32, 56`
- 내용: `setSourceVersion`을 부르는 곳이 없어 `fHighlightAngularBrackets`가 항상 false. `isLessThanOperator`, `JavaHeuristicScanner` 코드가 실행되지 않는다. 다이아몬드 `<>`는 어디서도 짝이 안 맞춰진다.
- 수정: 죽은 코드와 스캐너를 지우거나, `setSourceVersion(project.getOption(JavaCore.COMPILER_SOURCE, true))` 호출.

### JDT-10 [낮음, 확인] 문서의 마지막 글자를 검사하지 않음

- 위치: `jdt/BracketeerJdtProcessor.java:97`
- 내용: `i < doc.getLength()`이고 `i-1` 위치를 보므로 `length-1`은 보지 않는다.
- 증상: 끝에 줄바꿈 없는 파일의 마지막 짝 없는 `}`가 표시되지 않는다.
- 수정: `i <= doc.getLength()`

### JDT-11 [낮음, 구조 확인 / 영향 추정] 큰 파일에서의 성능

- 위치: `jdt/BracketeerJdtProcessor.java:61-63, 97-115`
- 내용: 입력이 멈출 때마다 글자마다 `match()` 하는 전체 스캔(각 쌍을 양쪽에서 두 번). `container.add`마다 선형 `findExistingObj`(Core :424) → O(괄호²). 취소할 수 없는 `createAST(null)` 전체 파싱이 `processBrackets`가 취소된 뒤에도 실행된다.
- 수정: 파싱 전 취소 확인, 취소 플래그를 보는 진행 모니터 전달, 에디터 AST 재사용(JDT-2), 여는 괄호에서만 짝 찾기, 컨테이너 목록을 위치로 색인.

### JDT-12 [낮음, 확인] 취소 플래그가 스레드 간에 안전하지 않음

- Core-6과 같은 문제(`MutableBool`). 추가로 `processAst`는 UI 스레드가 편집 중일 수 있는 `doc`를 잠금 없이 읽는다.

### JDT 미확인 의문

- [중간/낮은 신뢰] `DefaultCharacterPairMatcher`가 같은 영역 *종류* 안에서 짝을 찾는다면, 한 문자열의 `"("`와 다음 문자열의 `")"`, 또는 `// (`와 `/* ) */`가 짝으로 추가된다. 양 끝이 모두 기본 영역이거나 같은 영역 구간에 있을 때만 받도록.
- [낮음] `_typeRoot`를 생성자(52)에서 고정. 에디터 입력이 바뀌면(이름 변경·이동) 예전 요소에서 AST를 만들어 위치가 어긋난다.
- [낮음] `BracketeerProcessorsFactory.java:27-35`가 클래스 이름과 한 단계 위 상위 클래스만 보고, 빈 `catch (Exception)`. `JavaUI.getEditorInputTypeRoot(part.getEditorInput()) != null`이 더 튼튼하다.

---

## 빌드·설정

### Build-1 [낮음, 확인] Tycho 5.0.4에서 릴리스 프로필 실패

(처음에 높음으로 적었으나 Fable 검토에 따라 낮춤: 평소 빌드에서 쓰지 않는 프로필이고, 설계상 배포 단계에서 통째로 대체된다.)

- 위치: `BracketeerSite/pom.xml:160`, `pom.xml:159`
- 내용: `release-composite` 프로필이 `org.eclipse.tycho.extras:tycho-eclipserun-plugin:${tycho.version}`을 쓴다. Maven Central에서 이 플러그인은 4.0.13이 마지막이고 5.0.4는 두 groupId 모두 없다. 이번 Tycho 업그레이드로 생긴 문제.
- 수정: `org.eclipse.tycho:tycho-eclipse-plugin`(목표 `eclipse-run` 동일, 5.0.4 존재 확인)으로 바꾸고, 함께 쓰는 저장소 `releases/2023-09`도 올린다.

### Build-2 [낮음, 확인] 쓰지 않는 플러그인 선언

- 위치: `pom.xml:129-173`
- 내용: `tycho-source-feature-plugin`, `tycho-pack200a/b-plugin`이 `tycho.extras` groupId로 선언되어 있으나 Tycho 5.0.4 버전이 없다. 쓰는 모듈이 없어 지금은 무해하지만 지우는 편이 낫다.

### Build-3 [낮음] 원저자 저장소 주소

- `pom.xml`의 `github-update-repo`, `scm`이 아직 gnl42 저장소를 가리킨다. 직접 관리하려면 본인 저장소로 바꿔야 한다.

### Build-4 [낮음, 확인] 기능의 업데이트 주소와 옛 설치 안내 (Fable 검토에서 추가)

- `BracketeerCoreFeature/feature.xml:27`, `BracketeerJdtFeature/feature.xml:22`, `BracketeerCdtFeature/feature.xml:22`가 `<update url="https://gnl42.github.io/Bracketeer2-update/"/>`를 갖고 있어, 포크를 설치한 사용자의 업데이트 확인이 원본 사이트로 간다.
- `BracketeerCore/.../preferences/messages.properties:60`의 `MainPrefPage_txtNoBracketeerEditor_text`가 사라진 chookapp 업데이트 사이트에서 설치하라고 안내한다.

### Build-5 [낮음, 확인] 이름공간 없이 원본과 겹치는 ID (Fable 검토에서 추가)

- 설정 페이지 ID `Bracketeer.preferencePages.Main`, `.Main.BracketHighlighting`, `.Main.Hint` (`BracketeerCore/plugin.xml:8-28`)
- 문서 위치 카테고리 `"bracketeerPosition"` (`core/BracketeerProcessingContainer.java:97`)
- 지금은 문제가 아니지만, 별개 플러그인으로 배포해 원본과 함께 설치되면 설정 페이지 ID가 겹치고 같은 카테고리에 위치 보정기가 둘 붙어(Core-5) 강조 위치가 어긋난다. 이름 변경 때 함께 바꿔야 한다.

---

## 잘된 점

- 문서 위치 보정기(`IPositionUpdater`)를 써서, 다시 계산하기 전에도 편집에 맞춰 강조가 따라간다.
- `TextUtils.getWidgetRange`가 접힌 코드를 고려해 좌표를 맞게 변환한다.
- 그리기 코드의 GC·Font를 `finally`나 사용 직후에 해제한다.
- `documentAboutToBeChanged`로 처리기를 협조적으로 취소하고, 방문자가 취소 플래그를 확인해 일찍 멈춘다.
- CDT 내부 API를 import하지 않는다(팩토리의 클래스 이름 문자열 제외).
- JDT는 바인딩 해석을 꺼서 파싱 비용이 낮고, 제네릭 `>>`, `>>>`를 AST 노드로 맞춰 정확하다.
- `collectInactiveCodePositions`가 파일 이름으로 지시문을 거르고, 닫히지 않은 `#if`도 처리한다.
- 이번 변경(`getAllSegments`, `SwitchCase.expressions()`, `getAverageCharacterWidth`)은 동작을 유지하거나 개선했다.
