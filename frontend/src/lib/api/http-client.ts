const DEFAULT_API_BASE_URL = "http://localhost:8080";

function getApiBaseUrl() {
  return (process.env.NEXT_PUBLIC_API_BASE_URL ?? DEFAULT_API_BASE_URL).replace(
    /\/+$/,
    "",
  );
}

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

export async function postJson<TRequest, TResponse>(
  path: string,
  body: TRequest,
  parseData: (value: unknown) => TResponse,
): Promise<ApiSuccessResponse<TResponse>> {
  let response: Response;

  try {
    response = await fetch(`${getApiBaseUrl()}${path}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
      },
      body: JSON.stringify(body),
    });
  } catch {
    throw new ApiRequestError(
      0,
      "서버에 연결할 수 없습니다. 잠시 후 다시 시도해주세요.",
    );
  }

  const payload: unknown = await response.json().catch(() => undefined);

  if (!response.ok) {
    const details = isApiErrorResponse(payload) ? payload : undefined;
    throw new ApiRequestError(
      response.status,
      details?.message ?? "요청을 처리하지 못했습니다.",
      details,
    );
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
    typeof success.timestamp !== "string" ||
    !("data" in success)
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

export async function getJson<TResponse>(
  path: string,
  parseData: (value: unknown) => TResponse,
  options: { accessToken?: string; signal?: AbortSignal } = {},
): Promise<ApiSuccessResponse<TResponse>> {
  let response: Response;

  try {
    response = await fetch(`${getApiBaseUrl()}${path}`, {
      method: "GET",
      headers: options.accessToken
        ? { Authorization: `Bearer ${options.accessToken}` }
        : undefined,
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

  if (!response.ok) {
    const details = isApiErrorResponse(payload) ? payload : undefined;
    throw new ApiRequestError(
      response.status,
      details?.message ?? "요청을 처리하지 못했습니다.",
      details,
    );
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
    typeof success.timestamp !== "string" ||
    !("data" in success)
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
