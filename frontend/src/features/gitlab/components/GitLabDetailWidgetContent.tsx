"use client";

import { useMemo, useState } from "react";
import {
  getGitLabPipelineStatusLabel,
  type GitLabPipelineStatus,
} from "@/features/gitlab/components/GitLabPipelineStatusBadge";

type MergeRequestStatus = "review" | "merge" | "failed";
type MergeRequestFilter = "all" | "authored" | "reviewer";

type MergeRequest = {
  id: string;
  title: string;
  author: string;
  reviewers: string[];
  approvals: string;
  pipeline: GitLabPipelineStatus;
  pipelineFailureReason?: string;
  status: MergeRequestStatus;
  issueKey?: string;
  updatedLabel: string;
  authoredByCurrentUser: boolean;
  reviewRequestedFromCurrentUser: boolean;
};

const MERGE_REQUESTS: MergeRequest[] = [
  {
    id: "!18",
    title: "feat: GitLab 상세 위젯과 파이프라인 현황",
    author: "김싸피",
    reviewers: ["박싸피"],
    approvals: "1 / 2",
    pipeline: "passed",
    status: "review",
    issueKey: "SCRUM-68",
    updatedLabel: "12분 전",
    authoredByCurrentUser: true,
    reviewRequestedFromCurrentUser: false,
  },
  {
    id: "!16",
    title: "fix: OAuth 토큰 만료 시 재연결 처리",
    author: "박싸피",
    reviewers: ["최싸피"],
    approvals: "0 / 1",
    pipeline: "failed",
    pipelineFailureReason: "OAuth 토큰 만료 테스트 2건 실패",
    status: "failed",
    issueKey: "SCRUM-61",
    updatedLabel: "48분 전",
    authoredByCurrentUser: false,
    reviewRequestedFromCurrentUser: false,
  },
  {
    id: "!14",
    title: "feat: 대시보드 위젯 렌더러 슬롯 분리",
    author: "최싸피",
    reviewers: ["나"],
    approvals: "1 / 1",
    pipeline: "running",
    status: "merge",
    issueKey: "SCRUM-55",
    updatedLabel: "2시간 전",
    authoredByCurrentUser: false,
    reviewRequestedFromCurrentUser: true,
  },
  {
    id: "!12",
    title: "WIP: GitLab API 응답 매퍼",
    author: "이싸피",
    reviewers: [],
    approvals: "0 / 1",
    pipeline: "passed",
    status: "review",
    updatedLabel: "어제",
    authoredByCurrentUser: true,
    reviewRequestedFromCurrentUser: false,
  },
];

const FILTERS = [
  ["all", "전체"],
  ["authored", "내가 등록"],
  ["reviewer", "내 리뷰"],
] as const satisfies ReadonlyArray<readonly [MergeRequestFilter, string]>;

