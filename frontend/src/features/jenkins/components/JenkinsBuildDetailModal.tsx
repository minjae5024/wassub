"use client";

import { useEffect, useState, type ReactNode } from "react";
import type {
  JenkinsBuildAnalysis,
  JenkinsBuildDetail,
} from "@/features/jenkins/api/jenkins-api";
import { buildJenkinsJob } from "@/features/jenkins/api/jenkins-api";
import { JenkinsAiConsentModal } from "@/features/jenkins/components/JenkinsAiConsentModal";
import { JenkinsAnalysisPanel } from "@/features/jenkins/components/JenkinsAnalysisPanel";
import { JenkinsBuildParamsModal } from "@/features/jenkins/components/JenkinsBuildParamsModal";
import { useJenkinsBuildDetail } from "@/features/jenkins/hooks/use-jenkins-build-detail";
import { useJenkinsJobParameters } from "@/features/jenkins/hooks/use-jenkins-job-parameters";
import { jenkinsErrorMessage } from "@/features/jenkins/hooks/use-jenkins-jobs";
import {
  buildResultLabel,
  buildResultTone,
  formatBuildTime,
  formatDuration,
  hasPasswordParameter,
  isBuildAnalysable,
  toJobDisplayName,
  triggerTypeLabel,
  type JenkinsBadgeTone,
} from "@/features/jenkins/model/jenkins-build";

const TONE_BADGE_CLASSES: Record<JenkinsBadgeTone, string> = {
  success: "bg-success text-on-strong",
  danger: "bg-danger text-on-strong",
  neutral: "bg-surface-subtle text-content-muted",
};

export function JenkinsBuildDetailModal({
  workspaceId,
  jobName,
  buildNumber,
  onClose,
}: {
  workspaceId: number;
  jobName: string;
  buildNumber: number;
  onClose: () => void;
}) {
  const { state, reload, applyAnalysis } = useJenkinsBuildDetail(
    workspaceId,
    jobName,
    buildNumber,
  );
  const [isConsentOpen, setIsConsentOpen] = useState(false);
  const [isParamsOpen, setIsParamsOpen] = useState(false);
  const [buildNotice, setBuildNotice] = useState("");
  const { entries: paramEntries, load: loadParams } =
    useJenkinsJobParameters(workspaceId);

  useEffect(() => loadParams(jobName), [loadParams, jobName]);

  const paramEntry = paramEntries[jobName];
  const paramsReady = paramEntry?.status === "ready";
  // 숨기지 않고 비활성 + 툴팁으로 이유를 알린다 — JenkinsJobList 의 같은 판단과 통일한다.
  const blockedByPassword =
    paramsReady && hasPasswordParameter(paramEntry.parameters);
  const canBuild = paramsReady && !blockedByPassword;

  const runBuild = async () => {
    if (paramEntry?.status !== "ready") return;
    if (paramEntry.parameters.length > 0) {
      setIsParamsOpen(true);
      return;
    }
    setBuildNotice("");
    try {
      await buildJenkinsJob(workspaceId, jobName);
      setBuildNotice("빌드를 요청했습니다.");
    } catch (cause) {
      setBuildNotice(jenkinsErrorMessage(cause));
    }
  };

  useEffect(() => {
    // Why capture + stopPropagation: 드롭다운도 Escape 로 닫힌다. 그냥 두면 한 번의 Escape 가
    // 모달과 드롭다운을 함께 닫아 사용자가 보던 job 목록을 잃는다. capture 단계에서 먼저 받아
    // 전파를 끊으면 모달만 닫히고 목록이 남는다.
    const close = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      event.stopPropagation();
      onClose();
    };
    document.addEventListener("keydown", close, true);
    return () => document.removeEventListener("keydown", close, true);
  }, [onClose]);

  return (
    <div
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
      className="fixed inset-0 z-[70] grid place-items-center bg-overlay p-4"
    >
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="jenkins-build-modal-title"
        className="max-h-[85vh] w-full max-w-xl overflow-y-auto border-2 border-line bg-canvas p-5 shadow-[7px_7px_0_var(--theme-line)]"
      >
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <h2
              id="jenkins-build-modal-title"
              className="font-mono text-lg font-black"
            >
              #{buildNumber} 빌드 상세
            </h2>
            <p
              className="mt-1 truncate text-xs text-content-muted"
              title={toJobDisplayName(jobName)}
            >
              {toJobDisplayName(jobName)}
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="닫기"
            className="shrink-0 border-2 border-line px-2 py-1 font-mono text-xs font-black hover:bg-highlight"
          >
            ✕
          </button>
        </div>

        {state.status === "loading" ? (
          <p role="status" className="py-10 text-center text-sm text-content-muted">
            빌드 정보를 불러오는 중...
          </p>
        ) : null}

        {state.status === "error" ? (
          <div className="py-8 text-center">
            <p role="alert" className="text-sm font-bold text-danger-content">
              {state.message}
            </p>
            <button
              type="button"
              onClick={reload}
              className="mt-3 border-2 border-line px-3 py-1 font-mono text-[10px] font-black"
            >
              다시 시도
            </button>
          </div>
        ) : null}

        {state.status === "ready" ? (
          <>
            <BuildFacts detail={state.detail} />

            {paramsReady ? (
              <div className="mt-4">
                <button
                  type="button"
                  disabled={!canBuild}
                  onClick={() => void runBuild()}
                  title={
                    blockedByPassword
                      ? "비밀 파라미터가 있어 대시보드에서 빌드할 수 없습니다. Jenkins에서 직접 빌드해 주세요."
                      : undefined
                  }
                  className="border-2 border-line bg-highlight px-3 py-2 font-mono text-xs font-black shadow-[2px_2px_0_var(--theme-line)] hover:bg-accent-bright disabled:cursor-not-allowed disabled:bg-surface disabled:text-content-subtle disabled:shadow-none focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
                >
                  빌드 실행
                </button>
                {blockedByPassword ? (
                  <p className="mt-2 text-xs text-content-muted">
                    비밀 파라미터가 있어 대시보드에서 빌드할 수 없습니다. Jenkins에서 직접 빌드해 주세요.
                  </p>
                ) : null}
                {buildNotice ? (
                  <p role="status" className="mt-2 text-xs font-bold">
                    {buildNotice}
                  </p>
                ) : null}
              </div>
            ) : null}

            {/* 서버가 FAILURE·UNSTABLE 만 분석을 허용한다. ABORTED 는 빨갛게 보이지만 대상이 아니다. */}
            {isBuildAnalysable(state.detail.result, state.detail.building) ? (
              <JenkinsAnalysisPanel
                analysis={state.detail.aiAnalysis}
                onRequest={() => setIsConsentOpen(true)}
              />
            ) : null}
          </>
        ) : null}
      </section>

      {isParamsOpen && paramEntry?.status === "ready" ? (
        <JenkinsBuildParamsModal
          workspaceId={workspaceId}
          jobName={jobName}
          parameters={paramEntry.parameters}
          onClose={() => setIsParamsOpen(false)}
          onRequested={() => {
            setBuildNotice("빌드를 요청했습니다.");
            setIsParamsOpen(false);
          }}
        />
      ) : null}

      {isConsentOpen ? (
        <JenkinsAiConsentModal
          workspaceId={workspaceId}
          jobName={jobName}
          buildNumber={buildNumber}
          onClose={() => setIsConsentOpen(false)}
          onSubmitted={(analysis: JenkinsBuildAnalysis) => {
            applyAnalysis(analysis);
            setIsConsentOpen(false);
          }}
        />
      ) : null}
    </div>
  );
}

