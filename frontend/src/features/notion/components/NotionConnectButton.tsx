"use client";

import { useState } from "react";
import { startNotionOAuth } from "@/features/notion/api/notion-api";

export function NotionConnectButton({
  workspaceId,
  reconnect = false,
}: {
  workspaceId: number;
  reconnect?: boolean;
}) {
  const [isStarting, setIsStarting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function connect() {
    if (isStarting) return;
    setIsStarting(true);
    setError(null);
    try {
      const result = await startNotionOAuth(workspaceId);
      window.location.assign(result.authorizationUrl);
    } catch {
      setError("Notion 연동을 시작하지 못했습니다. 잠시 후 다시 시도해 주세요.");
      setIsStarting(false);
    }
  }

  return (
    <div>
      <button
        type="button"
        disabled={isStarting}
        onClick={() => void connect()}
        className="border-2 border-line bg-accent px-3 py-2 font-mono text-xs font-black text-on-strong shadow-[3px_3px_0_var(--theme-line)] disabled:cursor-wait disabled:opacity-60"
      >
        {isStarting
          ? "Notion으로 이동 중…"
          : reconnect
            ? "Notion 재연결"
            : "Notion 연결하기"}
      </button>
      {error ? (
        <p role="alert" className="mt-2 text-xs text-danger-content">
          {error}
        </p>
      ) : null}
    </div>
  );
}
