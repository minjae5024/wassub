"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import {
  closestCenter,
  DndContext,
  KeyboardSensor,
  PointerSensor,
  useSensor,
  useSensors,
  type DragEndEvent,
} from "@dnd-kit/core";
import {
  arrayMove,
  horizontalListSortingStrategy,
  SortableContext,
  sortableKeyboardCoordinates,
  useSortable,
} from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import { MeetingTemplateMenu } from "@/features/notion/components/MeetingTemplateMenu";
import { NotionPagePickerModal } from "@/features/notion/components/NotionPagePickerModal";
import { getRegisteredNotionPages, updateNotionPagePreference } from "@/features/notion/api/notion-api";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";
import type {
  NotionPageSummary,
  NotionShortcut,
  NotionShortcutKind,
} from "@/features/notion/notion-widget-model";

const MAX_SHORTCUTS = 3;

type RemovedShortcut = {
  kind: NotionShortcutKind;
  item: NotionShortcut;
  index: number;
};

export function NotionDashboardWidgetContent() {
  const activeWorkspace = useActiveWorkspace();
  const [notices, setNotices] = useState<NotionShortcut[]>([]);
  const [favorites, setFavorites] = useState<NotionShortcut[]>([]);
  const [loadStatus, setLoadStatus] = useState<"loading" | "ready" | "error">("loading");
  const [pickerKind, setPickerKind] = useState<NotionShortcutKind | null>(null);
  const [removedShortcut, setRemovedShortcut] =
    useState<RemovedShortcut | null>(null);
  const removalTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  useEffect(
    () => () => {
      if (removalTimerRef.current) {
        clearTimeout(removalTimerRef.current);
      }
    },
    [],
  );

  useEffect(() => {
    if (activeWorkspace.status !== "ready") return;
    const controller = new AbortController();
    void Promise.resolve().then(() => {
      if (controller.signal.aborted) return;
      setNotices([]);
      setFavorites([]);
      setPickerKind(null);
      setRemovedShortcut(null);
      setLoadStatus("loading");
    });
    void getRegisteredNotionPages(activeWorkspace.workspace.workspaceId, "ALL", controller.signal)
      .then((pages) => {
        const toShortcut = (page: (typeof pages)[number]): NotionShortcut => ({
          id: page.pageId,
          title: page.title,
          displayName: page.title,
          icon: page.icon ?? "📄",
          url: page.url,
        });
        setNotices(pages.filter((page) => page.important).map(toShortcut).slice(0, MAX_SHORTCUTS));
        setFavorites(pages.filter((page) => page.favorite).map(toShortcut).slice(0, MAX_SHORTCUTS));
        setLoadStatus("ready");
      })
      .catch((error: unknown) => {
        if (error instanceof DOMException && error.name === "AbortError") return;
        setLoadStatus("error");
      });
    return () => controller.abort();
  }, [activeWorkspace]);

  const noticePageIds = useMemo(() => new Set(notices.map((item) => item.id)), [notices]);
  const favoritePageIds = useMemo(() => new Set(favorites.map((item) => item.id)), [favorites]);

  function getShortcuts(kind: NotionShortcutKind) {
    return kind === "notice" ? notices : favorites;
  }

  function setShortcuts(
    kind: NotionShortcutKind,
    updater: (current: NotionShortcut[]) => NotionShortcut[],
  ) {
    if (kind === "notice") {
      setNotices(updater);
    } else {
      setFavorites(updater);
    }
  }

  async function registerShortcut(
    kind: NotionShortcutKind,
    page: NotionPageSummary,
  ) {
    if (
      getShortcuts(kind).some((item) => item.id === page.id) ||
      getShortcuts(kind).length >= MAX_SHORTCUTS
    ) {
      return;
    }

    if (activeWorkspace.status !== "ready") return;
    try {
      await updateNotionPagePreference(
        activeWorkspace.workspace.workspaceId,
        page.id,
        kind === "favorite" ? { favorite: true } : { important: true },
      );
      setShortcuts(kind, (current) => [...current, { ...page, displayName: page.title }]);
      setPickerKind(null);
    } catch {
      setLoadStatus("error");
    }
  }

  async function removeShortcut(kind: NotionShortcutKind, id: string) {
    const current = getShortcuts(kind);
    const index = current.findIndex((shortcut) => shortcut.id === id);
    if (index < 0) {
      return;
    }

    if (activeWorkspace.status !== "ready") return;
    try {
      await updateNotionPagePreference(
        activeWorkspace.workspace.workspaceId,
        id,
        kind === "favorite" ? { favorite: false } : { important: false },
      );
    } catch {
      setLoadStatus("error");
      return;
    }

    if (removalTimerRef.current) {
      clearTimeout(removalTimerRef.current);
    }

    setRemovedShortcut({ kind, item: current[index], index });
    setShortcuts(kind, (items) => items.filter((item) => item.id !== id));
    removalTimerRef.current = setTimeout(() => {
      setRemovedShortcut(null);
      removalTimerRef.current = null;
    }, 3000);
  }

  async function restoreShortcut() {
    if (!removedShortcut) {
      return;
    }

    const { kind, item, index } = removedShortcut;
    if (activeWorkspace.status !== "ready") return;
    try {
      await updateNotionPagePreference(
        activeWorkspace.workspace.workspaceId,
        item.id,
        kind === "favorite" ? { favorite: true } : { important: true },
      );
    } catch {
      setLoadStatus("error");
      return;
    }
    setShortcuts(kind, (current) => {
      if (
        current.length >= MAX_SHORTCUTS ||
        current.some((shortcut) => shortcut.id === item.id)
      ) {
        return current;
      }

      const restored = [...current];
      restored.splice(Math.min(index, restored.length), 0, item);
      return restored;
    });

    if (removalTimerRef.current) {
      clearTimeout(removalTimerRef.current);
      removalTimerRef.current = null;
    }
    setRemovedShortcut(null);
  }

  return (
    <div className="relative z-[1] grid h-full min-h-0 grid-rows-[1fr_1fr_auto] gap-2">
      {loadStatus === "loading" ? <p role="status" className="absolute inset-0 z-20 grid place-items-center bg-surface/90 text-xs text-content-muted">Notion 페이지를 불러오는 중입니다.</p> : null}
      {loadStatus === "error" ? <p role="alert" className="absolute inset-x-0 top-0 z-20 bg-danger-surface px-3 py-2 text-xs text-danger-content">Notion 데이터를 처리하지 못했습니다.</p> : null}
      <ShortcutSection
        title="공지사항"
        scopeLabel="팀 공용"
        kind="notice"
        shortcuts={notices}
        onAdd={() => setPickerKind("notice")}
        canManage={activeWorkspace.status === "ready"}
        onRemove={(id) => void removeShortcut("notice", id)}
        onReorder={(items) => setNotices(items)}
      />

      <ShortcutSection
        title="즐겨찾기"
        scopeLabel="내 즐겨찾기"
        kind="favorite"
        shortcuts={favorites}
        onAdd={() => setPickerKind("favorite")}
        canManage={activeWorkspace.status === "ready"}
        onRemove={(id) => void removeShortcut("favorite", id)}
        onReorder={(items) => setFavorites(items)}
      />

      <div className="flex items-center justify-center gap-2 border-t-2 border-line pt-2">
        <MeetingTemplateMenu placement="top" compact />
        <a
          href="https://www.notion.so/"
          target="_blank"
          rel="noopener noreferrer"
          aria-label="Notion으로 이동, 새 탭에서 열림"
          className="border-2 border-line bg-highlight px-3 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)] sm:text-xs"
        >
          Notion 이동
        </a>
      </div>

      {removedShortcut ? (
        <div
          role="status"
          aria-live="polite"
          className="absolute bottom-12 left-1/2 z-30 flex -translate-x-1/2 items-center gap-3 whitespace-nowrap border-2 border-line bg-line px-3 py-2 text-[11px] font-bold text-on-strong shadow-[3px_3px_0_var(--theme-highlight)]"
        >
          바로가기를 삭제했습니다.
          <button
            type="button"
            onClick={() => void restoreShortcut()}
            className="font-black text-highlight underline underline-offset-2"
          >
            되돌리기
          </button>
        </div>
      ) : null}

      {pickerKind ? (
        <NotionPagePickerModal
          workspaceId={activeWorkspace.status === "ready" ? activeWorkspace.workspace.workspaceId : 0}
          kind={pickerKind}
          excludedPageIds={pickerKind === "notice" ? noticePageIds : favoritePageIds}
          onRegister={(page) => void registerShortcut(pickerKind, page)}
          onClose={() => setPickerKind(null)}
        />
      ) : null}
    </div>
  );
}

