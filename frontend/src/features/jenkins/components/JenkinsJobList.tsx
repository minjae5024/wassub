"use client";

import { useEffect, useRef, useState } from "react";
import {
  buildJenkinsJob,
  type JenkinsBuildSummary,
  type JenkinsJobStatus,
} from "@/features/jenkins/api/jenkins-api";
import { JenkinsBuildDetailModal } from "@/features/jenkins/components/JenkinsBuildDetailModal";
import { JenkinsBuildParamsModal } from "@/features/jenkins/components/JenkinsBuildParamsModal";
import {
  useJenkinsJobBuilds,
  type JenkinsJobBuildsEntry,
} from "@/features/jenkins/hooks/use-jenkins-job-builds";
import {
  useJenkinsJobParameters,
  type JenkinsJobParametersEntry,
} from "@/features/jenkins/hooks/use-jenkins-job-parameters";
import { jenkinsErrorMessage } from "@/features/jenkins/hooks/use-jenkins-jobs";
import { useWorkspaceEvent } from "@/features/workspace/components/WorkspaceSseProvider";
import {
  buildResultLabel,
  buildResultTone,
  formatBuildTime,
  hasPasswordParameter,
  jobBadgeTone,
  toJobDisplayName,
  type JenkinsBadgeTone,
} from "@/features/jenkins/model/jenkins-build";

/** `cicd.build` 의 data 는 {jobName, buildNumber, status, logUrl} 다. */
function eventJobName(data: unknown) {
  if (!data || typeof data !== "object") return null;
  const payload = data as { jobName?: unknown };
  return typeof payload.jobName === "string" ? payload.jobName : null;
}

export const TONE_DOT_CLASSES: Record<JenkinsBadgeTone, string> = {
  success: "bg-success",
  danger: "bg-danger",
  neutral: "bg-content-subtle",
};

const TONE_LABELS: Record<JenkinsBadgeTone, string> = {
  success: "성공",
  danger: "실패",
  neutral: "대기",
};

// Why: 호버로 즉시 요청하면 목록을 훑는 동작만으로 job 수만큼 Jenkins 호출이 나간다.
const HOVER_DELAY_MS = 180;

// 진행 중인 빌드가 있을 때만 이 간격으로 확인한다.
const RUNNING_POLL_MS = 5000;

/** 진행 중인 빌드가 하나라도 있는지. `result`가 null 이고 `building`이면 진행 중이다. */
function isRunning(entry: JenkinsJobBuildsEntry) {
  if (entry.status !== "ready") return false;
  return entry.builds.some((build) => build.building || build.result === null);
}

type SelectedBuild = { jobName: string; buildNumber: number };

