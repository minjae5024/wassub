"use client";

import { useEffect, useRef, useState } from "react";
import {
  getJenkinsLogSnippet,
  requestJenkinsAnalysis,
  type JenkinsBuildAnalysis,
  type JenkinsLogSnippet,
} from "@/features/jenkins/api/jenkins-api";
import { jenkinsErrorMessage } from "@/features/jenkins/hooks/use-jenkins-jobs";
import { toJobDisplayName } from "@/features/jenkins/model/jenkins-build";
import {
  formatSnippetSize,
  snippetModeNotice,
  toLogView,
} from "@/features/jenkins/model/jenkins-log-anchor";

type State =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; snippet: JenkinsLogSnippet };

const NOTICE_CLASSES = {
  safe: "border-line bg-surface-subtle text-content-muted",
  caution: "border-line bg-highlight text-content",
  warning: "border-line bg-danger-surface text-danger-content",
} as const;

/**
 * AI 전송 동의 화면.
 *
 * 스토리보드는 경고 문구만 띄우는 것이었고 ADR-0018 은 전송 본문 전문을 보여주고 동의받도록
 * 설계했다. 확정된 형태는 둘 다 만족시킨다 — 경고는 항상 보이고, 전문은 기본 접힘이며 펼치면
 * 에러 지점으로 자동 스크롤한다. 동의 버튼은 펼치지 않아도 활성이다.
 *
 * 미리보기(`log-snippet`)는 AI 에 아무것도 전송하지 않는다(실측 확인).
 */
