"use client";

import { useMemo, useState } from "react";

type MergeRequestStatus = "review" | "failed" | "conflict" | "draft";

type MergeRequest = {
  id: string;
  title: string;
  author: string;
  reviewers: string[];
  approvals: string;
  pipeline: "passed" | "failed" | "running";
  status: MergeRequestStatus;
  issueKey?: string;
  updatedLabel: string;
};

const MERGE_REQUESTS: MergeRequest[] = [
  {
    id: "!18",
    title: "feat: GitLab 상세 위젯과 파이프라인 현황",
    author: "김싸피",
    reviewers: ["나", "박싸피"],
    approvals: "1 / 2",
    pipeline: "passed",
    status: "review",
    issueKey: "SCRUM-68",
    updatedLabel: "12분 전",
  },
  {
    id: "!16",
    title: "fix: OAuth 토큰 만료 시 재연결 처리",
    author: "박싸피",
    reviewers: ["최싸피"],
    approvals: "0 / 1",
    pipeline: "failed",
    status: "failed",
    issueKey: "SCRUM-61",
    updatedLabel: "48분 전",
  },
  {
    id: "!14",
    title: "feat: 대시보드 위젯 렌더러 슬롯 분리",
    author: "최싸피",
    reviewers: ["나"],
    approvals: "1 / 1",
    pipeline: "running",
    status: "conflict",
    issueKey: "SCRUM-55",
    updatedLabel: "2시간 전",
  },
  {
    id: "!12",
    title: "WIP: GitLab API 응답 매퍼",
    author: "이싸피",
    reviewers: [],
    approvals: "0 / 1",
    pipeline: "passed",
    status: "draft",
    updatedLabel: "어제",
  },
];

const FILTERS = [
  ["all", "전체"],
  ["review", "내 리뷰"],
  ["failed", "실패"],
  ["conflict", "충돌"],
] as const;

const PIPELINES = [
  { id: "#328", branch: "feature/SCRUM-68-gitlab-detail", status: "passed", duration: "3m 42s", actor: "김싸피", updated: "12분 전" },
  { id: "#327", branch: "feature/SCRUM-61-oauth-refresh", status: "failed", duration: "1m 18s", actor: "박싸피", updated: "48분 전" },
  { id: "#326", branch: "develop", status: "running", duration: "2m 06s", actor: "GitLab Bot", updated: "진행 중" },
] as const;

const COMMITS = [
  { hash: "8a3f912", title: "feat: GitLab 상세 정보 UI 추가", author: "김싸피", issueKey: "SCRUM-68", time: "12분 전" },
  { hash: "4e1d09a", title: "fix: 토큰 갱신 실패 상태 처리", author: "박싸피", issueKey: "SCRUM-61", time: "48분 전" },
  { hash: "19c2b74", title: "chore: API 응답 타입 정리", author: "이싸피", time: "어제" },
] as const;

const DOCUMENTS = [
  { name: "README.md", description: "프로젝트 실행 방법과 주요 기능", author: "김싸피", time: "오늘" },
  { name: "docs/api/gitlab.md", description: "GitLab 연동 API와 응답 명세", author: "박싸피", time: "어제" },
  { name: "docs/decisions/002-dashboard-widget-renderer-slots.md", description: "서비스별 상세 슬롯 구성 결정", author: "최싸피", time: "3일 전" },
] as const;

