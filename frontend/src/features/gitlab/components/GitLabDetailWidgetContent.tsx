"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import type {
  GitLabCiStatus,
  GitLabDiscussionNote,
  GitLabMergeRequestFlow,
  GitLabMyWork,
} from "@/features/gitlab/api/gitlab-views-api";
import type { CurrentUser } from "@/features/auth/api/auth-api";
import {
  GitLabPipelineStatusBadge,
  getGitLabPipelineStatusLabel,
  getGitLabPipelineSummary,
  normalizeGitLabPipelineStatus,
} from "@/features/gitlab/components/GitLabPipelineStatusBadge";
import { GitLabMarkdown } from "@/features/gitlab/components/GitLabMarkdown";
import {
  gitLabRequests,
  type GitLabResourceError,
  type GitLabResourceState,
  useGitLabMergeRequestReview,
  useGitLabResource,
} from "@/features/gitlab/hooks/use-gitlab-resource";
import { useGitLabSseRefresh } from "@/features/gitlab/hooks/use-gitlab-sse-refresh";
import {
  formatGitLabDateTime,
  toGitLabMergeRequestView,
  toGitLabTeamMergeRequestView,
  type GitLabMergeRequestStatus,
  type GitLabMergeRequestView,
} from "@/features/gitlab/model/gitlab-view-model";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";

type MergeRequestFilter = "all" | "authored" | "reviewer";

const FILTERS = [
  ["all", "전체"],
  ["authored", "내가 등록"],
  ["reviewer", "내 리뷰"],
] as const satisfies ReadonlyArray<readonly [MergeRequestFilter, string]>;

type Resource<T> = GitLabResourceState<T> & {
  retry: () => void;
  refresh: () => Promise<T | null>;
  refreshError: string | null;
};

export function GitLabDetailWidgetContent() {
  const activeWorkspace = useActiveWorkspace();
  const workspaceId =
    activeWorkspace.status === "ready"
      ? activeWorkspace.workspace.workspaceId
      : null;
  const myWork = useGitLabResource(workspaceId, gitLabRequests.myWork);
  const currentUser = useGitLabResource(workspaceId, gitLabRequests.currentUser);
  const flow = useGitLabResource(workspaceId, gitLabRequests.mergeRequestFlow);

  if (activeWorkspace.status === "loading") {
    return <PageMessage message="워크스페이스를 불러오는 중입니다." />;
  }
  if (activeWorkspace.status === "empty") {
    return <PageMessage message="연결된 워크스페이스가 없습니다." />;
  }
  if (activeWorkspace.status === "error") {
    return <PageMessage message="워크스페이스를 불러오지 못했습니다." />;
  }

  return (
    <div className="space-y-10 py-6">
      <TeamFlowSection resource={flow} />
      <MergeRequestsSection
        workspaceId={workspaceId}
        myWork={myWork}
        currentUser={currentUser}
        flow={flow}
      />
    </div>
  );
}

