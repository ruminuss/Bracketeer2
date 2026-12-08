# Bracketeer2 코드 가이드

기준일: 2026-12-01 · 원본 문서: [Claude Docs](https://claude.ai/artifact/F5xNSDu1MNgMEcGw5fXqCH)

## 개요

Bracketeer2는 Eclipse 에디터의 괄호를 색칠하고, 닫는 괄호 옆에 `// for (...)` 같은 힌트를 붙이는 플러그인이다. 현재 Java(JDT)와 C/C++(CDT) 에디터를 지원한다.

| 저장소 | 상태 | 비고 |
| --- | --- | --- |
| [chookapp/Bracketeer](https://github.com/chookapp/Bracketeer) | 원본, 2012-11 이후 커밋 없음 | 업데이트 사이트는 2012-03 빌드 |
| [gnl42/Bracketeer2](https://github.com/gnl42/Bracketeer2) | 포크, 2024-01 이후 커밋 없음 | 패키지명 `me.glindholm.plugin.bracketeer2` |
| [ruminuss/Bracketeer2](https://github.com/ruminuss/Bracketeer2) | 내 포크, 직접 관리 | `origin` = 내 포크, `upstream` = gnl42 |

이 문서는 2026-12-01 기준 로컬 코드(커밋 전 변경 포함)를 설명한다.

## 모듈 구조

코드는 언어와 무관한 Core 플러그인 하나와, Core의 확장 포인트에 붙는 언어별 플러그인(CDT, JDT)으로 나뉜다. 루트 `pom.xml`이 9개 Maven 모듈을 묶는다.

| 폴더 | 번들/산출물 ID | 역할 | 규모 |
| --- | --- | --- | --- |
| `BracketeerCore` | `me.glindholm.plugin.bracketeer2.core` | 에디터 연결, 그리기, 설정 화면, 명령, 확장 포인트 정의 | Java 44개, 약 6,000줄 |
| `BracketeerCDT` | `me.glindholm.plugin.bracketeer2.CDT` | C/C++ 괄호 매칭과 힌트 (CDT AST 사용) | Java 10개, 약 3,100줄 |
| `BracketeerJDT` | `me.glindholm.plugin.bracketeer2.JDT` | Java 괄호 매칭과 힌트 (JDT AST 사용) | Java 8개, 약 2,100줄 |
| `BracketeerCoreFeature` / `CdtFeature` / `JdtFeature` | `...feature`, `...CDTFeature`, `...JDTFeature` | 설치 단위(feature) 묶음 | XML |
| `BracketeerSite` | `BracketeerSite` | p2 업데이트 사이트 생성 | `category.xml` |
| `BracketeerTarget` | `...bracketeer2.target` | 빌드에 쓰는 Eclipse 버전(타깃 플랫폼) | `bracketeer2.target` |

의존 방향은 한쪽뿐이다. CDT·JDT 플러그인이 Core를 `Require-Bundle`로 참조하고, Core는 언어 플러그인을 직접 알지 못한다. Core가 외부에 공개하는 패키지는 `...bracketeer2.common`과 `...bracketeer2.extensionpoint` 두 개다.

루트의 `Bracketeer/`, `BracketeerFeature/` 폴더는 빌드 모듈에 포함되지 않은 옛 잔여물이다.

## 동작 흐름

에디터가 열리면 Core가 맞는 언어 처리기를 붙이고, 분석은 Eclipse `Job`이, 결과 반영과 그리기는 UI 스레드가 맡는다.

```mermaid
flowchart TD
    subgraph UI["UI 스레드 (Core)"]
        A["Activator.start<br/>PartListener.install()"] --> B["PartListener.hook<br/>에디터가 열리거나 활성화될 때"]
        B --> C["ProcessorsRegistry<br/>팩토리마다 createProcessorFor 질의"]
        C --> D["BracketsHighlighter.Init<br/>DocumentProcessingFactory.create, 리스너 등록"]
        X["container.apply<br/>세대가 최신일 때만 쌍·단일 괄호·힌트 반영"] -->|통지| G["containerUpdated → rebuild<br/>그릴 대상 갱신, 다시 그리기"]
        G -->|캐럿 이동 때도 다시 그림| H["paintControl<br/>괄호 색과 힌트를 에디터에 그림"]
    end
    subgraph BG["문서별 Job (JobDocumentProcessing)"]
        E["문서 변경 → 250ms 뒤 schedule<br/>DocumentRule로 같은 문서는 한 번에 하나"] --> F["processor.process(result)<br/>CDT: AST 방문자 + BracketScanner<br/>JDT: BracketScanner + AST 방문자"]
        F -->|도중에 문서가 바뀌면 취소 후 다시 예약| E
    end
    D -->|start| E
    F -->|ProcessingResult, asyncExec| X
```

JDT 처리기(`BracketeerJdtProcessor`)는 두 단계로 돈다.

1. `BracketScanner`가 문서를 한 번 훑어 `()[]{}` 짝과 짝 없는 괄호를 찾는다. 기본 영역(코드)은 문서 전체가 괄호 종류별 스택을 함께 쓰고, 문자열·주석·텍스트 블록 영역은 영역마다 새 스택을 쓴다. 짝 없는 괄호는 코드 영역에서만 표시한다.
2. `EditorAstSupplier`가 AST를 구한다. 실행마다 에디터 입력에서 타입 루트를 새로 구하고, 에디터가 이미 만들어 둔 공유 AST(`SharedASTProvider.WAIT_NO`)가 있고 길이가 문서와 같으면 그것을 쓴다. 없으면 기다리지 않고 문법 오류 복구를 켠 `ASTParser`로 직접 파싱한다. `CancelMonitor`가 처리 취소 플래그를 진행 모니터로 넘겨 취소된 실행은 파싱하지 않는다. `ClosingBracketHintVisitor`는 AST를 읽기만 하며(공유 AST일 수 있음) 메서드·람다·초기화 블록마다 범위 스택을 따로 쌓아 `break`·`continue`·switch 힌트를 붙이고, `<>` 짝은 실제 `<`·`>` 글자 위치에 넣는다. 위치가 문서와 맞지 않는 노드는 그 항목만 건너뛴다. 처리 취소는 문서가 처리 중에 바뀐 경우에만 일어난다.

CDT 처리기(`BracketeerCdtProcessor`)도 두 단계로 돈다.

1. `EditorAstSupplier`가 실행마다 에디터의 작업 사본(working copy)을 새로 구하고, 프로젝트의 `IIndex`를 얻어 읽기 잠금을 잡은 뒤 `getAST(index, AST_SKIP_INDEXED_HEADERS | AST_CONFIGURE_USING_SOURCE_CONTEXT …)`로 파싱한다. 잠금을 잡은 뒤에도 취소를 한 번 더 보고, 잠금은 `finally`에서 푼다. 색인기가 꺼졌거나(`ID_NO_INDEXER`) 색인이 없으면 `AST_SKIP_ALL_HEADERS`로 파싱한다. 잠금 안에서는 비활성 코드 위치(`#if`로 꺼진 영역)를 모으고 `ClosingBracketHintVisitor`·`PreprocessorVisitor`를 돌린다. 방문자는 이 문서 파일의 노드만 보고(`isPartOfTranslationUnitFile`), 위치가 문서 밖인 노드는 건너뛴다. 함수·람다마다 범위 스택을 따로 쌓아 범위 기반 for, `continue`, 선언형 조건(`switch (int k = …)`)도 처리한다. `<>` 짝은 템플릿 id, 템플릿 선언, C++ 캐스트, `#include <x>`에 대해서만 실제 `<`·`>` 글자 위치에 넣는다.
2. 잠금을 푼 뒤 `BracketScanner`가 C 분할(partitioning)을 따라 문서를 한 번 훑어 `()[]{}` 짝과 짝 없는 괄호를 찾는다. 비활성 영역은 영역마다 새 스택을 쓰고, 그 안의 짝 없는 괄호는 표시하지 않는다.

CDT 에디터는 사이트 ID `CUIPlugin.EDITOR_ID`이거나 클래스 계층에 `CEditor`가 있고, 문서에 `ICPartitions.C_PARTITIONING` 분할기가 있을 때 알아본다. 최소 버전은 cdt.core 9.3, cdt.ui 9.1이다.

CDT 에디터 자체와 다르게 보일 수 있는 경우:

- 색인기를 끄면 헤더의 매크로를 모르므로, 헤더 매크로에 기대는 `#if` 영역은 매크로가 정의되지 않은 것으로 본다. CDT 에디터도 색인기가 꺼지면 같게 칠한다(3단계 수동 점검에서 확인).
- 색인이 아직 만들어지지 않은 헤더는 실행마다 다시 파싱된다. 색인이 끝나면 빨라진다.
- 편집마다 CDT 조정기(reconciler)와 별도로 한 번 더 파싱한다. 조정기의 AST를 공유하지 않는다.
- `<>` 짝은 AST에서만 나온다. AST가 없을 때, 비활성 코드 안, `template<>`, 템플릿 템플릿 인자의 안쪽 목록, 괄호 글자 자리에 주석이나 매크로가 있을 때는 `<>` 짝이 없다.
- 비활성 코드의 괄호는 그 영역 안에서만 짝을 짓고 짝 없는 괄호로 표시하지 않으며, 힌트도 붙지 않는다.

분석 결과는 먼저 `ProcessingResult`에 모였다가, UI 스레드에서 `BracketeerProcessingContainer.apply`로 한 번에 반영된다. 반영은 기존 항목을 키로 찾는 해시 색인을 써서, 큰 파일에서도 수 ms 안에 끝난다. 컨테이너와 하이라이터는 UI 스레드에서만 다루므로 잠금이 없다. 문서 위치는 Eclipse `Position`으로 추적되므로, 편집 중에도 다음 분석 전까지 표시가 따라 움직인다. 캐럿이 움직이면 분석 없이 `caretMovedTo` → `updateSurroundingPairsToPaint`만 돌아 주변 괄호 색을 다시 고른다.

## 확장 포인트: 새 언어 지원 추가

새 에디터를 지원하려면 Core를 고치지 않고 플러그인 하나를 새로 만들어 확장 포인트 `me.glindholm.plugin.bracketeer2.processorsFactory`에 등록하면 된다. CDT·JDT 플러그인이 정확히 이 방식으로 붙어 있다.

1. 새 번들을 만들고 `Require-Bundle`에 `me.glindholm.plugin.bracketeer2.core`와 대상 에디터 번들을 넣는다.
2. `IBracketeerProcessorsFactory`를 구현한다. `createProcessorFor(IEditorPart, IDocument)`는 지원하는 에디터면 처리기를, 아니면 `null`을 돌려준다. JDT는 텍스트 에디터이면서, 사이트 ID가 Java 에디터(`JavaUI.ID_CU_EDITOR`, `JavaUI.ID_CF_EDITOR`)이고, 문서에 Java 영역 분할기(`IJavaPartitions.JAVA_PARTITIONING`)가 있을 때만 처리기를 준다. 일반 텍스트 에디터로 연 `.java`에도 이 분할기가 붙기 때문에 ID도 함께 본다.
3. `BracketeerProcessor`를 상속해 `processDocument(IDocument, IBracketeerProcessingContainer)`를 구현한다. 문서를 분석해 `container.add(BracketsPair)`, `add(SingleBracket)`, `add(Hint)`로 결과를 넣는다.
4. 문서가 바뀌거나 Job이 취소되면 `_cancelProcessing`이 켜지므로(`requestCancel()`), 긴 루프 안에서 이 값을 확인해 일찍 빠져나온다.
5. `plugin.xml`에 `BracketeerProcessorsFactory` 요소를 등록한다. 속성은 `class`, `name`(설정 화면에 보이는 이름), `supportedBrackets`(예: `()[]<>{}`)이고, 자식 `Hint` 요소로 이 언어가 내는 힌트 종류(`type`)를 나열한다.

한 에디터에 처리기 두 개가 응답하면 `ProcessorsRegistry`가 예외를 던지고 연결하지 않는다. 그래서 같은 에디터를 맡는 플러그인은 하나만 있어야 한다.

| 언어 | 힌트 type (plugin.xml 등록 기준) |
| --- | --- |
| CDT | function, type, if, switch, break-case, for, break-for, while, break-while, break-do, preprocess |
| JDT | type, function, for, break-for, foreach, break-foreach, switch, break-case, while, break-while, break-do, if, synchronized |

## 설정과 명령

설정은 Window → Preferences → General → Editors → **Bracketeer** 아래 페이지 3개에 있고, 언어(처리기 `name`)별로 따로 저장된다. 키 이름은 `PreferencesConstants`에, 기본값은 `PreferencesInitializer`에 있고, 언어별 값을 읽어 들이는 것은 `ProcessorConfiguration`이다.

| 페이지 | 클래스 | 다루는 키 (접두어) |
| --- | --- | --- |
| Bracketeer (메인) | `MainPrefPage` | `General.HyperlinkModifiers` (괄호 클릭 이동에 쓰는 보조키) |
| Bracket highlighting | `HighlightingBracketsPrefPage` | `Surrounding.*`(커서를 감싼 괄호 수·최소 거리), `Hovering.*`(마우스 팝업), `Highlights.*`(짝·짝 없음 색·Solid/Outline), `Annotation.MissingPair.Enable` |
| Hints | `HintsPrefPage` | `Hints.Globals.ShowInEditor`, `Hints.Hover.*`, 힌트 종류별 `WhenToShow.*`, `Font.*`, `Display.*`(최대 길이, 생략 위치) |

색상 단계는 `MAX_PAIRS = 4`로 고정되어 있다. 커서를 감싼 괄호 쌍은 안쪽부터 최대 4단계 색으로 칠해지고, 짝이 없는 괄호는 별도 색(타입 번호 `MAX_PAIRS + 1`)을 쓴다.

| 명령 | 기본 단축키 | 토글하는 설정 |
| --- | --- | --- |
| 커서 주변 괄호 표시 | Ctrl+[, Ctrl+S | `Surrounding.Enable` |
| 에디터 내 힌트 표시 | Ctrl+[, Ctrl+H | `Hints.Globals.ShowInEditor` |
| 마우스 위 괄호 표시 | 없음 (툴바 버튼) | `Hovering.Enable` |

세 명령 모두 툴바에 토글 버튼으로도 있고, 현재 에디터에 Bracketeer 처리기가 붙어 있을 때만 활성화된다(`SourceProvider`가 알려 주는 `pluginName` 변수로 판단). 짝이 없는 괄호는 에러를 상속한 주석(annotation) 타입으로도 표시돼 오른쪽 개요 자로에 나타난다.

### Bracket Highlighting 화면 사용법

위치는 Window → Preferences → General → Editors → Bracketeer → **Bracket Highlighting**이다. 원문 설명은 `BracketeerCore/doc/highlight_preferences_page.html`에 있다.

![Bracket Highlighting 설정 화면](images/bracket-highlighting-pref.png)

맨 위의 **CDT / JDT 탭**은 언어를 고르는 탭이다. 탭마다 설정이 따로 저장되므로, C/C++와 Java를 각각 맞춰야 한다.

#### Brackets Highlighting (괄호 강조 색)

왼쪽 목록에서 항목을 고른 뒤, 오른쪽에서 그 항목의 색을 정한다.

| 목록 항목 | 뜻 |
| --- | --- |
| - Default - | 기본 색. 다른 항목에서 "Use default"를 켜면 이 색을 쓴다. |
| Pair 1 (closest) | 커서를 감싼 괄호 쌍 중 가장 안쪽 쌍의 색 |
| Pair 2, Pair 3 | 그다음 바깥쪽 쌍의 색 |
| Pair 4 (farest) | 네 번째(가장 바깥) 쌍의 색. 어두운 테마에서는 선택된 줄의 글자가 안 보여 빈 줄처럼 보일 수 있다. |
| Missing pair | 짝이 없는 괄호의 색. 문서 안의 해당 괄호가 모두 칠해진다. |

| 오른쪽 설정 | 뜻 |
| --- | --- |
| Foreground color → Use default / Color | 괄호 글자 색. "Use default"를 켜면 Default 항목의 색을 따른다. |
| Background color → Use default / Color | 괄호 배경 색 |
| Background color → Style | **None**: 배경을 그리지 않음. **Solid**: 글자 주위 사각형을 배경색으로 채움. **Outline**: 사각형 테두리만 배경색으로 그림. |
| Annotation → Enable annotation | **Missing pair에만 적용된다.** 켜면 짝 없는 괄호를 에디터 왼쪽 세로 자(vertical ruler)와 오른쪽 개요 자(overview ruler)에도 표시한다. 그 표시의 색 등은 링크된 Annotations 설정 페이지의 "Bracket missing pair" 항목에서 바꾼다. 다른 항목을 고르면 회색으로 비활성화된다. |

#### Surrounding brackets (커서를 감싼 괄호)

커서 위치를 감싸고 있는 괄호 쌍들을 바깥쪽으로 차례로 칠하는 기능이다.

| 설정 | 뜻 |
| --- | --- |
| Enable | 기능 켜기/끄기. 툴바 버튼이나 Ctrl+[, Ctrl+S로도 토글된다. |
| Pairs to show: `()` `[]` `<>` `{}` | 어떤 종류의 괄호 쌍을 칠할지 고른다. |
| Show up to N pairs | 최대 몇 쌍까지 칠할지(1~4) |
| Show pairs which are at least N characters apart | 여는 괄호와 닫는 괄호가 N글자 이상 떨어진 쌍만 칠한다. `()`처럼 붙어 있는 쌍을 무시하고 싶을 때 값을 올린다. |

#### Mouse hover (마우스를 올렸을 때)

| 설정 | 뜻 |
| --- | --- |
| Show matching pairs of the brackets near the hover point | 마우스를 괄호 근처에 올리면 그 괄호 쌍을 칠한다(한 번에 최대 4쌍). 툴바 버튼이나 "Enable hovered brackets" 명령(기본 단축키 없음)으로도 토글된다. |
| Show popup with the pair of the hovered bracket (if not visible) | 닫는 `}`에 마우스를 올렸는데 짝인 `{`가 화면 밖에 있으면, 에디터 위에 `{`가 있는 줄과 그 앞뒤 한 줄씩(총 3줄)을 팝업으로 보여 준다. |
| └ Unless there is a hint on the closing bracket | 위 팝업 옵션이 켜져 있을 때만 의미가 있다. 켜면 닫는 괄호 뒤에 이미 힌트(어떤 블록이 닫히는지 알려 주는 회색 글자)가 표시된 경우 팝업을 띄우지 않는다. |

## 빌드와 배포

Maven + Tycho로 빌드하면 약 20초(의존성 캐시 후) 만에 p2 업데이트 사이트가 나온다. 2026-12-01 기준 마지막 빌드는 경고 0개로 성공했다.

| 항목 | 값 |
| --- | --- |
| 타깃 플랫폼 | Eclipse 2026-09 GA (`releases/2026-09/202609091000`), `org.eclipse.sdk.feature.group` + `org.eclipse.cdt.feature.group` |
| 포함 버전 | Platform 4.41, CDT 12.6 (cdt.core 9.3.200), JDT core 3.47 |
| Java | BREE `JavaSE-21`, 컴파일 `release 21` |
| Tycho | 5.0.4 |
| Maven | 3.9.16, `E:\tools\apache-maven-3.9.16` |
| JDK | 27.0.1.1, `E:\tools\jdk-27.0.1.1` |

빌드 명령:

```powershell
$env:JAVA_HOME='E:\tools\jdk-27.0.1.1'; & E:\tools\apache-maven-3.9.16\bin\mvn.cmd -B clean verify
```

결과물:

- 업데이트 사이트 폴더: `BracketeerSite\target\repository` (plugins 3개, features 3개)
- 같은 내용의 zip: `BracketeerSite\target\BracketeerSite-2.0.0-SNAPSHOT.zip`
- `target` 폴더는 빌드할 때마다 지워진다.

Eclipse에 설치: Help → Install New Software → Add → **Local...**(폴더) 또는 **Archive...**(zip) → Bracketeer2 CDT/JDT 선택.

`BracketeerSite/pom.xml`의 `release-composite` 프로파일은 아직 원 개발자의 `git@github.com:gnl42/Bracketeer2-update.git`으로 배포하도록 되어 있다. 내 저장소로 배포하려면 루트 `pom.xml`의 `github-update-repo`와 `scm` 주소를 바꿔야 한다.

## 이번 변경 내역

아래 변경은 gnl42 포크의 마지막 커밋 `9f8da2a` 위에 쌓인 변경이다(2026-12-01 기준 미커밋).

| 파일 | 변경 | 이유 |
| --- | --- | --- |
| `BracketeerCDT/.../ClosingBracketHintVisitor.java` | `ICPPASTQualifiedName.getNames()` → `getAllSegments()`, 이름이 아닌 조각(decltype)은 건너뜀 | 현재 CDT에서 `getNames()`가 삭제돼 `std::vector<int>` 같은 코드에서 `NoSuchMethodError` 가능. 설치된 2024년판에도 같은 버그가 있음 |
| `BracketeerTarget/bracketeer2.target` | Eclipse 4.29 + CDT 8.8.1 → 2026-09 릴리스 하나로 교체, 안 쓰던 `commons.lang3` 제거 | 오래된 CDT로 빌드해 삭제된 API를 못 잡았음 |
| MANIFEST 3개, `pom.xml` | Java 17 → 21 | 2026-09 플랫폼 번들이 이미 JavaSE-21을 요구 |
| `pom.xml` | Tycho 4.0.4 → 5.0.4 | 4.0.4가 JDK 27의 XML 크기 제한에 걸려 2026-09 저장소를 못 읽음 |
| `BracketeerCore/.../BracketsHighlighter.java` | `getAverageCharWidth()` → `getAverageCharacterWidth()` | SWT deprecated 경고 제거 |
| `BracketeerJDT/.../ClosingBracketHintVisitor.java` | `SwitchCase.getExpression()` → `expressions()`를 쉼표로 연결 | deprecated 경고 제거, `case A, B ->`에서 힌트가 모든 값을 표시 |

Java 21 변경은 Eclipse를 Java 17 이하로 실행하는 사용자에게서 플러그인이 로드되지 않게 한다. 타깃과 Tycho 변경은 산출물의 호환 범위에 영향이 없다.

## 알려진 한계와 기능 후보

빌드는 되지만 Eclipse에 설치해 실제로 돌려 본 검증은 아직 없다. 테스트 코드도 하나도 없다.

한계:

- 매 변경마다 문서 전체를 다시 분석한다(부분 분석 없음).
- JDT는 Java 에디터의 표준 ID로 에디터를 알아본다. 다른 ID로 등록된 서드파티 Java 에디터에는 붙지 않는다.
- CDT 에디터와 다르게 보일 수 있는 경우는 위 "동작 흐름"의 CDT 절에 적었다. (옛 `CHeuristicScanner` 복사본은 3단계에서 `BracketScanner`로 바꾸며 지웠다.)
- 색상 단계는 커서 주변 4단계가 최대다(`MAX_PAIRS`).
- Java 21 미만 JVM에서는 로드되지 않는다.

기능 후보:

- [ ] 파일 전체 괄호를 깊이별로 칠하는 무지개 괄호
- [ ] 커서 주변 색상 단계를 4개보다 늘리기
- [ ] `try`/`catch`, 람다, C++ `namespace`, `do-while`에 힌트 추가
- [ ] 다른 언어 에디터 지원 (새 처리기 플러그인)
- [ ] Tycho 테스트 모듈과 CI(GitHub Actions) 추가
- [ ] 내 GitHub Pages로 업데이트 사이트 배포
