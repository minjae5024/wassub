"use client";

import {
  GitLabPipelineStatusBadge,
  type GitLabPipelineStatus,
} from "@/features/gitlab/components/GitLabPipelineStatusBadge";
import type { GitLabMergeRequestView } from "@/features/gitlab/model/gitlab-view-model";

export type GitLabMergeRequest = GitLabMergeRequestView & {
  previewPipelineStatus?: GitLabPipelineStatus;
  previewPipelineFailureReason?: string;
};

export type GitLabActivitySummaryProps = {
  authoredMergeRequests: GitLabMergeRequest[];
  reviewMergeRequests: GitLabMergeRequest[];
  truncated?: boolean;
};

export function GitLabActivitySummary({
  authoredMergeRequests,
  reviewMergeRequests,
  truncated = false,
}: GitLabActivitySummaryProps) {
  return (
    <section
      aria-label="GitLab Merge Request 현황"
      className="flex h-full min-h-0 min-w-0 flex-col"
    >
      <div className="grid min-h-0 flex-1 grid-cols-2 gap-2">
        <MergeRequestGroup
          heading="내가 등록한 MR"
          emptyMessage="내가 등록한 열린 MR이 없습니다."
          mergeRequests={authoredMergeRequests}
        />
        <MergeRequestGroup
          heading="내 리뷰가 필요한 MR"
          emptyMessage="리뷰어로 등록된 열린 MR이 없습니다."
          mergeRequests={reviewMergeRequests}
        />
      </div>
      {truncated ? (
        <p className="mt-1 text-[9px] font-bold text-danger-content">
          GitLab 조회 제한으로 일부 MR만 표시됩니다.
        </p>
      ) : null}
    </section>
  );
}

function MergeRequestGroup({
  heading,
  emptyMessage,
  mergeRequests,
}: {
  heading: string;
  emptyMessage: string;
  mergeRequests: GitLabMergeRequest[];
}) {
  return (
    <div className="flex min-h-0 min-w-0 flex-col border-2 border-line bg-surface-subtle p-1.5">
      <ActivityHeading>{heading}</ActivityHeading>
      {mergeRequests.length > 0 ? (
        <ul className="mt-1.5 flex flex-1 flex-col gap-1.5 overflow-y-auto">
          {mergeRequests.map((mergeRequest) => (
            <li key={mergeRequest.id}>
              <a
                href={mergeRequest.webUrl}
                target="_blank"
                rel="noopener noreferrer"
                onClick={(event) => event.stopPropagation()}
                className={`flex min-h-20 flex-col gap-1 border-2 p-1.5 text-xs ${
                  mergeRequest.staleFor24Hours
                    ? "border-danger bg-danger-surface"
                    : "border-line bg-surface"
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="shrink-0 border border-line bg-surface px-1 py-0.5 font-mono text-[9px] font-black">
                    MR {mergeRequest.id}
                  </span>
                  <span className="truncate font-mono text-[9px] font-black text-accent">
                    {mergeRequest.statusLabel}
                  </span>
                </div>
                <p className="truncate font-black leading-[1.35] text-content">
                  {mergeRequest.title}
                </p>
                <div className="mt-auto flex min-w-0 items-center gap-1.5">
                  {mergeRequest.previewPipelineStatus ? (
                    <GitLabPipelineStatusBadge
                      status={mergeRequest.previewPipelineStatus}
                    />
                  ) : (
                    <span className="font-mono text-[9px] font-black text-content-subtle">
                      PIPELINE API 연결 예정
                    </span>
                  )}
                  {mergeRequest.previewPipelineStatus === "failed" &&
                  mergeRequest.previewPipelineFailureReason ? (
                    <span className="truncate text-[9px] font-bold text-danger-content">
                      {mergeRequest.previewPipelineFailureReason}
                    </span>
                  ) : null}
                </div>
              </a>
            </li>
          ))}
        </ul>
      ) : (
        <EmptyActivity message={emptyMessage} />
      )}
    </div>
  );
}

function ActivityHeading({ children }: { children: string }) {
  return (
    <h4 className="border-b-2 border-line pb-1 font-mono text-[9px] font-black uppercase tracking-wider text-content-muted">
      {children}
    </h4>
  );
}

function EmptyActivity({ message }: { message: string }) {
  return (
    <p className="mt-1.5 border border-dashed border-line-subtle bg-surface-subtle p-3 text-center text-[10px] text-content-subtle">
      {message}
    </p>
  );
}