function MergeRequestsSection({
  workspaceId,
  myWork,
  currentUser,
  flow,
}: {
  workspaceId: number | null;
  myWork: Resource<GitLabMyWork>;
  currentUser: Resource<CurrentUser>;
  flow: Resource<GitLabMergeRequestFlow>;
}) {
  const [filter, setFilter] = useState<MergeRequestFilter>("all");
  const [selectedId, setSelectedId] = useState<string | null>(null);

  const teamMergeRequests = useMemo(
    () =>
      flow.status === "ready"
        ? flow.data.items.map((item) => toGitLabTeamMergeRequestView(item))
        : [],
    [flow],
  );
  const personalMergeRequests = useMemo(() => {
    if (myWork.status !== "ready") return [];
    const shaByIid = new Map(teamMergeRequests.map((item) => [item.iid, item.sha]));
    return myWork.data.items.map((item) => ({
      ...toGitLabMergeRequestView(item),
      sha: shaByIid.get(item.iid) ?? null,
    }));
  }, [myWork, teamMergeRequests]);

  const currentGitLabUserId =
    currentUser.status === "ready" ? currentUser.data.gitlabUserId : null;
  const authored = personalMergeRequests.filter(
    (item) => currentGitLabUserId !== null && item.authorId === currentGitLabUserId,
  );
  const reviewer = personalMergeRequests.filter(
    (item) =>
      currentGitLabUserId !== null &&
      item.authorId !== null &&
      item.authorId !== currentGitLabUserId,
  );
  const byFilter = { all: teamMergeRequests, authored, reviewer };
  const visible = byFilter[filter];
  const selected =
    visible.find((item) => item.id === selectedId) ?? visible[0] ?? null;
  const review = useGitLabMergeRequestReview(workspaceId, selected);
  useGitLabSseRefresh({
    workspaceId,
    selectedIid: selected?.iid,
    refreshMyWork: myWork.refresh,
    refreshFlow: flow.refresh,
    refreshReview: review.refresh,
  });
  const filterResourceError =
    filter === "all"
      ? flow.status === "error"
        ? flow.error
        : null
      : myWork.status === "error"
        ? myWork.error
        : currentUser.status === "error"
          ? currentUser.error
          : null;
  const filterLoading =
    filter === "all"
      ? flow.status === "loading" || flow.status === "idle"
      : myWork.status === "loading" ||
        myWork.status === "idle" ||
        currentUser.status === "loading" ||
        currentUser.status === "idle";

  return (
    <section aria-labelledby="gitlab-merge-requests-title">
      {myWork.refreshError || flow.refreshError ? (
        <p role="status" className="mb-3 text-xs font-bold text-danger-content">
          최신 GitLab 정보를 반영하지 못했습니다.
        </p>
      ) : null}
      <SectionHeading
        id="gitlab-merge-requests-title"
        eyebrow="MERGE REQUESTS"
        title="Merge Request"
        description="전체 활성 MR과 내가 작성하거나 리뷰할 MR을 확인합니다."
      />
      <div className="mt-4 flex flex-wrap gap-2" aria-label="Merge Request 필터">
        {FILTERS.map(([value, label]) => (
          <button
            key={value}
            type="button"
            aria-pressed={filter === value}
            onClick={() => setFilter(value)}
            className={`border-2 border-line px-3 py-1.5 font-mono text-[10px] font-black ${
              filter === value
                ? "bg-content text-surface"
                : "bg-surface hover:bg-surface-subtle"
            }`}
          >
            {label} {countLabel(value, flow, myWork, currentUser, byFilter[value].length)}
          </button>
        ))}
      </div>

      {flow.status === "ready" && flow.data.draftCount > 0 ? (
        <p className="mt-3 border border-line-subtle bg-surface-subtle p-2 text-xs font-bold text-content-muted">
          Draft {flow.data.draftCount}건은 전체 목록에서 제외되었습니다.
        </p>
      ) : null}
      {flow.status === "ready" && flow.data.truncated ? (
        <p className="mt-3 border border-danger bg-danger-surface p-2 text-xs font-bold text-danger-content">
          GitLab 조회 제한으로 일부 MR만 표시합니다.
        </p>
      ) : null}
      {myWork.status === "ready" && myWork.data.truncated && filter !== "all" ? (
        <p className="mt-3 border border-danger bg-danger-surface p-2 text-xs font-bold text-danger-content">
          개인 MR 조회 제한으로 일부 결과만 표시합니다.
        </p>
      ) : null}

      <div className="mt-3 grid gap-7 xl:grid-cols-[minmax(0,1.35fr)_minmax(20rem,0.8fr)]">
        <div className="border-y-2 border-line">
          {filterLoading ? (
            <InlineMessage message="Merge Request를 불러오는 중입니다." />
          ) : filterResourceError ? (
            <InlineError
              error={filterResourceError}
              retry={filter === "all" ? flow.retry : myWork.retry}
            />
          ) : filter !== "all" && currentGitLabUserId === null ? (
            <InlineMessage message="GitLab 사용자 정보가 없어 개인 MR을 구분할 수 없습니다." />
          ) : visible.length > 0 ? (
            visible.map((mergeRequest) => (
              <MergeRequestButton
                key={mergeRequest.id}
                mergeRequest={mergeRequest}
                selected={selected?.id === mergeRequest.id}
                onSelect={() => setSelectedId(mergeRequest.id)}
              />
            ))
          ) : (
            <InlineMessage message="이 조건에 해당하는 열린 Merge Request가 없습니다." />
          )}
        </div>
        {selected ? (
          <SelectedMergeRequest mergeRequest={selected} review={review} />
        ) : null}
      </div>
    </section>
  );
}

function countLabel(
  filter: MergeRequestFilter,
  flow: Resource<GitLabMergeRequestFlow>,
  myWork: Resource<GitLabMyWork>,
  currentUser: Resource<CurrentUser>,
  count: number,
) {
  const ready =
    filter === "all"
      ? flow.status === "ready"
      : myWork.status === "ready" && currentUser.status === "ready";
  return ready ? count : "-";
}

