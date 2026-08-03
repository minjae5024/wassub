import assert from "node:assert/strict";
import test from "node:test";

test("백엔드가 발급한 승인 URL로 현재 창을 이동한다", async () => {
  const { startNotionConnection } = await import(
    "./start-notion-connection.ts"
  );
  const calls = [];
  let destination = null;

  await startNotionConnection(42, {
    authorize: async (workspaceId) => {
      calls.push(workspaceId);
      return {
        authorizationUrl:
          "https://api.notion.com/v1/oauth/authorize?state=one-time-state",
        expiresAt: "2026-07-31T10:00:00Z",
      };
    },
    navigate: (url) => {
      destination = url;
    },
  });

  assert.deepEqual(calls, [42]);
  assert.equal(
    destination,
    "https://api.notion.com/v1/oauth/authorize?state=one-time-state",
  );
});

test("OAuth 시작 응답에 승인 URL과 만료 시각이 없으면 거부한다", async () => {
  const { parseNotionOAuthAuthorization } = await import(
    "./start-notion-connection.ts"
  );

  assert.throws(
    () => parseNotionOAuthAuthorization({ authorizationUrl: "" }),
    TypeError,
  );
});

test("브라우저에서 실행할 수 있는 위험한 승인 URL은 거부한다", async () => {
  const { parseNotionOAuthAuthorization } = await import(
    "./start-notion-connection.ts"
  );

  assert.throws(
    () =>
      parseNotionOAuthAuthorization({
        authorizationUrl: "javascript:alert(document.cookie)",
        expiresAt: "2026-07-31T10:00:00Z",
      }),
    TypeError,
  );
});

test("해석할 수 없는 만료 시각은 거부한다", async () => {
  const { parseNotionOAuthAuthorization } = await import(
    "./start-notion-connection.ts"
  );

  assert.throws(
    () =>
      parseNotionOAuthAuthorization({
        authorizationUrl: "https://api.notion.com/v1/oauth/authorize",
        expiresAt: "not-a-date",
      }),
    TypeError,
  );
});

test("Notion 승인 endpoint의 비표준 포트는 거부한다", async () => {
  const { parseNotionOAuthAuthorization } = await import(
    "./start-notion-connection.ts"
  );

  assert.throws(
    () =>
      parseNotionOAuthAuthorization({
        authorizationUrl:
          "https://api.notion.com:444/v1/oauth/authorize?state=state",
        expiresAt: "2026-07-31T10:00:00Z",
      }),
    TypeError,
  );
});
