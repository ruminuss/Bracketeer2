# 0단계: 기반 (Bracketeer3) 실행 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 지금 변경을 기준 커밋으로 만들고 기준 설치 결과를 남긴 뒤, CI를 먼저 세우고, 이름공간을 `bracketeer3`로 바꾸고(PR 1), 실제로 도는 테스트와 예전 설정 가져오기·원본 동시 설치 안내를 넣는다(PR 2).

**Architecture:** 기존 모듈 구조(Core/JDT/CDT 번들 + 기능 3개 + Site + Target)를 그대로 두고 ID만 바꾼다. 테스트는 각 번들의 fragment 테스트 번들(`eclipse-test-plugin`)로 추가해 Tycho surefire가 `mvn verify`에서 실행한다. 설정 가져오기와 동시 설치 감지는 Core 번들의 작은 클래스 두 개로, Activator `start()`에서 호출한다.

**Tech Stack:** Java 21, Eclipse 2026-09 (Platform 4.41, JDT, CDT 12.6), Maven 3.9.16 (`E:\tools\apache-maven-3.9.16\bin\mvn.cmd`), Tycho 5.0.4, JUnit Jupiter, GitHub Actions.

**Spec:** [docs/superpowers/specs/2026-12-02-stabilization-design.md](../specs/2026-12-02-stabilization-design.md) (0단계 절). 지적 번호는 [docs/REVIEW.md](../../REVIEW.md).

이 계획은 설계의 **0단계만** 다룬다. 1~4단계는 앞 단계가 `main`에 합쳐진 뒤 그 시점 코드를 기준으로 각자 계획을 쓴다.

## Global Constraints

