import { postJson } from "@/lib/api/http-client";

export type LoginRequest = {
  email: string;
  password: string;
};

export type SignupRequest = {
  name: string;
  email: string;
  password: string;
  passwordConfirm: string;
  terms: boolean;
};

export type TokenResponse = {
  accessToken: string;
  refreshToken: string;
  expiresIn: number;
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

export async function login(request: LoginRequest) {
  const response = await postJson<LoginRequest, TokenResponse>(
    "/api/auth/login",
    request,
    parseTokenResponse,
  );
  return response.data;
}

export async function signup(request: SignupRequest) {
  const response = await postJson<SignupRequest, TokenResponse>(
    "/api/auth/signup",
    request,
    parseTokenResponse,
  );
  return response.data;
}
