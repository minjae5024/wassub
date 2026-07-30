"use client";

import { useState } from "react";
import { jiraDashboardRepository } from "@/features/jira/api/jira-api";

export function JiraConnectButton() {
  const [isStarting, setIsStarting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function connect() {
    setIsStarting(true);
    setError(null);
    try {
      const authorizeUrl = await jiraDashboardRepository.getAuthorizeUrl();
      window.location.assign(authorizeUrl);
    } catch {
      setError("Jira 연동을 시작하지 못했습니다. 잠시 후 다시 시도해주세요.");
      setIsStarting(false);
    }
  }

  return (
    <div className="mt-3">
      <button
        type="button"
        disabled={isStarting}
        onClick={() => void connect()}
        className="border-2 border-line bg-accent px-3 py-2 font-mono text-xs font-black text-on-strong shadow-[3px_3px_0_var(--theme-line)] disabled:cursor-wait disabled:opacity-60"
      >
        {isStarting ? "Jira로 이동 중…" : "Jira 연동하기"}
      </button>
      {error ? (
        <p role="alert" className="mt-2 text-xs text-danger-content">
          {error}
        </p>
      ) : null}
    </div>
  );
}
