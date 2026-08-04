# Notion OAuth Postman 로컬 테스트 가이드

이 문서는 Docker 기반 PostgreSQL·Redis 실행부터 서비스 JWT 발급, Notion OAuth 승인, callback 처리, 연결 저장과 실제 Notion API 진단까지 순서대로 확인하는 방법을 설명한다.

WASSUB `workspaceId`와 해당 워크스페이스 OWNER의 JWT가 필요하다. OWNER가 연결하면 MEMBER는
별도 OAuth 없이 같은 연결을 사용한다.

## 1. 사전 준비

다음 프로그램과 정보가 필요하다.

- Docker Desktop
- Java 21
- Postman
- 웹 브라우저
- Notion Public Integration의 Client ID와 Client Secret

Notion 개발자 플랫폼의 Public Integration OAuth 설정에 다음 Redirect URI를 등록한다.

```text
http://localhost:8080/api/notion/oauth/callback
```

Notion에 등록한 값과 `.env`의 `NOTION_REDIRECT_URI`는 프로토콜, 호스트, 포트, 경로와 마지막 슬래시 유무까지 완전히 같아야 한다.

## 2. 로컬 환경변수 준비

PowerShell에서 `backend` 디렉터리로 이동한다.

```powershell
cd C:\Users\SSAFY\Desktop\S15P11A502\backend
```

처음 실행하며 `.env`가 없을 때만 예시 파일을 복사한다.

```powershell
Copy-Item .example.env .env
```

이미 `.env`가 있다면 이 명령을 실행하지 않는다. 기존 DB 계정, JWT Secret과 OAuth Secret을 덮어쓸 수 있으므로 `.example.env`의 Notion 항목만 기존 `.env`에 추가한다.

### 암호화 키 생성

다음 명령을 두 번 실행한다.

```powershell
$bytes = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
[Convert]::ToBase64String($bytes)
```

첫 번째와 두 번째 출력값을 서로 다르게 배치한다.

```env
NOTION_COOKIE_ENCRYPTION_KEY_BASE64=첫_번째_출력값
NOTION_TOKEN_ENCRYPTION_KEY_BASE64=두_번째_출력값
```

두 키는 Base64로 해독했을 때 각각 정확히 32바이트여야 하며 반드시 서로 달라야 한다.

### 필수 Notion 설정

`.env`에서 다음 값을 설정한다. 아래의 설명용 자리표시자는 실제 발급값으로 교체한다.

```env
NOTION_CLIENT_ID=Notion에서_발급받은_Client_ID
NOTION_CLIENT_SECRET=Notion에서_발급받은_Client_Secret
NOTION_REDIRECT_URI=http://localhost:8080/api/notion/oauth/callback

NOTION_COOKIE_ENCRYPTION_KEY_BASE64=첫_번째_32바이트_Base64_키
NOTION_TOKEN_ENCRYPTION_KEY_BASE64=두_번째_32바이트_Base64_키

NOTION_COOKIE_SECURE=false
FRONTEND_BASE_URI=http://localhost:3000
NOTION_ALLOWED_RETURN_PATHS=/notion/complete
```

로컬 callback은 HTTP이므로 `NOTION_COOKIE_SECURE=false`를 사용한다. 운영 환경에서는 HTTPS callback과 `NOTION_COOKIE_SECURE=true`를 사용해야 한다.

`JWT_SECRET`도 비어 있으면 안 된다. Notion Secret과 재사용하지 말고 서비스 JWT 전용 값으로 설정한다.

## 3. PostgreSQL과 Redis 실행

```powershell
docker compose up -d
docker compose ps
```

`docker compose ps`에서 `postgres`와 `redis`가 모두 `healthy`여야 한다.

새 PostgreSQL 볼륨을 처음 생성하면 다음 파일이 자동 실행된다.

- `db/init/01-schema.sql`: 테이블 생성
- `db/init/02-test-user.sql`: Postman 테스트 계정 생성

테스트 계정은 다음과 같다.

```text
email: test@example.com
password: Test1234!
```

PostgreSQL init SQL은 빈 볼륨에서 최초 한 번만 실행된다. 기존 볼륨에서는 테스트 계정이 없을 수 있으며, 이 경우 6단계의 회원가입 API를 사용한다.

## 4. 백엔드 실행

```powershell
.\gradlew.bat bootRun
```

정상 실행 시 다음 로그가 나타난다.

```text
Tomcat started on port 8080
Started BackendApplication
```

서버를 실행한 창은 그대로 두고 새 PowerShell 창에서 포트를 확인한다.

```powershell
Test-NetConnection localhost -Port 8080
```

정상 결과:

```text
TcpTestSucceeded : True
```

현재 프로젝트에는 Actuator 의존성이 없으므로 포트 연결과 시작 로그로 애플리케이션 상태를 확인한다.

## 5. Postman 환경 준비

Postman Environment에 다음 변수를 만들면 이후 요청을 반복하기 쉽다.