function BuildFacts({ detail }: { detail: JenkinsBuildDetail }) {
  const tone = buildResultTone(detail.result, detail.building);

  return (
    <>
      <div className="mt-4 flex flex-wrap items-center gap-2 border-y-2 border-line py-3">
        <span
          className={`border-2 border-line px-2 py-1 font-mono text-xs font-black ${TONE_BADGE_CLASSES[tone]}`}
        >
          {buildResultLabel(detail.result, detail.building)}
        </span>
        <span className="font-mono text-xs text-content-muted">
          {formatBuildTime(detail.timestamp)}
        </span>
        <span className="font-mono text-xs text-content-muted">
          · {formatDuration(detail.durationMs)}
        </span>
        <span className="ml-auto font-mono text-[10px] font-black text-content-subtle">
          {triggerTypeLabel(detail.triggerType)} 트리거
        </span>
      </div>

      <dl className="mt-4 space-y-3">
        <Fact label="브랜치">
          {detail.sourceBranch ? (
            <>
              <code className="font-mono">{detail.sourceBranch}</code>
              <span aria-label="에서" className="mx-1 text-content-subtle">
                →
              </span>
              <code className="font-mono">{detail.targetBranch ?? "?"}</code>
            </>
          ) : (
            <Optional value={detail.targetBranch} mono />
          )}
        </Fact>

        <Fact label="커밋">
          {detail.commitHash ? (
            <code className="font-mono" title={detail.commitHash}>
              {detail.commitHash.slice(0, 8)}
            </code>
          ) : (
            <NoInfo />
          )}
        </Fact>

        <Fact label="커밋 메시지">
          <Optional value={detail.commitMessage} />
        </Fact>

        {/* 커밋 작성자다. 빌드 유발자가 아니다 — Jenkins REST 가 유발자를 주지 않는다. */}
        <Fact label="커밋 작성자">
          <Optional value={detail.commitAuthor} />
        </Fact>
      </dl>

      <a
        href={detail.logUrl}
        target="_blank"
        rel="noopener noreferrer"
        className="mt-5 inline-block border-2 border-line bg-highlight px-3 py-2 font-mono text-xs font-black shadow-[2px_2px_0_var(--theme-line)] hover:bg-accent-bright focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
      >
        Jenkins 콘솔 로그 열기
        <span className="sr-only"> (새 탭에서 열림)</span>
      </a>
    </>
  );
}

function Fact({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="grid grid-cols-[6rem_1fr] gap-3 text-sm">
      <dt className="font-mono text-xs font-black text-content-muted">{label}</dt>
      <dd className="min-w-0 break-words">{children}</dd>
    </div>
  );
}

/** job 종류와 트리거 방식에 따라 커밋 정보가 아예 없다. 빈 칸이 아니라 상태로 보여준다. */
function Optional({ value, mono }: { value: string | null; mono?: boolean }) {
  if (!value) return <NoInfo />;
  return mono ? <code className="font-mono">{value}</code> : <>{value}</>;
}

function NoInfo() {
  return <span className="text-content-subtle">정보 없음</span>;
}