function MergeRequestButton({
  mergeRequest,
  selected,
  onSelect,
}: {
  mergeRequest: GitLabMergeRequestView;
  selected: boolean;
  onSelect: () => void;
}) {
  return (
    <button
      type="button"
      aria-pressed={selected}
      onClick={onSelect}
      className={`grid w-full gap-2 border-b-2 border-line p-3 text-left last:border-b-0 sm:grid-cols-[minmax(0,1fr)_auto] ${
        mergeRequest.staleFor24Hours
          ? "bg-danger-surface"
          : selected
            ? "bg-highlight"
            : "bg-surface hover:bg-surface-subtle"
      }`}
    >
      <span className="min-w-0">
        <span className="flex flex-wrap items-center gap-2">
          <strong className="font-mono text-xs text-[#e24329]">
            {mergeRequest.id}
          </strong>
          <StatusBadge status={mergeRequest.status} label={mergeRequest.statusLabel} />
          {mergeRequest.staleFor24Hours ? (
            <span className="border border-danger px-1.5 py-0.5 font-mono text-[9px] font-black text-danger-content">
              24H+
            </span>
          ) : null}
        </span>
        <strong className="mt-1 block truncate text-sm text-content">
          {mergeRequest.title}
        </strong>
        <span className="mt-1 block text-[10px] font-bold text-content-muted">
          {mergeRequest.author} · 코멘트 {mergeRequest.userNotesCount} · 생성{" "}
          {formatGitLabDateTime(mergeRequest.createdAt)}
        </span>
      </span>
      <JiraKey summary={mergeRequest} />
    </button>
  );
}

function SelectedMergeRequest({
  mergeRequest,
  review,
}: {
  mergeRequest: GitLabMergeRequestView;
  review: ReturnType<typeof useGitLabMergeRequestReview>;
}) {
  return (
    <aside aria-labelledby="gitlab-selected-mr-title">
      <div className="border-2 border-line bg-surface p-4 shadow-[4px_4px_0_var(--theme-line)]">
        {review.refreshError ? (
          <p role="status" className="mb-3 text-xs font-bold text-danger-content">
            {review.refreshError}
          </p>
        ) : null}
        <p className="font-mono text-[10px] font-black tracking-[0.12em] text-content-muted">
          SELECTED MR
        </p>
        <h3 id="gitlab-selected-mr-title" className="mt-2 text-base font-black text-content">
          <span className="font-mono text-[#e24329]">{mergeRequest.id}</span>{" "}
          {mergeRequest.title}
        </h3>
        <dl className="mt-4 divide-y divide-line-subtle border-y border-line-subtle text-xs">
          <DetailRow label="상태" value={mergeRequest.statusLabel} />
          <DetailRow label="작성자" value={mergeRequest.author} />
          <DetailRow label="리뷰어" value={mergeRequest.reviewers.join(", ") || "미지정"} />
          <DetailRow
            label="브랜치"
            value={`${mergeRequest.sourceBranch} → ${mergeRequest.targetBranch}`}
          />
          <DetailRow label="생성" value={formatGitLabDateTime(mergeRequest.createdAt)} />
          <DetailRow
            label="Jira 이슈"
            value={
              mergeRequest.jiraKey
                ? `${mergeRequest.jiraKey}${
                    mergeRequest.additionalJiraKeyCount > 0
                      ? ` 외 ${mergeRequest.additionalJiraKeyCount}건`
                      : ""
                  }`
                : "연결 없음"
            }
          />
        </dl>
        <p className="mt-3 text-xs font-bold text-content-muted">
          {mergeRequest.statusDescription}
        </p>
        <ReviewDetails resource={review} hasSha={mergeRequest.sha !== null} />
        <a
          href={mergeRequest.webUrl}
          target="_blank"
          rel="noopener noreferrer"
          className="mt-4 block w-full border-2 border-line bg-accent px-4 py-2 text-center font-mono text-xs font-black text-on-strong shadow-[3px_3px_0_var(--theme-line)]"
        >
          GitLab에서 MR 열기
        </a>
      </div>
    </aside>
  );
}

