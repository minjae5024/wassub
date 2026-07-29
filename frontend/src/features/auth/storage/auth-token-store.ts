import type { TokenResponse } from "../types";

const AUTH_TOKENS_KEY = "wassub.auth.tokens";

export interface AuthTokenStore {
  save(tokens: TokenResponse): void;
  load(): TokenResponse | null;
  getAccessToken(): string | null;
  getRefreshToken(): string | null;
  clear(): void;
}

class BrowserAuthTokenStore implements AuthTokenStore {
  save(tokens: TokenResponse) {
    window.localStorage.removeItem(AUTH_TOKENS_KEY);
    window.sessionStorage.setItem(AUTH_TOKENS_KEY, JSON.stringify(tokens));
  }

  getAccessToken() {
    return this.getTokens()?.accessToken ?? null;
  }

  getRefreshToken() {
    return this.getTokens()?.refreshToken ?? null;
  }

  load() {
    return this.getTokens();
  }

  clear() {
    window.localStorage.removeItem(AUTH_TOKENS_KEY);
    window.sessionStorage.removeItem(AUTH_TOKENS_KEY);
  }

  private getTokens(): TokenResponse | null {
    const serialized =
      window.sessionStorage.getItem(AUTH_TOKENS_KEY) ??
      window.localStorage.getItem(AUTH_TOKENS_KEY);

    if (!serialized) {
      return null;
    }

    try {
      const value: unknown = JSON.parse(serialized);
      if (!value || typeof value !== "object") {
        this.clear();
        return null;
      }

      const tokens = value as Partial<TokenResponse>;
      if (
        typeof tokens.accessToken !== "string" ||
        typeof tokens.refreshToken !== "string" ||
        typeof tokens.expiresIn !== "number"
      ) {
        this.clear();
        return null;
      }

      return {
        accessToken: tokens.accessToken,
        refreshToken: tokens.refreshToken,
        expiresIn: tokens.expiresIn,
      };
    } catch {
      this.clear();
      return null;
    }
  }
}

export const authTokenStore: AuthTokenStore = new BrowserAuthTokenStore();
