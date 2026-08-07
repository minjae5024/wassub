import {
  EventStreamContentType,
  fetchEventSource,
  type EventSourceMessage,
} from "@microsoft/fetch-event-source";
import {
  clearAuthentication,
  getAccessToken,
  refreshAccessToken,
} from "@/lib/api/auth-session";
import { getApiBaseUrl } from "@/lib/api/http-client-base";

class FatalSseError extends Error {}
class RetriableSseError extends Error {}

export type AuthenticatedSseStatus =
  | "connecting"
  | "connected"
  | "recovering"
  | "stopped";

type AuthenticatedSseOptions = {
  path: string;
  signal: AbortSignal;
  onMessage(message: EventSourceMessage): void;
  onStatusChange(status: AuthenticatedSseStatus): void;
};

const MAX_RETRY_DELAY_MS = 30_000;

export async function openAuthenticatedSse({
  path,
  signal,
  onMessage,
  onStatusChange,
}: AuthenticatedSseOptions) {
  const accessToken = getAccessToken();
  if (!accessToken) {
    clearAuthentication();
    return;
  }

  const headers: Record<string, string> = {
    accept: EventStreamContentType,
    Authorization: `Bearer ${accessToken}`,
  };
  let refreshedAfterUnauthorized = false;
  let retryCount = 0;

  onStatusChange("connecting");

  try {
    await fetchEventSource(`${getApiBaseUrl()}${path}`, {
      headers,
      signal,
      openWhenHidden: true,
      async onopen(response) {
        if (
          response.ok &&
          response.headers
            .get("content-type")
            ?.startsWith(EventStreamContentType)
        ) {
          refreshedAfterUnauthorized = false;
          retryCount = 0;
          onStatusChange("connected");
          return;
        }

        if (response.status === 401) {
          if (refreshedAfterUnauthorized) {
            clearAuthentication();
            throw new FatalSseError("SSE authentication failed after refresh");
          }

          refreshedAfterUnauthorized = true;
          try {
            const tokens = await refreshAccessToken();
            headers.Authorization = `Bearer ${tokens.accessToken}`;
          } catch {
            clearAuthentication();
            throw new FatalSseError("SSE authentication refresh failed");
          }
          throw new RetriableSseError("Retry SSE with refreshed token");
        }

        if (response.status === 403 || response.status === 404) {
          throw new FatalSseError(`SSE subscription rejected: ${response.status}`);
        }

        if (response.status >= 500 || response.status === 429) {
          throw new RetriableSseError(`SSE temporarily unavailable: ${response.status}`);
        }

        throw new FatalSseError(`Unexpected SSE response: ${response.status}`);
      },
      onmessage: onMessage,
      onclose() {
        throw new RetriableSseError("SSE connection closed");
      },
      onerror(error) {
        if (error instanceof FatalSseError) {
          throw error;
        }

        onStatusChange("recovering");
        const retryDelay = Math.min(
          1_000 * 2 ** retryCount,
          MAX_RETRY_DELAY_MS,
        );
        retryCount += 1;
        return retryDelay;
      },
    });
  } catch (error) {
    if (!signal.aborted && process.env.NODE_ENV === "development") {
      const reason = error instanceof Error ? error.message : "unknown error";
      console.warn(`[SSE] subscription stopped: ${reason}`);
    }
  } finally {
    onStatusChange("stopped");
  }
}
