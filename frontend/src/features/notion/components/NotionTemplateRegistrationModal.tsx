"use client";

import { useState } from "react";
import { NOTION_PURPOSE_LABEL, type NotionTemplate, type NotionTemplatePurpose } from "@/features/notion/api/notion-api";
import { NotionModal } from "@/features/notion/components/NotionModal";

type Props = {
  purpose: NotionTemplatePurpose;
  initialTemplate?: NotionTemplate;
  onSave: (template: NotionTemplate) => Promise<void>;
  onClose: () => void;
};

export function NotionTemplateRegistrationModal({ purpose, initialTemplate, onSave, onClose }: Props) {
  const [title, setTitle] = useState(initialTemplate?.title ?? "");
  const [markdown, setMarkdown] = useState(initialTemplate?.markdown ?? "");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const valid = title.trim().length > 0 && title.length <= 200 && markdown.trim().length > 0 && markdown.length <= 100_000;

  return (
    <NotionModal title={`${NOTION_PURPOSE_LABEL[purpose]} 템플릿 ${initialTemplate ? "수정" : "설정"}`} description="이 purpose에는 하나의 로컬 Markdown 템플릿만 저장됩니다." onClose={() => !pending && onClose()}>
      <form className="space-y-4 p-5" onSubmit={(event) => {
        event.preventDefault();
        if (!valid || pending) return;
        setPending(true);
        setError(null);
        void onSave({ purpose, title, markdown }).catch((caught: unknown) => {
          setError(caught instanceof Error ? caught.message : "템플릿을 저장하지 못했습니다.");
          setPending(false);
        });
      }}>
        <label className="block"><span className="font-mono text-xs font-black">문서 제목</span><input value={title} onChange={(event) => setTitle(event.target.value)} maxLength={200} autoFocus data-modal-autofocus className="mt-2 w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent" /></label>
        <label className="block"><span className="font-mono text-xs font-black">Markdown</span><textarea value={markdown} onChange={(event) => setMarkdown(event.target.value)} maxLength={100_000} rows={12} className="mt-2 w-full resize-y border-2 border-line bg-surface px-3 py-2 font-mono text-sm leading-6 outline-none focus:border-accent" /></label>
        <p className="text-right text-[11px] text-content-muted">{markdown.length.toLocaleString()}/100,000</p>
        {error ? <p role="alert" className="text-sm text-danger-content">{error}</p> : null}
        <div className="flex justify-end gap-2"><button type="button" disabled={pending} onClick={onClose} className="border-2 border-line bg-surface px-4 py-2 text-sm font-black">취소</button><button type="submit" disabled={!valid || pending} className="border-2 border-line bg-highlight px-4 py-2 text-sm font-black shadow-[2px_2px_0_var(--theme-line)] disabled:opacity-40">{pending ? "저장 중…" : "저장"}</button></div>
      </form>
    </NotionModal>
  );
}
