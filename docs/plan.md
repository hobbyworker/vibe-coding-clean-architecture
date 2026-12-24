# 구현 계획

`spec/`에 적힌 앱을 1단계부터 순서대로 만든다. 한 단계는 한 세션에서 끝낸다. 동작은 `spec/`이 정하고, 이 문서는
순서와 완료 기준만 정한다. 둘이 다르면 `spec/`을 따른다.

## 진행

- [x] 0. 명세 확정
- [x] 1. 서버 domain, data
- [x] 2. 서버 web, container
- [x] 3. 앱 domain
- [x] 4. 앱 data: 로컬
- [x] 5. 앱 data: 원격과 동기화
- [x] 6. 앱 presentation
- [x] 7. 앱 화면과 연결
- [x] 8. 전체 확인

## 모든 단계에서

시작할 때
1. `CLAUDE.md`, `spec/README.md`, `spec/scenarios.md`, 만들 레이어의 `.claude/rules/*.md`와 `tests.md`를 읽는다.
   서버와 원격 단계는 `spec/openapi.yaml`도 읽는다.
2. 앞 단계가 위에 체크되어 있는지 보고, `mise run ci`가 아래 표대로 나오는지 확인한다.

끝낼 때
1. 그 단계의 "끝" 항목을 모두 확인하고 `mise run ci` 결과를 보여 준다.
2. 위에 체크하고, 다음 단계가 알아야 할 것이 생겼으면 그 단계에 한두 줄로 적는다.

| 끝낸 단계 | `mise run ci`에서 기대하는 결과 |
|---|---|
| 0 | `test:server`에서 멈춤: `src/todo_server/__init__.py`가 없음 |
| 1 | `test:api`에서 멈춤: `create_app`이 없음 |
| 2 | `test:app`에서 멈춤: `android/app/src/main/AndroidManifest.xml`이 없음 |
| 3–8 | 전부 통과 |

ci는 처음 실패한 작업에서 멈춘다. 표와 다른 실패가 있으면 끝난 것이 아니다. 명세에 없는 동작이 필요하면 코드로 정하지
말고 명세 변경을 제안한 뒤 답을 기다린다.

## 1. 서버 domain, data

만들 것: `server/src/todo_server/__init__.py`, `domain/`, `data/`, `server/tests/`

- `domain/`: `Todo`와 제목 규칙, 제목이 틀렸을 때의 오류 `InvalidTitle`, `AcceptChanges`, `GetChanges`, 저장소 계약
  `TodoStore`(`domain/store.py`).
- `data/`: `SqliteTodoStore`. 표준 라이브러리 `sqlite3`를 쓴다.
- 제목의 공백 25자는 직접 나열한다. `str.strip()`은 U+001C–U+001F도 지우므로 인자 없이 쓰지 않는다.
- 한 요청의 변경은 한 트랜잭션으로 저장하고, revision도 그 안에서 매긴다. 요청이 동시에 와도 revision이 겹치면 안 된다.
- `GetChanges`의 목록과 `latestRevision`은 한 트랜잭션에서 읽는다. 따로 읽으면 그 사이의 변경을 앱이 영영 놓친다.
- FastAPI는 요청을 여러 스레드에서 처리하므로 SQLite 연결을 스레드 사이에 그냥 나눠 쓰지 않는다.

끝
- `mise run test:server` 통과. 제목: 200자와 201자(한글, 이모지), 공백 25자 모두 제거, U+001F와 U+200B 유지.
- 저장소: revision 증가, 같은 id 전체 교체, 한 요청 안의 같은 id 두 번, 제목 하나가 틀리면 아무것도 저장 안 됨, 삭제 유지,
  파일 DB를 다시 열어도 유지.
- 처음 실행할 때 생기는 `server/uv.lock`은 저장소에 넣을 파일이다.

## 2. 서버 web, container

만들 것: `web/`, `container.py`, `server/tests/`의 시나리오 테스트

- `container.py`에 `create_app()`(인자 없는 팩토리)와 `main()`이 있어야 한다. `tools/api_test.py`와 `server/pyproject.toml`이
  이 이름을 쓴다. DB 경로는 `TODO_DB`(기본 `server/todo.db`), 포트는 `PORT`(기본 8000), 주소는 127.0.0.1.
