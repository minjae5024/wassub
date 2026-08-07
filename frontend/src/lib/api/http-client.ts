import {
  clearAuthentication,
  getAccessToken,
  refreshAccessToken,
} from "@/lib/api/auth-session";
import { getApiBaseUrl } from "@/lib/api/http-client-base";

export { getApiBaseUrl } from "@/lib/api/http-client-base";

type ApiRequestOptions = {
  accessToken?: string;
  authenticated?: boolean;
  credentials?: RequestCredentials;
  headers?: HeadersInit;
  signal?: AbortSignal;
};

export type ApiSuccessResponse<T> = {
  success: true;
  status: number;
  message: string;
  data: T;
  timestamp: string;
};

export type ApiFieldError = {
  field: string;
  rejectedValue: string;
  reason: string;
};

export type ApiErrorResponse = {
  success: false;
  status: number;
  message: string;
  errors?: ApiFieldError[];
  path: string;
  timestamp: string;
};

export class ApiRequestError extends Error {
  readonly status: number;
  readonly details?: ApiErrorResponse;

  constructor(status: number, message: string, details?: ApiErrorResponse) {
    super(message);
    this.name = "ApiRequestError";
    this.status = status;
    this.details = details;
  }
}

function isApiErrorResponse(value: unknown): value is ApiErrorResponse {
  if (!value || typeof value !== "object") {
    return false;
  }

  const response = value as Partial<ApiErrorResponse>;
  return (
    response.success === false &&
    typeof response.status === "number" &&
    typeof response.message === "string"
  );
}

async function requestJson<TResponse>(
  path: string,
  init: RequestInit,
  parseData: (value: unknown) => TResponse,
  options: ApiRequestOptions,
  allowRefresh = true,
): Promise<ApiSuccessResponse<TResponse>> {
  let response: Response;
  const authenticated = options.authenticated ?? true;
  const headers = new Headers(init.headers);

  if (authenticated) {
    const accessToken =
      options.accessToken ?? getAccessToken();
    if (!accessToken) {
      clearAuthentication();
      throw new ApiRequestError(401, "로그인이 필요합니다.");
    }
    headers.set("Authorization", `Bearer ${accessToken}`);
  }

  try {
    response = await fetch(`${getApiBaseUrl()}${path}`, {
      ...init,
      credentials: options.credentials,
      headers,
      signal: options.signal,
    });
  } catch (error) {
    if (error instanceof DOMException && error.name === "AbortError") {
      throw error;
    }
    throw new ApiRequestError(
      0,
      "서버에 연결할 수 없습니다. 잠시 후 다시 시도해주세요.",
    );
  }

  const payload: unknown = await response.json().catch(() => undefined);

  if (response.status === 401 && authenticated && allowRefresh) {
    try {
      await refreshAccessToken();
      return requestJson(path, init, parseData, options, false);
    } catch {
      clearAuthentication();
      throw new ApiRequestError(401, "로그인이 만료되었습니다.");
    }
  }

  if (!response.ok) {
    const details = isApiErrorResponse(payload) ? payload : undefined;
    throw new ApiRequestError(
      response.status,
      details?.message ?? "요청을 처리하지 못했습니다.",
      details,
    );
  }

  if (response.status === 204) {
    return {
      success: true,
      status: response.status,
      message: "No Content",
      data: parseData(undefined),
      timestamp: new Date().toISOString(),
    };
  }

  if (!payload || typeof payload !== "object") {
    throw new ApiRequestError(
      response.status,
      "서버 응답 형식이 올바르지 않습니다.",
    );
  }

  const success = payload as Partial<ApiSuccessResponse<unknown>>;
  if (
    success.success !== true ||
    typeof success.status !== "number" ||
    typeof success.message !== "string" ||
    typeof success.timestamp !== "string"
  ) {
    throw new ApiRequestError(
      response.status,
      "서버 응답 형식이 올바르지 않습니다.",
    );
  }

  let data: TResponse;
  try {
    data = parseData(success.data);
  } catch {
    throw new ApiRequestError(
      response.status,
      "서버 응답 형식이 올바르지 않습니다.",
    );
  }

  return {
    success: true,
    status: success.status,
    message: success.message,
    data,
    timestamp: success.timestamp,
  };
}

export function getJson<TResponse>(
  path: string,
  parseData: (value: unknown) => TResponse,
  options: ApiRequestOptions = {},
) {
  return requestJson(
    path,
    {
      method: "GET",
      headers: options.headers,
      signal: options.signal,
    },
    parseData,
    options,
  );
}

export function postJson<TRequest, TResponse>(
  path: string,
  body: TRequest,
  parseData: (value: unknown) => TResponse,
  options: ApiRequestOptions = {},
) {
  return requestJson(
    path,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...options.headers,
      },
      body: JSON.stringify(body),
      signal: options.signal,
    },
    parseData,
    options,
  );
}

export function postWithoutBody<TResponse>(
  path: string,
  parseData: (value: unknown) => TResponse,
  options: ApiRequestOptions = {},
) {
  return requestJson(
    path,
    {
      method: "POST",
      headers: options.headers,
      signal: options.signal,
    },
    parseData,
    options,
  );
}

export function patchJson<TRequest, TResponse>(
  path: string,
  body: TRequest,
  parseData: (value: unknown) => TResponse,
  options: ApiRequestOptions = {},
) {
  return requestJson(
    path,
    {
      method: "PATCH",
      headers: {
        "Content-Type": "application/json",
        ...options.headers,
      },
      body: JSON.stringify(body),
      signal: options.signal,
    },
    parseData,
    options,
  );
}

export function putJson<TRequest, TResponse>(
  path: string,
  body: TRequest,
  parseData: (value: unknown) => TResponse,
  options: ApiRequestOptions = {},
) {
  return requestJson(
    path,
    {
      method: "PUT",
      headers: {
        "Content-Type": "application/json",
        ...options.headers,
      },
      body: JSON.stringify(body),
      signal: options.signal,
    },
    parseData,
    options,
  );
}

export function deleteJson<TResponse>(
  path: string,
  parseData: (value: unknown) => TResponse,
  options: ApiRequestOptions = {},
) {
  return requestJson(
    path,
    {
      method: "DELETE",
      headers: options.headers,
      signal: options.signal,
    },
    parseData,
    options,
  );
}

export function deleteWithoutBody(
  path: string,
  options: ApiRequestOptions = {},
) {
  return deleteJson(path, () => undefined, options);
}
