# 004. Jira 요청의 토큰 재발급 후 만료 토큰 재사용

## 증상

Jira API가 401을 반환하면 공용 HTTP 클라이언트가 access token을 재발급하지만,
원 요청을 다시 보낼 때도 만료된 access token이 사용되어 다시 401이 발생했다.

## 원인

Jira 저장소가 요청마다 현재 access token을 읽어 `accessToken` 옵션으로
고정했다. 공용 HTTP 클라이언트는 재시도 시 이 옵션을 그대로 재사용하므로,
저장소에 새 토큰이 저장되어도 새 값을 읽지 않았다.

## 수정

Jira 저장소가 access token을 직접 전달하지 않고 인증 처리를 공용 HTTP
클라이언트에 맡기도록 변경했다. 이제 최초 요청과 재시도 요청이 각각 토큰
저장소의 최신 access token을 읽는다.

## 회귀 검사

- Jira API의 최초 요청은 저장된 access token을 사용한다.
- 401 응답 시 refresh 요청은 한 번만 실행된다.
- 재발급 성공 후 원 Jira 요청은 새 access token으로 한 번만 재시도된다.
- 재발급 실패 또는 재시도 401 시 토큰을 비우고 로그인 화면으로 이동한다.