- `web`은 `data`를 import하지 않는다. `container.py`가 연결한다.
- `spec/README.md`의 Server 절에 적힌 요청 형식을 그대로 검사한다. FastAPI 기본 오류(422)가 밖으로 나가면 안 되고, 모두
  400과 `openapi.yaml`의 `Error` 형식이다. 형식 검사를 요청 전체에 먼저 하고, 그다음이 제목 규칙이다.
- 틀리기 쉬운 곳: 자동 형 변환(`"yes"`, `1`), 유니코드 숫자(정규식은 `\d` 대신 `[0-9]`), `since` 중복, 짝 없는 서로게이트,
  UTF-8이 아닌 본문, UTC로 바꾸면 1–9999년을 벗어나는 시각, 밀리초 아래 자리(반올림하지 않고 버림).
- 응답의 `updatedAt`은 항상 밀리초 세 자리와 `Z`로 쓴다.

끝
- `test_s01_…`부터 `test_s11_…`까지 시나리오마다 한 개씩, 테스트마다 빈 DB로 통과(`mise run test:server`).
- 추가 테스트 통과: 500개는 받고 501개는 거부, `charset=utf-8` 허용, 다른 형식이나 없는 `Content-Type`은 400, 소수 자리 버림,
  틀린 형식과 틀린 제목이 함께 있으면 `invalid_request`.
- `mise run test:api` 통과. `spec/api-tests`는 고치지 않는다.

## 3. 앱 domain

만들 것: `android/domain/src/{main,test,testFixtures}/kotlin/com/example/todo/domain/`, 최소 `android/app/src/main/AndroidManifest.xml`

- `Todo`와 제목 규칙, `TodoError`, `TodoRepository`(observe, get, save, sync), 유스케이스 6개. 유스케이스는 클래스 하나에 `invoke` 하나.
- 현재 시각과 새 id는 생성자로 받는다. `Instant.now()`, `UUID.randomUUID()`를 domain에서 부르면 검사가 막는다.
- 시각은 먼저 밀리초로 자르고, 이전 `updatedAt`보다 늦지 않으면 이전 값 + 1ms로 한다. 삭제도 `updatedAt`을 바꾼다.
- 제목: `trim()`은 공백 정의가 달라 쓰지 않는다. 길이는 `codePointCount`로 센다. 짝 없는 서로게이트는 `invalidTitle`이다.
- 테스트 대역 `FakeTodoRepository`, `TestClock`은 `testFixtures`에 둔다. 다른 모듈의 테스트도 쓴다.
- 매니페스트는 빈 `<application />`이면 된다. 이것만 있으면 Android 빌드가 통과하는 것을 0단계에서 확인했다.

끝
- 유스케이스마다 성공과 오류 테스트 통과. 없는 id와 삭제된 id는 `notFound`, 같은 제목과 같은 `isDone`은 저장하지 않음,
  시계가 멈추거나 뒤로 가도 `updatedAt`이 커짐.
- `mise run ci` 전체 통과.

## 4. 앱 data: 로컬

만들 것: `android/data/src/main/kotlin/com/example/todo/data/local/`, `TodoMapper`

- `TodoLocalDataSource`는 Room(`androidx.room3`)으로 할 일, pending 표시, 커서를 저장한다. 시각은 밀리초 정수로 저장한다.
- 각각 한 트랜잭션으로 할 것:
  - 사용자의 변경 저장 + pending 표시
  - 보낸 것과 지금의 `updatedAt`이 같은 할 일만 pending 해제
  - pull 결과 반영(지금 pending인 것은 제외) + 커서 저장
- 목록은 삭제되지 않은 것만, `updatedAt` 내림차순, 같으면 `id` 오름차순.
- DB 오류는 바꾸지 않고 그대로 던진다.
- Robolectric용 Android 17 이미지가 로컬 Maven 캐시에 있지만 Room과 함께 돌려 보지는 않았다. 안 되면 테스트가 쓰는 SDK만 낮춘다.

끝
- 위 세 트랜잭션, 정렬, 파일 DB를 닫고 다시 열었을 때 목록·pending·커서 유지를 Robolectric으로 테스트해 통과.
- Room이 만든 `android/data/schemas/`가 저장소에 넣을 파일로 남아 있음. `mise run ci` 통과.