function ReviewDetails({
  resource,
  hasSha,
}: {
  resource: ReturnType<typeof useGitLabMergeRequestReview>;
  hasSha: boolean;
}) {
  const [selectedDiscussion, setSelectedDiscussion] =
    useState<GitLabDiscussionNote | null>(null);

  if (!hasSha) {
    return <InlineMessage message="전체 MR 정보를 불러와야 리뷰와 CI를 확인할 수 있습니다." />;
  }
  if (resource.status === "loading") {
    return <InlineMessage message="리뷰와 CI 정보를 불러오는 중입니다." />;
  }
  if (resource.status === "error") {
    return <InlineError error={resource.error} retry={resource.retry} />;
  }
  if (resource.status !== "ready") return null;

  const summary = getGitLabPipelineSummary(resource.data.ciStatuses);
  return (
    <div className="mt-5 space-y-5">
      <section aria-labelledby="gitlab-ci-title">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h4 id="gitlab-ci-title" className="font-mono text-xs font-black">
            CI 상태
          </h4>
          <GitLabPipelineStatusBadge status={summary} />
        </div>
        {resource.data.ciStatuses.length > 0 ? (
          <ul className="mt-2 space-y-2">
            {resource.data.ciStatuses.map((status) => (
              <CiStatusItem key={status.name} status={status} />
            ))}
          </ul>
        ) : (
          <p className="mt-2 bg-surface-subtle p-3 text-xs text-content-muted">
            빌드 대기 중이거나 아직 CI 정보가 없습니다.
          </p>
        )}
      </section>

      <section aria-labelledby="gitlab-discussions-title">
        <h4 id="gitlab-discussions-title" className="font-mono text-xs font-black">
          리뷰 코멘트 {resource.data.discussions.length}
        </h4>
        {resource.data.discussionsTruncated ? (
          <p className="mt-2 text-xs font-bold text-danger-content">
            코멘트가 100건을 넘어 일부만 표시합니다.
          </p>
        ) : null}
        {resource.data.discussions.length > 0 ? (
          <ul className="mt-2 grid gap-2 sm:grid-cols-2">
            {resource.data.discussions.map((discussion) => (
              <li key={discussion.noteId}>
                <ReviewCommentCard
                  discussion={discussion}
                  onOpen={() => setSelectedDiscussion(discussion)}
                />
              </li>
            ))}
          </ul>
        ) : (
          <p className="mt-2 bg-surface-subtle p-3 text-xs text-content-muted">
            리뷰 코멘트가 없습니다.
          </p>
        )}
      </section>
      <ReviewCommentDialog
        discussion={selectedDiscussion}
        onClose={() => setSelectedDiscussion(null)}
      />
    </div>
  );
}

function ReviewCommentCard({
  discussion,
  onOpen,
}: {
  discussion: GitLabDiscussionNote;
  onOpen: () => void;
}) {
  const author = getDiscussionAuthor(discussion);
  return (
    <button
      type="button"
      onClick={onOpen}
      className="group flex h-full min-h-32 w-full flex-col border-2 border-line bg-surface p-3 text-left shadow-[3px_3px_0_var(--theme-line)] transition-transform hover:-translate-y-0.5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
      aria-label={`${author}의 리뷰 상세 보기`}
    >
      <span className="flex w-full flex-wrap items-center justify-between gap-2 text-[10px]">
        <strong>{author}</strong>
        <span className="text-content-muted">{getDiscussionDateLabel(discussion)}</span>
      </span>
      <span className="mt-3 line-clamp-4 whitespace-pre-wrap break-words text-xs leading-5 text-content-muted">
        {getMarkdownPreview(discussion.body)}
      </span>
      <span className="mt-auto pt-3 font-mono text-[10px] font-black text-accent group-hover:underline">
        리뷰 전체 보기
      </span>
    </button>
  );
}