export function JenkinsJobList({
  workspaceId,
  jobs,
}: {
  workspaceId: number;
  jobs: JenkinsJobStatus[];
}) {
  const [openJobName, setOpenJobName] = useState<string | null>(null);
  const [popoverTop, setPopoverTop] = useState(0);
  const [selectedBuild, setSelectedBuild] = useState<SelectedBuild | null>(null);
  const [paramsJobName, setParamsJobName] = useState<string | null>(null);
  const [notice, setNotice] = useState("");
  const listRef = useRef<HTMLUListElement>(null);
  const refreshTimers = useRef<ReturnType<typeof setTimeout>[]>([]);
  const { entries, load, refresh } = useJenkinsJobBuilds(workspaceId);
  const { entries: paramEntries, load: loadParams } =
    useJenkinsJobParameters(workspaceId);

  useEffect(
    () => () => {
      for (const timer of refreshTimers.current) clearTimeout(timer);
    },
    [],
  );

  /**
   * 빌드가 끝나면 그 job 의 이력을 다시 받는다.
   *
   * Why SSE 인가: 빌드 요청 후 고정 지연으로 재조회하면 큐 대기 시간을 못 맞춘다 — 1.5초·5초로
   * 시도했을 때 Jenkins 가 아직 #24 를 만들지 않아 #23 을 그대로 받았다(실측). `cicd.build` 는
   * FINALIZED 시점에 정확히 오므로 추측이 필요 없고, 남이 돌린 빌드도 함께 반영된다.
   */
  useWorkspaceEvent("cicd.build", (event) => {
    const jobName = eventJobName(event.data);
    if (jobName && jobs.some((job) => job.name === jobName)) refresh(jobName);
  });

  /**
   * 빌드 요청 직후의 보조 갱신.
   *
   * Why 그래도 두는가: 웹훅이 주입되지 않았거나 Jenkins 알림이 실패하면 `cicd.build` 가 오지 않는다.
   * 그때도 최소한 큐에 들어간 빌드가 목록에 나타나도록 몇 번 더 확인한다.
   */
  const refreshAfterBuild = (jobName: string) => {
    for (const delay of [3000, 8000, 15000]) {
      refreshTimers.current.push(setTimeout(() => refresh(jobName), delay));
    }
  };

  // 진행 중인 빌드를 가진 job 들. 완료 시각을 알 방법이 없어 이들만 주기적으로 확인한다.
  const runningJobs = Object.entries(entries)
    .filter(([, entry]) => entry.status === "ready" && isRunning(entry))
    .map(([jobName]) => jobName);
  const runningKey = JSON.stringify(runningJobs);

  /**
   * 진행 중인 빌드가 있는 동안만 폴링한다.
   *
   * Why `cicd.build` 만으로 부족한가: 웹훅이 도달하지 못하는 경우가 운영에서도 실재한다 —
   * 인바운드 포트 차단(스토리보드가 경고하는 케이스), 알림 플러그인 재시도 소진(retries=3),
   * 재인덱싱으로 브랜치 job 의 주입 소실, 그리고 replay 가 없는 SSE 의 연결 단절
   * (ADR-006: "replay 없는 단일 인스턴스 SSE 는 전달 보장이 아니므로 폴링이 안전망으로 필요하다").
   * 이 중 하나라도 걸리면 빌드가 끝나도 화면이 진행 중(회색)에서 영구히 멈춘다.
   *
   * 범위가 좁다 — 드롭다운이 열려 있고(이 컴포넌트가 마운트돼 있고) 진행 중인 빌드가 있을 때만 돈다.
   * 대기 상태에서는 요청이 없다.
   *
   * 의존성을 `runningKey`(JSON 문자열)로 좁힌다. `entries` 는 매 갱신마다 새 객체라 그대로 쓰면
   * interval 이 계속 재생성된다.
   */
  useEffect(() => {
    const names: string[] = JSON.parse(runningKey);
    if (names.length === 0) return;

    const timer = setInterval(() => {
      for (const jobName of names) refresh(jobName);
    }, RUNNING_POLL_MS);

    return () => clearInterval(timer);
  }, [runningKey, refresh]);

  // Why 열 때 전부 조회: 1단 색은 `statuses` 가 주는 우리 DB 의 저장 상태이고, 그건 Jenkins 웹훅이
  // 도착해야 채워진다. 갓 연동한 워크스페이스는 전부 회색이고 job 을 한 번 눌러야 색이 바뀌었다
  // (이력 조회가 JenkinsBuildHistoryService.healLatestBuildStatus 로 저장 상태를 갱신하기 때문).
  // 열 때 이력을 모두 받아 실제 최신 빌드로 색을 정한다. 호버 팝오버도 즉시 열리는 부수 효과가 있다.
  useEffect(() => {
    for (const job of jobs) load(job.name);
  }, [jobs, load]);

  const open = (jobName: string, row: HTMLLIElement | null) => {
    setOpenJobName(jobName);
    // 팝오버가 목록 바깥에 있으므로 열린 행에 맞춰 수직 위치를 계산한다.
    if (listRef.current && row) {
      setPopoverTop(row.offsetTop - listRef.current.scrollTop);
    }
    load(jobName);
    loadParams(jobName);
  };

  const runBuild = async (jobName: string) => {
    setNotice("");
    const entry = paramEntries[jobName];
    if (entry?.status !== "ready") return;

    // 파라미터가 없으면 확인 단계 없이 즉시 빌드한다.
    if (entry.parameters.length === 0) {
      try {
        await buildJenkinsJob(workspaceId, jobName);
        setNotice(`${toJobDisplayName(jobName)} 빌드를 요청했습니다.`);
        refreshAfterBuild(jobName);
      } catch (cause) {
        setNotice(jenkinsErrorMessage(cause));
      }
      return;
    }
    setParamsJobName(jobName);
  };

  const paramsEntry = paramsJobName ? paramEntries[paramsJobName] : undefined;

  return (
    <>
      {/* Why 목록을 relative 래퍼로 감싸는가: 팝오버를 스크롤 컨테이너(ul) 밖에 두어야 한다.
          ul 은 max-h + overflow-y-auto 라 그 안의 absolute 요소가 가로로 잘린다 —
          overflow-x-visible 은 CSS 규칙상 auto 로 강제 변환되어 막을 수 없다(실측). */}
      <div className="relative mt-2">
        <ul ref={listRef} className="max-h-80 space-y-1 overflow-y-auto pr-1">
          {jobs.map((job) => (
            <JobRow
              key={job.name}
              job={job}
              isOpen={openJobName === job.name}
              entry={entries[job.name]}
              paramEntry={paramEntries[job.name]}
              onOpen={(row) => open(job.name, row)}
              onBuild={() => void runBuild(job.name)}
            />
          ))}
        </ul>

        {openJobName ? (
          <div
            style={{ top: popoverTop }}
            /* Why lg(1024) 부터 우측인가: 드롭다운 패널 오른쪽 끝이 약 611px 이고 팝오버가 288px +
               여백을 더 쓴다. sm(640)·md(768) 에서는 화면 밖으로 139px 이 잘렸다(실측).
               좁은 화면에서는 목록 아래로 흘려 보여준다 — top 은 static 이라 무시된다. */
            className="mt-1 lg:absolute lg:left-full lg:z-10 lg:mt-0 lg:ml-2 lg:w-72"
          >
            <BuildsPopover
              jobName={toJobDisplayName(openJobName)}
              entry={entries[openJobName]}
              onSelectBuild={(buildNumber) =>
                setSelectedBuild({ jobName: openJobName, buildNumber })
              }
            />
          </div>
        ) : null}
      </div>

      {notice ? (
        <p
          role="status"
          className="mt-2 border-2 border-line bg-surface-subtle px-2 py-1.5 text-[11px] font-bold"
        >
          {notice}
        </p>
      ) : null}

      {/* Why 목록 바깥: 팝오버는 마우스가 항목을 벗어나면 닫힌다. 모달이 그 안에 있으면 함께 사라진다. */}
      {selectedBuild ? (
        <JenkinsBuildDetailModal
          workspaceId={workspaceId}
          jobName={selectedBuild.jobName}
          buildNumber={selectedBuild.buildNumber}
          onClose={() => setSelectedBuild(null)}
        />
      ) : null}

      {paramsJobName && paramsEntry?.status === "ready" ? (
        <JenkinsBuildParamsModal
          workspaceId={workspaceId}
          jobName={paramsJobName}
          parameters={paramsEntry.parameters}
          onClose={() => setParamsJobName(null)}
          onRequested={() => {
            setNotice(`${toJobDisplayName(paramsJobName)} 빌드를 요청했습니다.`);
            refreshAfterBuild(paramsJobName);
            setParamsJobName(null);
          }}
        />
      ) : null}
    </>
  );
}

