"use client";

import { useEffect, useMemo, useState } from "react";
import {
  jiraDependencyRepository,
  type JiraDependency as Dependency,
  type JiraDependencyKind as DependencyKind,
} from "@/features/jira/storage/jira-dependency-repository";

type JiraIssueStatus = "todo" | "inProgress" | "done" | "blocked";
type Availability = "blocked" | "waiting" | "ready" | "unregistered";

type JiraIssue = {
  id: string;
  title: string;
  status: JiraIssueStatus;
  priority: "High" | "Medium" | "Low";
  assignee: string | null;
  dueLabel: string;
};

const ISSUES: JiraIssue[] = [
  { id: "SCRUM-18", title: "API 응답 명세 확정", status: "done", priority: "High", assignee: "박싸피", dueLabel: "완료" },
  { id: "SCRUM-21", title: "Jira OAuth 인증 구현", status: "blocked", priority: "High", assignee: "김싸피", dueLabel: "D-1" },
  { id: "SCRUM-24", title: "대시보드 Jira API 연동", status: "todo", priority: "High", assignee: "나", dueLabel: "D-1" },
  { id: "SCRUM-27", title: "상세 모달 디자인", status: "inProgress", priority: "Medium", assignee: "최싸피", dueLabel: "D-2" },
  { id: "SCRUM-29", title: "데이터 매퍼 작성", status: "todo", priority: "Medium", assignee: null, dueLabel: "D-2" },
  { id: "SCRUM-31", title: "이슈 상세 모달 데이터 바인딩", status: "todo", priority: "Medium", assignee: "나", dueLabel: "D-3" },
  { id: "SCRUM-32", title: "Jira 웹훅 수신", status: "inProgress", priority: "Medium", assignee: "김싸피", dueLabel: "D-4" },
  { id: "SCRUM-33", title: "마감 임박 알림 처리", status: "todo", priority: "Medium", assignee: "나", dueLabel: "D-5" },
  { id: "SCRUM-35", title: "권한 오류 응답 명세", status: "inProgress", priority: "Low", assignee: "박싸피", dueLabel: "D-5" },
  { id: "SCRUM-36", title: "Jira 권한 오류 상태 UI", status: "todo", priority: "Low", assignee: "나", dueLabel: "D-6" },
  { id: "SCRUM-37", title: "필터 컴포넌트 구현", status: "done", priority: "Medium", assignee: "나", dueLabel: "완료" },
  { id: "SCRUM-38", title: "빈 상태 안내 문구 적용", status: "todo", priority: "Low", assignee: "나", dueLabel: "D-7" },
  { id: "SCRUM-40", title: "필터 접근성 개선", status: "todo", priority: "Medium", assignee: "나", dueLabel: "D-8" },
  { id: "SCRUM-42", title: "동기화 시각 표시", status: "todo", priority: "Low", assignee: "나", dueLabel: "없음" },
];

const DEFAULT_DEPENDENCIES: Dependency[] = [
  { issueId: "SCRUM-24", prerequisiteId: "SCRUM-18", kind: "required", note: "응답 필드가 확정되어야 매퍼를 작성할 수 있습니다.", registeredBy: "나" },
  { issueId: "SCRUM-24", prerequisiteId: "SCRUM-21", kind: "blocking", note: "인증 토큰이 있어야 실제 API를 연결할 수 있습니다.", registeredBy: "나" },
  { issueId: "SCRUM-31", prerequisiteId: "SCRUM-27", kind: "required", note: "확정된 모달 구조가 필요합니다.", registeredBy: "나" },
  { issueId: "SCRUM-33", prerequisiteId: "SCRUM-32", kind: "required", note: "웹훅 이벤트를 받은 뒤 알림을 판정합니다.", registeredBy: "나" },
  { issueId: "SCRUM-36", prerequisiteId: "SCRUM-35", kind: "required", note: "오류 코드 명세를 기다리고 있습니다.", registeredBy: "나" },
  { issueId: "SCRUM-40", prerequisiteId: "SCRUM-37", kind: "required", note: "기본 필터 구현이 완료되었습니다.", registeredBy: "나" },
];

