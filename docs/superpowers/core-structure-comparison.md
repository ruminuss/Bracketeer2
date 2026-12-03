# Core 구조 비교: 지금(2.0) vs 1단계 개선 후

1단계 "Core 구조 개선"이 무엇을 바꾸는지 그림으로 정리한다. 설계 근거: [specs/2026-12-02-stabilization-design.md](specs/2026-12-02-stabilization-design.md) 1단계, 문제 목록: [../REVIEW.md](../REVIEW.md) Core-1~6.

> 이 문서는 **아직 구현 전**인 계획을 설명한다. "개선 후" 그림은 설계 문서의 목표 구조이며, 실제 코드는 1단계에서 바뀐다.

## 한눈에 보기

| | 지금 (2.0) | 개선 후 (1단계) |
| --- | --- | --- |
| 처리 실행 | 손으로 만든 `ProcessingThread`, 250ms 대기 루프 | 문서마다 Eclipse `Job` 하나, `cancel()` 후 지연 `schedule()` |
| 처리 실패 | 같은 문서에서 250ms마다 끝없이 재실행 (Core-3) | 완료 / 문서 변경으로 취소 / 실패를 구분, 실패는 로그 한 번 후 다음 편집까지 대기 |
| 화면 갱신 | 처리 스레드가 `rebuild()`로 그리기 목록을 직접 변경 (Core-1) | 결과를 불변 스냅샷으로 만들어 UI 스레드에서 한 번에 적용 |
| 닫힌 에디터 | 해제된 위젯에 다시 그리기 예약 → 예외 (Core-2) | `asyncExec` 안에서 위젯 해제 여부 확인 |
| 리스너 | 일반 `LinkedList`를 여러 스레드가 사용, 등록 전에 처리 시작 (Core-4) | `CopyOnWriteArrayList`, 리스너 등록 뒤 처리 시작 |
| 동시 실행 | 처리 스레드 두 개가 겹칠 수 있음, 공유 플래그가 `volatile` 아님 (Core-6) | 문서별 스케줄링 규칙으로 같은 문서 작업은 하나만 |
| 정리 | 위치 카테고리·보정기·마커가 남음 (Core-5, 9) | 해제 시 모두 제거, 컨테이너마다 고유 카테고리 |

## 1. 처리 흐름

### 지금 (2.0)

```mermaid
sequenceDiagram
    participant UI as UI 스레드 (에디터)
    participant T as ProcessingThread
    participant P as 처리기 (JDT/CDT)
    participant H as BracketsHighlighter

    UI->>T: documentChanged()
    loop 250ms마다 확인
        T->>P: process(문서)
        alt 성공
            P-->>T: 결과를 컨테이너에 직접 기록
        else 예외 / 스스로 취소
            P-->>T: reRun = true 그대로
            Note over T,P: 문서가 안 바뀌어도 다시 실행 (Core-3)
        end
    end
    T->>H: containerUpdated() → rebuild()
    Note over T,H: 처리 스레드에서 그리기 목록 변경 (Core-1)
    UI->>H: paintControl()이 같은 목록을 잠금 없이 읽음
    Note over UI,H: ConcurrentModificationException, 반쯤 만든 목록
```

### 개선 후 (1단계)

```mermaid
sequenceDiagram
    participant UI as UI 스레드 (에디터)
    participant J as 문서별 Job
    participant P as 처리기 (JDT/CDT)
    participant H as BracketsHighlighter

    UI->>J: documentChanged() → cancel() + schedule(지연)
    Note over UI,J: 연속 입력은 한 번의 처리로 합쳐짐
    J->>P: process(문서, IProgressMonitor)
    alt 완료
        P-->>J: 결과
        J->>J: 불변 스냅샷 생성 (괄호 쌍, 짝 없는 괄호, 힌트)
        J->>UI: display.asyncExec(스냅샷 적용)
        UI->>H: 위젯이 살아 있으면 그리기 목록 교체 + redraw
    else 문서 변경으로 취소
        J-->>UI: 결과 버림, 새 Job이 다시 처리
    else 실패 (예외)
        J-->>UI: 로그 한 번, 오래된 강조 정리, 다음 편집까지 재시도 안 함
    end
```

## 2. 스레드별 책임

### 지금 (2.0)

```mermaid
flowchart LR
    subgraph BG[처리 스레드]
        A[process] --> B[컨테이너 기록]
        B --> C[rebuild: 그리기 목록 변경]
        C --> D[마커·주석 모델 변경]
    end
    subgraph UIT[UI 스레드]
        E[편집] --> F[paintControl: 목록 읽기]
        G[마우스 hover: 목록 읽기]
    end
    E -.->|documentChanged| A
    C <-.->|같은 목록을 동시에 접근| F
    C <-.-> G
```

