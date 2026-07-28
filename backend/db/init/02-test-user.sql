-- 로컬 개발 전용 테스트 계정. 01-schema.sql로 users 테이블을 만든 뒤 실행된다.
INSERT INTO users (name, email, password, role)
VALUES (
    'Test User',
    'test@example.com',
    '$2a$10$ZUKGFR67YFcfsgp/U2ePveJ2A8AA/kdgJU7mixfj8Julke/1Pg6Aq',
    'USER'
)
ON CONFLICT (email) DO NOTHING;
