"use client";

import { useEffect, useRef, type ReactNode } from "react";
import { createPortal } from "react-dom";

type NotionModalProps = {
  title: string;
  description: string;
  children: ReactNode;
  onClose: () => void;
};

export function NotionModal({
  title,
  description,
  children,
  onClose,
}: NotionModalProps) {
  const dialogRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const returnFocusTarget =
      document.activeElement instanceof HTMLElement
        ? document.activeElement
        : null;
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    dialogRef.current
      ?.querySelector<HTMLElement>("[data-modal-autofocus]")
      ?.focus();

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        onClose();
        return;
      }

      if (event.key === "Tab" && dialogRef.current) {
        const focusableElements = Array.from(
          dialogRef.current.querySelectorAll<HTMLElement>(
            'button:not([disabled]), input:not([disabled]), textarea:not([disabled]), [href], [tabindex]:not([tabindex="-1"])',
          ),
        );
        const firstElement = focusableElements[0];
        const lastElement = focusableElements.at(-1);

        if (event.shiftKey && document.activeElement === firstElement) {
          event.preventDefault();
          lastElement?.focus();
        } else if (!event.shiftKey && document.activeElement === lastElement) {
          event.preventDefault();
          firstElement?.focus();
        }
      }
    }

    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.body.style.overflow = previousOverflow;
      document.removeEventListener("keydown", handleKeyDown);
      returnFocusTarget?.focus();
    };
  }, [onClose]);

  return createPortal(
    <div
      className="fixed inset-0 z-[70] grid place-items-center overflow-y-auto bg-overlay p-4"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) {
          onClose();
        }
      }}
    >
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="notion-modal-title"
        aria-describedby="notion-modal-description"
        tabIndex={-1}
        className="w-full max-w-xl border-2 border-line bg-canvas shadow-[8px_8px_0_var(--theme-highlight)] outline-none"
      >
        <header className="flex items-start justify-between gap-4 border-b-2 border-line bg-surface px-5 py-4">
          <div>
            <h2 id="notion-modal-title" className="font-mono text-lg font-black">
              {title}
            </h2>
            <p
              id="notion-modal-description"
              className="mt-1 text-xs leading-5 text-content-muted"
            >
              {description}
            </p>
          </div>
          <button
            type="button"
            aria-label="등록 화면 닫기"
            onClick={onClose}
            className="grid size-9 shrink-0 place-items-center border-2 border-line bg-surface font-mono text-lg font-black shadow-[2px_2px_0_var(--theme-line)]"
          >
            ×
          </button>
        </header>
        {children}
      </div>
    </div>,
    document.body,
  );
}
