import type { TokenResponse } from "../api/auth-api";

const AUTH_TOKENS_KEY = "wassub.auth.tokens";

export type TokenPersistence = "persistent" | "session";

export interface AuthTokenStore {
  save(tokens: TokenResponse, persistence: TokenPersistence): void;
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

  clear() {
    window.localStorage.removeItem(AUTH_TOKENS_KEY);
    window.sessionStorage.removeItem(AUTH_TOKENS_KEY);
  }
}

export const authTokenStore: AuthTokenStore = new BrowserAuthTokenStore();
