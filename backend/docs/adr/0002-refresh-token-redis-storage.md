# ADR-0002: Refresh Token Redis 저장 (이슈 #46)

- 상태: 제안
- 결정일: 2026-07-21
- 관련: ADR-0001 (1단계 Redis 마이그레이션 중 RT 부분), 이슈 S15P11A502-46

## 문맥

ADR-0001의 로그인 구현(이슈 #10)에서 RT는 `AuthService` 내 `ConcurrentHashMap`으로 관리했다. 단일 인스턴스 전제에서는 동작하지만 서버 재시작 시 휘발, 다중 인스턴스 불가, TTL 부재의 세 한계가 있다. `spring-boot-starter-data-redis`와 Redis 설정은 이미 준비되어 있다(이슈 #53).

## 결정

RT 저장을 인메모리에서 Redis로 이전한다. 구현 디테일(key 구조, TTL, 데이터 플로우, 검증 기준)은 [`docs/superpowers/specs/2026-07-22-rt-redis-storage.md`](../superpowers/specs/2026-07-22-rt-redis-storage.md) 참조.

1. **저장소**: `ConcurrentHashMap` → `StringRedisTemplate`. userId당 RT 1개(단일 RT). 다중 디바이스는 별도 이슈.
2. **TTL**: sliding — rotate 시마다 만료 시간을 14일로 리셋. 활성 사용자는 자동 연장, 방치 사용자는 자동 만료.
3. **추상화 없음**: `RefreshTokenStore` 인터페이스를 두지 않고 `AuthService`가 `StringRedisTemplate`을 직접 사용 (ponytail 원칙).
4. **장애 처리**: Redis 연결 실패 시 503 Service Unavailable로 응답해 인프라 장애와 애플리케이션 버그(500)를 구분. AT 블랙리스트(즉각 로그아웃)는 범위 외.
5. **재사용 감지**: 제출된 RT가 저장값과 다르면 저장된 RT를 **삭제**한다. 탈취 후 재사용으로 간주해 해당 사용자의 세션을 끊는다(재로그인 필요).

## 이유

- 단일 RT(1:1) 구조는 기존 인메모리와 동일해 마이그레이션이 단순하다. 다중 디바이스는 key 설계가 별도로 필요해 범위를 분리했다.
- sliding TTL은 활성 사용자에게 자연스러운 세션 연장과 미접속 시 자동 만료를 동시에 만족하는 가장 보편적인 패턴이다.
- 추상화 생략은 변경 파일을 `AuthService` 하나로 좁힌다. 1:1 매핑에 인터페이스를 두면 구현체만 늘고 실익이 없다.
- 503 명시는 클라이언트가 "일시적 장애, 재시도 가능"으로 해석하게 한다.

## 결과

- 서버 재시작에도 RT가 유지되고 다중 인스턴스 배포가 가능해진다.
- 기존 인메모리 RT는 마이그레이션 시점에 전부 폐기된다(개발 단계, 재로그인 필요 — 문제 없음).

## 후속 결정 (별도 이슈)

- 다중 디바이스 지원 여부 및 deviceId 발급 방식
- AT 블랙리스트 도입 → 즉각 로그아웃
- ADR-0001 1단계 나머지: OAuth2 authorization request/state Redis 이전
- Redis 운영 설정(AUTH, TLS, 클러스터/센티넬)
