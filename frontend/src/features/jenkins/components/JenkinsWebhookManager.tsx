"use client";

import { useMemo, useState } from "react";
import {
  injectJenkinsWebhooks,
  removeJenkinsWebhooks,
  type JenkinsJobActionResult,
  type JenkinsManagedJob,
} from "@/features/jenkins/api/jenkins-api";
import { jenkinsErrorMessage } from "@/features/jenkins/hooks/use-jenkins-jobs";
import {
  isFailedOutcome,
  jobWarnings,
  toJobDisplayName,
  webhookOutcomeLabel,
} from "@/features/jenkins/model/jenkins-build";

const OWNER_ONLY_TITLE = "Workspace OWNER만 할 수 있습니다.";

export function JenkinsWebhookManager({
  workspaceId,
  jobs,
  isOwner,
  onChanged,
}: {
  workspaceId: number;
  jobs: JenkinsManagedJob[];
  isOwner: boolean;
  onChanged: () => void;
}) {
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [results, setResults] = useState<JenkinsJobActionResult[] | null>(null);

  // 정렬·음영은 injected(Jenkins 실제) 기준이다(§5-2 #6).
  const sorted = useMemo(
    () =>
      [...jobs].sort((left, right) => {
        if (left.injected !== right.injected) return left.injected ? -1 : 1;
        return left.name.localeCompare(right.name);
      }),
    [jobs],
  );

  const selectedNames = [...selected];
  const selectedJobs = sorted.filter((job) => selected.has(job.name));
  const canInject = selectedJobs.some((job) => !job.injected || !job.recorded);
  const canRemove = selectedJobs.some((job) => job.injected || job.recorded);
  const allSelected = jobs.length > 0 && selected.size === jobs.length;

  const toggle = (name: string) => {
    setSelected((current) => {
      const next = new Set(current);
      if (next.has(name)) next.delete(name);
      else next.add(name);
      return next;
    });
  };

  const toggleAll = () => {
    setSelected(allSelected ? new Set() : new Set(jobs.map((job) => job.name)));
  };

  const run = async (action: "inject" | "remove") => {
    if (!isOwner || pending || selectedNames.length === 0) return;
    setPending(true);
    setError("");
    setResults(null);
    try {
      const summary =
        action === "inject"
          ? await injectJenkinsWebhooks(workspaceId, { jobNames: selectedNames })
          : await removeJenkinsWebhooks(workspaceId, { jobNames: selectedNames });
      setResults(summary.results);
      setSelected(new Set());
      onChanged();
    } catch (cause) {
      setError(jenkinsErrorMessage(cause));
    } finally {
      setPending(false);
    }
  };

  return (
    <div className="mt-5">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b-2 border-line pb-2">
        <label className="flex items-center gap-2 font-mono text-xs font-black">
          <input
            type="checkbox"
            checked={allSelected}
            // 일부만 선택된 상태를 시각적으로 구분한다.
            ref={(node) => {
              if (node) node.indeterminate = selected.size > 0 && !allSelected;
            }}
            disabled={!isOwner || pending || jobs.length === 0}
            onChange={toggleAll}
            title={isOwner ? undefined : OWNER_ONLY_TITLE}
            className="size-3.5 shrink-0 accent-accent disabled:cursor-not-allowed"
          />
          전체 Job ({jobs.length})
        </label>
        <div className="flex items-center gap-2">
          <span className="font-mono text-[10px] text-content-subtle">
            {selectedNames.length}개 선택
          </span>
          <button
            type="button"
            disabled={!isOwner || pending || !canInject}
            title={isOwner ? undefined : OWNER_ONLY_TITLE}
            onClick={() => void run("inject")}
            className="border-2 border-line bg-highlight px-2.5 py-1 font-mono text-[10px] font-black hover:bg-accent-bright disabled:cursor-not-allowed disabled:opacity-50"
          >
            웹훅 주입
          </button>
          <button
            type="button"
            disabled={!isOwner || pending || !canRemove}
            title={isOwner ? undefined : OWNER_ONLY_TITLE}
            onClick={() => void run("remove")}
            className="border-2 border-line px-2.5 py-1 font-mono text-[10px] font-black hover:bg-danger-surface disabled:cursor-not-allowed disabled:opacity-50"
          >
            웹훅 제거
          </button>
        </div>
      </div>

      {!isOwner ? (
        <p className="mt-2 text-xs text-content-muted">
          웹훅 주입과 제거는 Workspace OWNER만 할 수 있습니다.
        </p>
      ) : null}

      {error ? (
        <p role="alert" className="mt-2 text-xs font-bold text-danger-content">
          {error}
        </p>
      ) : null}

      {results ? <ActionResults results={results} /> : null}

      <ul className="mt-3 max-h-96 space-y-1 overflow-y-auto pr-1">
        {sorted.map((job) => (
          <JobItem
            key={job.name}
            job={job}
            isSelected={selected.has(job.name)}
            isOwner={isOwner}
            disabled={pending}
            onToggle={() => toggle(job.name)}
          />
        ))}
      </ul>
    </div>
  );
}