### 개선 후 (1단계)

```mermaid
flowchart LR
    subgraph BG[Job 작업자]
        A[process] --> B[불변 스냅샷]
    end
    subgraph UIT[UI 스레드 전용]
        E[편집] --> J[Job 예약]
        S[스냅샷 적용: 그리기 목록 교체] --> F[paintControl]
        S --> M[마커·주석 모델 변경]
        S --> G[마우스 hover]
    end
    J -.-> A
    B -->|asyncExec| S
```

그리기 목록은 UI 스레드에서만 바뀌고 읽힌다. 그래서 의미 없는 `synchronized` 블록을 지울 수 있다.

## 3. 실패할 때 (Core-3)

```mermaid
stateDiagram-v2
    direction LR
    state "지금 (2.0)" as Old {
        [*] --> 처리중
        처리중 --> 처리중: 예외 / 취소 → 250ms 뒤 다시
        처리중 --> 완료: 성공
    }
    state "개선 후" as New {
        [*] --> 처리
        처리 --> 반영: 완료
        처리 --> 대기: 실패 (로그 1회)
        처리 --> 처리: 문서 변경으로 취소
        대기 --> 처리: 다음 편집
    }
```

## 4. 사용자가 느끼는 차이

| 상황 | 지금 | 개선 후 |
| --- | --- | --- |
| 처리기가 늘 실패하는 파일을 열어 둠 | CPU를 계속 쓰고 오류 로그가 쌓임 | 로그 한 번, CPU ≈ 0 |
| 빠르게 타이핑 | 가끔 그리기 중 예외, 강조가 깜박일 수 있음 | 입력이 합쳐져 처리 1회, 강조는 편집을 따라 움직이고 사라지지 않음 |
| 처리 중에 에디터 닫기 / Eclipse 종료 | 오류 로그, 처리 스레드가 예외로 끝남 | 결과가 버려지고 오류 없음 |
| 같은 파일을 에디터 두 개로 열기 | 강조 위치가 두 번 밀려 어긋남 | 정상 |
| 에디터를 여닫기 반복 | 위치 보정기·마커가 쌓임 (메모리 누수) | 해제 시 정리 |
| 강조 반응 속도 | 마지막 입력 후 250~500ms | 같거나 더 빠름 (기준 + 50ms 이내가 관문) |

## 5. "더 좋아졌다"를 어떻게 판단하나

설계 문서의 "구조 개선 판단 기준"을 그대로 따른다. 요약:

1. **옛 코드에서 먼저** 동작 테스트 1~8과 속도 측정을 돌려 기준표를 남긴다.
2. 구조를 바꾼 뒤 같은 테스트·측정을 다시 돌린다.
3. 필수 관문 다섯 가지를 모두 통과해야 합친다.

| 관문 | 확인 방법 |
| --- | --- |
| 스레드 정확성 | 리스너 통지·그리기 목록 변경이 UI 스레드에서만 (테스트 1) |
| 실패 동작 | 늘 실패하는 처리기의 실행 횟수가 유한 (테스트 2, 3) |
| 누수 | 열기·해제 50번 뒤 보정기·카테고리·마커 수가 기준과 같음 (테스트 5, 8) |
| 체감 동일성 | 처리 사이에도 강조가 편집을 따라가고, 다시 처리하는 동안 사라지지 않음 (테스트 6, 7) |
| 반응 속도 | 마지막 입력→화면 반영 중앙값 ≤ 기준 + 50ms, UI 스레드 사용 p95 ≤ 10ms, 5초 연속 입력에 처리 1회 이하 |

결과는 옛 코드와 새 코드 두 열로 `docs/`에 기록한다.

## 6. 조심할 점

- 지금 백그라운드에서 하던 `rebuild()`, 힌트 거르기, 마커 생성이 UI 스레드로 온다. 1만 줄 파일에서 UI 스레드 사용 시간(U)을 측정해 감시한다.
- 스케줄링 규칙은 리소스 규칙이 아니라 문서마다의 전용 규칙을 쓴다. 리소스 규칙이면 워크스페이스 빌드 뒤에 막힌다.
- `Job.cancel()`은 기다리지 않는다. 해제한 뒤에도 실행 중인 작업이 결과를 넘길 수 있으므로, 적용할 때 세대 번호와 위젯 해제 여부를 확인한다.