function ReviewCommentDialog({
  discussion,
  onClose,
}: {
  discussion: GitLabDiscussionNote | null;
  onClose: () => void;
}) {
  const dialogRef = useRef<HTMLDialogElement>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;
    if (discussion && !dialog.open) dialog.showModal();
    if (!discussion && dialog.open) dialog.close();
  }, [discussion]);

  return (
    <dialog
      ref={dialogRef}
      onClose={onClose}
      onCancel={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
      aria-labelledby="gitlab-review-dialog-title"
      className="m-auto max-h-[85vh] w-[min(52rem,calc(100vw-2rem))] overflow-hidden border-2 border-line bg-surface p-0 text-content shadow-[8px_8px_0_var(--theme-line)] backdrop:bg-black/60"
    >
      {discussion ? (
        <article className="flex max-h-[85vh] flex-col">
          <header className="flex shrink-0 items-start justify-between gap-4 border-b-2 border-line bg-surface-subtle p-4">
            <div>
              <p className="font-mono text-[10px] font-black tracking-[0.12em] text-content-muted">
                REVIEW COMMENT
              </p>
              <h4 id="gitlab-review-dialog-title" className="mt-1 text-base font-black">
                {getDiscussionAuthor(discussion)}의 리뷰
              </h4>
              <p className="mt-1 text-[10px] text-content-muted">
                {getDiscussionDateLabel(discussion)}
              </p>
            </div>
            <button
              type="button"
              onClick={onClose}
              className="shrink-0 border-2 border-line bg-surface px-3 py-1.5 font-mono text-[10px] font-black hover:bg-highlight focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
            >
              닫기
            </button>
          </header>
          <div className="min-h-0 overflow-y-auto p-5 sm:p-6">
            <GitLabMarkdown markdown={discussion.body} />
          </div>
        </article>
      ) : null}
    </dialog>
  );
}

function getDiscussionAuthor(discussion: GitLabDiscussionNote) {
  return discussion.author
    ? discussion.author.displayName || discussion.author.username
    : "작성자 확인 불가";
}

function getDiscussionDateLabel(discussion: GitLabDiscussionNote) {
  const edited =
    discussion.createdAt !== null &&
    discussion.updatedAt !== null &&
    discussion.createdAt !== discussion.updatedAt;
  return `${formatGitLabDateTime(discussion.createdAt)}${edited ? " · 수정됨" : ""}`;
}