## 5. 앱 data: 원격과 동기화

만들 것: `android/data/src/main/kotlin/com/example/todo/data/remote/`, `OfflineFirstTodoRepository`, 테스트의 `FakeTodoServer`

- `TodoRemoteDataSource`는 인터페이스로 두고 Retrofit 구현과 `FakeTodoServer`(메모리)가 구현한다. `FakeTodoServer`는 revision,
  500개 제한, 실패 넣기, push나 pull 도중에 코드를 실행하기를 지원한다.
- push는 500개 이하로 나누고, 요청이 성공할 때마다 그 요청의 표시를 지운다. 그다음 pull한다.
- push 응답의 `latestRevision`을 커서로 쓰지 않는다. 다른 기기의 변경을 건너뛰게 된다. 커서는 pull 응답으로만 바꾼다.
- 동시에 부른 동기화는 진행 중인 것에 합류해 같은 결과를 받는다. 부른 쪽 하나가 취소되어도 동기화와 다른 호출자는 계속된다.
  이를 위해 저장소는 자기 `CoroutineScope`를 생성자로 받는다.
- 연결 실패, 시간 초과, 2xx가 아닌 응답, 읽을 수 없는 응답은 `syncFailed`. 취소와 DB 오류는 그대로 둔다.

끝
- `a01_…`부터 `a12_…`까지 `android/data/src/test`에서 시나리오마다 한 개씩 통과. 실제 유스케이스 + Room + `FakeTodoServer`를 쓴다.
  기기 두 대는 DB가 다른 저장소 두 개다. pending 여부는 `TodoLocalDataSource`로 확인한다.
  - A7: push가 먼저 모두 보내므로, push와 pull 사이에 로컬 변경을 끼워 넣어 만든다.
  - A11: 501개 이상으로 하고, 둘째 요청이 실패하면 첫 요청의 표시만 지워지는 것도 따로 테스트한다.
- 합류, 호출자 취소, 오류 변환(MockWebServer) 테스트 통과.
- `LiveServerTest`: Retrofit 구현으로 실제 서버에 push하고 pull한다. `TODO_SERVER_URL`이 없으면 건너뛴다. ci는 이를 실행하지
  않으므로 직접 돌려 통과를 보여 준다. 임시 DB로 서버를 띄우고, 끝나면 그 서버를 끈다.
  ```sh
  TODO_DB="$(mktemp -d)/todo.db" PORT=8001 mise run serve    # 다른 터미널이나 백그라운드에서
  cd android && TODO_SERVER_URL=http://127.0.0.1:8001 mise exec -- ./gradlew :data:testDebugUnitTest --tests '*LiveServerTest'
  ```
- `mise run ci` 통과.

## 6. 앱 presentation

만들 것: `android/presentation/src/main/kotlin/com/example/todo/presentation/`의 `TodoListViewModel`과 화면 상태

- 유스케이스만 부른다. 사용자의 모든 변경은 "저장 → 동기화" 한 경로를 지난다. 저장이 끝나면 동기화를 기다리지 않고 화면이 바뀐다.
- `app`은 `domain`을 쓸 수 없으므로 목록 항목도 presentation의 타입으로 내보낸다. 오류는 `Problem.InvalidTitle` 같은 값이고
  문장은 넣지 않는다. 추가 입력란과 이름 변경 대화상자의 오류는 구분되어야 한다.
- 화면이 앞에 왔다/떠났다를 알리면 바로 한 번, 이후 60초마다 동기화하고, 떠나면 주기를 멈춘다.
- 화면의 요구 사항은 `spec/README.md`의 The screen 절에 있다.
- 변경 유스케이스는 할 일을 읽고(get) 통째로 저장한다(save). 같은 할 일의 변경 둘이 겹치면 하나가 사라지므로, ViewModel은
  사용자의 변경을 하나씩 차례로 실행한다.
- `FakeTodoRepository.onSync`로 동기화를 실패시키거나 붙잡아 둘 수 있다. 다른 기기의 변경은 `put`으로 넣는다.

끝
- `FakeTodoRepository`와 가상 시간으로 테스트 통과: 목록 갱신, 추가 성공 시 입력 비움, 틀린 제목이면 입력 유지, 이름 변경 중
  삭제된 할 일이면 대화상자 닫힘, 동기화 실패 표시와 성공 시 사라짐, 실패 중에도 변경 가능, 60초 주기, 떠나면 멈춤.
