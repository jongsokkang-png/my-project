# 작업 안내 (Claude용)

사용자는 개발자가 아니며 한국어를 쓴다. 쉬운 한국어로 설명하고, 결과물은 바로 설치할 수 있는 파일로 전달한다. 주 기기는 Galaxy Z Fold(펼친 화면·접은 화면 모두 고려)와 Windows 11 PC다.

## 구성
- `livecaption-ke/android` Kotlin, 라이브러리 뷰만 사용. 한국어 sherpa-onnx, 영어 Vosk. 음성 모델은 앱 첫 실행 때 내려받음(`ModelManager.kt`)
- `livecaption-ke/windows` C# WPF, .NET Framework 4.8. `build.ps1`이 Windows 내장 컴파일러(C# 5 문법까지만)로 빌드. Windows에서만 빌드 가능
- `cellcalc/android` Kotlin + Compose. `core/`는 안드로이드에 의존하지 않는 순수 계산 코드이므로 PC판을 만들 때 재사용
- `twinfile/android` Java. APK에서 복원한 코드(`Cloud`, `CloudActivity`, `FileOps`, `Json`, `Opener`, `ViewerActivity`)는 변수 이름이 기계적이다

## 빌드
JDK 21(17도 가능), Android SDK platform 35 필요. `dl.google.com` 접속이 되어야 한다.
```
cd <앱>/android && ./gradlew testDebugUnitTest assembleRelease
```
결과: `app/build/outputs/apk/release/app-release.apk`

## 업데이트 규칙
- 매번 `versionCode`를 올리고 `versionName`, README 표를 함께 고친다
- `applicationId`는 바꾸지 않는다(바꾸면 다른 앱으로 설치됨)
- 기존 앱 위에 업데이트하려면 **이전과 같은 서명 키**가 필요하다. 전달 전 `apksigner verify --print-certs`로 아래 값과 비교한다

| 앱 | applicationId | 서명 인증서 SHA-256 |
|---|---|---|
| LiveCaption KE | com.livecaption.ke | 2099b789286d3c628cc19295474d143d1de8d5523567a4ca1e2dadc5d2cff5e2 |
| 셀계산기 | com.cellcalc.app | a66d777fddf44d284db94bd7cba5b8c8cfc2b59fd1acaba4062562edd28a2fa7 |
| TwinFile X | app.twinfile.xp | 2057508f734241655462d4f09d33e936244162f77cfb35162b781e683ab62118 |

## 비밀 정보 (절대 커밋 금지, .gitignore에 있음)
각 `android/` 폴더에 직접 넣는다. 사용자가 보관 중인 "앱_비밀키" ZIP에 들어 있다.
- `keystore.properties` + `*.jks` 서명 키
- `twinfile/android/secrets.properties` (`GOOGLE_ID`, `GOOGLE_SECRET`, `MS_ID`) 클라우드 로그인 키. 없으면 앱에서 직접 입력하는 방식으로 동작

## 알려진 사항
- 셀계산기 1.0.0은 사라진 임시 키(7e342060…)로 서명됐다. 다음 버전은 새 키를 쓰므로 **한 번만** 기존 앱을 지우고 설치해야 한다(계산 기록이 지워짐을 먼저 알릴 것)
- LiveCaption KE PC판은 두 갈래로 나뉘어 있었다. 10월의 v1.2에는 하이브리드 번역·용어집·OpenAI 요금 추적이 있었지만, 여기 있는 12월 10일판(마이크 수정)에는 없다. v1.2의 해당 변경 내용은 `livecaption-ke/docs/pc-v1.2-변경기록.md`
- LiveCaption KE 안드로이드 소스는 작업 기록에서 복원했다. 원본 폴더와 서명 키(`android/app/release.jks`)는 사용자 PC에 있다
