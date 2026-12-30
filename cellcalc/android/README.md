# 셀계산기 (CellCalc)

엑셀처럼 **한 줄 수식**으로 사칙연산을 하는 안드로이드 계산기입니다.
공학용 기능은 빼고 사칙연산·생활 계산에 집중했으며, **거리 · 넓이 · 환율** 변환을 함께 제공합니다.

## 주요 기능

### 계산기 (엑셀식 한 줄 수식)
| 기능 | 예시 |
|---|---|
| 괄호 ( ) [ ] { } 혼용, 깊이별 색상 표시 | `{[(1+2)×3]+4}÷2` |
| 괄호 자동 닫기 (엑셀처럼) | `SUM(1,{2+3` → `=` → `SUM(1,{2+3})` |
| 엑셀 함수 | `SUM` `AVERAGE`(`AVG`) `MIN` `MAX` `PRODUCT` `ROUND` `ROUNDUP` `ROUNDDOWN` `INT` `ABS` `MOD` `SQRT` `POWER` |
| 곱셈 기호 생략 | `2(3+4)` = 14 |
| 이전 결과 / 기록 참조 (셀 참조처럼) | `ANS×1.1`, `#3+#5` |
| 정확한 소수 계산 (34자리) | `0.1+0.2` = 0.3 |
| 퍼센트 방식 선택 | 엑셀식 `100+10%`=100.1 / 계산기식 =110 |
| 실시간 결과 미리보기, 천 단위 구분 기호, 소수 자릿수 설정 | |
| 빠른 계산 | 부가세 포함(×1.1), 공급가(÷1.1), 부가세액(÷11), ±10%, 반올림, 천원 절사, x², 1/x |
| 선택 영역 감싸기 | 수식 일부 선택 후 `SUM` 누르면 `SUM(선택부분)` |
| 커서 편집 | 수식을 터치해 커서 이동, ◀ ▶ 버튼, ⌫ 길게 = 전체 삭제 |
| 결과 복사 / 수식 복사 / 공유 | |

### 계산 기록
- 날짜별 목록, `#번호` 부여, 검색(수식·결과·메모), 메모 달기
- 탭하면 수식 다시 불러오기, 결과값 입력, `#번호` 참조 입력, 복사, 삭제

### 거리 / 넓이 / 환율
- 입력칸에 `3+4.5` 같은 수식 사용 가능, 모든 단위로 동시 변환
- 거리: mm, cm, m, km, 인치, 피트, 야드, 마일, 해리, 자, 간, 리
- 넓이: m², **평**, cm², km², 아르, 헥타르, 단보, 정보, ft², yd², in², 에이커, mi² / **가로×세로**로 면적 계산
- 환율: 25개 통화, 즐겨찾기, 행을 누르면 그 통화를 기준으로 전환
  - 환율 출처: [open.er-api.com](https://www.exchangerate-api.com/docs/free) (무료, 하루 1회 갱신, 매매기준율 근사치)
  - 마지막 환율을 저장해 두어 오프라인에서도 사용 (첫 실행 시 오프라인이면 참고용 예시 환율 표시)

## 빌드 방법

### Android Studio
1. Android Studio (Ladybug 이상)에서 `CellCalc` 폴더 열기
2. Gradle 동기화 후 ▶ Run (갤럭시 기기를 USB 디버깅으로 연결)

### 명령줄
```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # 계산 엔진 단위 테스트
```

### GitHub Actions
저장소에 올리면 `.github/workflows/build.yml` 이 테스트 후 APK 를 빌드해 Artifacts 로 올려 줍니다.

- 최소 Android 8.0 (API 26), Target API 35
- Kotlin 2.0 · Jetpack Compose · Material 3

## 구조
```
app/src/main/java/com/cellcalc/app/
├─ core/   계산 엔진(ExpressionEvaluator), 수식 보조(괄호·구분기호), 단위·통화 정의 — 안드로이드 의존성 없음
├─ data/   계산 기록·설정·환율 저장소 (SharedPreferences, HttpURLConnection)
└─ ui/     Compose 화면 (계산기, 기록, 거리, 넓이, 환율) 과 ViewModel
```
