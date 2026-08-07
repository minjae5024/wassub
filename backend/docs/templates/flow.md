<!--
Flow 문서 작성 규칙:
- 답하는 질문: "이 기능이 어떻게 돌아가나?" (왜 이렇게 설계했나 ❌ → ADR)
- 파일명: `docs/flows/{kebab-case-기능명}.md`
- 시퀀스 다이어그램 필수. 참여자는 실제 클래스 이름으로 (`AuthController`, `AuthService` 등).
- 예외 표는 **실제로 발생하는 것**만. 상상한 예외로 채우지 않는다.
- 결정 근거는 본문에 쓰지 말고 ADR 링크로 연결한다.
- 아래 `{}` 자리를 채우고 이 주석 블록은 지운다.
-->

# {기능/플로우 이름}

## 개요

{1~2문장. 이 플로우가 무엇을 달성하는지. 진입점(엔드포인트/트리거)을 명시.}

## 시퀀스

```mermaid
sequenceDiagram
    participant Client
    participant Controller
    participant Service
    participant External as 외부 도구

    Client->>Controller: {요청}
    Controller->>Service: {위임}
    Service->>External: {외부 호출}
    External-->>Service: {응답}
    Service-->>Controller: {결과}
    Controller-->>Client: {최종 응답}
```

## 단계

1. **{단계}** — {설명}
2. **{단계}** — {설명}

## 예외

| 상황 | 처리 |
|---|---|
| {상황} | {응답 코드와 동작} |

## 관련 문서

- ADR: {되돌리기 힘든 결정이 있으면 링크}
- CONTEXT: {새 용어가 있으면 링크}