| 변수 | 초기값 | 사용 목적 |
| --- | --- | --- |
| `baseUrl` | `http://localhost:8080` | 백엔드 기본 주소 |
| `accessToken` | 비워 둠 | 로그인 후 서비스 JWT 저장 |
| `authorizationUrl` | 비워 둠 | Notion 승인 URL 저장 |

이후 URL과 Header에서 다음처럼 사용한다.

```text
{{baseUrl}}
{{accessToken}}
```

## 6. 서비스 로그인과 JWT 발급

### 방법 A: 초기 테스트 계정으로 로그인

Postman 요청을 생성한다.

```http
POST {{baseUrl}}/auth/login
Content-Type: application/json
```

Body는 `raw`와 `JSON`을 선택하고 다음 값을 입력한다.

```json
{
  "email": "test@example.com",
  "password": "Test1234!"
}
```

정상 응답은 `200 OK`이며 `data` 안에 다음 값이 포함된다.

```json
{
  "data": {
    "accessToken": "eyJ...",
    "refreshToken": "eyJ...",
    "expiresIn": 3600
  }
}
```

`data.accessToken`을 Postman Environment의 `accessToken`에 저장한다. Notion API 시작 요청에는 `refreshToken`이 아니라 `accessToken`을 사용한다.

### 방법 B: 테스트 계정이 없으면 회원가입

```http
POST {{baseUrl}}/auth/signup
Content-Type: application/json
```

```json
{
  "name": "Notion Tester",
  "email": "notion-tester@example.com",
  "password": "Test1234",
  "passwordConfirm": "Test1234",
  "terms": true
}
```

회원가입 성공 응답에서도 `data.accessToken`을 저장한다.

## 7. Notion OAuth 시작

Postman에서 다음 요청을 만든다.

```http
POST {{baseUrl}}/api/workspaces/{{workspaceId}}/integrations/notion/oauth/authorize
Authorization: Bearer {{accessToken}}
Content-Type: application/json
```

```json
{
  "returnPath": "/notion/complete"
}
```

정상 응답은 `200 OK`이며 다음 정보가 포함된다.

```json
{
  "data": {
    "authorizationUrl": "https://api.notion.com/v1/oauth/authorize?...",
    "expiresAt": "2026-07-23T00:00:00Z"
  }
}
```

`expiresAt` 예시는 실제 실행 시각에 따라 달라진다. 응답의 `data.authorizationUrl`을 `authorizationUrl` 환경변수에 저장한다.

### OAuth Attempt 쿠키 확인

Postman 응답 Header에서 다음 `Set-Cookie`가 존재하는지 확인한다.

```text
notion_oauth_attempt=암호문
```

Postman 우측 상단의 `Cookies`를 열고 `localhost` 도메인에 `notion_oauth_attempt`가 저장됐는지 확인한다.

쿠키에는 다음 속성이 적용돼야 한다.

- `HttpOnly`
- `SameSite=Lax`
- callback 경로로 제한된 `Path`
- 로컬에서는 `Secure=false`
- 최대 5분의 짧은 유효시간

쿠키값은 암호문이므로 state, 사용자 ID, WASSUB 워크스페이스 ID와 returnPath 원문이 직접
보이면 안 된다.

## 8. 브라우저에서 Notion 승인

`authorizationUrl`을 복사해 웹 브라우저에서 연다.

1. 연결할 Notion Workspace를 선택한다.
2. Integration에 공유할 Page를 선택한다.
3. 접근 권한을 확인한다.
4. 승인 버튼을 누른다.

승인이 끝나면 Notion이 다음 callback으로 브라우저를 이동시킨다.

```text
http://localhost:8080/api/notion/oauth/callback?code=...&state=...
```

## 9. callback을 Postman에서 완료

Postman과 일반 브라우저는 쿠키 저장소를 공유하지 않는다. OAuth 시작 API가 발급한 `notion_oauth_attempt` 쿠키는 Postman에만 있으므로 브라우저 callback은 `400`을 반환할 수 있다. 이는 token 교환 전에 쿠키 검증에서 중단된 것이다.

다음 순서로 callback을 완료한다.

1. 브라우저 주소창의 `code`와 `state`가 포함된 callback URL 전체를 복사한다.
2. Postman Settings에서 `Automatically follow redirects`를 잠시 끈다.
3. Postman에서 새 `GET` 요청을 만든다.
4. 복사한 callback URL 전체를 URL에 붙여 넣는다.
5. Postman의 `localhost` Cookie Jar에 `notion_oauth_attempt`가 남아 있는지 확인한다.
6. 요청을 한 번 전송한다.

정상 처리되면 `302 Found`가 반환되고 `Location` Header는 다음 형태다.

```text
http://localhost:3000/notion/complete?notion=connected
```

응답의 `Set-Cookie`에는 `notion_oauth_attempt` 삭제 지시가 포함된다. callback은 일회성이므로 같은 URL과 쿠키를 다시 사용하면 안 된다.