/**
 * 행의 상태 색.
 *
 * 우선순위: Jenkins 에서 사라진 job(§5-2 #4) → 실제 최신 빌드 → 우리 DB 의 저장 상태.
 *
 * Why 저장 상태를 fallback 으로 남기는가: 이력 조회가 도착하기 전과 Jenkins 가 죽어 502 인 동안에도
 * 마지막으로 알던 색을 보여준다. 회색으로 깜빡이거나 정보를 잃지 않는다.
 */
function rowTone(
  job: JenkinsJobStatus,
  entry: JenkinsJobBuildsEntry | undefined,
  isMissing: boolean,
): JenkinsBadgeTone {
  if (isMissing) return "neutral";
  if (entry?.status === "ready") {
    const latest = entry.builds[0];
    if (latest) return buildResultTone(latest.result, latest.building);
    // 빌드 이력이 아예 없는 job 은 대기다.
    return "neutral";
  }
  return jobBadgeTone(job.status);
}

function JobRow({
  job,
  isOpen,
  entry,
  paramEntry,
  onOpen,
  onBuild,
}: {
  job: JenkinsJobStatus;
  isOpen: boolean;
  entry: JenkinsJobBuildsEntry | undefined;
  paramEntry: JenkinsJobParametersEntry | undefined;
  onOpen: (row: HTMLLIElement | null) => void;
  onBuild: () => void;
}) {
  const isMissing = entry?.status === "error" && entry.notFound;
  const paramsReady = paramEntry?.status === "ready";
  /**
   * PASSWORD 파라미터가 있으면 서버가 무조건 400 이므로 실행은 막는다.
   *
   * Why 숨기지 않고 비활성인가: §5-2 #3 은 "버튼을 숨긴다"였지만, 숨기면 왜 없는지 알 수 없어
   * 버그와 구분되지 않는다 — 결정한 사람조차 버그로 신고했다. OWNER 전용 액션에 이미 같은 이유로
   * "비활성화 + 툴팁, 숨기지 않는다"(§5-2 #1)를 적용했으므로 여기도 같은 원칙으로 통일한다.
   */
  const blockedByPassword =
    paramsReady && hasPasswordParameter(paramEntry.parameters);
  const canBuild = paramsReady && !blockedByPassword && !isMissing;
  const showBuildButton = paramsReady && !isMissing;
  const tone = rowTone(job, entry, isMissing);
  const displayName = toJobDisplayName(job.name);
  const hoverTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const rowRef = useRef<HTMLLIElement>(null);

  useEffect(
    () => () => {
      if (hoverTimer.current) clearTimeout(hoverTimer.current);
    },
    [],
  );

  const scheduleOpen = () => {
    if (hoverTimer.current) clearTimeout(hoverTimer.current);
    hoverTimer.current = setTimeout(() => onOpen(rowRef.current), HOVER_DELAY_MS);
  };

  const cancelOpen = () => {
    if (hoverTimer.current) clearTimeout(hoverTimer.current);
  };

  return (
    <li
      ref={rowRef}
      onMouseEnter={scheduleOpen}
      onMouseLeave={cancelOpen}
    >
      {/* Why 버튼을 감싸는 div: 빌드 버튼이 job 버튼과 형제여야 한다(button 중첩은 불가). */}
      <div className="flex items-center gap-1 border-2 border-line bg-surface-subtle pr-1">
        <button
          type="button"
          aria-expanded={isOpen}
          // Why 즉시 호출: 키보드 이동은 의도적이므로 지연을 두지 않는다.
          onFocus={() => onOpen(rowRef.current)}
          onClick={() => onOpen(rowRef.current)}
          className="flex min-w-0 flex-1 items-center gap-2 px-2 py-1.5 text-left hover:bg-highlight focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-accent"
        >
          <span
            aria-hidden="true"
            className={`size-2.5 shrink-0 rounded-full ${TONE_DOT_CLASSES[tone]}`}
          />
          <span
            className={`min-w-0 flex-1 truncate text-xs font-bold ${isMissing ? "text-content-muted line-through" : ""}`}
            title={displayName}
          >
            {displayName}
          </span>
          {isMissing ? (
            <span
              title="Jenkins에서 찾을 수 없는 job입니다."
              className="shrink-0 font-mono text-[10px] font-black text-danger-content"
            >
              ⚠ 없음
            </span>
          ) : null}
          <span className="sr-only">
            {isMissing ? "Jenkins에서 찾을 수 없음" : TONE_LABELS[tone]}
          </span>
        </button>

        {/* 항목이 열렸을 때만 노출한다 — 그 시점에야 파라미터를 알 수 있다. */}
        {isOpen && showBuildButton ? (
          <button
            type="button"
            disabled={!canBuild}
            onClick={onBuild}
            aria-label={`${displayName} 빌드 실행`}
            title={
              blockedByPassword
                ? "비밀 파라미터가 있어 대시보드에서 빌드할 수 없습니다. Jenkins에서 직접 빌드해 주세요."
                : undefined
            }
            className="shrink-0 border-2 border-line bg-highlight px-1.5 py-0.5 font-mono text-[10px] font-black hover:bg-accent-bright disabled:cursor-not-allowed disabled:bg-surface disabled:text-content-subtle focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-accent"
          >
            빌드
          </button>
        ) : null}
      </div>
    </li>
  );
}