- `mise run ci` 통과.

## 7. 앱 화면과 연결

만들 것: `android/app/src/main/`의 `AppContainer.kt`, `Application`, `MainActivity`, `TodoListScreen`, `res/values/strings.xml`,
`res/values-ko/strings.xml`, 매니페스트

- 구체 클래스를 아는 곳은 `AppContainer`뿐이다. `app`의 다른 파일이 `data`나 `domain`을 쓰면 검사가 막는다.
  `AppContainer`는 프로세스에 하나만 있게 한다. 동기화와 DB가 하나여야 하기 때문이다.
- data는 `TodoLocalDataSource.open(context)`, `RetrofitTodoRemoteDataSource(serverUrl)`,
  `OfflineFirstTodoRepository(local, remote, scope)`로 만든다. `scope`는 앱이 살아 있는 동안 취소하지 않는다.
- 서버 주소는 `BuildConfig.TODO_SERVER_URL`(기본 `http://10.0.2.2:8000`, 에뮬레이터에서 본 이 컴퓨터).
- 매니페스트에 `INTERNET`이 필요하다. 주소가 `http://`이므로 평문 통신도 허용해야 하는데, debug 빌드에서만 허용한다.
- 먼저 확인할 것: targetSdk 37 앱은 Android 17에서 로컬 네트워크에 접속할 때 런타임 권한 `ACCESS_LOCAL_NETWORK`가 필요하고,
  없으면 TCP 연결은 보통 시간 초과가 된다
  ([문서](https://developer.android.com/privacy-and-security/local-network-permission)). `10.0.2.2`가 여기에 드는지는 문서에
  없으니 에뮬레이터에서 시험한다. 필요하다면 권한 요청은 명세에 없는 동작이므로 제안하고 답을 기다린다.
  - 시험 결과(Android 17, 37.1 이미지): 필요하다. 권한이 없으면 `10.0.2.2` 연결이 시간 초과되어 `syncFailed`가 된다. 그래서
    처음 열 때 권한을 묻는 동작을 명세(The screen 절)에 넣었다. 첫 동기화는 사용자가 답한 뒤에 시작한다.
  - 8000번 포트를 다른 프로그램이 쓰면 `PORT=8001 mise run serve`와
    `./gradlew :app:installDebug -PtodoServerUrl=http://10.0.2.2:8001`로 시험한다.

끝
- `mise run ci` 통과.
- `mise run serve`와 에뮬레이터(AVD `Pixel_10`)로 추가, 이름 변경, 완료, 삭제를 해 보고, 각각이
  `curl 'http://127.0.0.1:8000/todos/changes'`에 나타나는 것과 화면 캡처를 보여 준다. 기기 언어가 한국어일 때와 영어일 때의 문구도 본다.

## 8. 전체 확인

새 기능은 만들지 않고, 발견한 문제만 고친다. 고친 문제에는 테스트를 더한다.

실제 서버(임시 DB)와 에뮬레이터로 확인하고, 둘째 기기 역할은 `curl`로 `POST /todos/changes`를 보내 대신한다.
1. 서버를 끄고 추가와 변경 → 화면에 바로 보이고 실패 안내가 뜸 → 서버를 켜면 60초 안에 전송되고 안내가 사라짐
2. 서버를 끄고 변경한 뒤 앱을 종료하고 다시 열기 → 목록이 그대로이고, 서버를 켜면 전송됨
3. 둘째 기기의 추가, 변경, 삭제 → 앱이 앞에 있으면 60초 안에 표시
4. 둘째 기기의 변경 뒤 앱을 뒤로 보냈다가 앞으로 → 바로 표시
5. 양쪽에서 같은 할 일을 변경 → 서버가 나중에 받은 쪽이 양쪽에 남음

끝
- 위 다섯 가지의 결과를 하나씩 보고하고, 못 한 것은 못 했다고 적는다.
- 클래스 이름이 `spec/README.md`의 이름 표와 같고, S1–S11과 A1–A12마다 번호가 붙은 테스트가 있으며 건너뛴 것이 없음
  (`LiveServerTest`는 예외).
- `mise run ci` 전체 통과.