프런트엔드 서버를 실행하지 않았다면 `Location` 주소가 열리지 않는 것은 정상이다. 이 단계에서는 `302`, `Location`과 쿠키 삭제를 확인하면 된다.

## 10. PostgreSQL 연결 저장 확인

컨테이너 내부 shell로 들어간다.

```powershell
docker compose exec postgres sh
```

컨테이너 shell에서 PostgreSQL에 접속한다.

```sh
psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"
```

다음 쿼리로 연결 메타데이터와 암호문 저장 여부만 확인한다.

```sql
SELECT
    service_workspace_id,
    workspace_id,
    workspace_name,
    bot_id,
    status,
    access_token_ciphertext LIKE 'v1.%' AS access_token_encrypted,
    refresh_token_ciphertext IS NULL
        OR refresh_token_ciphertext LIKE 'v1.%' AS refresh_token_encrypted
FROM notion_connection;
```

정상 연결은 `status`가 `ACTIVE`이고 암호화 여부가 `true`다. access token과 refresh token 원문은 조회 결과에 나타나면 안 된다.

종료한다.

```sql
\q
```

```sh
exit
```

## 11. 실제 Notion 통신 진단

Postman에서 다음 요청을 보낸다.

```http
GET {{baseUrl}}/api/workspaces/{{workspaceId}}/integrations/notion/connection/diagnosis
Authorization: Bearer {{accessToken}}
```

정상 응답은 `200 OK`이며 공개 가능한 Bot과 Workspace 정보만 포함한다.

```json
{
  "data": {
    "botId": "...",
    "botName": "...",
    "botAvatarUrl": "...",
    "workspaceId": "...",
    "workspaceName": "..."
  }
}
```

이 요청은 저장한 Notion access token으로 실제 `GET /v1/users/me`를 호출한다. 첫 요청이 `401`이면 refresh token 갱신 후 최신 access token으로 한 번만 재시도한다.

응답에 다음 값은 포함되지 않아야 한다.

- Notion access token
- Notion refresh token
- 암호화된 token
- Notion Client Secret

## 12. 자주 발생하는 오류

### authorize 요청이 401

서비스 JWT Access Token이 없거나 잘못됐다.

- `Authorization: Bearer {{accessToken}}` 확인
- `refreshToken`을 넣지 않았는지 확인
- `Bearer`를 중복으로 작성하지 않았는지 확인
- access token이 만료되지 않았는지 확인

### authorize 요청이 400

`returnPath`가 허용 목록과 정확히 일치하지 않을 수 있다.

```json
{
  "returnPath": "/notion/complete"
}
```

`.env`의 `NOTION_ALLOWED_RETURN_PATHS`도 동일해야 한다.

### callback이 400

- Postman Cookie Jar에 `notion_oauth_attempt`가 없는 경우
- 쿠키가 5분을 지나 만료된 경우
- callback의 state가 쿠키 안의 state와 다른 경우
- 브라우저에서 callback을 호출해 Postman 쿠키가 전달되지 않은 경우

OAuth 시작부터 다시 실행하고 5분 안에 callback을 완료한다.

### Notion에서 redirect_uri 오류

다음 두 값이 완전히 같은지 확인한다.

```text
Notion 개발자 플랫폼 Redirect URI
NOTION_REDIRECT_URI=http://localhost:8080/api/notion/oauth/callback
```

### 서버 시작 시 암호화 키 오류

- 키가 비어 있지 않은지 확인
- 일반 Base64 문자열인지 확인
- Base64 해독 결과가 32바이트인지 확인
- 쿠키 키와 token 키가 서로 다른지 확인

### PostgreSQL password authentication failed

`.env`의 PostgreSQL 계정과 기존 Docker Volume이 처음 생성될 때 사용한 계정이 다르다. 기존 데이터를 유지하려면 최초 생성 계정에 맞추고, 데이터가 필요 없는 로컬 환경에서만 다음 명령으로 볼륨을 다시 만든다.

```powershell
docker compose down -v
docker compose up -d
```

`docker compose down -v`는 로컬 PostgreSQL과 Redis 데이터를 삭제하므로 필요한 데이터가 없는지 확인한 뒤 실행한다.

### diagnosis가 재인증 필요 오류

저장된 Notion token 또는 refresh token이 더 이상 유효하지 않은 상태다. OAuth 시작 단계부터 다시 연결한다.

## 13. 완료 확인 목록

- PostgreSQL과 Redis가 `healthy`다.
- 백엔드가 8080 포트에서 실행된다.
- 로그인 또는 회원가입으로 서비스 JWT를 발급받았다.
- authorize 응답에서 승인 URL과 만료 시각을 받았다.
- Postman Cookie Jar에 암호화된 Attempt 쿠키가 저장됐다.
- Notion Workspace 승인을 완료했다.
- Postman callback이 `302`와 안전한 프런트 redirect를 반환했다.
- PostgreSQL에는 token 원문이 아니라 `v1.` 형식 암호문이 저장됐다.
- diagnosis API에서 Bot과 Workspace 정보를 확인했다.