function BuildsPopover({
  jobName,
  entry,
  onSelectBuild,
}: {
  jobName: string;
  entry: JenkinsJobBuildsEntry | undefined;
  onSelectBuild: (buildNumber: number) => void;
}) {
  return (
    <div className="border-2 border-line bg-surface p-2 shadow-[4px_4px_0_var(--theme-line)]">
      <p className="border-b-2 border-line pb-1 font-mono text-[10px] font-black">
        최근 빌드
        <span className="ml-1 font-normal text-content-subtle">{jobName}</span>
      </p>

      {!entry || entry.status === "loading" ? (
        <p role="status" className="py-3 text-center text-[11px] text-content-muted">
          불러오는 중...
        </p>
      ) : null}

      {entry?.status === "error" ? (
        <p
          role="alert"
          className="mt-1 border-2 border-line bg-danger-surface px-2 py-1.5 text-[11px] font-bold text-danger-content"
        >
          {entry.message}
        </p>
      ) : null}

      {entry?.status === "ready" && entry.builds.length === 0 ? (
        <p className="py-3 text-center text-[11px] text-content-muted">
          빌드 이력이 없습니다.
        </p>
      ) : null}

      {entry?.status === "ready" && entry.builds.length > 0 ? (
        <ul className="mt-1 space-y-1">
          {entry.builds.map((build) => (
            <BuildRow
              key={build.buildNumber}
              build={build}
              onSelect={() => onSelectBuild(build.buildNumber)}
            />
          ))}
        </ul>
      ) : null}
    </div>
  );
}

function BuildRow({
  build,
  onSelect,
}: {
  build: JenkinsBuildSummary;
  onSelect: () => void;
}) {
  const tone = buildResultTone(build.result, build.building);

  return (
    <li>
      <button
        type="button"
        onClick={onSelect}
        className="flex w-full items-center gap-2 px-1 py-1 text-left text-[11px] hover:bg-highlight focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-accent"
      >
        <span
          aria-hidden="true"
          className={`size-2 shrink-0 rounded-full ${TONE_DOT_CLASSES[tone]}`}
        />
        <span className="shrink-0 font-mono font-black">#{build.buildNumber}</span>
        <span className="min-w-0 flex-1 truncate text-content-muted">
          {build.commitAuthor ?? "작성자 없음"}
        </span>
        <span className="shrink-0 font-mono text-content-subtle">
          {formatBuildTime(build.timestamp)}
        </span>
        <span className="sr-only">
          {buildResultLabel(build.result, build.building)} · 상세 보기
        </span>
      </button>
    </li>
  );
}
