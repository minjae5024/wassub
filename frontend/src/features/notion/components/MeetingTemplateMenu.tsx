"use client";

import { useEffect, useMemo, useState, type ReactNode } from "react";
import {
  createNotionDocument,
  getNotionDatabaseStatus,
  getNotionTemplates,
  NOTION_PURPOSE_LABEL,
  type NotionDatabaseStatus,
  type NotionDocumentCreation,
  type NotionTemplate,
  type NotionTemplatePurpose,
} from "@/features/notion/api/notion-api";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";
import { ApiRequestError } from "@/lib/api/http-client";

type Props = { placement?: "top" | "bottom"; compact?: boolean };
type PendingRequest = { purpose: NotionTemplatePurpose; idempotencyKey: string };

export function MeetingTemplateMenu({ placement = "top", compact = false }: Props) {
  const activeWorkspace = useActiveWorkspace();
  const [templates, setTemplates] = useState<NotionTemplate[]>([]);
  const [databaseStatus, setDatabaseStatus] = useState<NotionDatabaseStatus | null>(null);
  const [loading, setLoading] = useState(true);
  const [pending, setPending] = useState<PendingRequest | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [result, setResult] = useState<NotionDocumentCreation | null>(null);

  const workspace = activeWorkspace.status === "ready" ? activeWorkspace.workspace : null;

  useEffect(() => {
    if (!workspace) return;
    const controller = new AbortController();
    void Promise.all([
      getNotionTemplates(workspace.workspaceId, controller.signal),
      getNotionDatabaseStatus(workspace.workspaceId, controller.signal),
    ]).then(([nextTemplates, nextStatus]) => {
      setTemplates(nextTemplates);
      setDatabaseStatus(nextStatus);
      setLoading(false);
    }).catch((error: unknown) => {
      if (error instanceof DOMException && error.name === "AbortError") return;
      setMessage("템플릿 설정을 불러오지 못했습니다.");
      setLoading(false);
    });
    return () => controller.abort();
  }, [workspace]);

  const creatableTemplates = useMemo(() => templates.filter((template) =>
    databaseStatus?.items.some((item) => item.purpose === template.purpose && item.status === "ACTIVE"),
  ), [databaseStatus, templates]);

  async function createDocument(purpose: NotionTemplatePurpose) {
    if (!workspace || pending && pending.purpose !== purpose) return;
    const request = pending ?? { purpose, idempotencyKey: crypto.randomUUID() };
    setPending(request);
    setMessage(null);
    setResult(null);
    try {
      const created = await createNotionDocument(workspace.workspaceId, purpose, request.idempotencyKey);
      setResult(created);
      setMessage(created.replayed ? "기존 문서 생성 결과를 확인했습니다." : "Notion 문서를 생성했습니다.");
      setPending(null);
    } catch (caught) {
      const apiError = caught instanceof ApiRequestError ? caught : null;
      setMessage(
        apiError?.status === 503
          ? "문서 생성 결과를 확인할 수 없습니다. 새 요청을 만들지 말고 같은 요청으로 다시 확인해 주세요."
          : apiError?.status === 409
            ? `${apiError.message} 같은 요청으로 다시 확인할 수 있습니다.`
            : apiError?.message ?? "Notion 문서를 생성하지 못했습니다.",
      );
    }
  }

  function dismissResult() {
    setMessage(null);
    setResult(null);
  }

  return (
    <div className="relative">
      <div className="group relative">
        <button type="button" aria-haspopup="menu" className={`flex items-center border-2 border-line bg-surface font-mono font-black hover:bg-surface-subtle focus-visible:outline-2 focus-visible:outline-accent ${compact ? "gap-1.5 px-3 py-2 text-[10px] shadow-[2px_2px_0_var(--theme-line)] sm:text-xs" : "gap-2 px-5 py-3 text-sm shadow-[4px_4px_0_var(--theme-line)]"}`}>
          문서 생성 <ChevronUpIcon />
        </button>
        <div className={`invisible absolute right-0 z-20 w-72 translate-y-1 opacity-0 transition-[opacity,transform,visibility] group-hover:visible group-hover:translate-y-0 group-hover:opacity-100 group-focus-within:visible group-focus-within:translate-y-0 group-focus-within:opacity-100 ${placement === "bottom" ? "top-full pt-3" : "bottom-full pb-3"}`}>
          <div className="border-2 border-line bg-surface shadow-[4px_4px_0_var(--theme-line)]">
            <p className="border-b-2 border-line px-4 py-3 font-mono text-xs font-black">템플릿 선택</p>
            {loading ? <p className="p-4 text-sm text-content-muted">설정을 확인하는 중입니다.</p> : null}
            {!loading && creatableTemplates.length === 0 ? (
              <div className="p-4"><p className="text-sm text-content-muted">생성 가능한 템플릿이 없습니다.</p><a href="/settings/integrations/notion" className="mt-2 inline-block text-xs font-black text-accent underline">Notion 설정으로 이동</a></div>
            ) : null}
            {creatableTemplates.length > 0 ? <ul role="menu" aria-label="Notion 문서 템플릿">{creatableTemplates.map((template) => (
              <li key={template.purpose} role="none"><button type="button" role="menuitem" disabled={pending !== null} onClick={() => void createDocument(template.purpose)} className="w-full px-4 py-3 text-left text-sm font-bold hover:bg-highlight disabled:opacity-50">{pending?.purpose === template.purpose ? "생성 확인 중…" : `${NOTION_PURPOSE_LABEL[template.purpose]} · ${template.title}`}</button></li>
            ))}</ul> : null}
          </div>
        </div>
      </div>
      {message ? (
        <div role="status" className="absolute bottom-full right-0 z-30 mb-3 w-80 border-2 border-line bg-surface p-3 text-xs shadow-[3px_3px_0_var(--theme-line)]">
          <div className="flex items-start justify-between gap-3">
            <p>{message}</p>
            {result ? (
              <button
                type="button"
                aria-label="문서 생성 안내 닫기"
                onClick={dismissResult}
                className="-mr-1 -mt-1 grid size-6 shrink-0 place-items-center border-2 border-line bg-surface font-black hover:bg-surface-subtle focus-visible:outline-2 focus-visible:outline-accent"
              >
                ×
              </button>
            ) : null}
          </div>
          {pending ? <button type="button" onClick={() => void createDocument(pending.purpose)} className="mt-2 font-black text-accent underline">같은 요청으로 다시 확인</button> : null}
          {result ? <a href={result.url} target="_blank" rel="noopener noreferrer" className="mt-2 inline-block font-black text-accent underline">Notion에서 열기 ↗</a> : null}
        </div>
      ) : null}
    </div>
  );
}

function ChevronUpIcon(): ReactNode {
  return <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="size-4"><path d="m6 15 6-6 6 6" /></svg>;
}
