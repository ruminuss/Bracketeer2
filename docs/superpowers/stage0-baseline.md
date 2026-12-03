# 0단계 설치 점검 기록

이름 변경 전(기준)과 후의 설치 결과를 같은 방법으로 확인해 비교한다. 계획: [plans/2026-12-02-stage0-foundation.md](plans/2026-12-02-stage0-foundation.md) Task 2·5·9.

## 환경

- 테스트용 Eclipse: `E:\opt\eclipse-bracketeer-test\eclipse` (C/C++ 2026-09 패키지 복사본 + JDT 3.20.700 추가). 원래 설치에 있던 다른 회사 플러그인(`com.genuitec.*`)이 함께 들어 있다 — 모든 점검을 같은 Eclipse로 하므로 비교에는 영향 없음.
- 점검마다 새 작업 공간을 쓴다.

## 점검 절차

1. PowerShell에서 실행 (작업 공간 이름은 점검마다 바꾼다: `ws-baseline`, `ws-renamed`, `ws-final`):

   ```powershell
   & 'E:\opt\eclipse-bracketeer-test\eclipse\eclipse.exe' -data 'E:\tmp\ws-baseline'
   ```

2. Help → Install New Software → Add… → Archive… → 아래 zip 선택 → 이름 칸은 비워도 됨 → Add
   - 기준: `E:\tmp\BracketeerSite-2.0.0-SNAPSHOT.zip` (b3059fa에서 다시 빌드한 사본. 빌드 폴더의 원본은 clean 때 지워짐)
   - 이름 변경 후: `D:\workspace\bracketeer2\fork\BracketeerSite\target\BracketeerSite-1.0.0-SNAPSHOT.zip` (기능 이름이 "Bracketeer3 …"로 보여야 함)
   - "Group items by category"를 끄면 기능 3개가 보인다. 모두 선택 → Next → 라이선스 동의 → Finish → "서명되지 않은 콘텐츠" 경고에서 Install Anyway → 재시작
3. 시험 프로젝트 만들기
   - File → New → Java Project → 이름 `jtest` → Finish. `src`에 클래스 `T` 생성 후 아래 Java 코드 붙여넣기
   - File → New → C/C++ Project → C++ Managed Build (또는 Empty Project) → 이름 `ctest` → Finish. 파일 `t.cpp` 생성 후 아래 C++ 코드 붙여넣기
   - 힌트 최소 줄 수 낮추기: 기본값은 **15줄 이상인 블록에만** 닫는 괄호 힌트를 표시한다(`PreferencesInitializer.java:55`, `MIN_LINES_DISTANCE = 15`). 시험 코드 블록은 짧으므로, Preferences → General → Editors → Bracketeer → Hints에서 JDT·CDT 탭 각각 기본(Default) 힌트의 최소 줄 수를 **1**로 바꾸고 Apply. (이 변경은 8번 "예전 설정 가져오기" 확인용 값으로도 쓴다.)
4. 아래 점검표를 하나씩 확인하고 결과 칸에 O / X / 관찰 내용을 적는다.
5. Window → Show View → Other → General → Error Log에서 Bracketeer 관련 항목 확인.

### 시험용 Java 코드

```java
import java.util.List;

public class T {
    int sum(List<Integer> xs) {
        int s = 0;
        for (int x : xs) {
            if (x > 0) {
                s += x;
            } else {
                break;
            }
        }
        while (s > 100) {
            s -= 10;
        }
        return s;
    }

    void unmatched() {
        int a = (1 + 2;
    }
}
```

### 시험용 C++ 코드

```cpp
#include <vector>

int sum(const std::vector<int>& xs) {
    int s = 0;
    for (int i = 0; i < (int) xs.size(); i++) {
        if (xs[i] > 0) {
            s += xs[i];
        } else {
            break;
        }
    }
    while (s > 100) {
        s -= 10;
    }
    return s;
}

void unmatched() {
    int a = (1 + 2;
}
```

(파일 끝 쪽 `(1 + 2;`는 짝 없는 괄호 확인용. 화면 밖 `{` 팝업 확인은 `sum` 함수 위에 빈 줄을 많이 넣거나 창을 작게 해서 여는 `{`가 안 보이게 한 뒤 닫는 `}`에 마우스를 올린다.)

## 점검표

| # | 항목 | 기준 (2.0.0, 이름 변경 전) | 이름 변경 후 | 최종 (테스트·이전 지원 후) |
| --- | --- | --- | --- | --- |
| 1 | Help → About → Installation Details에 Core·JDT·CDT 기능 3개 (표시 이름 기록) | OK | OK (Bracketeer3 / JDT support / CDT support, 분류 하나로 통합) | OK |
| 2 | Preferences → General → Editors 아래 Bracketeer 페이지 3개가 열림, 각 페이지에서 F1 도움말 | OK | OK | OK |
| 3a | Java: 커서를 `if` 안에 두면 감싼 괄호 쌍들이 색으로 강조 | OK | OK | OK |
| 3b | Java: 닫는 `}` 뒤 회색 힌트 (`for`, `if`, `while`, 메서드 이름) | OK (최소 줄 수 1로 낮춘 뒤. 기본 15에서는 `class T`에만 표시 — 정상 동작) | OK (최소 줄 수 1) | OK |
| 3c | Java: `(1 + 2;`의 `(`가 짝 없음으로 강조되고 왼쪽·오른쪽 눈금자에 표시 | OK | OK | OK |
| 4a | C++: 3a와 같음 | OK | OK | OK |
| 4b | C++: 3b와 같음 | OK (최소 줄 수 1로 낮춘 뒤) | OK (최소 줄 수 1) | OK |
| 4c | C++: 3c와 같음 | OK | OK | OK |
| 5 | 툴바 토글 버튼 3개 동작, Ctrl+[ 다음 Ctrl+S(주변 괄호), Ctrl+[ 다음 Ctrl+H(힌트) | 툴바 버튼 안 보임, 단축키는 동작 | OK — 툴바 버튼 3개 보임 (코어 jar에 icons/ 누락 수정, b78465b) | OK |
| 6 | 닫는 `}`에 마우스를 올리면 화면 밖 `{` 줄 팝업 | OK | OK | OK — Java·C++ 모두 에디터 맨 위 3줄 띠로 뜸 (Java는 JDT 자체 툴팁도 같이 뜸). 주의: `}` 옆에 힌트가 있으면 설계상 팝업을 안 띄우고("Unless there is a hint"), "Show matching pairs … near the hover point"를 끄면 팝업도 조용히 실패하며 Error Log에 오류가 쌓임 — 원본부터 있던 결함, 1단계 과제 |
| 7 | Error Log에 Bracketeer 관련 오류 없음 (있으면 메시지 기록) | OK | OK (아이콘 오류 해결 후. 남은 항목은 다른 플러그인 것) | OK (Bracketeer3 관련 항목 없음. 남은 항목은 CDT 컴파일러 없음·다른 플러그인·지워진 2.0.0 사이트 등록) |
| 8 | (최종만) 예전 설정 가져오기: Task 9 Step 2 | — | — | OK — ws-final에서 최소 줄 수 1이 넘어옴, Restore Defaults 후 재시작해도 15 유지 (`Legacy.ImportDone=true`만 남음) |
| 9 | (최종만, 선택) 원본과 함께 설치 시 안내 한 번 | — | — | OK — 안내 창 한 번, Error Log에 `bracketeer3.core` 경고 1건 |