function ShortcutSection({
  title,
  scopeLabel,
  kind,
  shortcuts,
  onAdd,
  onRemove,
  onReorder,
  canManage,
}: {
  title: string;
  scopeLabel: string;
  kind: NotionShortcutKind;
  shortcuts: NotionShortcut[];
  onAdd: () => void;
  onRemove: (id: string) => void;
  onReorder: (items: NotionShortcut[]) => void;
  canManage: boolean;
}) {
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 6 } }),
    useSensor(KeyboardSensor, {
      coordinateGetter: sortableKeyboardCoordinates,
    }),
  );

  function handleDragEnd(event: DragEndEvent) {
    const { active, over } = event;
    if (!over || active.id === over.id) {
      return;
    }

    const oldIndex = shortcuts.findIndex((item) => item.id === active.id);
    const newIndex = shortcuts.findIndex((item) => item.id === over.id);
    if (oldIndex >= 0 && newIndex >= 0) {
      onReorder(arrayMove(shortcuts, oldIndex, newIndex));
    }
  }

  return (
    <section
      aria-labelledby={`notion-${kind}-title`}
      className="min-h-0 border-2 border-line bg-surface-subtle px-2 py-1.5"
    >
      <div className="flex items-center justify-between">
        <h3
          id={`notion-${kind}-title`}
          className="font-mono text-[10px] font-black"
        >
          {title}
        </h3>
        <span className="text-[9px] font-bold text-content-subtle">
          {scopeLabel} · {kind === "notice" ? "상세 화면으로 이동 · " : ""}
          {shortcuts.length}/{MAX_SHORTCUTS}
        </span>
      </div>

      <DndContext
        id={`notion-${kind}-shortcuts`}
        sensors={sensors}
        collisionDetection={closestCenter}
        onDragEnd={handleDragEnd}
      >
        <SortableContext
          items={shortcuts.map((shortcut) => shortcut.id)}
          strategy={horizontalListSortingStrategy}
        >
          <div className="mt-1 flex justify-center gap-2">
            {shortcuts.map((shortcut) => (
              <ShortcutTile
                key={shortcut.id}
                shortcut={shortcut}
                onRemove={() => onRemove(shortcut.id)}
                canManage={canManage}
              />
            ))}
            {canManage && shortcuts.length < MAX_SHORTCUTS ? (
              <button
                type="button"
                onClick={onAdd}
                className="grid min-h-12 min-w-0 basis-[calc((100%-1rem)/3)] place-items-center border-2 border-dashed border-line-subtle bg-surface px-1 py-1 text-center text-[9px] font-black text-content-muted hover:border-line hover:text-content focus-visible:outline-2 focus-visible:outline-accent"
              >
                <span>
                  <span aria-hidden="true" className="block text-base leading-none">
                    ＋
                  </span>
                  바로가기 추가
                </span>
              </button>
            ) : null}
          </div>
        </SortableContext>
      </DndContext>
    </section>
  );
}

