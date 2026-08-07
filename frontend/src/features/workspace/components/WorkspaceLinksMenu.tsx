"use client";

import {
  DndContext,
  KeyboardSensor,
  PointerSensor,
  closestCenter,
  useSensor,
  useSensors,
  type DragEndEvent,
} from "@dnd-kit/core";
import {
  SortableContext,
  arrayMove,
  sortableKeyboardCoordinates,
  useSortable,
  verticalListSortingStrategy,
} from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import { useEffect, useRef, useState } from "react";
import {
  createWorkspaceLink,
  deleteWorkspaceLink,
  getWorkspaceLinks,
  reorderWorkspaceLinks,
  updateWorkspaceLink,
  type WorkspaceLink,
  type WorkspaceLinkInput,
} from "@/features/workspace/api/workspace-links-api";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";
import { ApiRequestError } from "@/lib/api/http-client";

type EditorState = { mode: "create" } | { mode: "edit"; link: WorkspaceLink };

export function WorkspaceLinksMenu() {
  const activeWorkspace = useActiveWorkspace();
  const workspaceId = activeWorkspace.status === "ready" ? activeWorkspace.workspace.workspaceId : null;
  const [isOpen, setIsOpen] = useState(false);
  const [links, setLinks] = useState<WorkspaceLink[]>([]);
  const [status, setStatus] = useState<"loading" | "ready" | "error">("loading");
  const [error, setError] = useState("");
  const [isReordering, setIsReordering] = useState(false);
  const [editor, setEditor] = useState<EditorState | null>(null);
  const [deleting, setDeleting] = useState<WorkspaceLink | null>(null);
  const menuRef = useRef<HTMLDivElement>(null);
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 5 } }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates }),
  );

  const load = async (signal?: AbortSignal) => {
    if (workspaceId === null) return;
    setStatus("loading");
    setError("");
    try {
      setLinks(await getWorkspaceLinks(workspaceId, signal));
      setStatus("ready");
    } catch (cause) {
      if (cause instanceof DOMException && cause.name === "AbortError") return;
      setError(getErrorMessage(cause));
      setStatus("error");
    }
  };

  useEffect(() => {
    const controller = new AbortController();
    if (workspaceId !== null) {
      void getWorkspaceLinks(workspaceId, controller.signal)
        .then((nextLinks) => {
          setLinks(nextLinks);
          setStatus("ready");
        })
        .catch((cause: unknown) => {
          if (cause instanceof DOMException && cause.name === "AbortError") return;
          setError(getErrorMessage(cause));
          setStatus("error");
        });
    }
    return () => controller.abort();
  }, [workspaceId]);

  useEffect(() => {
    if (!isOpen) return;
    const close = (event: MouseEvent) => {
      if (!menuRef.current?.contains(event.target as Node)) setIsOpen(false);
    };
    document.addEventListener("mousedown", close);
    return () => document.removeEventListener("mousedown", close);
  }, [isOpen]);

  const handleDragEnd = async ({ active, over }: DragEndEvent) => {
    if (!over || active.id === over.id || workspaceId === null || isReordering) return;
    const previous = links;
    const from = links.findIndex((link) => link.id === active.id);
    const to = links.findIndex((link) => link.id === over.id);
    if (from < 0 || to < 0) return;
    const next = arrayMove(links, from, to);
    setLinks(next);
    setIsReordering(true);
    setError("");
    try {
      setLinks(await reorderWorkspaceLinks(workspaceId, next.map((link) => link.id)));
    } catch (cause) {
      setLinks(previous);
      setError(getErrorMessage(cause));
    } finally {
      setIsReordering(false);
    }
  };

  if (activeWorkspace.status !== "ready") {
    return null;
  }
  const readyWorkspaceId = activeWorkspace.workspace.workspaceId;

  return (
    <div ref={menuRef} className="relative">
      <button
        type="button"
        aria-haspopup="menu"
        aria-expanded={isOpen}
        onClick={() => setIsOpen((open) => !open)}
        className="flex h-9 items-center gap-1.5 border-2 border-line bg-highlight px-2.5 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs"
      >
        <LinkIcon />
        <span className="hidden sm:inline">외부 링크</span>
        <ChevronIcon />
      </button>

      {isOpen ? (
        <div role="menu" aria-label="워크스페이스 외부 링크" className="absolute left-0 top-full z-50 mt-2 w-[min(22rem,calc(100vw-2rem))] border-2 border-line bg-surface p-3 shadow-[5px_5px_0_var(--theme-line)]">
          <div className="flex items-center justify-between gap-3 border-b-2 border-line pb-2">
            <strong className="font-mono text-xs font-black">외부 링크</strong>
            <button type="button" disabled={links.length >= 20} onClick={() => setEditor({ mode: "create" })} className="border-2 border-line bg-highlight px-2 py-1 font-mono text-[10px] font-black disabled:cursor-not-allowed disabled:opacity-50">
              + 링크 추가
            </button>
          </div>

          {status === "loading" ? <p role="status" className="py-6 text-center text-xs text-content-muted">링크를 불러오는 중...</p> : null}
          {status === "error" ? <ErrorNotice message={error} onRetry={() => void load()} /> : null}
          {status === "ready" && links.length === 0 ? <p className="py-6 text-center text-xs text-content-muted">등록된 외부 링크가 없습니다.</p> : null}
          {status === "ready" && links.length > 0 ? (
            <DndContext sensors={sensors} collisionDetection={closestCenter} onDragEnd={(event) => void handleDragEnd(event)}>
              <SortableContext items={links.map((link) => link.id)} strategy={verticalListSortingStrategy}>
                <ul className="mt-2 max-h-80 space-y-2 overflow-y-auto pr-1">
                  {links.map((link) => <SortableLink key={link.id} link={link} disabled={isReordering} onEdit={() => setEditor({ mode: "edit", link })} onDelete={() => setDeleting(link)} />)}
                </ul>
              </SortableContext>
            </DndContext>
          ) : null}
          {error && status === "ready" ? <p role="alert" className="mt-2 text-xs font-bold text-danger-content">{error}</p> : null}
          <p className="mt-2 text-right font-mono text-[9px] text-content-subtle">{links.length}/20 {isReordering ? "· 순서 저장 중" : ""}</p>
        </div>
      ) : null}

      {editor ? <LinkEditorModal state={editor} workspaceId={readyWorkspaceId} onClose={() => setEditor(null)} onSaved={(saved) => { setLinks((current) => editor.mode === "create" ? [...current, saved] : current.map((link) => link.id === saved.id ? saved : link)); setEditor(null); }} /> : null}
      {deleting ? <DeleteLinkModal link={deleting} workspaceId={readyWorkspaceId} onClose={() => setDeleting(null)} onDeleted={() => { setLinks((current) => current.filter((link) => link.id !== deleting.id)); setDeleting(null); }} /> : null}
    </div>
  );
}

