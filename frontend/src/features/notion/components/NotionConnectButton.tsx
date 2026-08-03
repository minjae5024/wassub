"use client";

import { useState } from "react";
import { notionRepository } from "@/features/notion/api/notion-api";
import {
  startNotionConnection,
  type NotionOAuthAuthorization,
} from "@/features/notion/start-notion-connection";

type NotionConnectButtonProps = {
  workspaceId: number;
  authorize?: (workspaceId: number) => Promise<NotionOAuthAuthorization>;
  navigate?: (url: string) => void;
};

export function NotionConnectButton({
  workspaceId,
  authorize = notionRepository.startOAuth,
  navigate = (url) => window.location.assign(url),
}: NotionConnectButtonProps) {
  const [isStarting, setIsStarting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function connect() {
    setIsStarting(true);
    setError(null);

    try {
      await startNotionConnection(workspaceId, {
        authorize,
        navigate,
      });
    } catch {
      setError("Notion 연결을 시작하지 못했습니다. 잠시 후 다시 시도해주세요.");
      setIsStarting(false);
    }
  }

  return (
    <div className="mt-4">
      <button
        type="button"
        disabled={isStarting}
        onClick={() => void connect()}
        className="border-2 border-line bg-line px-4 py-2 font-mono text-xs font-black text-on-strong shadow-[3px_3px_0_var(--theme-highlight)] disabled:cursor-wait disabled:opacity-60"
      >
        {isStarting ? "Notion으로 이동 중…" : "Notion 연결하기"}
      </button>
      {error ? (
        <p role="alert" className="mt-2 text-xs text-danger-content">
          {error}
        </p>
      ) : null}
    </div>
  );
}