function ShortcutTile({
  shortcut,
  onRemove,
  canManage,
}: {
  shortcut: NotionShortcut;
  onRemove: () => void;
  canManage: boolean;
}) {
  const {
    attributes,
    listeners,
    setNodeRef,
    transform,
    transition,
    isDragging,
  } = useSortable({ id: shortcut.id });

  return (
    <div
      ref={setNodeRef}
      style={{ transform: CSS.Transform.toString(transform), transition }}
      className={`group relative min-w-0 basis-[calc((100%-1rem)/3)] border-2 border-line bg-surface ${
        isDragging ? "z-20 opacity-60 shadow-[4px_4px_0_var(--theme-highlight)]" : ""
      }`}
    >
      <a
        href={`/notion/pages/${encodeURIComponent(shortcut.id)}`}
        aria-label={`${shortcut.displayName} 상세 보기`}
        className="flex min-h-12 min-w-0 items-center gap-1.5 px-1.5 py-1 pr-6 focus-visible:outline-2 focus-visible:outline-accent"
      >
        <span aria-hidden="true" className="shrink-0 text-base">
          {shortcut.icon}
        </span>
        <span className="min-w-0 truncate text-[9px] font-black">
          {shortcut.displayName}
        </span>
      </a>
      {canManage ? <button
        type="button"
        aria-label={`${shortcut.displayName} 순서 변경`}
        title="드래그하여 순서 변경"
        {...attributes}
        {...listeners}
        className="absolute bottom-0 right-0 cursor-grab px-1 py-0.5 text-[9px] text-content-subtle focus-visible:outline-2 focus-visible:outline-accent active:cursor-grabbing"
      >
        ⠿
      </button> : null}
      {canManage ? <button
        type="button"
        aria-label={`${shortcut.displayName} 바로가기 삭제`}
        onClick={onRemove}
        className="absolute right-0 top-0 grid size-5 place-items-center bg-line text-[10px] font-black text-on-strong opacity-0 focus:opacity-100 group-hover:opacity-100 max-md:opacity-100"
      >
        ×
      </button> : null}
    </div>
  );
}