export function JenkinsAiConsentModal({
  workspaceId,
  jobName,
  buildNumber,
  onClose,
  onSubmitted,
}: {
  workspaceId: number;
  jobName: string;
  buildNumber: number;
  onClose: () => void;
  onSubmitted: (analysis: JenkinsBuildAnalysis) => void;
}) {
  const [state, setState] = useState<State>({ status: "loading" });
  const [isExpanded, setIsExpanded] = useState(false);
  const [isSending, setIsSending] = useState(false);
  const [sendError, setSendError] = useState("");
  const anchorRef = useRef<HTMLSpanElement>(null);

  useEffect(() => {
    // capture: 이 모달은 빌드 상세 모달 위에 뜬다. Escape 로 둘이 함께 닫히지 않게 전파를 끊는다.
    const close = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      event.stopPropagation();
      onClose();
    };
    document.addEventListener("keydown", close, true);
    return () => document.removeEventListener("keydown", close, true);
  }, [onClose]);

  useEffect(() => {
    const controller = new AbortController();

    void getJenkinsLogSnippet(
      workspaceId,
      jobName,
      buildNumber,
      controller.signal,
    )
      .then((snippet) => setState({ status: "ready", snippet }))
      .catch((cause: unknown) => {
        if (cause instanceof DOMException && cause.name === "AbortError") return;
        setState({ status: "error", message: jenkinsErrorMessage(cause) });
      });

    return () => controller.abort();
  }, [workspaceId, jobName, buildNumber]);

  useEffect(() => {
    if (!isExpanded) return;
    anchorRef.current?.scrollIntoView({ block: "center" });
  }, [isExpanded]);

  const send = async () => {
    setIsSending(true);
    setSendError("");
    try {
      onSubmitted(
        await requestJenkinsAnalysis(workspaceId, jobName, buildNumber),
      );
    } catch (cause) {
      setSendError(jenkinsErrorMessage(cause));
      setIsSending(false);
    }
  };

  const view = state.status === "ready" ? toLogView(state.snippet.logSnippet) : null;
  const notice =
    state.status === "ready" ? snippetModeNotice(state.snippet.mode) : null;

  return (
    <div
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
      className="fixed inset-0 z-[80] grid place-items-center bg-overlay p-4"
    >
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="jenkins-consent-title"
        className="flex max-h-[85vh] w-full max-w-2xl flex-col border-2 border-line bg-canvas p-5 shadow-[7px_7px_0_var(--theme-line)]"
      >
        <h2 id="jenkins-consent-title" className="font-mono text-lg font-black">
          이 내용을 AI에 전송하겠습니까?
        </h2>

        <dl className="mt-3 space-y-1 font-mono text-xs">
          <div className="flex gap-2">
            <dt className="text-content-muted">대상</dt>
            <dd className="min-w-0 truncate font-black">
              {toJobDisplayName(jobName)} · #{buildNumber}
            </dd>
          </div>
          {state.status === "ready" ? (
            <div className="flex flex-wrap items-center gap-2">
              <dt className="text-content-muted">분량</dt>
              <dd className="font-black">
                {state.snippet.lineCount}줄 · {formatSnippetSize(state.snippet.logSnippet)}
              </dd>
              {notice ? (
                <dd className="border-2 border-line px-1.5 py-0.5 text-[10px] font-black">
                  {notice.label}
                </dd>
              ) : null}
            </div>
          ) : null}
        </dl>

        <p className="mt-3 border-2 border-line bg-danger-surface px-3 py-2 text-xs font-bold leading-5 text-danger-content">
          ⚠️ 로그 내 이름이나 시크릿 키가 포함되어 있을 수 있으니 유의 바랍니다. 서버는 이를 지워
          주지 않습니다 — 보내도 되는 내용인지 확인해 주세요.
        </p>

        {notice?.message ? (
          <p
            className={`mt-2 border-2 px-3 py-2 text-xs font-bold leading-5 ${NOTICE_CLASSES[notice.tone]}`}
          >
            {notice.message}
          </p>
        ) : null}

        {state.status === "loading" ? (
          <p role="status" className="py-8 text-center text-sm text-content-muted">
            전송될 로그를 불러오는 중...
          </p>
        ) : null}

        {state.status === "error" ? (
          <p role="alert" className="py-6 text-center text-sm font-bold text-danger-content">
            {state.message}
          </p>
        ) : null}

        {state.status === "ready" && view ? (
          <div className="mt-3 min-h-0 flex-1 overflow-hidden">
            <button
              type="button"
              aria-expanded={isExpanded}
              onClick={() => setIsExpanded((expanded) => !expanded)}
              className="flex w-full items-center gap-2 border-2 border-line bg-surface-subtle px-3 py-2 text-left font-mono text-xs font-black hover:bg-highlight focus-visible:outline-2 focus-visible:outline-accent"
            >
              <span aria-hidden="true">{isExpanded ? "▼" : "▶"}</span>
              전송될 전문 보기 ({state.snippet.lineCount}줄)
              {view.anchorLine !== null ? (
                <span className="ml-auto font-normal text-content-muted">
                  {view.anchorLine}번째 줄 강조
                </span>
              ) : null}
            </button>

            {isExpanded ? (
              <pre className="mt-2 max-h-64 overflow-auto border-2 border-line bg-surface-subtle p-2 font-mono text-[11px] leading-5">
                {view.lines.map((line) => (
                  <span
                    key={line.number}
                    ref={line.isAnchor ? anchorRef : undefined}
                    className={`block whitespace-pre-wrap break-all ${
                      line.isAnchor
                        ? "bg-danger-surface font-black text-danger-content"
                        : ""
                    }`}
                  >
                    <span className="mr-2 inline-block w-8 shrink-0 select-none text-right text-content-subtle">
                      {line.number}
                    </span>
                    {line.text}
                  </span>
                ))}
              </pre>
            ) : null}
          </div>
        ) : null}

        {sendError ? (
          <p role="alert" className="mt-3 text-xs font-bold text-danger-content">
            {sendError}
          </p>
        ) : null}

        <div className="mt-5 flex shrink-0 justify-end gap-2">
          <button
            type="button"
            onClick={onClose}
            className="border-2 border-line px-4 py-2 font-mono text-xs font-black hover:bg-highlight"
          >
            취소
          </button>
          <button
            type="button"
            disabled={state.status !== "ready" || isSending}
            onClick={() => void send()}
            className="border-2 border-line bg-highlight px-4 py-2 font-mono text-xs font-black shadow-[2px_2px_0_var(--theme-line)] hover:bg-accent-bright disabled:cursor-not-allowed disabled:opacity-60"
          >
            {isSending ? "전송 중..." : "확인했습니다 · 전송"}
          </button>
        </div>
      </section>
    </div>
  );
}
