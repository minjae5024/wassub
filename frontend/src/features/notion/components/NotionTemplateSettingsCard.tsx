"use client";

import { useCallback, useEffect, useState } from "react";
import {
  getNotionDatabaseStatus,
  getNotionTemplates,
  NOTION_PURPOSE_LABEL,
  NOTION_TEMPLATE_PURPOSES,
  saveNotionTemplate,
  type NotionDatabaseStatus,
  type NotionTemplate,
  type NotionTemplatePurpose,
} from "@/features/notion/api/notion-api";
import { NotionTemplateRegistrationModal } from "@/features/notion/components/NotionTemplateRegistrationModal";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";
import { ApiRequestError } from "@/lib/api/http-client";

export function NotionTemplateSettingsCard() {
  const activeWorkspace = useActiveWorkspace();
  const [templates, setTemplates] = useState<NotionTemplate[]>([]);
  const [databaseStatus, setDatabaseStatus] = useState<NotionDatabaseStatus | null>(null);
  const [editingPurpose, setEditingPurpose] = useState<NotionTemplatePurpose | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const workspace = activeWorkspace.status === "ready" ? activeWorkspace.workspace : null;
  const isOwner = workspace?.role === "OWNER";

  const load = useCallback(async (signal?: AbortSignal) => {
    if (!workspace) return;
    try {
      const [nextTemplates, nextStatus] = await Promise.all([
        getNotionTemplates(workspace.workspaceId, signal),
        getNotionDatabaseStatus(workspace.workspaceId, signal),
      ]);
      setTemplates(nextTemplates);
      setDatabaseStatus(nextStatus);
    } catch (caught) {
      if (caught instanceof DOMException && caught.name === "AbortError") return;
      setError(caught instanceof ApiRequestError ? caught.message : "템플릿 설정을 불러오지 못했습니다.");
    } finally {
      setLoading(false);
    }
  }, [workspace]);

  useEffect(() => {
    const controller = new AbortController();
    // The loader only updates React state after its network requests settle.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    void load(controller.signal);
    const handleDatabaseUpdate = () => void load();
    window.addEventListener("notion-database-updated", handleDatabaseUpdate);
    return () => {
      controller.abort();
      window.removeEventListener("notion-database-updated", handleDatabaseUpdate);
    };
  }, [load]);

  if (!workspace) return null;

  return (
    <section className="mt-8 border-2 border-line bg-surface p-5 shadow-[5px_5px_0_var(--theme-line)] sm:p-6">
      <p className="text-[11px] font-black uppercase tracking-[0.16em] text-accent">Notion Template</p>
      <h3 className="mt-1 text-lg font-black">목적별 문서 템플릿</h3>
      <p className="mt-3 text-sm text-content-muted">각 목적에는 하나의 Markdown 템플릿을 설정할 수 있습니다.</p>
      {loading ? <p role="status" className="mt-4 text-sm text-content-muted">템플릿을 불러오는 중입니다.</p> : null}
      {error ? <p role="alert" className="mt-4 text-sm text-danger-content">{error}</p> : null}
      {!loading && databaseStatus ? <ul className="mt-5 grid gap-3 sm:grid-cols-2">{NOTION_TEMPLATE_PURPOSES.map((purpose) => {
        const database = databaseStatus.items.find((item) => item.purpose === purpose);
        const template = templates.find((item) => item.purpose === purpose);
        const active = database?.status === "ACTIVE";
        const stateLabel = database?.status === "RECONCILIATION_REQUIRED" ? "수동 확인 필요" : !active ? database?.status === "CREATING" || database?.status === "PENDING" ? "Database 생성 중" : database?.status === "FAILED" ? "Database 오류" : "Database 미설정" : template ? "템플릿 설정됨" : "템플릿 미설정";
        return <li key={purpose} className="border-2 border-line-subtle bg-surface-subtle p-4"><div className="flex items-center justify-between gap-2"><strong>{NOTION_PURPOSE_LABEL[purpose]}</strong><span className="text-[10px] font-black text-content-muted">{stateLabel}</span></div>{template ? <p className="mt-2 truncate text-sm">{template.title}</p> : null}{isOwner ? <button type="button" disabled={!active} onClick={() => setEditingPurpose(purpose)} className="mt-3 border-2 border-line bg-surface px-3 py-2 text-xs font-black disabled:opacity-40">{template ? "수정" : "설정"}</button> : <p className="mt-3 text-xs text-content-muted">템플릿 관리는 Workspace OWNER만 할 수 있습니다.</p>}</li>;
      })}</ul> : null}
      {editingPurpose ? <NotionTemplateRegistrationModal purpose={editingPurpose} initialTemplate={templates.find((item) => item.purpose === editingPurpose)} onClose={() => setEditingPurpose(null)} onSave={async (template) => {
        try {
          const saved = await saveNotionTemplate(workspace.workspaceId, template);
          setTemplates((current) => [...current.filter((item) => item.purpose !== saved.purpose), saved]);
          setEditingPurpose(null);
        } catch (caught) {
          throw new Error(caught instanceof ApiRequestError ? caught.message : "템플릿을 저장하지 못했습니다.");
        }
      }} /> : null}
    </section>
  );
}
