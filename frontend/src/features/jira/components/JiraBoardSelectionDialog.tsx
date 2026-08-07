import type { JiraBoardDialogState } from "@/features/jira/hooks/use-jira-dashboard";

export function JiraBoardSelectionDialog({
  state,
  onClose,
  onSelect,
}: {
  state: JiraBoardDialogState;
  onClose: () => void;
  onSelect: (boardId: number) => void;
}) {
  if (!state.open) return null;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="jira-board-selection-title"
      onClick={(event) => event.stopPropagation()}
      onKeyDown={(event) => event.stopPropagation()}
      className="absolute inset-0 z-30 grid place-items-center bg-overlay/70 p-3"
    >
      <div className="w-full max-w-md border-2 border-line bg-canvas p-4 shadow-[5px_5px_0_var(--theme-line)]">
        <div className="flex items-start justify-between gap-3">
          <div>
            <p className="font-mono text-[10px] font-black tracking-[0.14em] text-accent">
              JIRA BOARD
            </p>
            <h3
              id="jira-board-selection-title"
              className="mt-1 text-base font-black"
            >
              표시할 보드를 선택해주세요
            </h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Jira 보드 선택 닫기"
            className="grid size-8 shrink-0 place-items-center border-2 border-line bg-surface font-black"
          >
            ×
          </button>
        </div>

        {state.isLoading ? (
          <p className="mt-5 text-center text-sm text-content-muted">
            접근 가능한 보드를 불러오는 중입니다.
          </p>
        ) : null}

        {state.boards.length > 0 ? (
          <ul className="mt-4 max-h-60 space-y-2 overflow-y-auto">
            {state.boards.map((board) => (
              <li key={board.boardId}>
                <button
                  type="button"
                  disabled={state.selectingBoardId !== null}
                  onClick={() => onSelect(board.boardId)}
                  className="flex w-full items-center justify-between gap-3 border-2 border-line bg-surface px-3 py-3 text-left hover:bg-highlight disabled:cursor-wait disabled:opacity-60"
                >
                  <span className="min-w-0">
                    <strong className="block truncate text-sm">
                      {board.name}
                    </strong>
                    <span className="mt-1 block truncate text-[10px] text-content-muted">
                      {board.projectName}
                    </span>
                  </span>
                  <span className="shrink-0 font-mono text-[10px] font-black">
                    {state.selectingBoardId === board.boardId
                      ? "확인 중…"
                      : "선택"}
                  </span>
                </button>
              </li>
            ))}
          </ul>
        ) : null}

        {state.isRefreshing ? (
          <p className="mt-3 text-[10px] text-content-muted">
            최신 보드 목록을 확인하는 중입니다.
          </p>
        ) : null}
        {state.staleWarning ? (
          <p className="mt-3 border-l-4 border-highlight bg-highlight/20 px-3 py-2 text-[10px] font-bold text-content-muted">
            {state.staleWarning}
          </p>
        ) : null}
        {state.message ? (
          <p
            role="alert"
            className="mt-3 border-l-4 border-danger bg-danger/10 px-3 py-2 text-xs font-bold text-danger-content"
          >
            {state.message}
          </p>
        ) : null}
      </div>
    </div>
  );
}