const MOCK_ISSUES = ISSUES.filter((issue) => issue.status !== "done");

const AVAILABILITY_LABEL: Record<Availability, string> = {
  blocked: "차단됨",
  waiting: "대기 중",
  ready: "시작 가능",
  unregistered: "미등록",
};

const STATUS_LABEL: Record<JiraIssueStatus, string> = {
  todo: "To Do",
  inProgress: "In Progress",
  done: "Done",
  blocked: "Blocked",
};

function getAvailability(
  issueId: string,
  dependencies: Dependency[],
  confirmedNoDependency: string[],
): Availability {
  const related = dependencies.filter(
    (dependency) =>
      dependency.issueId === issueId && dependency.kind !== "reference",
  );

  if (related.length === 0) {
    return confirmedNoDependency.includes(issueId) ? "ready" : "unregistered";
  }

  if (
    related.some((dependency) => {
      const prerequisite = ISSUES.find(
        (issue) => issue.id === dependency.prerequisiteId,
      );
      return dependency.kind === "blocking" && prerequisite?.status !== "done";
    })
  ) {
    return "blocked";
  }

  if (
    related.some(
      (dependency) =>
        ISSUES.find((issue) => issue.id === dependency.prerequisiteId)
          ?.status !== "done",
    )
  ) {
    return "waiting";
  }

  return "ready";
}

function statusDotClass(status: Availability | JiraIssueStatus) {
  if (status === "blocked") return "bg-danger";
  if (status === "waiting" || status === "inProgress") return "bg-highlight";
  if (status === "ready" || status === "done") return "bg-success";
  return "bg-surface-subtle";
}

function wouldCreateCycle(
  issueId: string,
  prerequisiteId: string,
  dependencies: Dependency[],
) {
  const visited = new Set<string>();
  const pending = [issueId];

  while (pending.length > 0) {
    const current = pending.pop();
    if (!current || visited.has(current)) continue;
    if (current === prerequisiteId) return true;

    visited.add(current);
    dependencies
      .filter((dependency) => dependency.prerequisiteId === current)
      .forEach((dependency) => pending.push(dependency.issueId));
  }

  return false;
}

