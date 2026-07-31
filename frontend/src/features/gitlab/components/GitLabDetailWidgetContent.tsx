"use client";

import { useState } from "react";
import type {
  GitLabMergeRequestFlow,
  GitLabMyWork,
} from "@/features/gitlab/api/gitlab-views-api";
import type { CurrentUser } from "@/features/auth/api/auth-api";
import {
  gitLabRequests,
  type GitLabResourceError,
  type GitLabResourceState,
  useGitLabResource,
} from "@/features/gitlab/hooks/use-gitlab-resource";
import {
  formatGitLabDateTime,
  toGitLabMergeRequestView,
  type GitLabMergeRequestStatus,
  type GitLabMergeRequestView,
} from "@/features/gitlab/model/gitlab-view-model";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";

type MergeRequestFilter = "all" | "authored" | "reviewer";

const FILTERS = [
  ["all", "내 차례 전체"],
  ["authored", "내가 등록"],
  ["reviewer", "내 리뷰"],
] as const satisfies ReadonlyArray<readonly [MergeRequestFilter, string]>;

export function GitLabDetailWidgetContent() {
  const activeWorkspace = useActiveWorkspace();
  const workspaceId =
    activeWorkspace.status === "ready"
      ? activeWorkspace.workspace.workspaceId
      : null;
  const myWork = useGitLabResource(workspaceId, gitLabRequests.myWork);
  const currentUser = useGitLabResource(
    workspaceId,
    gitLabRequests.currentUser,
  );
  const flow = useGitLabResource(
    workspaceId,
    gitLabRequests.mergeRequestFlow,
  );

  if (activeWorkspace.status === "empty") {
    return <PageMessage message="연결된 워크스페이스가 없습니다." />;
  }
  if (activeWorkspace.status === "error") {
    return <PageMessage message="워크스페이스를 불러오지 못했습니다." />;
  }

  return (
    <div className="space-y-10 py-6">
      <MyWorkSection myWork={myWork} currentUser={currentUser} />
      <TeamFlowSection resource={flow} />
    </div>
  );
}

function MyWorkSection({
  myWork,
  currentUser,
}: {
  myWork: GitLabResourceState<GitLabMyWork> & { retry: () => void };
  currentUser: GitLabResourceState<CurrentUser> & { retry: () => void };
}) {
  const [filter, setFilter] = useState<MergeRequestFilter>("all");
  const [selectedId, setSelectedId] = useState<string | null>(null);

  if (myWork.status === "loading" || currentUser.status === "loading") {
    return <SectionLoading title="내 차례" />;
  }
  if (myWork.status === "error") {
    return (
      <SectionError title="내 차례" error={myWork.error} retry={myWork.retry} />
    );
  }
  if (currentUser.status === "error") {
    return (
      <SectionError
        title="내 차례"
        error={currentUser.error}
        retry={currentUser.retry}
      />
    );
  }
  if (myWork.status !== "ready" || currentUser.status !== "ready") {
    return <SectionLoading title="내 차례" />;
  }
  if (currentUser.data.gitlabUserId === null) {
    return (
      <PageMessage message="GitLab 사용자 정보를 확인할 수 없어 MR 관계를 구분할 수 없습니다." />
    );
  }

  const currentGitLabUserId = currentUser.data.gitlabUserId;
  const all = myWork.data.items.map((item) =>
    toGitLabMergeRequestView(item),
  );
  const authored = all.filter((item) => item.authorId === currentGitLabUserId);
  const reviewer = all.filter((item) => item.authorId !== currentGitLabUserId);
  const byFilter = { all, authored, reviewer };
  const visible = byFilter[filter];
  const selected =
    visible.find((item) => item.id === selectedId) ?? visible[0] ?? null;

  return (
    <section aria-labelledby="gitlab-my-work-title">
      <SectionHeading
        id="gitlab-my-work-title"
        eyebrow="MY WORK"
        title="내 차례"
        description={`지금 행동이 필요한 MR ${myWork.data.actionableCount}건 · 확인 중 제외`}
      />
      <div
        className="mt-4 flex flex-wrap gap-2"
        aria-label="Merge Request 관계 필터"
      >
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
            {label} {byFilter[value].length}
          </button>
        ))}
      </div>

      {myWork.data.truncated ? (
        <p className="mt-3 border border-danger bg-danger-surface p-2 text-xs font-bold text-danger-content">
          GitLab 조회 제한으로 일부 MR만 표시됩니다.
        </p>
      ) : null}

      <div className="mt-3 grid gap-7 xl:grid-cols-[minmax(0,1.35fr)_minmax(20rem,0.8fr)]">
        <div className="border-y-2 border-line">
          {visible.length > 0 ? (
            visible.map((mergeRequest) => (
              <MergeRequestButton
                key={mergeRequest.id}
                mergeRequest={mergeRequest}
                selected={selected?.id === mergeRequest.id}
                onSelect={() => setSelectedId(mergeRequest.id)}
              />
            ))
          ) : (
            <p className="bg-surface-subtle p-6 text-center text-xs font-bold text-content-muted">
              이 조건에 해당하는 열린 Merge Request가 없습니다.
            </p>
          )}
        </div>
        {selected ? <SelectedMergeRequest mergeRequest={selected} /> : null}
      </div>
    </section>
  );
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
          <StatusBadge
            status={mergeRequest.status}
            label={mergeRequest.statusLabel}
          />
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
          {mergeRequest.author} · 코멘트 {mergeRequest.userNotesCount} ·{" "}
          {formatGitLabDateTime(mergeRequest.updatedAt)} · 파이프라인 API 연결 예정
        </span>
      </span>
      <JiraKey summary={mergeRequest} />
    </button>
  );
}