function SortableLink({ link, disabled, onEdit, onDelete }: { link: WorkspaceLink; disabled: boolean; onEdit: () => void; onDelete: () => void }) {
  const { attributes, listeners, setNodeRef, transform, transition, isDragging } = useSortable({ id: link.id, disabled });
  return (
    <li ref={setNodeRef} style={{ transform: CSS.Transform.toString(transform), transition }} className={`flex items-center gap-1 border-2 border-line bg-surface-subtle p-1 ${isDragging ? "z-10 opacity-70" : ""}`}>
      <button type="button" aria-label={`${link.label} 순서 변경`} {...attributes} {...listeners} className="grid size-8 shrink-0 cursor-grab place-items-center font-mono text-content-muted active:cursor-grabbing">⠿</button>
      <a href={link.url} target="_blank" rel="noopener noreferrer" title={link.url} className="min-w-0 flex-1 truncate px-1 text-xs font-bold hover:underline focus-visible:outline-2 focus-visible:outline-accent">
        {link.label}<span className="sr-only"> (새 탭에서 열림)</span>
      </a>
      <button type="button" aria-label={`${link.label} 수정`} onClick={onEdit} className="shrink-0 px-1.5 py-1 text-[10px] font-black hover:bg-highlight">수정</button>
      <button type="button" aria-label={`${link.label} 삭제`} onClick={onDelete} className="shrink-0 px-1.5 py-1 text-[10px] font-black text-danger-content hover:bg-danger-surface">삭제</button>
    </li>
  );
}

function LinkEditorModal({ state, workspaceId, onClose, onSaved }: { state: EditorState; workspaceId: number; onClose: () => void; onSaved: (link: WorkspaceLink) => void }) {
  const initial = state.mode === "edit" ? { label: state.link.label, url: state.link.url } : { label: "", url: "" };
  const [form, setForm] = useState<WorkspaceLinkInput>(initial);
  const [errors, setErrors] = useState<Partial<Record<keyof WorkspaceLinkInput, string>>>({});
  const [requestError, setRequestError] = useState("");
  const [isSaving, setIsSaving] = useState(false);
  const labelRef = useRef<HTMLInputElement>(null);
  useEffect(() => labelRef.current?.focus(), []);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    const normalized = { label: form.label.trim(), url: form.url.trim() };
    const nextErrors = validateInput(normalized);
    setErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) return;
    setIsSaving(true);
    setRequestError("");
    try {
      const saved = state.mode === "create" ? await createWorkspaceLink(workspaceId, normalized) : await updateWorkspaceLink(workspaceId, state.link.id, normalized);
      onSaved(saved);
    } catch (cause) {
      if (cause instanceof ApiRequestError && cause.details?.errors) {
        const fieldErrors: Partial<Record<keyof WorkspaceLinkInput, string>> = {};
        for (const detail of cause.details.errors) if (detail.field === "label" || detail.field === "url") fieldErrors[detail.field] = detail.reason;
        setErrors(fieldErrors);
      }
      setRequestError(getErrorMessage(cause));
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <Modal title={state.mode === "create" ? "외부 링크 추가" : "외부 링크 수정"} onClose={onClose}>
      <form onSubmit={(event) => void submit(event)} className="space-y-4">
        <Field label="표시 이름" error={errors.label}><input ref={labelRef} value={form.label} maxLength={100} onChange={(event) => setForm({ ...form, label: event.target.value })} className="w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent" /></Field>
        <Field label="URL" error={errors.url}><input type="url" value={form.url} maxLength={2048} placeholder="https://" onChange={(event) => setForm({ ...form, url: event.target.value })} className="w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent" /></Field>
        {requestError ? <p role="alert" className="text-xs font-bold text-danger-content">{requestError}</p> : null}
        <div className="flex justify-end gap-2"><button type="button" onClick={onClose} className="border-2 border-line px-4 py-2 text-xs font-black">취소</button><button type="submit" disabled={isSaving} className="border-2 border-line bg-highlight px-4 py-2 text-xs font-black disabled:opacity-60">{isSaving ? "저장 중..." : "저장"}</button></div>
      </form>
    </Modal>
  );
}