function JobItem({
  job,
  isSelected,
  isOwner,
  disabled,
  onToggle,
}: {
  job: JenkinsManagedJob;
  isSelected: boolean;
  isOwner: boolean;
  disabled: boolean;
  onToggle: () => void;
}) {
  const warnings = jobWarnings(job);
  const displayName = toJobDisplayName(job.name);
  const inputId = `jenkins-job-${job.name}`;

  return (
    <li
      // 주입/미주입을 배경 음영으로 구분한다.
      className={`border-2 border-line px-2 py-1.5 ${job.injected ? "bg-surface-subtle" : "bg-surface"}`}
    >
      <div className="flex items-center gap-2">
        <input
          id={inputId}
          type="checkbox"
          checked={isSelected}
          disabled={!isOwner || disabled}
          onChange={onToggle}
          title={isOwner ? undefined : OWNER_ONLY_TITLE}
          className="size-3.5 shrink-0 accent-accent disabled:cursor-not-allowed"
        />
        <label
          htmlFor={inputId}
          className="min-w-0 flex-1 truncate text-xs font-bold"
          title={displayName}
        >
          {displayName}
        </label>
        <span className="shrink-0 font-mono text-[9px] text-content-subtle">
          {job.itemType}
        </span>
        <span
          className={`shrink-0 border-2 border-line px-1.5 py-0.5 font-mono text-[9px] font-black ${
            job.injected ? "bg-success text-on-strong" : "text-content-muted"
          }`}
        >
          {job.injected ? "주입" : "미주입"}
        </span>
      </div>

      {warnings.length > 0 ? (
        <ul className="mt-1 space-y-0.5 pl-6">
          {warnings.map((warning) => (
            <li
              key={warning.label}
              title={warning.detail}
              className={`font-mono text-[10px] font-black ${
                warning.tone === "warning" ? "text-danger-content" : "text-content-muted"
              }`}
            >
              {warning.label} — {warning.detail}
            </li>
          ))}
        </ul>
      ) : null}
    </li>
  );
}

/** 일괄 처리는 job 별로 성패가 갈린다. 부분 실패를 그대로 보여준다. */
function ActionResults({ results }: { results: JenkinsJobActionResult[] }) {
  const failed = results.filter((result) => isFailedOutcome(result.outcome));

  return (
    <div className="mt-2 border-2 border-line bg-surface-subtle px-2 py-1.5">
      <p role="status" className="font-mono text-[10px] font-black">
        처리 결과 {results.length}건
        {failed.length > 0 ? ` · 실패 ${failed.length}건` : " · 전체 성공"}
      </p>
      <ul className="mt-1 space-y-0.5">
        {results.map((result) => (
          <li
            key={result.name}
            className={`text-[10px] ${
              isFailedOutcome(result.outcome) ? "font-bold text-danger-content" : "text-content-muted"
            }`}
          >
            {toJobDisplayName(result.name)} — {webhookOutcomeLabel(result.outcome)}
            {result.error ? `: ${result.error}` : ""}
          </li>
        ))}
      </ul>
    </div>
  );
}