- BREE `JavaSE-21`, 컴파일 `release 21`, 타깃 `BracketeerTarget/bracketeer2.target`(2026-09) 하나.
- 새 이름공간 `bracketeer3`. 표시 이름 **Bracketeer3**. 원저자(Gil Barash, George Lindholm) 표기와 저작권·라이선스 머리말은 지우지 않는다.
- 설정 키 문자열(`<처리기 이름>.Surrounding.Enable` 등)은 바꾸지 않는다. 바뀌는 것은 저장 노드(번들 이름)와 눈금자 표시 설정 키(`...unmatchedBracket.annotation.*`)뿐이다.
- REVIEW.md 결함은 고치지 않는다(1단계 이후). 이름 변경으로 자연히 맞춰지는 것만 예외: `Activator.PLUGIN_ID`(Core-14, CDT-12), 도움말 ID(Core-15), 위치 카테고리 이름.
- 모든 커밋·push·PR은 사용자 확인 후. 합치기는 사용자가 한다.
- 커밋 메시지 끝: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`

## Review Focus

1. **이름 변경 누락:** 문자열로만 쓰인 ID 하나라도 예전 이름이면 빌드는 통과하지만 실행 시 기능이 조용히 빠진다. 접두어 없는 공유 ID(`Bracketeer.preferencePages.*`, `bracketeerPosition`)는 예전 이름 검색에 안 걸린다 → Task 4 검색식에 포함, Task 5·9 설치 확인.
2. **설정을 기본값으로 되돌린 뒤 예전 값이 되살아남:** 인스턴스 설정은 기본값과 다른 값만 저장하므로, "새 설정이 비었는지"로 판정하면 Restore Defaults 후 다시 가져온다 → Task 7 `doesNotReimportAfterUserClearsSettings`.
3. **눈금자 표시 설정이 이전되지 않음:** 짝 없는 괄호 표시 색·위치 설정은 `org.eclipse.ui.editors` 노드에 이름공간이 붙은 키로 저장된다 → Task 7 `copiesAnnotationPreferenceKeys`.
4. **테스트가 실제로 안 도는데 빌드가 통과:** `failIfNoTests=false`를 지우고, CI가 세 번들의 보고서를 확인 → Task 6.
5. **UI 없는 환경에서 Core 번들 활성화 실패:** Activator `start()`의 `Display.getDefault()`·워크벤치 접근이 UI 없는 테스트에서 번들 활성화를 깨뜨려 모든 Core 테스트가 오류가 된다 → Task 6 Step 2에서 감싸고, Core 테스트를 UI 하네스 없이 돌려 확인.

---

## PR 1: 기준점, CI, 이름 변경

### Task 1: 기준 커밋

**Files:**
- Create: `.gitignore`(있으면 Modify), `.gitattributes`
- 커밋 대상: 지금 수정된 8개 파일(`pom.xml`, `BracketeerTarget/bracketeer2.target`, MANIFEST 3개, Java 3개), `docs/` 전체

- [ ] **Step 1:** `.gitignore`에 `.omc/`, `target/`. `.gitattributes`: `* text=auto`, `*.java text eol=lf`, `*.xml text eol=lf`, `*.MF text eol=lf`, `*.properties text eol=lf`, `*.md text eol=lf`, `*.png binary`, `*.gif binary`, `*.JPG binary`.
- [ ] **Step 2:** `git add --renormalize .` 후 `git status --short`로 대상이 위 목록 + 두 설정 파일 + `docs/`뿐이고 `.omc/`가 없는지 확인. 줄바꿈 정규화로 바뀐 파일이 있으면 그것도 이 커밋에 포함(내용 변경 없음을 `git diff --cached -w --stat`으로 확인).
- [ ] **Step 3:** 사용자 확인 후 `main`에 커밋: `Update to Eclipse 2026-09, Java 21, Tycho 5.0.4; add docs`
- [ ] **Step 4:** `git switch -c stage0a-rename`

### Task 2: 기준 설치 확인 (이름 변경 전)

**Files:**
- Create: `docs/superpowers/stage0-baseline.md` (확인 결과 기록)

- [ ] **Step 1:** `mvn.cmd -B clean verify` → `BracketeerSite/target/BracketeerSite-2.0.0-SNAPSHOT.zip` 생성.
- [ ] **Step 2:** Eclipse 2026-09 중 **JDT와 CDT가 모두 있는** 설치(예: Eclipse SDK 또는 Java 패키지에 CDT 추가)를 새 폴더에 두고 새 작업 공간(`-data`)으로 실행. `E:\opt\eclipse\eclipse-cpp-2026-09-...`는 JDT가 없어 Java 확인이 안 된다.
- [ ] **Step 3:** Help → Install New Software → Add → Archive로 zip 설치, 재시작.
- [ ] **Step 4:** 아래 **설치 점검표**를 하나씩 확인해 `stage0-baseline.md`에 통과/실패와 관찰을 적는다. 이것이 Task 9의 비교 기준이다.

**설치 점검표** (Task 2와 Task 9가 같이 쓴다)
1. 설치 목록에 Core·JDT·CDT 기능 3개
2. Preferences → General → Editors → (Bracketeer) 아래 페이지 3개가 열림, 각 페이지에서 F1 도움말
3. Java 파일: 커서 주변 괄호 강조, 닫는 괄호 힌트(`for`, `if`, 메서드), 짝 없는 괄호 강조와 눈금자 표시
4. C++ 파일: 3과 같은 항목
5. 툴바 토글 버튼 3개와 Ctrl+[, Ctrl+S / Ctrl+[, Ctrl+H
6. 마우스를 닫는 `}`에 올렸을 때 화면 밖 `{` 팝업
7. Error Log에 플러그인 관련 오류 없음

### Task 3: 빌드 전용 CI

**Files:**
- Create: `.github/workflows/build.yml`

- [ ] **Step 1:** 워크플로: `push`(모든 브랜치)·`pull_request`, `ubuntu-latest`, `actions/setup-java`(Temurin 21, Maven 캐시), Maven 3.9.x 고정, `mvn -B clean verify`.
- [ ] **Step 2:** 커밋 `Add build CI`, 사용자 확인 후 `stage0a-rename` push.
- [ ] **Step 3:** Actions 실행 결과 확인. Expected: 성공. 실패하면 이름 변경 전에 고친다(Linux에서만 나는 문제).

### Task 4: 이름공간 `bracketeer3`로 변경

**Files:**
- Modify: 비 Java 파일 — 루트·모듈 `pom.xml` 9개, `MANIFEST.MF` 3개, `plugin.xml` 3개, `feature.xml` 3개, `BracketeerSite/category.xml`, `OSGI-INF/l10n/bundle.properties` 2개, `preferences/messages.properties`, `context.xml`
- Rename: `BracketeerCore/schema/me.glindholm.plugin.bracketeer2.processorsFactory.exsd` → `bracketeer3.processorsFactory.exsd` (`plugin.xml`의 `schema=` 참조도)
- Move (`git mv`): Java 61개 파일, `src/me/glindholm/plugin/bracketeer2/...` → `src/bracketeer3/...`
- Modify: `BracketeerProcessingContainer.java:97`, 도움말 ID 3곳(`MainPrefPage`, `HighlightingBracketsPrefPage`, `HintsPrefPage`), `Activator.PLUGIN_ID` 3곳

**대응표 (이대로 바꾼다. 기능·번들 ID는 배포 후 바꿀 수 없다):**

| 예전 | 새 |
| --- | --- |
| 번들 `me.glindholm.plugin.bracketeer2.core` / `.JDT` / `.CDT` | `bracketeer3.core` / `bracketeer3.jdt` / `bracketeer3.cdt` (JDT·CDT의 `Require-Bundle` Core 참조 포함) |
| 기능 `me.glindholm.plugin.bracketeer2.feature` / `.JDTFeature` / `.CDTFeature` | `bracketeer3.feature` / `bracketeer3.jdt.feature` / `bracketeer3.cdt.feature` (`category.xml`도) |
| Java 패키지 `me.glindholm.plugin.bracketeer2` | `bracketeer3` |
| 그 밖의 문자열 ID 접두어 `me.glindholm.plugin.bracketeer2.` (확장 포인트, 마커, 주석 타입, 눈금자 표시 설정 키, 명령, 컨텍스트 등) | `bracketeer3.` |
| 설정 페이지 ID `Bracketeer.preferencePages.Main` / `.Main.BracketHighlighting` / `.Main.Hint` | `bracketeer3.preferencePages.Main` / `.Main.BracketHighlighting` / `.Main.Hint` (`category=` 참조 포함) |
| 위치 카테고리 `"bracketeerPosition"` | `"bracketeer3.position"` |
| 도움말 ID `com.choockapp.org.bracketeer.*_pref` | `bracketeer3.core.*_pref` (`context.xml`과 일치) |
| `Activator.PLUGIN_ID` (Core/JDT/CDT) | 각 번들 심볼릭 이름 |
| Maven `groupId` `me.glindholm.plugin` | `bracketeer3` |
| 루트 `artifactId` `bracketeer2`, 타깃 `artifactId` `me.glindholm.plugin.bracketeer2.target` | `bracketeer3`, `bracketeer3.target` |
| `Bundle-Name`, `feature.xml` `label`, `category.xml` 표시 이름, 설정 페이지 이름 | `Bracketeer3`, `Bracketeer3 JDT support`, `Bracketeer3 CDT support` |
| 버전 `2.0.0(-SNAPSHOT/.qualifier)` | `1.0.0(-SNAPSHOT/.qualifier)` |
| `feature.xml` 3개의 `<update url="https://gnl42.github.io/Bracketeer2-update/"/>` | 요소 삭제 (4단계에서 새 주소로) |
| `messages.properties`의 `MainPrefPage_txtNoBracketeerEditor_text` (chookapp 사이트 설치 안내) | "No Bracketeer3 editor support found. Install the Bracketeer3 JDT or CDT feature from the same update site." |

- [ ] **Step 1:** 대응표대로 일괄 변경.
- [ ] **Step 2: 남은 예전 이름 검사**

Run: `git grep -n -i -E "glindholm|choockapp|chookapp|bracketeer2|Bracketeer\.preferencePages|bracketeerPosition" -- ":!docs"`
Expected: 다음만 남는다 — `pom.xml`의 `<developers>`·`<contributors>`·`scm`·`github-update-repo`(4단계에서 정리), `BracketeerTarget/bracketeer2.target` 파일명과 그 참조, 저작권 머리말의 원저자 이름.

- [ ] **Step 3: 빌드**

Run: `mvn.cmd -B clean verify`
Expected: `BUILD SUCCESS`, `[WARNING]` 0개. `BracketeerSite/target/repository/plugins/`에 `bracketeer3.core_1.0.0.*`, `bracketeer3.jdt_*`, `bracketeer3.cdt_*`만, `features/`에 `bracketeer3.feature_*`, `bracketeer3.jdt.feature_*`, `bracketeer3.cdt.feature_*`만. `BracketeerSite/target/repository/content.xml`(압축이면 풀어서)에 `gnl42`가 없음.

- [ ] **Step 4:** 커밋 `Rename namespace to bracketeer3`, push → CI 성공 확인.

### Task 5: 이름 변경 후 설치 확인과 PR 1

- [ ] **Step 1:** Task 2와 같은 방법으로 새 폴더·새 작업 공간에 `BracketeerSite-1.0.0-SNAPSHOT.zip` 설치.
- [ ] **Step 2:** 설치 점검표 1~7 확인. 표시 이름이 Bracketeer3인지 추가 확인. 결과를 `stage0-baseline.md`에 "이름 변경 후" 열로 추가.
- [ ] **Step 3: 판정** — 모든 항목이 기준과 같거나 낫다 → 다음 단계. 기준보다 나쁜 항목이 있으면 원인을 찾아 고친다. **하루 안에 원인을 못 찾으면** 사용자에게 알리고 이 브랜치를 버린 뒤 이름 변경을 번들 하나씩 나눠 다시 한다.
- [ ] **Step 4:** 사용자 확인 후 PR(`stage0a-rename` → `main`). 본문에 기준·변경 후 점검 결과 표. 합치기는 사용자.

---

## PR 2: 테스트와 이전 지원 (PR 1이 합쳐진 뒤 `main`에서 `stage0b-tests` 브랜치)

### Task 6: 테스트 번들 3개, surefire, Activator 정리

**Files:**
- Create: `BracketeerCore.tests/`, `BracketeerJDT.tests/`, `BracketeerCDT.tests/` — 각각 `META-INF/MANIFEST.MF`, `build.properties`, `pom.xml`, 테스트 클래스
- Modify: 루트 `pom.xml` (`<modules>` 3개 추가, surefire 설정), `BracketeerCore/src/bracketeer3/Activator.java` (`start()`)
- Modify: `.github/workflows/build.yml` (xvfb, 테스트 실행 확인)

**Interfaces:**
- Produces: 테스트 번들 규약. 이후 단계는 모든 테스트를 여기에 넣는다.
  - `Bundle-SymbolicName: bracketeer3.core.tests` / `bracketeer3.jdt.tests` / `bracketeer3.cdt.tests`
  - `Fragment-Host: bracketeer3.core` (각각 jdt, cdt)
  - `Import-Package: org.junit.jupiter.api;version="5.10.0"` (하한만)
  - 패키징 `eclipse-test-plugin`, 테스트 클래스 이름 `*Test`
  - Core 테스트는 UI 하네스 없이(`useUIHarness=false`), JDT·CDT 테스트는 UI 하네스로

- [ ] **Step 1: 테스트 작성** (지금 동작을 고정하는 특성 테스트, 결함 재현 아님)

```java
// BracketeerCore.tests: bracketeer3.common.HintTest
@Test void collapsesNewlineAndSurroundingSpaces() {
    assertEquals("a b", new Hint("type", 0, 1, "a\n   b").getTxt());
}
// BracketeerJDT.tests / BracketeerCDT.tests: BracketeerProcessorsFactoryTest
@Test void rejectsNonMatchingPart() {
    // Java/C 에디터가 아닌 IEditorPart(EditorPart 최소 하위 클래스)
    assertNull(new BracketeerProcessorsFactory().createProcessorFor(part, new Document("x")));
}
```

- [ ] **Step 2: Activator 정리** — `start()`의 `Display.getDefault()` 사용과 이후 Task 8의 UI 접근을 `PlatformUI.isWorkbenchRunning()`일 때만 하도록 감싼다. 워크벤치가 없으면 UI 관련 초기화를 건너뛰고 나머지는 그대로.
- [ ] **Step 3: surefire 설정** — 루트 pom에서 `failIfNoTests=false` 삭제, 정의되지 않은 `${ui.test.vmargs}`를 `-Xmx512m`로 정의(또는 `tycho.test.jvmArgs` 사용). `useUIHarness`/`useUIThread`는 JDT·CDT 테스트 pom에서만 켬.
- [ ] **Step 4: 실행**

Run: `mvn.cmd -B clean verify`
Expected: 세 테스트 번들 각각 `Tests run: 1, Failures: 0, Errors: 0`, `BUILD SUCCESS`.

- [ ] **Step 5: 일부러 실패시켜 확인** — `HintTest` 기대값을 `"a  b"`로 바꿔 실행 → `BUILD FAILURE`, `Failures: 1`. 되돌린다.
- [ ] **Step 6: CI** — 실행 명령을 `xvfb-run -a mvn -B clean verify`로, 실패 시 `**/target/surefire-reports/**` 아티팩트 업로드. 빌드 뒤 단계로 세 번들의 surefire 보고서(`BracketeerCore.tests/target/surefire-reports/` 등)가 모두 있고 각각 `tests=` 값이 1 이상인지 검사, 하나라도 없으면 실패.
- [ ] **Step 7:** 커밋 `Add test bundles with Tycho surefire`

### Task 7: 예전 설정 가져오기

**Files:**
- Create: `BracketeerCore/src/bracketeer3/preferences/LegacyPreferencesImporter.java`
- Modify: `BracketeerCore/src/bracketeer3/Activator.java` (`start()`)
- Test: `BracketeerCore.tests/src/bracketeer3/preferences/LegacyPreferencesImporterTest.java`

**Interfaces:**
- Produces:
  - `static final String LEGACY_NODE = "me.glindholm.plugin.bracketeer2.core";`
  - `static final String LEGACY_ANNOTATION_PREFIX = "me.glindholm.plugin.bracketeer2.unmatchedBracket.annotation.";`
  - `static final String NEW_ANNOTATION_PREFIX = "bracketeer3.unmatchedBracket.annotation.";`
  - `static final String DONE_KEY = "Legacy.ImportDone";`
  - `static boolean importIfNeeded(Preferences legacy, Preferences current, Preferences editors) throws BackingStoreException` (`org.osgi.service.prefs.Preferences`)
    - `current`에 `DONE_KEY`가 `"true"`면 아무것도 안 하고 `false`.
    - 아니면: `legacy`의 모든 키 중 `current`에 없는 것만 복사, `editors`에서 `LEGACY_ANNOTATION_PREFIX`로 시작하는 키를 `NEW_ANNOTATION_PREFIX`로 바꾼 이름으로(새 키가 이미 있으면 건너뜀) 복사, 그 뒤 `current`에 `DONE_KEY=true`를 쓰고 `current.flush()`, `editors.flush()`. 무엇이든 복사했으면 `true`, 아니면 `false`.
  - Activator `start()`: `importIfNeeded(InstanceScope.INSTANCE.getNode(LEGACY_NODE), InstanceScope.INSTANCE.getNode(PLUGIN_ID), InstanceScope.INSTANCE.getNode("org.eclipse.ui.editors"))`. 예외는 로그만, 시작을 막지 않음.

- [ ] **Step 1: 테스트 작성** (임시 노드 `InstanceScope.INSTANCE.getNode("bracketeer3.test." + UUID.randomUUID())` 아래에 `legacy`/`current`/`editors` 자식 노드, `@AfterEach`에서 `removeNode()`)

```java
@Test void copiesAllKeysWhenCurrentEmpty()           // legacy {"JDT.Surrounding.Enable":"false","CDT.Hints.Globals.ShowInEditor":"true"} → current에 둘 다, true
@Test void doesNotOverwriteExistingNewSettings()     // current {"JDT.Surrounding.Enable":"true"}, legacy 같은 키 "false" → current "true" 유지
@Test void copiesAnnotationPreferenceKeys()          // editors {"me.glindholm.plugin.bracketeer2.unmatchedBracket.annotation.color":"255,0,0"} → editors에 "bracketeer3.unmatchedBracket.annotation.color"="255,0,0"
@Test void marksDoneEvenWithoutLegacyData()          // 모두 비어 있음 → false, current에 DONE_KEY "true"
@Test void doesNotReimportAfterUserClearsSettings()  // 1회 가져오기 → current에서 DONE_KEY 외 모든 키 삭제(기본값 복원 흉내) → 다시 호출 false, current에 예전 키 없음
```

- [ ] **Step 2:** 실행해 실패 확인. Expected: 컴파일 실패(`LegacyPreferencesImporter` 없음).
- [ ] **Step 3:** 구현.
- [ ] **Step 4:** `mvn.cmd -B clean verify` → 5개 통과.
- [ ] **Step 5:** 커밋 `Import settings from the original Bracketeer2 once`

### Task 8: 원본과 동시 설치 안내

**Files:**
- Create: `BracketeerCore/src/bracketeer3/UpstreamConflictDetector.java`
- Modify: `BracketeerCore/src/bracketeer3/Activator.java`, `BracketeerCore/src/bracketeer3/preferences/messages.properties`(+ `Messages.java` 필드)
- Test: `BracketeerCore.tests/src/bracketeer3/UpstreamConflictDetectorTest.java`

**Interfaces:**
- Produces:
  - `static final List<String> UPSTREAM_BUNDLES = List.of("me.glindholm.plugin.bracketeer2.core", "<원작자판 Core 번들 이름>");` — 원작자판(chookapp) 이름은 구현 시 원작자 저장소의 MANIFEST에서 확인해 넣는다. 확인이 안 되면 gnl42판 하나만.
  - `static boolean isUpstreamPresent(Function<String, Integer> bundleStateBySymbolicName)` — 상태가 `Bundle.ACTIVE` 또는 `Bundle.STARTING`(지연 활성 대기 포함)인 원본이 있으면 `true`. `null`(없음)·`RESOLVED`·`INSTALLED`면 무시.
  - Activator `start()`: `true`이면 오류 로그에 경고 1건. `PlatformUI.isWorkbenchRunning()`이고 설정 키 `Upstream.WarningShown`이 `true`가 아니면, `PlatformUI.getWorkbench().getDisplay().asyncExec(...)`로 정보 대화상자 한 번 띄우고 키를 `true`로 저장.
  - 메시지 키 `UpstreamConflict_text`: "Bracketeer2 is also installed. Both plugins decorate the same editors, so brackets are highlighted twice. Uninstall one of them (Help > About > Installation Details)."

- [ ] **Step 1: 테스트 작성**

```java
@Test void activeUpstreamDetected()      // gnl42 번들 → Bundle.ACTIVE : true
@Test void lazyStartingUpstreamDetected() // → Bundle.STARTING : true
@Test void absentIsIgnored()              // 모두 null : false
```

- [ ] **Step 2:** 실패 확인 → **Step 3:** 구현 → **Step 4:** `mvn.cmd -B clean verify` 3개 통과
- [ ] **Step 5:** 커밋 `Notify when the original Bracketeer2 is also installed`

### Task 9: 설치 확인과 PR

- [ ] **Step 1:** 새 폴더·새 작업 공간에 이번 빌드 zip 설치, Task 2의 설치 점검표 1~7 확인, 기준과 비교해 `stage0-baseline.md`에 열 추가.
- [ ] **Step 2: 설정 가져오기** — 작업 공간의 `.metadata/.plugins/org.eclipse.core.runtime/.settings/`에 기준 설치 때 바꿔 둔 `me.glindholm.plugin.bracketeer2.core.prefs`(그리고 눈금자 표시 색을 바꿨다면 `org.eclipse.ui.editors.prefs`)를 넣고 실행 → Bracketeer3 설정 화면과 General → Editors → Text Editors → Annotations의 해당 항목에 같은 값. Restore Defaults 후 재시작 → 기본값 유지(예전 값이 다시 안 살아남).
- [ ] **Step 3 (선택): 동시 설치 안내** — 원본 Bracketeer2도 설치 → 재시작 시 안내 한 번, 다음 재시작에는 안 뜸.
- [ ] **Step 4:** 사용자 확인 후 push, CI 성공 확인, PR(`stage0b-tests` → `main`). 본문에 점검 결과와 Task 6 Step 5의 "일부러 실패" 결과. 합치기는 사용자.
