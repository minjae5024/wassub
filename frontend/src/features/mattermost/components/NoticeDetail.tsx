"use client";

import { useEffect, useState } from "react";
import { getNotice } from "@/features/mattermost/api/mattermost-api";
import {
  classNumberLabel,
  deadlineDDay,
  formatReceivedAt,
  isAnalysisFailed,
  isAnalysisPending,
  statusLabel,
  type NoticeAnalysis,
} from "@/features/mattermost/model/notice";
import { ApiRequestError } from "@/lib/api/http-client";

type LoadedResult =
  | { status: "ready"; notice: NoticeAnalysis; error: null }
  | { status: "error"; notice: null; error: string };

export function NoticeDetail({ id }: { id: number }) {
  // 결과를 id와 함께 저장한다. id가 바뀌어 아직 저장된 결과가 없으면 loading으로 파생한다
  // (effect 안에서 동기 setState를 호출하지 않기 위함 — cascading render 방지).
  const [result, setResult] = useState<{ id: number; value: LoadedResult } | null>(
    null,
  );

  useEffect(() => {
    const controller = new AbortController();
    void getNotice(id, controller.signal)
      .then((notice) => {
        if (!controller.signal.aborted) {
          setResult({ id, value: { status: "ready", notice, error: null } });
        }
      })
      .catch((error: unknown) => {
        if (
          controller.signal.aborted ||
          (error instanceof DOMException && error.name === "AbortError")
        ) {
          return;
        }
        const message =
          error instanceof ApiRequestError && error.status === 404
            ? "공지를 찾을 수 없습니다."
            : error instanceof ApiRequestError
              ? error.message
              : "공지를 불러오지 못했습니다.";
        setResult({ id, value: { status: "error", notice: null, error: message } });
      });
    return () => controller.abort();
  }, [id]);

  const state: LoadedResult | { status: "loading"; notice: null; error: null } =
    result?.id === id
      ? result.value
      : { status: "loading", notice: null, error: null };

  if (state.status === "loading") {
    return (
      <div className="space-y-3" aria-hidden>
        <div className="h-4 w-24 bg-surface-subtle" />
        <div className="h-6 w-2/3 bg-surface-subtle" />
        <div className="h-4 w-full bg-surface-subtle" />
      </div>
    );
  }

  if (state.status === "error") {
    return (
      <p className="text-sm font-bold text-danger-content">{state.error}</p>
    );
  }

  const { notice } = state;
  const pending = isAnalysisPending(notice.status);
  const failed = isAnalysisFailed(notice.status);
  const dday = deadlineDDay(notice.deadline);

  return (
    <article className="space-y-6">
      <header className="space-y-3">
        <div className="flex flex-wrap items-center gap-2">
          <span className="border border-line bg-surface-subtle px-1.5 py-0.5 font-mono text-[9px] font-black">
            {classNumberLabel(notice.classNumber)}
          </span>
          <span className="border border-line bg-surface px-1.5 py-0.5 font-mono text-[9px] font-black text-content-muted">
            {statusLabel(notice.status)}
          </span>
          {notice.actionRequired ? (
            <span className="bg-danger px-1.5 py-0.5 font-mono text-[9px] font-black text-on-strong">
              조치 필요
            </span>
          ) : null}
          {dday ? (
            <span className="font-mono text-[10px] font-black text-danger-content">
              {dday}
            </span>
          ) : null}
        </div>
        <h1 className="text-xl font-black leading-7">
          {notice.summary ?? (pending ? "분석 중인 공지" : "공지")}
        </h1>
        <p className="font-mono text-[11px] font-bold text-content-subtle">
          수신 {formatReceivedAt(notice.createdAt)}
          {notice.analyzedAt
            ? ` · 분석 ${formatReceivedAt(notice.analyzedAt)}`
            : ""}
        </p>
      </header>

      {pending ? (
        <p className="border-2 border-line bg-surface-subtle p-4 text-sm font-bold text-content-muted">
          AI가 공지를 분석하고 있습니다. 잠시 후 다시 확인해 주세요.
        </p>
      ) : failed ? (
        <p className="border-2 border-line bg-surface-subtle p-4 text-sm font-bold text-content-muted">
          이 공지는 자동 분석에 실패했습니다. 아래 원문을 확인해 주세요.
        </p>
      ) : (
        <section className="space-y-4">
          {notice.keywords && notice.keywords.length > 0 ? (
            <div className="flex flex-wrap gap-2">
              {notice.keywords.map((keyword) => (
                <span
                  key={keyword}
                  className="border border-line bg-surface-subtle px-2 py-1 font-mono text-[10px] font-black"
                >
                  #{keyword}
                </span>
              ))}
            </div>
          ) : null}
          {notice.deadline ? (
            <p className="text-sm font-bold">
              마감일{" "}
              <span className="font-mono">{notice.deadline}</span>
            </p>
          ) : null}
        </section>
      )}

      {notice.sourceUrl ? (
        <footer className="flex flex-wrap gap-3 border-t-2 border-line pt-4">
          <a
            href={notice.sourceUrl}
            target="_blank"
            rel="noreferrer"
            className="border-2 border-line bg-highlight px-3 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)]"
          >
            원문 보기
          </a>
        </footer>
      ) : null}
    </article>
  );
}
