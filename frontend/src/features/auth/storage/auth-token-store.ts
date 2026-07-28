import type { TokenResponse } from "../api/auth-api";

const AUTH_TOKENS_KEY = "wassub.auth.tokens";

export type TokenPersistence = "persistent" | "session";

export interface AuthTokenStore {
  save(tokens: TokenResponse, persistence: TokenPersistence): void;
  load(): TokenResponse | null;
  clear(): void;
}

class BrowserAuthTokenStore implements AuthTokenStore {
  save(tokens: TokenResponse, persistence: TokenPersistence) {
    const target =
      persistence === "persistent" ? window.localStorage : window.sessionStorage;
    const stale =
      persistence === "persistent" ? window.sessionStorage : window.localStorage;

    stale.removeItem(AUTH_TOKENS_KEY);
    target.setItem(AUTH_TOKENS_KEY, JSON.stringify(tokens));
  }

  load() {
    const saved =
      window.sessionStorage.getItem(AUTH_TOKENS_KEY) ??
      window.localStorage.getItem(AUTH_TOKENS_KEY);

    if (!saved) {
      return null;
    }

    try {
      const tokens = JSON.parse(saved) as Partial<TokenResponse>;
      if (
        typeof tokens.accessToken !== "string" ||
        typeof tokens.refreshToken !== "string" ||
        typeof tokens.expiresIn !== "number"
      ) {
        return null;
      }
      return tokens as TokenResponse;
    } catch {
      return null;
    }
  }

  clear() {
    window.localStorage.removeItem(AUTH_TOKENS_KEY);
    window.sessionStorage.removeItem(AUTH_TOKENS_KEY);
  }
}

export const authTokenStore: AuthTokenStore = new BrowserAuthTokenStore();
