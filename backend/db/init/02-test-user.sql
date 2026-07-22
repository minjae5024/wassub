INSERT INTO users (name, email, password, role)
VALUES (
    'Test User',
    'test@example.com',
    '$2a$10$ZUKGFR67YFcfsgp/U2ePveJ2A8AA/kdgJU7mixfj8Julke/1Pg6Aq',
    'USER'
)
ON CONFLICT (email) DO NOTHING;