function DeleteLinkModal({ link, workspaceId, onClose, onDeleted }: { link: WorkspaceLink; workspaceId: number; onClose: () => void; onDeleted: () => void }) {
  const [error, setError] = useState("");
  const [isDeleting, setIsDeleting] = useState(false);
  const remove = async () => {
    setIsDeleting(true); setError("");
    try { await deleteWorkspaceLink(workspaceId, link.id); onDeleted(); }
    catch (cause) { setError(getErrorMessage(cause)); setIsDeleting(false); }
  };
  return <Modal title="외부 링크 삭제" onClose={onClose}><p className="text-sm"><strong>{link.label}</strong> 링크를 삭제하시겠습니까?</p><p className="mt-1 truncate text-xs text-content-muted">{link.url}</p>{error ? <p role="alert" className="mt-3 text-xs font-bold text-danger-content">{error}</p> : null}<div className="mt-5 flex justify-end gap-2"><button type="button" autoFocus onClick={onClose} className="border-2 border-line px-4 py-2 text-xs font-black">취소</button><button type="button" disabled={isDeleting} onClick={() => void remove()} className="border-2 border-line bg-danger px-4 py-2 text-xs font-black text-white disabled:opacity-60">{isDeleting ? "삭제 중..." : "삭제"}</button></div></Modal>;
}

function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: React.ReactNode }) {
  useEffect(() => { const close = (event: KeyboardEvent) => { if (event.key === "Escape") onClose(); }; document.addEventListener("keydown", close); return () => document.removeEventListener("keydown", close); }, [onClose]);
  return <div role="presentation" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose(); }} className="fixed inset-0 z-[70] grid place-items-center bg-overlay p-4"><section role="dialog" aria-modal="true" aria-labelledby="workspace-link-modal-title" className="w-full max-w-md border-2 border-line bg-canvas p-5 shadow-[7px_7px_0_var(--theme-line)]"><h2 id="workspace-link-modal-title" className="mb-5 font-mono text-lg font-black">{title}</h2>{children}</section></div>;
}

function Field({ label, error, children }: { label: string; error?: string; children: React.ReactNode }) { return <label className="block text-xs font-black">{label}<span className="mt-1 block">{children}</span>{error ? <span className="mt-1 block text-danger-content">{error}</span> : null}</label>; }
function ErrorNotice({ message, onRetry }: { message: string; onRetry: () => void }) { return <div className="py-5 text-center"><p role="alert" className="text-xs font-bold text-danger-content">{message}</p><button type="button" onClick={onRetry} className="mt-3 border-2 border-line px-3 py-1 text-[10px] font-black">다시 시도</button></div>; }

function validateInput(input: WorkspaceLinkInput) {
  const errors: Partial<Record<keyof WorkspaceLinkInput, string>> = {};
  if (!input.label) errors.label = "표시 이름을 입력해주세요.";
  else if (input.label.length > 100) errors.label = "표시 이름은 100자 이하여야 합니다.";
  if (!input.url) errors.url = "URL을 입력해주세요.";
  else if (input.url.length > 2048) errors.url = "URL은 2048자 이하여야 합니다.";
  else { try { const url = new URL(input.url); if (url.protocol !== "http:" && url.protocol !== "https:") errors.url = "http 또는 https URL만 사용할 수 있습니다."; } catch { errors.url = "올바른 URL을 입력해주세요."; } }
  return errors;
}

function getErrorMessage(cause: unknown) {
  if (cause instanceof ApiRequestError) {
    if (cause.status === 401) return "로그인이 만료되었습니다.";
    if (cause.status === 403) return "워크스페이스 멤버만 링크를 관리할 수 있습니다.";
    if (cause.status === 404) return "링크를 찾을 수 없습니다. 목록을 새로고침해주세요.";
    if (cause.status === 409) return "외부 링크는 최대 20개까지 등록할 수 있습니다.";
    return cause.message;
  }
  return "요청을 처리하지 못했습니다.";
}

function LinkIcon() { return <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="size-4"><path d="M10 13a5 5 0 0 0 7.5.5l2-2a5 5 0 0 0-7-7l-1.2 1.2M14 11a5 5 0 0 0-7.5-.5l-2 2a5 5 0 0 0 7 7l1.2-1.2" /></svg>; }
function ChevronIcon() { return <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="size-3"><path d="m7 10 5 5 5-5" /></svg>; }
