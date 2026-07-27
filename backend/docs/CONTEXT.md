# CONTEXT — 도메인 용어집

이 프로젝트에서 각 개념을 **어떤 단어로 부를지** 확정한다.
우리 서비스와 외부 도구(GitLab·Jira·Mattermost·Jenkins·Notion) 양쪽에 같은 이름의 개념이
있어 혼동되는 것들이 대상이다.

> `_Avoid_`는 코드 리뷰에서 기계적으로 판단할 수 있어야 한다
> ("이 단어는 `_Avoid_`에 있으니 바꿔주세요"로 끝나야 함).
> 형식은 [`templates/context.md`](templates/context.md) 참조.

## 사용자

**서비스 사용자**:
우리 시스템에 가입한 사용자. `users` 테이블의 레코드이며, 코드에서는 `userId` 또는
`service_user_id`로 참조된다.
_Avoid_: 회원, 계정 (외부 도구 계정과 혼동)

**외부 계정**:
사용자가 연동한 외부 도구 쪽 계정. `provider_id`로 식별한다.
_Avoid_: 계정 (수식어 없이 쓰지 말 것)

## 외부 도구 연동

**연동 (Integration)**:
사용자가 외부 도구 계정을 자기 SSAGY 계정에 연결해 해당 도구의 API 호출 권한을 얻는 것.
로그인 수단이 아니다.
_Avoid_: 소셜 로그인, OAuth 로그인 (연동은 로그인이 아니다)

**Provider**:
외부 도구를 식별하는 대문자 문자열. `external_oauth_tokens.provider`에 저장되며 현재 `GITLAB`, `JIRA`가 있다.
_Avoid_: 벤더, 서비스, 플랫폼

**외부 도구 토큰**:
외부 도구가 발급한 OAuth access/refresh token. DB에 암호화해 저장하며 우리 서비스의 AT/RT와
완전히 별개다. 응답 DTO에 포함하지 않는다.
_Avoid_: 그냥 "토큰" (우리 AT/RT와 혼동됨 — 항상 "외부 도구"를 앞에 붙일 것)

**연결 (Connection)**:
Notion 연동의 저장 단위. 워크스페이스·Bot 정보와 암호화된 토큰을 함께 보관하며
사용자당 1개다. GitLab 연동은 "연결"이라 부르지 않는다.
_Avoid_: 세션, 링크

**Attempt**:
Notion OAuth 시작부터 callback까지 유지하는 일회성 시도 정보(state, 사용자 ID, 복귀 경로,
만료 시각). 암호화된 쿠키에 담기며 callback에서 한 번만 소비된다.
_Avoid_: 세션, 요청 컨텍스트

**재인증 필요 (REAUTH_REQUIRED)**:
토큰을 갱신할 수 없어 사용자가 직접 다시 연동해야 하는 연결 상태.
_Avoid_: 만료, 비활성 (만료는 토큰의 상태, 이건 연결의 상태)
