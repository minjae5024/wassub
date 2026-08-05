"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  createNotionDatabases,
  getNotionDatabaseStatus,
  getNotionPages,
  NOTION_PURPOSE_LABEL,
  type NotionDatabaseSetupResult,
  type NotionDatabaseStatus,
  type NotionPage,
} from "@/features/notion/api/notion-api";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";
import { ApiRequestError } from "@/lib/api/http-client";

export function NotionDatabaseSetupCard() {
  const activeWorkspace = useActiveWorkspace();
  const [databaseStatus, setDatabaseStatus] = useState<NotionDatabaseStatus | null>(null);
  const [pages, setPages] = useState<NotionPage[]>([]);
  const [pagesTruncated, setPagesTruncated] = useState(false);
  const [selectedPageId, setSelectedPageId] = useState("");
  const [setupResult, setSetupResult] = useState<NotionDatabaseSetupResult | null>(null);
  const [status, setStatus] = useState<"loading" | "ready" | "error">("loading");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const workspace = activeWorkspace.status === "ready" ? activeWorkspace.workspace : null;
  const isOwner = workspace?.role === "OWNER";

  const load = useCallback(async (signal?: AbortSignal) => {
    if (!workspace) return;
    try {
      const [nextStatus, pageResult] = await Promise.all([
        getNotionDatabaseStatus(workspace.workspaceId, signal),
        isOwner ? getNotionPages(workspace.workspaceId, signal) : Promise.resolve(null),
      ]);
      setDatabaseStatus(nextStatus);
      if (pageResult) {
        setPages(pageResult.pages);
        setPagesTruncated(pageResult.truncated);
      }
      setStatus("ready");
    } catch (caught) {
      if (caught instanceof DOMException && caught.name === "AbortError") return;
      setError(caught instanceof ApiRequestError ? caught.message : "Notion Database 상태를 불러오지 못했습니다.");
      setStatus("error");
    }
  }, [isOwner, workspace]);

  useEffect(() => {
    const controller = new AbortController();
    // The loader only updates React state after its network requests settle.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    void load(controller.signal);
    return () => controller.abort();
  }, [load]);

  const configuredParentPageId = useMemo(
    () => databaseStatus?.items.find((item) => item.parentPageId)?.parentPageId ?? null,
    [databaseStatus],
  );

  const effectiveSelectedPageId = configuredParentPageId ?? selectedPageId;

  async function setup() {
    if (!workspace || !isOwner || !effectiveSelectedPageId || pending) return;
    setPending(true);
    setError(null);
    setSetupResult(null);
    try {
      setSetupResult(await createNotionDatabases(workspace.workspaceId, effectiveSelectedPageId));
      setDatabaseStatus(await getNotionDatabaseStatus(workspace.workspaceId));
      window.dispatchEvent(new Event("notion-database-updated"));
    } catch (caught) {
      setError(caught instanceof ApiRequestError ? caught.message : "기본 Database를 생성하지 못했습니다.");
    } finally {
      setPending(false);
    }
  }

  if (activeWorkspace.status === "loading") return null;
  if (!workspace) return null;

  return (
    <section className="mt-8 border-2 border-line bg-surface p-5 shadow-[5px_5px_0_var(--theme-line)] sm:p-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="text-[11px] font-black uppercase tracking-[0.16em] text-accent">Notion Database</p>
          <h3 className="mt-1 text-lg font-black">기본 문서 공간 설정</h3>
        </div>
        {databaseStatus ? <span className="border-2 border-line px-2 py-1 text-xs font-black">{databaseStatus.overallStatus === "COMPLETED" ? "설정 완료" : "설정 필요"}</span> : null}
      </div>

      {status === "loading" ? <p role="status" className="mt-4 text-sm text-content-muted">Database 상태를 확인하는 중입니다.</p> : null}
      {status === "error" ? <button type="button" onClick={() => { setStatus("loading"); setError(null); void load(); }} className="mt-4 border-2 border-line px-3 py-2 text-xs font-black">다시 시도</button> : null}
      {error ? <p role="alert" className="mt-3 text-sm text-danger-content">{error}</p> : null}

      {databaseStatus ? (
        <ul className="mt-5 grid gap-3 sm:grid-cols-2">
          {databaseStatus.items.map((item) => (
            <li key={item.purpose} className="border-2 border-line-subtle bg-surface-subtle p-3">
              <div className="flex items-center justify-between gap-2"><strong className="text-sm">{NOTION_PURPOSE_LABEL[item.purpose]}</strong><span className="font-mono text-[10px] font-black">{item.status}</span></div>
              {item.parentPageId ? <p className="mt-2 truncate text-[11px] text-content-muted">부모 페이지: {item.parentPageId}</p> : null}
              {item.failureCode ? <p className="mt-2 text-xs text-danger-content">{item.failureCode}</p> : null}
              {item.status === "RECONCILIATION_REQUIRED" ? <p className="mt-2 text-xs text-danger-content">외부 생성 결과를 운영자에게 확인해 주세요. 자동 재시도할 수 없습니다.</p> : null}
              {item.notionUrl ? <a href={item.notionUrl} target="_blank" rel="noopener noreferrer" className="mt-2 inline-block text-xs font-bold text-accent underline">Notion에서 보기 ↗</a> : null}
            </li>
          ))}
        </ul>
      ) : null}

      {isOwner && status === "ready" ? (
        <div className="mt-5 border-t-2 border-line pt-5">
          <label className="block">
            <span className="font-mono text-xs font-black">Database 부모 페이지</span>
            <select value={effectiveSelectedPageId} onChange={(event) => setSelectedPageId(event.target.value)} disabled={Boolean(configuredParentPageId) || pending} className="mt-2 w-full border-2 border-line bg-surface px-3 py-2 text-sm">
              <option value="">페이지를 선택해 주세요</option>
              {pages.map((page) => <option key={page.pageId} value={page.pageId}>{page.icon ? `${page.icon} ` : ""}{page.title}</option>)}
            </select>
          </label>
          {configuredParentPageId ? <p className="mt-2 text-xs text-content-muted">이미 설정된 부모 페이지는 변경할 수 없습니다.</p> : null}
          {pagesTruncated ? <p className="mt-2 text-xs text-content-muted">접근 가능한 페이지 중 최근 수정된 20개만 표시됩니다.</p> : null}
          <button type="button" disabled={!effectiveSelectedPageId || pending || databaseStatus?.overallStatus === "COMPLETED"} onClick={() => void setup()} className="mt-4 border-2 border-line bg-highlight px-4 py-2 text-sm font-black shadow-[2px_2px_0_var(--theme-line)] disabled:opacity-50">{pending ? "설정 중…" : databaseStatus?.overallStatus === "COMPLETED" ? "설정 완료" : "기본 Database 설정"}</button>
        </div>
      ) : null}

      {setupResult ? <p role="status" className="mt-4 border-l-4 border-accent bg-surface-subtle px-3 py-2 text-sm">생성 {setupResult.createdCount}개 · 기존 {setupResult.existingCount}개 · 실패 {setupResult.failedCount}개 ({setupResult.overallStatus})</p> : null}
    </section>
  );
}