function SelectedMergeRequest({
  mergeRequest,
}: {
  mergeRequest: GitLabMergeRequestView;
}) {
  return (
    <aside aria-labelledby="gitlab-selected-mr-title">
      <div className="border-2 border-line bg-surface p-4 shadow-[4px_4px_0_var(--theme-line)]">
        <p className="font-mono text-[10px] font-black tracking-[0.12em] text-content-muted">
          SELECTED MR
        </p>
        <h3
          id="gitlab-selected-mr-title"
          className="mt-2 text-base font-black text-content"
        >
          <span className="font-mono text-[#e24329]">{mergeRequest.id}</span>{" "}
          {mergeRequest.title}
        </h3>
        <dl className="mt-4 divide-y divide-line-subtle border-y border-line-subtle text-xs">
          <DetailRow label="상태" value={mergeRequest.statusLabel} />
          <DetailRow label="작성자" value={mergeRequest.author} />
          <DetailRow
            label="리뷰어"
            value={mergeRequest.reviewers.join(", ") || "미지정"}
          />
          <DetailRow
            label="브랜치"
            value={`${mergeRequest.sourceBranch} → ${mergeRequest.targetBranch}`}
          />
          <DetailRow
            label="생성"
            value={formatGitLabDateTime(mergeRequest.createdAt)}
          />
          <DetailRow
            label="파이프라인"
            value="API 연결 예정"
          />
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

function TeamFlowSection({
  resource,
}: {
  resource: GitLabResourceState<GitLabMergeRequestFlow> & { retry: () => void };
}) {
  if (resource.status === "loading" || resource.status === "idle") {
    return <SectionLoading title="팀 리뷰 흐름" />;
  }
  if (resource.status === "error") {
    return (
      <SectionError
        title="팀 리뷰 흐름"
        error={resource.error}
        retry={resource.retry}
      />
    );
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
      {data.truncated ? (
        <p className="mt-3 text-xs font-bold text-danger-content">
          조회 제한으로 팀 지표가 실제보다 작을 수 있습니다.
        </p>
      ) : null}
      <div className="mt-4 grid gap-3 sm:grid-cols-3 xl:grid-cols-6">
        {metrics.map(([label, value]) => (
          <MetricCard key={label} label={label} value={value} />
        ))}
      </div>
      <h4 className="mt-5 font-mono text-xs font-black text-content-muted">
        최근 갱신이 오래된 MR
      </h4>
      <ul className="mt-2 divide-y-2 divide-line border-2 border-line bg-surface">
        {data.bottlenecks.length > 0 ? (
          data.bottlenecks.map((item) => (
            <li key={item.iid}>
              <a
                href={item.webUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="flex items-center justify-between gap-3 p-3 hover:bg-surface-subtle"
              >
                <span className="min-w-0 truncate text-sm font-black">
                  <span className="mr-2 font-mono text-[#e24329]">
                    !{item.iid}
                  </span>
                  {item.title}
                </span>
                <span className="shrink-0 text-[10px] font-bold text-content-muted">
                  {formatGitLabDateTime(item.updatedAt)}
                </span>
              </a>
            </li>
          ))
        ) : (
          <li className="p-4 text-center text-xs text-content-muted">
            표시할 열린 MR이 없습니다.
          </li>
        )}
      </ul>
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
      {summary.additionalJiraKeyCount > 0
        ? ` +${summary.additionalJiraKeyCount}`
        : ""}
    </span>
  );
}

function StatusBadge({
  status,
  label,
}: {
  status: GitLabMergeRequestStatus;
  label: string;
}) {
  const styles: Record<GitLabMergeRequestStatus, string> = {
    review: "bg-surface-subtle text-content",
    merge: "bg-success text-white",
    failed: "bg-danger text-white",
    inProgress: "bg-highlight text-content",
  };
  return (
    <span
      className={`border border-line px-1.5 py-0.5 font-mono text-[9px] font-black ${styles[status]}`}
    >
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
      {description ? (
        <p className="mt-1 text-xs text-content-muted">{description}</p>
      ) : null}
    </div>
  );
}

function MetricCard({ label, value }: { label: string; value: number }) {
  return (
    <div className="border-2 border-line bg-surface p-3">
      <p className="text-[10px] font-bold text-content-muted">{label}</p>
      <strong className="mt-1 block font-mono text-2xl font-black">
        {value}
      </strong>
    </div>
  );
}

function DetailRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-center justify-between gap-3 py-2">
      <dt className="font-bold text-content-muted">{label}</dt>
      <dd className="max-w-[70%] break-words text-right font-black text-content">
        {value}
      </dd>
    </div>
  );
}

function SectionLoading({ title }: { title: string }) {
  return (
    <section
      aria-busy="true"
      className="border-2 border-dashed border-line-subtle bg-surface-subtle p-6"
    >
      <p className="text-sm font-bold text-content-muted">
        {title} 정보를 불러오는 중입니다.
      </p>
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
      <p className="mt-1 text-xs text-danger-content">{error.message}</p>
      <button
        type="button"
        onClick={() =>
          error.requiresLogin ? window.location.assign("/login") : retry()
        }
        className="mt-3 border-2 border-line bg-surface px-3 py-1.5 font-mono text-[10px] font-black"
      >
        {error.requiresLogin ? "다시 로그인" : "다시 시도"}
      </button>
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
