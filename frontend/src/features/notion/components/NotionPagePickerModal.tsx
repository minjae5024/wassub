"use client";

import { useEffect, useMemo, useState } from "react";
import { mockNotionPageSource } from "@/features/notion/mock-notion-page-source";
import type {
  NotionPageSource,
  NotionPageSummary,
  NotionShortcutKind,
} from "@/features/notion/notion-widget-model";
import { NotionModal } from "@/features/notion/components/NotionModal";

type NotionPagePickerModalProps = {
  kind: NotionShortcutKind;
  excludedPageIds: ReadonlySet<string>;
  onRegister: (page: NotionPageSummary) => void;
  onClose: () => void;
  pageSource?: NotionPageSource;
};

const KIND_LABEL: Record<NotionShortcutKind, string> = {
  notice: "공지사항",
  favorite: "즐겨찾기",
};

export function NotionPagePickerModal({
  kind,
  excludedPageIds,
  onRegister,
  onClose,
  pageSource = mockNotionPageSource,
}: NotionPagePickerModalProps) {
  const [pages, setPages] = useState<readonly NotionPageSummary[]>([]);
  const [selectedPageId, setSelectedPageId] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [status, setStatus] = useState<"loading" | "ready" | "error">(
    "loading",
  );

  useEffect(() => {
    let isActive = true;

    pageSource
      .listPages()
      .then((result) => {
        if (isActive) {
          setPages(result);
          setStatus("ready");
        }
      })
      .catch(() => {
        if (isActive) {
          setStatus("error");
        }
      });

    return () => {
      isActive = false;
    };
  }, [pageSource]);

  const availablePages = useMemo(() => {
    const normalizedQuery = query.trim().toLocaleLowerCase("ko-KR");

    return pages.filter(
      (page) =>
        !excludedPageIds.has(page.id) &&
        (!normalizedQuery ||
          `${page.path.join(" ")} ${page.title}`
            .toLocaleLowerCase("ko-KR")
            .includes(normalizedQuery)),
    );
  }, [excludedPageIds, pages, query]);

  const selectedPage = availablePages.find(
    (page) => page.id === selectedPageId,
  );

  return (
    <NotionModal
      title={`${KIND_LABEL[kind]} 바로가기 등록`}
      description="목업 페이지 목록입니다. Notion API 연결 후 워크스페이스 페이지 탐색기로 교체됩니다."
      onClose={onClose}
    >
      <div className="p-5">
        <label className="block">
          <span className="font-mono text-xs font-black">페이지 검색</span>
          <input
            type="search"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="페이지 이름 또는 경로 검색"
            autoFocus
            data-modal-autofocus
            className="mt-2 w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent"
          />
        </label>

        <div className="mt-4 min-h-64 border-2 border-line bg-surface">
          {status === "loading" ? (
            <StatusMessage>페이지를 불러오는 중입니다.</StatusMessage>
          ) : status === "error" ? (
            <StatusMessage>페이지 목록을 불러오지 못했습니다.</StatusMessage>
          ) : availablePages.length === 0 ? (
            <StatusMessage>등록할 수 있는 페이지가 없습니다.</StatusMessage>
          ) : (
            <ul aria-label="Notion 페이지 목록" className="divide-y divide-line-subtle">
              {availablePages.map((page) => (
                <li key={page.id}>
                  <label className="flex cursor-pointer items-center gap-3 px-4 py-3 hover:bg-surface-subtle">
                    <input
                      type="radio"
                      name="notion-page"
                      value={page.id}
                      checked={selectedPageId === page.id}
                      onChange={() => setSelectedPageId(page.id)}
                      className="accent-current"
                    />
                    <span aria-hidden="true" className="text-xl">
                      {page.icon}
                    </span>
                    <span className="min-w-0">
                      <strong className="block truncate text-sm">
                        {page.title}
                      </strong>
                      <span className="mt-0.5 block truncate text-[11px] text-content-muted">
                        {page.path.join(" / ")}
                      </span>
                    </span>
                  </label>
                </li>
              ))}
            </ul>
          )}
        </div>

        <div className="mt-5 flex justify-end gap-2">
          <button
            type="button"
            onClick={onClose}
            className="border-2 border-line bg-surface px-4 py-2 text-sm font-black"
          >
            취소
          </button>
          <button
            type="button"
            disabled={!selectedPage}
            onClick={() => selectedPage && onRegister(selectedPage)}
            className="border-2 border-line bg-highlight px-4 py-2 text-sm font-black shadow-[2px_2px_0_var(--theme-line)] disabled:cursor-not-allowed disabled:opacity-40"
          >
            등록
          </button>
        </div>
      </div>
    </NotionModal>
  );
}

function StatusMessage({ children }: { children: string }) {
  return (
    <p className="grid min-h-64 place-items-center p-6 text-center text-sm text-content-muted">
      {children}
    </p>
  );
}
