"use client";

import { useEffect, useState } from "react";
import { jiraDashboardRepository } from "@/features/jira/api/jira-api";

export function JiraDashboardWidgetActions() {
  const [jiraUrl, setJiraUrl] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();

    void jiraDashboardRepository
      .getConnection(controller.signal)
      .then((connection) => {
        if (connection.connected && connection.siteUrl) {
          setJiraUrl(getSafeJiraUrl(connection.siteUrl));
        }
      })
      .catch((error: unknown) => {
        if (!(error instanceof DOMException && error.name === "AbortError")) {
          setJiraUrl(null);
        }
      });

    return () => controller.abort();
  }, []);

  if (!jiraUrl) {
    return (
      <span
        aria-disabled="true"
        className="cursor-not-allowed border-2 border-line bg-surface-subtle px-3 py-2 font-mono text-[10px] font-black text-content-muted opacity-60 sm:text-xs"
      >
        Jira로 이동
      </span>
    );
  }

  return (
    <a
      href={jiraUrl}
      target="_blank"
      rel="noreferrer"
      className="border-2 border-line bg-highlight px-3 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs"
    >
      Jira로 이동
    </a>
  );
}

function getSafeJiraUrl(siteUrl: string) {
  try {
    const url = new URL(siteUrl);
    return url.protocol === "https:" ? url.toString() : null;
  } catch {
    return null;
  }
}