export function JiraDetailWidgetContent() {
  const [dependencies, setDependencies] =
    useState<Dependency[]>(DEFAULT_DEPENDENCIES);
  const [confirmedNoDependency, setConfirmedNoDependency] = useState<string[]>(
    [],
  );
  const [selectedIssueId, setSelectedIssueId] = useState(MOCK_ISSUES[0].id);
  const [filter, setFilter] = useState<Availability | "all">("all");
  const [isAdding, setIsAdding] = useState(false);
  const [search, setSearch] = useState("");
  const [candidateId, setCandidateId] = useState("");
  const [kind, setKind] = useState<DependencyKind>("required");
  const [note, setNote] = useState("");
  const [hasLoadedStore, setHasLoadedStore] = useState(false);

  useEffect(() => {
    const frameId = window.requestAnimationFrame(() => {
      const saved = jiraDependencyRepository.load();
      if (saved) {
        setDependencies(saved.dependencies);
        setConfirmedNoDependency(saved.confirmedNoDependency);
      }
      setHasLoadedStore(true);
    });

    return () => window.cancelAnimationFrame(frameId);
  }, []);

  useEffect(() => {
    if (hasLoadedStore) {
      jiraDependencyRepository.save({ dependencies, confirmedNoDependency });
    }
  }, [confirmedNoDependency, dependencies, hasLoadedStore]);

  const selectedIssue =
    ISSUES.find((issue) => issue.id === selectedIssueId) ?? MOCK_ISSUES[0];
  const selectedDependencies = dependencies.filter(
    (dependency) => dependency.issueId === selectedIssue.id,
  );
  const selectedAvailability = getAvailability(
    selectedIssue.id,
    dependencies,
    confirmedNoDependency,
  );

  const counts = useMemo(
    () =>
      MOCK_ISSUES.reduce(
        (result, issue) => {
          result[
            getAvailability(issue.id, dependencies, confirmedNoDependency)
          ] += 1;
          return result;
        },
        { blocked: 0, waiting: 0, ready: 0, unregistered: 0 },
      ),
    [confirmedNoDependency, dependencies],
  );

  const visibleIssues = MOCK_ISSUES.filter(
    (issue) =>
      filter === "all" ||
      getAvailability(issue.id, dependencies, confirmedNoDependency) ===
        filter,
  );

  const candidateIssues = ISSUES.filter((issue) => {
    const normalizedSearch = search.trim().toLocaleLowerCase();
    const isAlreadyRegistered = selectedDependencies.some(
      (dependency) => dependency.prerequisiteId === issue.id,
    );

    return (
      issue.id !== selectedIssue.id &&
      !isAlreadyRegistered &&
      !wouldCreateCycle(selectedIssue.id, issue.id, dependencies) &&
      (normalizedSearch.length === 0 ||
        issue.id.toLocaleLowerCase().includes(normalizedSearch) ||
        issue.title.toLocaleLowerCase().includes(normalizedSearch))
    );
  }).slice(0, 5);

  function addDependency() {
    if (!candidateId) return;

    setDependencies((current) => [
      ...current,
      {
        issueId: selectedIssue.id,
        prerequisiteId: candidateId,
        kind,
        note: note.trim(),
        registeredBy: "나",
      },
    ]);
    setConfirmedNoDependency((current) =>
      current.filter((issueId) => issueId !== selectedIssue.id),
    );
    setCandidateId("");
    setSearch("");
    setNote("");
    setKind("required");
    setIsAdding(false);
  }

  function removeDependency(prerequisiteId: string) {
    setDependencies((current) =>
      current.filter(
        (dependency) =>
          !(
            dependency.issueId === selectedIssue.id &&
            dependency.prerequisiteId === prerequisiteId
          ),
      ),
    );
  }

  return (
    <div className="flex-1 py-6">
      <section aria-label="선행 작업 목업 요약" className="grid gap-3 sm:grid-cols-2">
        <SummaryCard label="목업 작업" value={String(MOCK_ISSUES.length)}>
          <p className="mt-2 text-xs font-bold text-content-muted">
            시작 가능 {counts.ready} · 대기 {counts.waiting} · 차단{" "}
            {counts.blocked}
          </p>
        </SummaryCard>
        <SummaryCard label="저장 방식" value="LOCAL">
          <p className="mt-2 text-xs font-bold text-content-muted">
            선행 작업 정보는 현재 이 브라우저에 임시 저장됩니다.
          </p>
        </SummaryCard>
      </section>

      <div className="mt-7 grid gap-7 xl:grid-cols-[minmax(0,1.35fr)_minmax(20rem,0.8fr)]">
        <section aria-labelledby="jira-my-work-title">
          <div className="flex flex-wrap items-end justify-between gap-3">
            <div>
              <p className="font-mono text-xs font-black tracking-[0.14em] text-content-muted">
                DEPENDENCY MOCKUP
              </p>
              <h3
                id="jira-my-work-title"
                className="mt-1 text-xl font-black text-content"
              >
                선행 작업 시작 가능 여부
              </h3>
              <p className="mt-1 text-xs text-content-muted">
                백엔드 API가 준비되기 전 목업 이슈와 로컬 관계로 판정합니다.
              </p>
            </div>
            <div className="flex flex-wrap gap-2" aria-label="작업 상태 필터">
              {(
                [
                  ["all", `전체 ${MOCK_ISSUES.length}`],
                  ["blocked", `차단 ${counts.blocked}`],
                  ["waiting", `대기 ${counts.waiting}`],
                  ["ready", `시작 가능 ${counts.ready}`],
                  ["unregistered", `미등록 ${counts.unregistered}`],
                ] as const
              ).map(([value, label]) => (
                <button
                  key={value}
                  type="button"
                  aria-pressed={filter === value}
                  onClick={() => setFilter(value)}
                  className={`border-2 border-line px-3 py-1.5 font-mono text-[10px] font-black transition-colors ${
                    filter === value
                      ? "bg-content text-surface"
                      : "bg-surface text-content hover:bg-surface-subtle"
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>
          </div>

          <div className="mt-4 border-y-2 border-line">
            {visibleIssues.map((issue) => {
              const availability = getAvailability(
                issue.id,
                dependencies,
                confirmedNoDependency,
              );
              const dependencyCount = dependencies.filter(
                (dependency) =>
                  dependency.issueId === issue.id &&
                  dependency.kind !== "reference",
              ).length;

              return (
                <button
                  key={issue.id}
                  type="button"
                  aria-pressed={selectedIssue.id === issue.id}
                  onClick={() => {
                    setSelectedIssueId(issue.id);
                    setIsAdding(false);
                  }}
                  className={`grid w-full grid-cols-[auto_minmax(0,1fr)] gap-3 border-b-2 border-line px-3 py-3 text-left last:border-b-0 sm:grid-cols-[auto_minmax(0,1fr)_auto] ${
                    selectedIssue.id === issue.id
                      ? "bg-highlight"
                      : "bg-surface hover:bg-surface-subtle"
                  }`}
                >
                  <span
                    aria-hidden="true"
                    className={`mt-1 size-3 rounded-full border border-line ${statusDotClass(availability)}`}
                  />
                  <span className="min-w-0">
                    <span className="font-mono text-xs font-black text-[#0052cc]">
                      {issue.id}
                    </span>
                    <strong className="mt-0.5 block truncate text-sm text-content">
                      {issue.title}
                    </strong>
                    <span className="mt-1 flex flex-wrap gap-x-3 gap-y-1 text-[10px] font-bold text-content-muted">
                      <span>{issue.priority}</span>
                      <span>마감 {issue.dueLabel}</span>
                      <span>
                        {dependencyCount > 0
                          ? `선행 작업 ${dependencyCount}개`
                          : "선행 작업 미등록"}
                      </span>
                    </span>
                  </span>
                  <span className="col-start-2 flex items-center gap-2 sm:col-start-auto">
                    <AvailabilityBadge value={availability} />
                  </span>
                </button>
              );
            })}
            {visibleIssues.length === 0 ? (
              <p className="bg-surface p-8 text-center text-sm font-bold text-content-muted">
                해당 상태의 작업이 없습니다.
              </p>
            ) : null}
          </div>
        </section>

        <aside aria-labelledby="jira-dependency-title">
          <div className="border-2 border-line bg-surface p-4 shadow-[4px_4px_0_var(--theme-line)]">
            <div className="flex items-start justify-between gap-3">
              <div>
                <p className="font-mono text-[10px] font-black tracking-[0.12em] text-content-muted">
                  SELECTED ISSUE
                </p>
                <h3
                  id="jira-dependency-title"
                  className="mt-1 text-base font-black text-content"
                >
                  <span className="font-mono text-[#0052cc]">
                    {selectedIssue.id}
                  </span>{" "}
                  {selectedIssue.title}
                </h3>
              </div>
              <AvailabilityBadge value={selectedAvailability} />
            </div>

            <AvailabilityMessage
              availability={selectedAvailability}
              dependencies={selectedDependencies}
            />
          </div>

          <div className="mt-5 flex items-center justify-between gap-3">
            <div>
              <h3 className="text-sm font-black text-content">선행 작업</h3>
              <p className="text-[10px] font-bold text-content-muted">
                이 브라우저에 임시 저장 · Jira 원본 변경 없음
              </p>
            </div>
            <button
              type="button"
              onClick={() => setIsAdding((current) => !current)}
              className="border-2 border-line bg-accent px-3 py-2 font-mono text-xs font-black text-on-strong shadow-[3px_3px_0_var(--theme-line)]"
            >
              {isAdding ? "닫기" : "+ 선행 작업 추가"}
            </button>
          </div>

          {isAdding ? (
            <div className="mt-3 border-2 border-line bg-surface-subtle p-4">
              <label
                htmlFor="jira-dependency-search"
                className="text-xs font-black text-content"
              >
                Jira 이슈 검색
              </label>
              <input
                id="jira-dependency-search"
                value={search}
                onChange={(event) => {
                  setSearch(event.target.value);
                  setCandidateId("");
                }}
                placeholder="이슈 키 또는 제목"
                className="mt-2 w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent"
              />
              <fieldset className="mt-3">
                <legend className="sr-only">검색 결과</legend>
                <div className="max-h-44 space-y-1 overflow-y-auto">
                  {candidateIssues.map((issue) => (
                    <label
                      key={issue.id}
                      className="flex cursor-pointer items-start gap-2 border border-line bg-surface p-2 text-xs"
                    >
                      <input
                        type="radio"
                        name="jira-prerequisite"
                        value={issue.id}
                        checked={candidateId === issue.id}
                        onChange={() => setCandidateId(issue.id)}
                        className="mt-0.5 accent-accent"
                      />
                      <span>
                        <strong className="font-mono text-[#0052cc]">
                          {issue.id}
                        </strong>{" "}
                        {issue.title}
                        <span className="mt-0.5 block text-[10px] text-content-muted">
                          {STATUS_LABEL[issue.status]} ·{" "}
                          {issue.assignee ?? "담당자 없음"}
                        </span>
                      </span>
                    </label>
                  ))}
                </div>
              </fieldset>

              <label
                htmlFor="jira-dependency-kind"
                className="mt-3 block text-xs font-black text-content"
              >
                관계
              </label>
              <select
                id="jira-dependency-kind"
                value={kind}
                onChange={(event) =>
                  setKind(event.target.value as DependencyKind)
                }
                className="mt-2 w-full border-2 border-line bg-surface px-3 py-2 text-sm"
              >
                <option value="required">완료되어야 시작 가능</option>
                <option value="blocking">현재 작업을 차단함</option>
                <option value="reference">완료되면 도움이 됨</option>
              </select>

              <label
                htmlFor="jira-dependency-note"
                className="mt-3 block text-xs font-black text-content"
              >
                등록 사유 <span className="text-content-muted">(선택)</span>
              </label>
              <textarea
                id="jira-dependency-note"
                value={note}
                onChange={(event) => setNote(event.target.value)}
                rows={2}
                className="mt-2 w-full resize-none border-2 border-line bg-surface px-3 py-2 text-sm"
              />

              <button
                type="button"
                disabled={!candidateId}
                onClick={addDependency}
                className="mt-3 w-full border-2 border-line bg-content px-4 py-2 font-mono text-xs font-black text-surface disabled:cursor-not-allowed disabled:opacity-40"
              >
                선행 작업 등록
              </button>
            </div>
          ) : null}

          <div className="mt-3 space-y-3">
            {selectedDependencies.map((dependency) => {
              const prerequisite = ISSUES.find(
                (issue) => issue.id === dependency.prerequisiteId,
              );
              if (!prerequisite) return null;

              return (
                <article
                  key={dependency.prerequisiteId}
                  className="relative border-l-4 border-line bg-surface-subtle py-2 pl-4 pr-2"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <strong className="text-sm text-content">
                        <span className="font-mono text-[#0052cc]">
                          {prerequisite.id}
                        </span>{" "}
                        {prerequisite.title}
                      </strong>
                      <p className="mt-1 text-[10px] font-bold text-content-muted">
                        {STATUS_LABEL[prerequisite.status]} ·{" "}
                        {prerequisite.assignee ?? "담당자 없음"} ·{" "}
                        {prerequisite.dueLabel}
                      </p>
                    </div>
                    <span
                      aria-label={STATUS_LABEL[prerequisite.status]}
                      className={`mt-1 size-3 shrink-0 rounded-full border border-line ${statusDotClass(prerequisite.status)}`}
                    />
                  </div>
                  <p className="mt-2 text-xs text-content">
                    {dependency.note || "등록 사유가 없습니다."}
                  </p>
                  <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
                    <span className="border border-line bg-surface px-2 py-0.5 text-[9px] font-black">
                      {dependency.kind === "blocking"
                        ? "현재 차단"
                        : dependency.kind === "required"
                          ? "필수 선행"
                          : "참고"}
                    </span>
                    <button
                      type="button"
                      onClick={() => removeDependency(prerequisite.id)}
                      className="text-[10px] font-black text-danger underline underline-offset-2"
                    >
                      관계 해제
                    </button>
                  </div>
                  <p className="mt-2 text-[9px] text-content-subtle">
                    {dependency.registeredBy} 등록 · WASSUB
                  </p>
                </article>
              );
            })}
            {selectedDependencies.length === 0 && !isAdding ? (
              <div className="border-2 border-dashed border-line-subtle bg-surface p-5 text-center">
                <p className="text-sm font-black text-content">
                  {confirmedNoDependency.includes(selectedIssue.id)
                    ? "선행 작업이 없는 것으로 확인했습니다."
                    : "선행 작업이 아직 등록되지 않았습니다."}
                </p>
                <p className="mt-1 text-xs text-content-muted">
                  {confirmedNoDependency.includes(selectedIssue.id)
                    ? "필요한 경우 새로운 선행 관계를 등록할 수 있습니다."
                    : "관계를 추가하거나 선행 작업이 없음을 확인해 주세요."}
                </p>
                <button
                  type="button"
                  onClick={() =>
                    setConfirmedNoDependency((current) =>
                      current.includes(selectedIssue.id)
                        ? current.filter(
                            (issueId) => issueId !== selectedIssue.id,
                          )
                        : [...current, selectedIssue.id],
                    )
                  }
                  className="mt-3 border-2 border-line bg-surface-subtle px-3 py-2 font-mono text-[10px] font-black"
                >
                  {confirmedNoDependency.includes(selectedIssue.id)
                    ? "확인 취소"
                    : "선행 작업 없음으로 확인"}
                </button>
              </div>
            ) : null}
          </div>
        </aside>
      </div>

    </div>
  );
}
function SummaryCard({
  label,
  value,
  children,
}: {
  label: string;
  value: string;
  children: React.ReactNode;
}) {
  return (
    <div className="border-2 border-line bg-surface p-4 shadow-[3px_3px_0_var(--theme-line)]">
      <div className="flex items-start justify-between gap-3">
        <p className="text-xs font-black text-content-muted">{label}</p>
        <strong className="font-mono text-3xl font-black tracking-[-0.06em] text-content">
          {value}
        </strong>
      </div>
      {children}
    </div>
  );
}

function AvailabilityBadge({ value }: { value: Availability }) {
  const className =
    value === "blocked"
      ? "bg-danger text-white"
      : value === "waiting"
        ? "bg-highlight text-content"
        : value === "ready"
          ? "bg-success text-white"
          : "bg-surface-subtle text-content-muted";

  return (
    <span
      className={`shrink-0 border border-line px-2 py-1 font-mono text-[9px] font-black ${className}`}
    >
      {AVAILABILITY_LABEL[value]}
    </span>
  );
}

function AvailabilityMessage({
  availability,
  dependencies,
}: {
  availability: Availability;
  dependencies: Dependency[];
}) {
  const incompleteCount = dependencies.filter((dependency) => {
    const prerequisite = ISSUES.find(
      (issue) => issue.id === dependency.prerequisiteId,
    );
    return dependency.kind !== "reference" && prerequisite?.status !== "done";
  }).length;

  const messages: Record<Availability, [string, string]> = {
    blocked: [
      "현재 시작할 수 없습니다.",
      `차단 관계의 미완료 선행 작업이 ${incompleteCount}개 있습니다.`,
    ],
    waiting: [
      "선행 작업을 기다리고 있습니다.",
      `필수 선행 작업 ${incompleteCount}개가 아직 완료되지 않았습니다.`,
    ],
    ready: [
      "바로 시작할 수 있습니다.",
      "등록된 필수 선행 작업이 모두 완료되었습니다.",
    ],
    unregistered: [
      "선행 작업 정보가 없습니다.",
      "선행 작업을 등록하거나 없음을 확인해 주세요.",
    ],
  };

  return (
    <div
      className={`mt-4 border-l-4 p-3 ${
        availability === "blocked"
          ? "border-danger bg-danger/10"
          : "border-line bg-surface-subtle"
      }`}
    >
      <strong className="text-sm text-content">
        {messages[availability][0]}
      </strong>
      <p className="mt-1 text-xs text-content-muted">
        {messages[availability][1]}
      </p>
    </div>
  );
}