export function GitLabDetailWidgetContent() {
  const [filter, setFilter] = useState<MergeRequestFilter>("all");
  const [selectedId, setSelectedId] = useState(MERGE_REQUESTS[0].id);

  const visibleMergeRequests = useMemo(
    () =>
      MERGE_REQUESTS.filter((mergeRequest) => {
        if (filter === "authored") return mergeRequest.authoredByCurrentUser;
        if (filter === "reviewer")
          return mergeRequest.reviewRequestedFromCurrentUser;
        return true;
      }),
    [filter],
  );
  const selected =
    visibleMergeRequests.find(
      (mergeRequest) => mergeRequest.id === selectedId,
    ) ??
    visibleMergeRequests[0] ??
    MERGE_REQUESTS[0];

  return (
    <div className="py-6">
      <div className="grid gap-7 xl:grid-cols-[minmax(0,1.35fr)_minmax(20rem,0.8fr)]">
        <section aria-labelledby="gitlab-mr-title">
          <SectionHeading eyebrow="MERGE REQUESTS" title="전체 Merge Request" description="전체 목록에서 내가 등록했거나 리뷰해야 할 MR을 골라 확인하세요." />
          <div className="mt-4 flex flex-wrap gap-2" aria-label="Merge Request 관계 필터">
            {FILTERS.map(([value, label]) => {
              const count =
                value === "all"
                  ? MERGE_REQUESTS.length
                  : MERGE_REQUESTS.filter((item) =>
                      value === "authored"
                        ? item.authoredByCurrentUser
                        : item.reviewRequestedFromCurrentUser,
                    ).length;
              return (
                <button
                  key={value}
                  type="button"
                  aria-pressed={filter === value}
                  onClick={() => setFilter(value)}
                  className={`border-2 border-line px-3 py-1.5 font-mono text-[10px] font-black ${
                    filter === value ? "bg-content text-surface" : "bg-surface hover:bg-surface-subtle"
                  }`}
                >
                  {label} {count}
                </button>
              );
            })}
          </div>

          <div className="mt-3 border-y-2 border-line">
            {visibleMergeRequests.length > 0 ? visibleMergeRequests.map((mergeRequest) => (
              <button
                key={mergeRequest.id}
                type="button"
                aria-pressed={selected.id === mergeRequest.id}
                onClick={() => setSelectedId(mergeRequest.id)}
                className={`grid w-full gap-2 border-b-2 border-line p-3 text-left last:border-b-0 sm:grid-cols-[minmax(0,1fr)_auto] ${
                  selected.id === mergeRequest.id ? "bg-highlight" : "bg-surface hover:bg-surface-subtle"
                }`}
              >
                <span className="min-w-0">
                  <span className="flex flex-wrap items-center gap-2">
                    <strong className="font-mono text-xs text-[#e24329]">{mergeRequest.id}</strong>
                    <StatusBadge status={mergeRequest.status} />
                  </span>
                  <strong className="mt-1 block truncate text-sm text-content">{mergeRequest.title}</strong>
                  <span className="mt-1 block text-[10px] font-bold text-content-muted">
                    {mergeRequest.author} · 승인 {mergeRequest.approvals} · {mergeRequest.updatedLabel} · 파이프라인{" "}
                    <span
                      className={
                        mergeRequest.pipeline === "failed"
                          ? "text-danger-content"
                          : "text-content"
                      }
                    >
                      {getGitLabPipelineStatusLabel(mergeRequest.pipeline)}
                      {mergeRequest.pipeline === "failed" &&
                      mergeRequest.pipelineFailureReason
                        ? ` (${mergeRequest.pipelineFailureReason})`
                        : ""}
                    </span>
                  </span>
                </span>
                {mergeRequest.issueKey ? (
                  <span className="self-center font-mono text-[10px] font-black text-[#0052cc]">{mergeRequest.issueKey}</span>
                ) : (
                  <span className="self-center border border-danger bg-danger-surface px-2 py-1 text-[9px] font-black text-danger-content">NO JIRA KEY</span>
                )}
              </button>
            )) : (
              <p className="bg-surface-subtle p-6 text-center text-xs font-bold text-content-muted">
                이 조건에 해당하는 열린 Merge Request가 없습니다.
              </p>
            )}
          </div>
        </section>

        <aside
          aria-labelledby="gitlab-selected-mr-title"
          className="xl:pt-[7.25rem]"
        >
          <div className="border-2 border-line bg-surface p-4 shadow-[4px_4px_0_var(--theme-line)]">
            <p className="font-mono text-[10px] font-black tracking-[0.12em] text-content-muted">SELECTED MR</p>
            <h3 id="gitlab-selected-mr-title" className="mt-2 text-base font-black text-content">
              <span className="font-mono text-[#e24329]">{selected.id}</span>{" "}
              {selected.title}
            </h3>
            <dl className="mt-4 divide-y divide-line-subtle border-y border-line-subtle text-xs">
              <DetailRow label="작성자" value={selected.author} />
              <DetailRow label="리뷰어" value={selected.reviewers.join(", ") || "미지정"} />
              <DetailRow label="승인" value={selected.approvals} />
              <DetailRow
                label="파이프라인"
                value={getGitLabPipelineStatusLabel(selected.pipeline)}
              />
              {selected.pipeline === "failed" &&
              selected.pipelineFailureReason ? (
                <DetailRow
                  label="실패 사유"
                  value={selected.pipelineFailureReason}
                />
              ) : null}
              <DetailRow label="Jira 이슈" value={selected.issueKey ?? "연결 없음"} />
            </dl>
            <button type="button" className="mt-4 w-full border-2 border-line bg-accent px-4 py-2 font-mono text-xs font-black text-on-strong shadow-[3px_3px_0_var(--theme-line)]">
              GitLab에서 MR 열기
            </button>
          </div>

        </aside>
      </div>

    </div>
  );
}

function SectionHeading({ eyebrow, title, description }: { eyebrow: string; title: string; description?: string }) {
  return (
    <div>
      <p className="font-mono text-xs font-black tracking-[0.14em] text-content-muted">{eyebrow}</p>
      <h3 className="mt-1 text-xl font-black text-content">{title}</h3>
      {description ? <p className="mt-1 text-xs text-content-muted">{description}</p> : null}
    </div>
  );
}

function DetailRow({ label, value }: { label: string; value: string }) {
  return <div className="flex items-center justify-between gap-3 py-2"><dt className="font-bold text-content-muted">{label}</dt><dd className="text-right font-black text-content">{value}</dd></div>;
}

function StatusBadge({ status }: { status: MergeRequestStatus }) {
  const labels: Record<MergeRequestStatus, string> = {
    review: "리뷰 대기 중",
    merge: "머지 대기 중",
    failed: "실패",
  };
  const danger = status === "failed";
  return <span className={`border border-line px-1.5 py-0.5 font-mono text-[9px] font-black ${danger ? "bg-danger text-white" : "bg-surface-subtle text-content"}`}>{labels[status]}</span>;
}
