# knowledge-graph-sync

Notion 수집함에 적은 메모를 모아 Mac의 Obsidian으로 전달하고, Mac이 센 학습 현황과 코칭을 브라우저에 보여 주는 Spring Boot 서버다. Mac에서 파일을 읽고 쓰는 쪽은 [knowledge-graph-client](https://github.com/Kiim-Miin-Su/knowledge-graph-client)다.

```mermaid
flowchart LR
    P["폰의 Notion 앱"] --> N["Notion 수집함"]
    S["이 서버"] -->|"5분마다 바뀐 행 읽기"| N
    S <--> D["Neo4j"]
    C["Mac의 kg pull"] -->|"30초마다 새 변경 요청"| S
    C --> O["Obsidian Vault"]
    O --> L["Mac의 kg learning"]
    L -->|"바뀌었을 때 센 결과 보내기"| S
    B["브라우저"] -->|"/learning"| S
```

## 실행 (macOS)

JDK 21 이상과 Docker가 필요하다.

```bash
git config core.hooksPath .githooks   # 커밋 전에 개인 노트와 토큰이 섞였는지 검사
./run-local.sh
```

처음 실행하면 Neo4j 비밀번호와 기기 토큰을 만들어 Keychain에 저장한다. 서버와 DB는 이 Mac 안에서만 접속할 수 있다. `Ctrl+C`로 끄면 DB도 함께 멈추고 내용은 남는다.

로그인할 때 자동으로 켜려면 [knowledge-graph-client의 `kg service`](https://github.com/Kiim-Miin-Su/knowledge-graph-client#자동-실행-macos)를 쓴다.

### Notion 연결

1. Notion에서 내부 연결(integration)을 만들고 **콘텐츠 읽기** 권한만 준다.
2. 수집함 데이터베이스의 연결 메뉴에서 이 연결만 추가한다. 추가하지 않은 페이지는 서버가 읽을 수 없다.
3. 토큰과 수집함의 데이터 소스 ID를 Keychain에 저장한다. 값은 명령을 실행한 뒤 묻는 칸에 붙여 넣는다.

```bash
security add-generic-password -s knowledge-graph -a notion-token -w
security add-generic-password -s knowledge-graph -a notion-inbox-id -w
```

수집함에서 읽는 속성은 제목, `한 줄 메모`, `분야`, `기록 유형`, `출처 링크`다. 제목 외에는 없어도 된다.

### 학습 코칭 화면

Mac에서 `kg learning send`로 결과를 보내고 `kg learning open`으로 화면을 연다. 화면은 5분 동안 한 번만 쓸 수 있는 링크로 로그인하고, 12시간 동안 쓰지 않으면 다시 로그인한다. 서버를 다시 켜도 다시 로그인한다.

## 실행 (클라우드 서버)

Ubuntu 24.04 서버 한 대에서 Neo4j와 함께 돌린다. 서버를 만들 때 `cloud/cloud-init.yaml`을 붙여 넣으면 Docker와 자동 보안 업데이트가 준비된다. Neo4j와 서버의 포트는 인터넷에 열지 않고 SSH로만 접속한다.

```bash
# 클라우드 서버에서
git clone https://github.com/Kiim-Miin-Su/knowledge-graph-sync.git
# Mac에서. Keychain의 비밀값을 서버의 .env로 보낸다
cloud/send-secrets.sh ubuntu@서버주소
# 클라우드 서버에서. 새 버전을 받을 때도 git pull 뒤에 같은 명령을 쓴다
cd knowledge-graph-sync && docker compose up -d --build
```

Mac에서는 `ssh -N -L 18080:127.0.0.1:8080 ubuntu@서버주소`를 켜 두고 서버 주소로 `http://127.0.0.1:18080`을 쓴다.

DB 덤프는 매주 서버의 `~/knowledge-graph-backup`에 남는다. 되돌리려면 서버를 멈추고 덤프를 넣는다.

```bash
docker compose stop
docker compose run --rm --no-deps -T neo4j neo4j-admin database load neo4j --from-stdin --overwrite-destination=true < 덤프파일
docker compose start
```

## 동작

- Notion 페이지 하나는 항상 노트 하나다. 노트 ID를 페이지 ID에서 만들기 때문에 DB를 새로 만들어도 같다.
- 내용이 바뀔 때만 새 판을 저장하고 이전 판도 남긴다. 다시 읽었는데 내용이 같으면 아무것도 저장하지 않는다.
- 마지막 수정에서 1분이 지나지 않은 행은 쓰는 중으로 보고 다음 차례에 읽는다.
- 읽지 못한 행이 있으면 그 행부터 다시 읽는다. 한도 초과나 인증 오류면 멈추고 다음 주기에 이어서 한다.
- Notion에는 아무것도 쓰지 않는다. 생성형 AI도 호출하지 않는다.
- 노트는 서버에서 Mac으로만 보낸다. Mac에서 쓴 글은 서버로 올라오지 않는다.
- 학습 현황은 Mac이 센 결과(등록한 개념의 이름, 날짜, 횟수, 단계)와 AI가 고른 코칭만 받는다. 정해 둔 칸 밖의 값이 있으면 저장하지 않는다. 서버는 다시 계산하지 않고 마지막 결과 하나만 저장한다.

## API

`GET /api/v1/sync/changes?after={커서}&limit={1~100}` 에 `Authorization: Bearer {기기 토큰}`을 붙인다.

| 응답 | 뜻 |
|---|---|
| 200 | `items`, `nextCursor`, `hasMore`. 노트마다 현재 판만 온다. |
| 400 | 커서나 `limit`이 잘못됐다. |
| 401 | 토큰이 없거나 틀렸다. |
| 410 | DB가 새로 만들어져 커서가 맞지 않는다. 커서 없이 처음부터 다시 받는다. |

`PUT /api/v1/learning/snapshot`은 학습 현황 전체를 한 번에 바꾼다. 같은 결과를 다시 보내도 된다.

| 응답 | 뜻 |
|---|---|
| 204 | 저장했다. |
| 400 | 형식이 다르거나 계산한 시각이 미래다. |
| 401 | 토큰이 없거나 틀렸다. |
| 409 | 더 새로운 결과가 이미 있다. |
| 413 | 1MB를 넘는다. |

`POST /api/v1/learning/links`는 화면에 로그인할 일회용 주소를 `path`로 준다. 두 주소 모두 기기 토큰이 필요하고, 화면(`/learning`)은 로그인 쿠키로만 열린다.

## 구조

`note`(노트와 판), `inbox`(Notion 수집), `sync`(Mac에 전달), `learning`(학습 현황과 코칭 화면)은 각각 `presentation`, `application`, `domain`, `infrastructure`로 나눈다. 필요 없는 계층은 만들지 않았다. `identity`는 기기 토큰과 화면 로그인을 맡는다. 화면은 `static/learning`의 HTML, CSS, JavaScript이고 `/learning/data`의 JSON을 그린다.

## 테스트

```bash
./gradlew test
```

유일성, 동시 저장, 화면 로그인은 Testcontainers로 띄운 실제 Neo4j에서 검사하므로 Docker가 켜져 있어야 한다. 테스트에는 가짜 메모만 쓴다.
