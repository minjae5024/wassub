import { authTokenStore } from "@/features/auth/storage/auth-token-store";
import type { TokenResponse } from "@/features/auth/types";
import { getApiBaseUrl } from "@/lib/api/http-client-base";

type TokenRefreshResponse = {
  success: true;
  data: unknown;
};

let refreshRequest: Promise<TokenResponse> | null = null;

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

async function requestTokenRefresh(refreshToken: string) {
  const response = await fetch(`${getApiBaseUrl()}/api/auth/refresh`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ refreshToken }),
  });
  const payload: unknown = await response.json().catch(() => undefined);

  if (!response.ok || !payload || typeof payload !== "object") {
    throw new Error("토큰을 재발급하지 못했습니다.");
  }

  const success = payload as Partial<TokenRefreshResponse>;
  if (success.success !== true) {
    throw new Error("토큰을 재발급하지 못했습니다.");
  }

  return parseTokenResponse(success.data);
}

export function getAccessToken() {
  return authTokenStore.getAccessToken();
}

export function refreshAccessToken() {
  if (refreshRequest) {
    return refreshRequest;
  }

  const refreshToken = authTokenStore.getRefreshToken();
  if (!refreshToken) {
    return Promise.reject(new Error("로그인이 만료되었습니다."));
  }

  refreshRequest = requestTokenRefresh(refreshToken)
    .then((tokens) => {
      authTokenStore.save(tokens);
      return tokens;
    })
    .finally(() => {
      refreshRequest = null;
    });

  return refreshRequest;
}

export function clearAuthentication() {
  authTokenStore.clear();
  if (typeof window !== "undefined" && window.location.pathname !== "/login") {
    window.location.assign("/login");
  }
}
