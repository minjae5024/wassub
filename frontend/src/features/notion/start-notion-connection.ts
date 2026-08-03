export type NotionOAuthAuthorization = {
  authorizationUrl: string;
  expiresAt: string;
};

type StartNotionConnectionDependencies = {
  authorize: (workspaceId: number) => Promise<NotionOAuthAuthorization>;
  navigate: (url: string) => void;
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === "object";
}

export function parseNotionOAuthAuthorization(
  value: unknown,
): NotionOAuthAuthorization {
  if (
    !isRecord(value) ||
    typeof value.authorizationUrl !== "string" ||
    value.authorizationUrl.length === 0 ||
    typeof value.expiresAt !== "string" ||
    value.expiresAt.length === 0
  ) {
    throw new TypeError("Invalid Notion OAuth authorization response");
  }

  let authorizationUrl: URL;
  try {
    authorizationUrl = new URL(value.authorizationUrl);
  } catch {
    throw new TypeError("Invalid Notion OAuth authorization URL");
  }

  if (
    authorizationUrl.origin !== "https://api.notion.com" ||
    authorizationUrl.pathname !== "/v1/oauth/authorize" ||
    !Number.isFinite(Date.parse(value.expiresAt))
  ) {
    throw new TypeError("Invalid Notion OAuth authorization response");
  }

  return {
    authorizationUrl: authorizationUrl.toString(),
    expiresAt: value.expiresAt,
  };
}

export async function startNotionConnection(
  workspaceId: number,
  dependencies: StartNotionConnectionDependencies,
) {
  const authorization = await dependencies.authorize(workspaceId);
  dependencies.navigate(authorization.authorizationUrl);
}
