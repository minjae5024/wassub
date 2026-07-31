import {
  getApiBaseUrl,
  getJson,
  postJson,
  postWithoutBody,
} from "@/lib/api/http-client";
import type { TokenResponse } from "../types";

export type { TokenResponse } from "../types";

export type OAuthCodeExchangeRequest = {
  code: string;
};

export type RefreshTokenRequest = {
  refreshToken: string;
};

export type CurrentUser = {
  userId: number;
  name: string;
  email: string;
  gitlabUserId: number | null;
  gitlabUsername: string | null;
  gitlabName: string | null;
  gitlabAvatarUrl: string | null;
  gitlabInstanceId: string | null;
};

function parseTokenResponse(value: unknown): TokenResponse {
  if (!value || typeof value !== "object") {
    throw new TypeError("Invalid token response");
  }

  const tokens = value as Partial<TokenResponse>;
  if (
    typeof tokens.accessToken !== "string" ||
    typeof tokens.refreshToken !== "string" ||
    typeof tokens.expiresIn !== "number"
  ) {
    throw new TypeError("Invalid token response");
  }

  return {
    accessToken: tokens.accessToken,
    refreshToken: tokens.refreshToken,
    expiresIn: tokens.expiresIn,
  };
}

function parseNullableString(value: unknown, field: string) {
  if (value !== null && typeof value !== "string") {
    throw new TypeError(`Invalid ${field}`);
  }
  return value;
}

function parseCurrentUser(value: unknown): CurrentUser {
  if (!value || typeof value !== "object") {
    throw new TypeError("Invalid current user response");
  }

  const user = value as Record<string, unknown>;
  if (
    typeof user.userId !== "number" ||
    typeof user.name !== "string" ||
    typeof user.email !== "string" ||
    (user.gitlabUserId !== null && typeof user.gitlabUserId !== "number")
  ) {
    throw new TypeError("Invalid current user response");
  }

  return {
    userId: user.userId,
    name: user.name,
    email: user.email,
    gitlabUserId: user.gitlabUserId,
    gitlabUsername: parseNullableString(
      user.gitlabUsername,
      "gitlabUsername",
    ),
    gitlabName: parseNullableString(user.gitlabName, "gitlabName"),
    gitlabAvatarUrl: parseNullableString(
      user.gitlabAvatarUrl,
      "gitlabAvatarUrl",
    ),
    gitlabInstanceId: parseNullableString(
      user.gitlabInstanceId,
      "gitlabInstanceId",
    ),
  };
}

function parseEmptyResponse(value: unknown) {
  if (value !== null && value !== undefined) {
    throw new TypeError("Invalid empty response");
  }
  return null;
}

export function getGitLabOAuthLoginUrl() {
  return `${getApiBaseUrl()}/api/auth/oauth/gitlab`;
}

export async function exchangeOAuthCode(code: string) {
  const response = await postJson<OAuthCodeExchangeRequest, TokenResponse>(
    "/api/auth/oauth/exchange",
    { code },
    parseTokenResponse,
    { authenticated: false },
  );
  return response.data;
}

export async function refresh(refreshToken: string) {
  const response = await postJson<RefreshTokenRequest, TokenResponse>(
    "/api/auth/refresh",
    { refreshToken },
    parseTokenResponse,
    { authenticated: false },
  );
  return response.data;
}

export async function logout() {
  await postWithoutBody("/api/auth/logout", parseEmptyResponse);
}

export async function getMe(signal?: AbortSignal) {
  const response = await getJson("/api/me", parseCurrentUser, { signal });
  return response.data;
}