function getMarkdownPreview(markdown: string) {
  return markdown
    .replace(/```[\s\S]*?```/g, "코드 블록")
    .replace(/!\[([^\]]*)\]\([^)]*\)/g, "$1")
    .replace(/\[([^\]]+)\]\([^)]*\)/g, "$1")
    .replace(/^[#>-]+\s*/gm, "")
    .replace(/[*_~`]/g, "")
    .replace(/\s+/g, " ")
    .trim();
}

function CiStatusItem({ status }: { status: GitLabCiStatus }) {
  const normalized = normalizeGitLabPipelineStatus(status.status);
  const failureReason = getPipelineFailureReason(status);
  return (
    <li className="border border-line-subtle p-3 text-xs">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <strong>{status.name}</strong>
        <GitLabPipelineStatusBadge status={normalized} prefix="" />
      </div>
      {status.allowFailure ? (
        <p className="mt-1 text-[10px] font-bold text-content-muted">실패 허용 작업</p>
      ) : null}
      {normalized === "failed" ? (
        <p className="mt-2 font-bold text-danger-content">{failureReason}</p>
      ) : null}
      <div className="mt-2 flex flex-wrap items-center justify-between gap-2 text-[10px] text-content-muted">
        <span>
          {status.finishedAt
            ? `종료 ${formatGitLabDateTime(status.finishedAt)}`
            : getGitLabPipelineStatusLabel(normalized)}
        </span>
        {status.targetUrl ? (
          <a
            href={status.targetUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="font-black text-accent underline"
          >
            Jenkins에서 확인
          </a>
        ) : (
          <span>Jenkins 링크 없음</span>
        )}
      </div>
    </li>
  );
}

function getPipelineFailureReason(status: GitLabCiStatus) {
  const description = status.description?.trim() ?? "";
  if (!description || description.toLowerCase() === "failed") {
    return "빌드가 실패했습니다.";
  }
  return description;
}

function TeamFlowSection({ resource }: { resource: Resource<GitLabMergeRequestFlow> }) {
  if (resource.status === "loading" || resource.status === "idle") {
    return <SectionLoading title="팀 리뷰 흐름" />;
  }
  if (resource.status === "error") {
    return <SectionError title="팀 리뷰 흐름" error={resource.error} retry={resource.retry} />;
  }
  if (resource.status !== "ready") {
    return <SectionLoading title="팀 리뷰 흐름" />;
  }

  const data = resource.data;
  const activeCount = Math.max(0, data.openCount - data.draftCount);
  const metrics = [
    ["활성 MR", activeCount],
    ["Draft", data.draftCount],
    ["충돌", data.conflictedCount],
    ["리뷰 코멘트 있음", data.commentedCount],
    ["머지 가능", data.mergeableCount],
    ["리뷰어 지정", data.reviewerAssignedCount],
  ] as const;

  return (
    <section aria-labelledby="gitlab-team-flow-title">
      <SectionHeading
        id="gitlab-team-flow-title"
        eyebrow="TEAM FLOW"
        title="팀 리뷰 흐름"
        description={`열린 MR ${data.openCount}건 · Merge Ready ${data.mergeReadyPercentage}%`}
      />
      <div className="mt-4 grid gap-3 sm:grid-cols-3 xl:grid-cols-6">
        {metrics.map(([label, value]) => (
          <MetricCard key={label} label={label} value={value} />
        ))}
      </div>
    </section>
  );
}

function JiraKey({ summary }: { summary: GitLabMergeRequestView }) {
  if (!summary.jiraKey) {
    return (
      <span className="self-center border border-danger bg-danger-surface px-2 py-1 text-[9px] font-black text-danger-content">
        NO JIRA KEY
      </span>
    );
  }
  return (
    <span className="self-center font-mono text-[10px] font-black text-[#0052cc]">
      {summary.jiraKey}
      {summary.additionalJiraKeyCount > 0 ? ` +${summary.additionalJiraKeyCount}` : ""}
    </span>
  );
}

function StatusBadge({ status, label }: { status: GitLabMergeRequestStatus; label: string }) {
  const styles: Record<GitLabMergeRequestStatus, string> = {
    review: "bg-surface-subtle text-content",
    merge: "bg-success text-white",
    failed: "bg-danger text-white",
    inProgress: "bg-highlight text-content",
  };
  return (
    <span className={`border border-line px-1.5 py-0.5 font-mono text-[9px] font-black ${styles[status]}`}>
      {label}
    </span>
  );
}

function SectionHeading({
  id,
  eyebrow,
  title,
  description,
}: {
  id: string;
  eyebrow: string;
  title: string;
  description?: string;
}) {
  return (
    <div>
      <p className="font-mono text-xs font-black tracking-[0.14em] text-content-muted">
        {eyebrow}
      </p>
      <h3 id={id} className="mt-1 text-xl font-black text-content">
        {title}
      </h3>
      {description ? <p className="mt-1 text-xs text-content-muted">{description}</p> : null}
    </div>
  );
}

function MetricCard({ label, value }: { label: string; value: number }) {
  return (
    <div className="border-2 border-line bg-surface p-3">
      <p className="text-[10px] font-bold text-content-muted">{label}</p>
      <strong className="mt-1 block font-mono text-2xl font-black">{value}</strong>
    </div>
  );
}

function DetailRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-center justify-between gap-3 py-2">
      <dt className="font-bold text-content-muted">{label}</dt>
      <dd className="max-w-[70%] break-words text-right font-black text-content">{value}</dd>
    </div>
  );
}

function InlineMessage({ message }: { message: string }) {
  return <p className="bg-surface-subtle p-6 text-center text-xs font-bold text-content-muted">{message}</p>;
}

function InlineError({ error, retry }: { error: GitLabResourceError; retry: () => void }) {
  return (
    <div className="bg-danger-surface p-5 text-center">
      <p className="text-xs font-bold text-danger-content">{error.message}</p>
      <button
        type="button"
        onClick={() => (error.requiresLogin ? window.location.assign("/login") : retry())}
        className="mt-3 border-2 border-line bg-surface px-3 py-1.5 font-mono text-[10px] font-black"
      >
        {error.requiresLogin ? "다시 로그인" : "다시 시도"}
      </button>
    </div>
  );
}

function SectionLoading({ title }: { title: string }) {
  return (
    <section aria-busy="true" className="border-2 border-dashed border-line-subtle bg-surface-subtle p-6">
      <p className="text-sm font-bold text-content-muted">{title} 정보를 불러오는 중입니다.</p>
    </section>
  );
}

function SectionError({
  title,
  error,
  retry,
}: {
  title: string;
  error: GitLabResourceError;
  retry: () => void;
}) {
  return (
    <section className="border-2 border-danger bg-danger-surface p-5">
      <h3 className="font-black text-danger-content">{title}</h3>
      <InlineError error={error} retry={retry} />
    </section>
  );
}

function PageMessage({ message }: { message: string }) {
  return (
    <div className="my-6 border-2 border-dashed border-line-subtle bg-surface-subtle p-8 text-center text-sm font-bold text-content-muted">
      {message}
    </div>
  );
}