export function GitLabDetailWidgetContent() {
  const [filter, setFilter] = useState<(typeof FILTERS)[number][0]>("all");
  const [selectedId, setSelectedId] = useState(MERGE_REQUESTS[0].id);

  const visibleMergeRequests = useMemo(
    () =>
      filter === "all"
        ? MERGE_REQUESTS
        : MERGE_REQUESTS.filter((mergeRequest) => mergeRequest.status === filter),
    [filter],
  );
  const selected =
    MERGE_REQUESTS.find((mergeRequest) => mergeRequest.id === selectedId) ??
    visibleMergeRequests[0] ??
    MERGE_REQUESTS[0];

  return (
    <div className="py-6">
      <section aria-label="GitLab 프로젝트 요약" className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <SummaryCard label="OPEN MR" value="4" detail="내 리뷰 대기 2건" />
        <SummaryCard label="PIPELINE" value="1" detail="실패한 실행" tone="danger" />
        <SummaryCard label="REVIEW" value="3" detail="승인 대기" />
        <SummaryCard label="LAST SYNC" value="12m" detail="Lab.ssafy.com" />
      </section>

      <div className="mt-7 grid gap-7 xl:grid-cols-[minmax(0,1.35fr)_minmax(20rem,0.8fr)]">
        <section aria-labelledby="gitlab-mr-title">
          <SectionHeading eyebrow="MERGE REQUESTS" title="확인이 필요한 변경" description="리뷰 대기, 실패, 충돌 순으로 팀의 병목을 확인하세요." />
          <div className="mt-4 flex flex-wrap gap-2" aria-label="Merge Request 상태 필터">
            {FILTERS.map(([value, label]) => {
              const count =
                value === "all"
                  ? MERGE_REQUESTS.length
                  : MERGE_REQUESTS.filter((item) => item.status === value).length;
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
            {visibleMergeRequests.map((mergeRequest) => (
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
                    <PipelineBadge status={mergeRequest.pipeline} />
                  </span>
                  <strong className="mt-1 block truncate text-sm text-content">{mergeRequest.title}</strong>
                  <span className="mt-1 block text-[10px] font-bold text-content-muted">
                    {mergeRequest.author} · 승인 {mergeRequest.approvals} · {mergeRequest.updatedLabel}
                  </span>
                </span>
                {mergeRequest.issueKey ? (
                  <span className="self-center font-mono text-[10px] font-black text-[#0052cc]">{mergeRequest.issueKey}</span>
                ) : (
                  <span className="self-center border border-danger bg-danger-surface px-2 py-1 text-[9px] font-black text-danger-content">NO JIRA KEY</span>
                )}
              </button>
            ))}
          </div>
        </section>

        <aside aria-labelledby="gitlab-selected-mr-title">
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
              <DetailRow label="파이프라인" value={pipelineLabel(selected.pipeline)} />
              <DetailRow label="Jira 이슈" value={selected.issueKey ?? "연결 없음"} />
            </dl>
            <button type="button" className="mt-4 w-full border-2 border-line bg-accent px-4 py-2 font-mono text-xs font-black text-on-strong shadow-[3px_3px_0_var(--theme-line)]">
              GitLab에서 MR 열기
            </button>
          </div>

          <div className="mt-5 border-l-4 border-danger bg-danger-surface p-4">
            <p className="font-mono text-[10px] font-black text-danger-content">ATTENTION</p>
            <strong className="mt-1 block text-sm text-content">OAuth 파이프라인 실패</strong>
            <p className="mt-1 text-xs leading-5 text-content-muted">test 단계에서 토큰 만료 시나리오 2건이 실패했습니다.</p>
          </div>
        </aside>
      </div>

      <section aria-labelledby="gitlab-pipeline-title" className="mt-8">
        <SectionHeading eyebrow="CI / CD" title="최근 파이프라인" description="실패한 실행과 배포 흐름을 빠르게 확인합니다." />
        <div className="mt-4 overflow-x-auto border-2 border-line bg-surface">
          <table className="w-full min-w-[42rem] border-collapse text-left text-xs">
            <thead className="border-b-2 border-line bg-surface-subtle font-mono text-[10px] uppercase tracking-wider">
              <tr><th className="p-3">Pipeline</th><th className="p-3">Branch</th><th className="p-3">Status</th><th className="p-3">Duration</th><th className="p-3">Actor</th><th className="p-3">Updated</th></tr>
            </thead>
            <tbody className="divide-y-2 divide-line">
              {PIPELINES.map((pipeline) => (
                <tr key={pipeline.id}>
                  <td className="p-3 font-mono font-black">{pipeline.id}</td>
                  <td className="max-w-64 truncate p-3 font-bold">{pipeline.branch}</td>
                  <td className="p-3"><PipelineBadge status={pipeline.status} /></td>
                  <td className="p-3 font-mono">{pipeline.duration}</td>
                  <td className="p-3">{pipeline.actor}</td>
                  <td className="p-3 text-content-muted">{pipeline.updated}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <div className="mt-8 grid gap-7 lg:grid-cols-2">
        <section aria-labelledby="gitlab-commit-title">
          <SectionHeading eyebrow="COMMITS" title="최근 커밋" />
          <ul className="mt-4 divide-y-2 divide-line border-2 border-line bg-surface">
            {COMMITS.map((commit) => (
              <li key={commit.hash} className="flex items-start justify-between gap-3 p-3">
                <div className="min-w-0">
                  <p className="truncate text-xs font-black"><span className="mr-2 font-mono text-[#e24329]">{commit.hash}</span>{commit.title}</p>
                  <p className="mt-1 text-[10px] text-content-muted">{commit.author} · {commit.time}</p>
                </div>
                {"issueKey" in commit ? <span className="shrink-0 font-mono text-[10px] font-black text-[#0052cc]">{commit.issueKey}</span> : <span className="shrink-0 text-[9px] font-black text-danger-content">NO KEY</span>}
              </li>
            ))}
          </ul>
        </section>

        <section aria-labelledby="gitlab-document-title">
          <SectionHeading eyebrow="PROJECT DOCS" title="주요 문서" />
          <ul className="mt-4 divide-y-2 divide-line border-2 border-line bg-surface">
            {DOCUMENTS.map((document) => (
              <li key={document.name} className="p-3">
                <p className="break-all font-mono text-xs font-black">{document.name}</p>
                <p className="mt-1 text-xs text-content-muted">{document.description}</p>
                <p className="mt-1 text-[10px] text-content-subtle">{document.author} · {document.time} 수정</p>
              </li>
            ))}
          </ul>
        </section>
      </div>
    </div>
  );
}

function SummaryCard({ label, value, detail, tone }: { label: string; value: string; detail: string; tone?: "danger" }) {
  return (
    <div className="border-2 border-line bg-surface p-4 shadow-[3px_3px_0_var(--theme-line)]">
      <p className="font-mono text-[10px] font-black tracking-[0.12em] text-content-muted">{label}</p>
      <strong className={`mt-2 block font-mono text-4xl font-black tracking-[-0.08em] ${tone === "danger" ? "text-danger" : "text-content"}`}>{value}</strong>
      <p className="mt-1 text-xs font-bold text-content-muted">{detail}</p>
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
  const labels: Record<MergeRequestStatus, string> = { review: "REVIEW", failed: "FAILED", conflict: "CONFLICT", draft: "DRAFT" };
  const danger = status === "failed" || status === "conflict";
  return <span className={`border border-line px-1.5 py-0.5 font-mono text-[9px] font-black ${danger ? "bg-danger text-white" : "bg-surface-subtle text-content"}`}>{labels[status]}</span>;
}

function pipelineLabel(status: MergeRequest["pipeline"]) {
  return status === "passed" ? "통과" : status === "failed" ? "실패" : "실행 중";
}

function PipelineBadge({ status }: { status: MergeRequest["pipeline"] }) {
  const className = status === "passed" ? "bg-success text-white" : status === "failed" ? "bg-danger text-white" : "bg-highlight text-content";
  return <span className={`inline-block border border-line px-1.5 py-0.5 font-mono text-[9px] font-black ${className}`}>{pipelineLabel(status)}</span>;
}
