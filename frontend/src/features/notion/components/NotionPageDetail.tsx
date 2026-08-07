"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { NotionMarkdown } from "@/features/notion/components/NotionMarkdown";
import { getNotionPageMarkdown } from "@/features/notion/api/notion-api";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";

type State =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; markdown: string };

export function NotionPageDetail({ pageId }: { pageId: string }) {
  const activeWorkspace = useActiveWorkspace();
  const [state, setState] = useState<State>({ status: "loading" });

  useEffect(() => {
    if (activeWorkspace.status !== "ready") return;
    const controller = new AbortController();
    void getNotionPageMarkdown(activeWorkspace.workspace.workspaceId, pageId, controller.signal)
      .then((markdown) => setState({ status: "ready", markdown }))
      .catch((error: unknown) => {
        if (error instanceof DOMException && error.name === "AbortError") return;
        setState({ status: "error", message: "Notion 페이지 내용을 불러오지 못했습니다." });
      });
    return () => controller.abort();
  }, [activeWorkspace, pageId]);

  if (activeWorkspace.status === "loading" || state.status === "loading") {
    return <Status>Notion 페이지를 불러오는 중입니다.</Status>;
  }
  if (activeWorkspace.status !== "ready") {
    return <Status>사용할 수 있는 워크스페이스가 없습니다.</Status>;
  }
  if (state.status === "error") {
    return <Status error>{state.message}</Status>;
  }

  return (
    <main className="mx-auto w-full max-w-4xl py-4 sm:py-8">
      <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
        <Link href="/dashboard" className="border-2 border-line bg-surface px-3 py-2 text-xs font-black">← 대시보드</Link>
      </div>
      <section className="border-2 border-line bg-surface p-5 shadow-[6px_6px_0_var(--theme-line)] sm:p-8">
        <header className="mb-7 border-b-2 border-line pb-5">
          <p className="font-mono text-[10px] font-black uppercase tracking-[0.16em] text-accent">Notion Page</p>
          <h1 className="mt-2 text-2xl font-black sm:text-3xl">Notion 페이지</h1>
        </header>
        <NotionMarkdown markdown={state.markdown} />
      </section>
    </main>
  );
}

function Status({ children, error = false }: { children: string; error?: boolean }) {
  return <main className="grid min-h-64 place-items-center"><p role={error ? "alert" : "status"} className={error ? "text-danger-content" : "text-content-muted"}>{children}</p></main>;
}
