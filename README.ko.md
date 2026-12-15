# Acortube Mobile

[English](README.md) | **한국어**

**yt-dlp 기반 안드로이드 유튜브 다운로더 (휴대폰 화면 전용)**

유튜브 앱에서 영상을 Acortube으로 공유하고 화질과 포맷을 고르면 휴대폰에서 바로 받아요. PC가 필요 없어요.
[Acortube](https://github.com/acortube/Acortube) (Windows)의 안드로이드 버전이에요.

## 설치하기

**[Releases](https://github.com/acortube/Acortube-Mobile/releases/latest)에서 최신 APK를 받으세요.** 안드로이드 7.0 이상이에요.

| 파일 | 어디에 |
|---|---|
| `Acortube-<버전>-Android-arm64.apk` | **거의 모든 휴대폰** (64비트) |
| `Acortube-<버전>-Android-armv7.apk` | 아주 오래된 32비트 휴대폰 전용 |

1. 휴대폰에서 APK를 받아 열어요.
2. '출처를 알 수 없는 앱 설치'를 물으면 브라우저나 파일 앱에 허용해 주세요.
3. 새 버전은 지우지 말고 그대로 덮어 설치하면 돼요.

## 사용법

1. 유튜브 앱에서 **공유 → Acortube**을 누르거나, 링크를 복사한 뒤 빨간 **[링크 붙여넣기]**를 눌러요.
2. 영상 카드에서 골라요:
   - **영상 / 오디오**
   - **화질** (오디오는 **음질**), 예상 크기와 함께
   - **포맷**: MP4, MKV, WebM / MP3, M4A, Opus, FLAC
   - **저장 위치**: `Download/Acortube`(기본), `Download`, `Documents/Acortube`, Download 안의 다른 폴더
   - **자막/더빙**: 그 영상에 있는 자막(영상에 넣기 또는 `.srt`)과 다른 언어 음성 트랙
   - **태그**: 제목, 아티스트, 앨범, 연도, 표지. 제목("아티스트 - 곡명")에서 자동으로 채우고, 끄면 깨끗한 파일
3. **[다운로드]**를 눌러요. **바로 받기**를 켜 두면 링크를 불러오자마자 시작해요.

- 화면을 꺼도 계속 받고, 진행률은 알림에 보여요.
- 다 받은 파일은 갤러리와 음악 앱에서 바로 보여요. 누르면 열리고, 공유도 돼요.
- 재생목록은 받을 영상을 고를 수 있고, 폴더로 묶을 수 있어요.
- yt-dlp, 파이썬, FFmpeg가 앱 안에 들어 있어요. yt-dlp는 하루에 한 번 스스로 업데이트해요 (설정에서 직접도 가능).
- 한국어와 English를 지원해요. 시스템 언어를 따르거나 설정에서 고를 수 있어요.

### 구독 (자동 백업)

유튜브 채널이나 재생목록을 구독하면, 새 영상이 올라올 때 자동으로 받아요.

1. **구독** 탭에 채널(`@이름`)·재생목록 주소를 넣거나, 받기 탭에서 채널·재생목록을 불러온 뒤 **[구독하기]**를 눌러요.
2. 처음에 받을 범위를 골라요: 앞으로 올라오는 영상만(기본), 최근 5개도, 지금 있는 것 모두(채널은 최근 30개까지). 쇼츠·지난 라이브는 뺄 수 있어요.
3. 구독할 때 카드에서 고른 설정으로, 구독마다 따로 폴더(예: `Download/Acortube/NASA`)에 받아요. 나중에 구독 메뉴 → **지금 받기 설정으로 바꾸기**로 바꿀 수 있어요.

- 앱을 닫아도 백그라운드에서 확인해요. 기본은 3시간마다(설정에서 1~24시간), **Wi-Fi에서만**이에요. 새 영상을 찾으면 알림으로 알려 줘요.
- 한 번 본 영상은 다시 받지 않아요.
- 화면이 꺼져 있을 때도 끝까지 받으려면 구독 탭의 **[허용하기]**로 배터리 최적화에서 Acortube를 빼 주세요. 그래도 안드로이드가 배터리를 아끼려고 확인을 조금 늦출 수 있어요.

### 문제가 생기면

| 상황 | 해결 방법 |
|---|---|
| "봇 확인" 오류 | VPN(Cloudflare WARP 등)을 끄거나, 와이파이와 모바일 데이터를 바꿔 보세요 |
| 403 오류, 갑자기 안 받아짐 | 유튜브가 바뀐 경우가 많아요. 설정 → **yt-dlp 업데이트** |
| 갤러리에서 영상이 안 열림 | 설정에서 **휴대폰 호환 영상 (H.264)**을 켜고 다시 받으세요 |
| 다운로드 실패 | 항목을 누르면 이유가 보여요. **다시 시도**하거나 **로그 복사** |

## 빌드하기

```
./gradlew assembleRelease
```

Android SDK 35와 JDK 17 이상이 필요해요. CPU 종류마다 APK가 하나씩 만들어져요 (`arm64-v8a`, `armeabi-v7a`, `x86_64`).
서명된 릴리스 빌드를 하려면 `settings.gradle.kts` 옆에 `keystore.properties`를 만들어요:

```
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

없으면 디버그 키로 서명돼요.

## 구조

```
app/src/main/java/io/github/formathyun/acortube/
  MainActivity.kt        화면, 공유로 받은 링크, 권한
  MainViewModel.kt       링크 불러오기, 영상 카드, 바로 받기
  Engine.kt              yt-dlp / FFmpeg 준비와 업데이트 (youtubedl-android)
  Downloads.kt           다운로드 목록, 목록 저장
  DownloadService.kt     포그라운드 서비스와 알림
  Options.kt             다운로드 옵션 → yt-dlp 인자 (PC 판과 같은 규칙)
  Models.kt              영상·재생목록 정보 해석
  Tags.kt                태그 추측 ("아티스트 - 곡명")
  Errors.kt              yt-dlp 오류 → 알기 쉬운 안내
  Settings.kt            고른 값 저장
  Subscriptions.kt       채널·재생목록 구독 (PC 판과 같은 규칙)
  SubsWorker.kt          백그라운드 확인 (WorkManager)
  ui/                    Jetpack Compose 화면
app/src/main/res/values(-ko)/strings.xml   영어 / 한국어 글
app/src/test/            단위 테스트 (./gradlew test)
```

## 라이선스

Acortube Mobile 코드는 [MIT 라이선스](LICENSE)예요.
APK에는 GPL-3.0인 [youtubedl-android](https://github.com/yausername/youtubedl-android)가 들어 있어서, 배포되는 APK 전체는 GPL-3.0 조건을 따라요. 자세한 내용은 [NOTICE.md](NOTICE.md)에 있어요.
저장할 권리가 있는 콘텐츠만 받아 주세요.
