"use client";

import { useState } from "react";
import { NotionModal } from "@/features/notion/components/NotionModal";
import type { NotionTemplate } from "@/features/notion/notion-widget-model";

type NotionTemplateRegistrationModalProps = {
  onRegister: (template: NotionTemplate) => void;
  onClose: () => void;
};

export function NotionTemplateRegistrationModal({
  onRegister,
  onClose,
}: NotionTemplateRegistrationModalProps) {
  const [displayName, setDisplayName] = useState("");
  const [content, setContent] = useState("");
  const isValid = displayName.trim().length > 0 && content.trim().length > 0;

  return (
    <NotionModal
      title="새 템플릿 등록"
      description="목업 등록 기능입니다. 입력한 내용은 새로고침하면 초기화되며 Notion 페이지는 생성되지 않습니다."
      onClose={onClose}
    >
      <form
        className="space-y-4 p-5"
        onSubmit={(event) => {
          event.preventDefault();
          if (!isValid) {
            return;
          }

          onRegister({
            id: `custom-template-${Date.now()}`,
            displayName: displayName.trim(),
            content: content.trim(),
          });
        }}
      >
        <label className="block">
          <span className="font-mono text-xs font-black">페이지 내 표시명</span>
          <input
            value={displayName}
            onChange={(event) => setDisplayName(event.target.value)}
            maxLength={40}
            autoFocus
            data-modal-autofocus
            placeholder="예: 주간 회의록"
            className="mt-2 w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent"
          />
        </label>

        <label className="block">
          <span className="font-mono text-xs font-black">템플릿 내용</span>
          <textarea
            value={content}
            onChange={(event) => setContent(event.target.value)}
            rows={9}
            placeholder={"# 회의 안건\n\n## 논의 내용\n\n## 액션 아이템"}
            className="mt-2 w-full resize-y border-2 border-line bg-surface px-3 py-2 font-mono text-sm leading-6 outline-none focus:border-accent"
          />
        </label>

        <div className="flex justify-end gap-2 pt-1">
          <button
            type="button"
            onClick={onClose}
            className="border-2 border-line bg-surface px-4 py-2 text-sm font-black"
          >
            취소
          </button>
          <button
            type="submit"
            disabled={!isValid}
            className="border-2 border-line bg-highlight px-4 py-2 text-sm font-black shadow-[2px_2px_0_var(--theme-line)] disabled:cursor-not-allowed disabled:opacity-40"
          >
            등록
          </button>
        </div>
      </form>
    </NotionModal>
  );
}
