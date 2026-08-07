"use client";

import { useCallback, useEffect, useState } from "react";
import {
  connectJenkins,
  disconnectJenkins,
  getJenkinsConnection,
  getJenkinsJobs,
  type JenkinsConnection,
  type JenkinsManagedJob,
} from "@/features/jenkins/api/jenkins-api";
import { JenkinsWebhookManager } from "@/features/jenkins/components/JenkinsWebhookManager";
import { jenkinsErrorMessage } from "@/features/jenkins/hooks/use-jenkins-jobs";
import { useActiveWorkspace } from "@/features/workspace/components/ActiveWorkspaceProvider";

const OWNER_ONLY_TITLE = "Workspace OWNER만 할 수 있습니다.";

export function JenkinsIntegrationSettings() {
  const activeWorkspace = useActiveWorkspace();
  const workspace =
    activeWorkspace.status === "ready" ? activeWorkspace.workspace : null;
  const isOwner = workspace?.role === "OWNER";

  const [connection, setConnection] = useState<JenkinsConnection | null>(null);
  const [jobs, setJobs] = useState<JenkinsManagedJob[] | null>(null);
  const [status, setStatus] = useState<"loading" | "ready" | "error">("loading");
  const [error, setError] = useState("");

  const workspaceId = workspace?.workspaceId ?? null;

  /**
   * Why `loading` 으로 되돌리지 않는가: 두 가지가 걸린다.
   *
   * 1. 주입·제거 후 갱신에서 연동 뷰가 언마운트되면 그 안의 job 별 처리 결과 패널이 함께 사라진다.
   *    일괄 처리는 일부만 실패할 수 있어 결과를 남겨야 한다(§4-5).
   * 2. effect 안에서 동기적으로 setState 하면 연쇄 렌더가 된다(`react-hooks/set-state-in-effect`).
   *
   * 최초 진입은 초기 상태가 이미 `loading` 이고, 재시도 버튼은 이벤트 핸들러라 직접 바꿔도 된다.
   */
  const load = useCallback(
    async (signal?: AbortSignal) => {
      if (workspaceId === null) return;
      try {
        const next = await getJenkinsConnection(workspaceId, signal);
        setConnection(next);
        // Why 조건부: 전체 job 목록은 Jenkins Script Console 을 호출해 무겁다. 연동이 없으면
        // 404 이고, 있어도 이 화면을 열 때만 부르며 자동 폴링하지 않는다.
        setJobs(
          next.connected
            ? (await getJenkinsJobs(workspaceId, signal)).jobs
            : null,
        );
        setError("");
        setStatus("ready");
      } catch (cause) {
        if (cause instanceof DOMException && cause.name === "AbortError") return;
        setError(jenkinsErrorMessage(cause));
        setStatus("error");
      }
    },
    [workspaceId],
  );

  const retry = () => {
    setStatus("loading");
    setError("");
    void load();
  };

  useEffect(() => {
    const controller = new AbortController();
    // load 는 await 이후에만 상태를 바꾼다. 규칙이 그것을 구분하지 못한다
    // (NotionDatabaseSetupCard 도 같은 이유로 같은 규칙을 끈다).
    // eslint-disable-next-line react-hooks/set-state-in-effect
    void load(controller.signal);
    return () => controller.abort();
  }, [load]);

  return (
    <section className="mt-8 border-2 border-line bg-surface p-5 shadow-[5px_5px_0_var(--theme-line)] sm:p-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="text-[11px] font-black uppercase tracking-[0.16em] text-accent">
            Jenkins
          </p>
          <h3 className="mt-1 text-lg font-black">CI 연동</h3>
        </div>
        {connection ? (
          <span className="border-2 border-line px-2 py-1 text-xs font-black">
            {connection.connected ? "연동됨" : "미연동"}
          </span>
        ) : null}
      </div>

      {status === "loading" ? (
        <p role="status" className="mt-4 text-sm text-content-muted">
          Jenkins 연동 상태를 확인하는 중입니다.
        </p>
      ) : null}

      {status === "error" ? (
        <div className="mt-4">
          <p role="alert" className="text-sm font-bold text-danger-content">
            {error}
          </p>
          <button
            type="button"
            onClick={retry}
            className="mt-3 border-2 border-line px-3 py-2 text-xs font-black"
          >
            다시 시도
          </button>
        </div>
      ) : null}

      {status === "ready" && connection && !connection.connected && workspaceId !== null ? (
        <ConnectForm
          workspaceId={workspaceId}
          isOwner={Boolean(isOwner)}
          onConnected={() => void load()}
        />
      ) : null}

      {status === "ready" && connection?.connected && workspaceId !== null ? (
        <ConnectedView
          workspaceId={workspaceId}
          connection={connection}
          jobs={jobs ?? []}
          isOwner={Boolean(isOwner)}
          onDisconnected={() => void load()}
          onJobsChanged={() => void load()}
        />
      ) : null}
    </section>
  );
}

function ConnectForm({
  workspaceId,
  isOwner,
  onConnected,
}: {
  workspaceId: number;
  isOwner: boolean;
  onConnected: () => void;
}) {
  const [jenkinsUrl, setJenkinsUrl] = useState("");
  const [username, setUsername] = useState("");
  const [apiKey, setApiKey] = useState("");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!isOwner || pending) return;
    setPending(true);
    setError("");
    try {
      await connectJenkins(workspaceId, {
        jenkinsUrl: jenkinsUrl.trim(),
        username: username.trim(),
        apiKey: apiKey.trim(),
      });
      setApiKey("");
      onConnected();
    } catch (cause) {
      setError(jenkinsErrorMessage(cause));
    } finally {
      setPending(false);
    }
  };

  return (
    <form onSubmit={(event) => void submit(event)} className="mt-4 space-y-4">
      {/*
        Why 이렇게 길게 쓰는가: ADR-0018 은 AI 로그 전송에 대해 "전송될 본문을 그대로 보여주고
        동의를 받는다"는 원칙을 세웠다. 이 화면이 위탁받는 것은 로그보다 훨씬 강한 권한이므로
        같은 원칙을 적용한다 — 무엇을 넘기는지 화면에서 알 수 있어야 한다.
        여기 적힌 내용은 전부 코드로 확인한 사실이다(구조 개선은 별도 티켓).
      */}
      <div className="space-y-2 border-2 border-line bg-danger-surface px-3 py-2.5 text-xs leading-5 text-danger-content">
        <p className="font-black">연동 전에 확인해 주세요</p>
        <ul className="list-disc space-y-1.5 pl-4 font-bold">
          <li>
            <strong>Jenkins 관리자(Overall/Administer) 권한이 필요합니다.</strong> 입력한 토큰으로
            Jenkins Script Console(<code className="font-mono">/scriptText</code>)에서 스크립트를
            실행해 알림 엔드포인트를 설정하고, 필요하면 Notification 플러그인을 설치합니다.
            일반 사용자 토큰으로는 연동이 완료되지 않습니다.
          </li>
          <li>
            <strong>이는 Jenkins 서버에 대한 원격 코드 실행 권한을 위탁하는 것입니다.</strong>{" "}
            보안 심사가 필요한 조직이라면 먼저 검토해 주세요.
          </li>
          <li>
            <strong>토큰은 암호화되어 WASSUB 서버에 보관됩니다.</strong> 복호화 키도 같은 서버에
            있습니다. 연동을 끊으면 저장된 토큰은 삭제되지만 Jenkins에 만들어진 Credential은
            남으므로 직접 정리해 주세요.
          </li>
          <li>
            <strong>WASSUB 서버가 입력한 주소로 직접 요청을 보냅니다.</strong> 사설망 주소도
            허용합니다(self-hosted Jenkins 지원). 신뢰할 수 있는 주소만 입력해 주세요.
          </li>
          <li>인바운드 포트가 닫혀있다면 연동 및 사용이 불가능합니다.</li>
        </ul>
      </div>

      <Field
        label="Jenkins URL"
        hint="예: https://jenkins.example.com"
        value={jenkinsUrl}
        onChange={setJenkinsUrl}
        type="url"
        disabled={!isOwner || pending}
      />
      <Field
        label="Username"
        hint="API 토큰을 발급한 Jenkins 계정 이름입니다. 토큰은 계정과 짝이라 함께 필요합니다."
        value={username}
        onChange={setUsername}
        disabled={!isOwner || pending}
      />
      <Field
        label="API Token"
        // Why 관리자 권한을 명시하는가: 비밀번호를 넣으면 연결 검증(GET)은 통과하고 플러그인 설치
        // 단계에서 403 이 된다. 권한이 모자란 계정도 같은 지점에서 실패한다 — 둘 다 미리 알린다.
        hint="계정 비밀번호가 아니라 API 토큰입니다. Jenkins > 사용자 > 설정에서 발급하며, 관리자(Overall/Administer) 권한이 있는 계정이어야 합니다."
        value={apiKey}
        onChange={setApiKey}
        type="password"
        disabled={!isOwner || pending}
      />

      {!isOwner ? (
        <p className="text-xs text-content-muted">
          연동은 Workspace OWNER만 할 수 있습니다.
        </p>
      ) : null}

      {error ? (
        <p role="alert" className="text-xs font-bold text-danger-content">
          {error}
        </p>
      ) : null}

      <button
        type="submit"
        disabled={!isOwner || pending || !jenkinsUrl || !username || !apiKey}
        title={isOwner ? undefined : OWNER_ONLY_TITLE}
        className="border-2 border-line bg-highlight px-4 py-2 font-mono text-xs font-black shadow-[2px_2px_0_var(--theme-line)] hover:bg-accent-bright disabled:cursor-not-allowed disabled:opacity-50"
      >
        {pending ? "연동 중..." : "연동하기"}
      </button>
    </form>
  );
}

function ConnectedView({
  workspaceId,
  connection,
  jobs,
  isOwner,
  onDisconnected,
  onJobsChanged,
}: {
  workspaceId: number;
  connection: JenkinsConnection;
  jobs: JenkinsManagedJob[];
  isOwner: boolean;
  onDisconnected: () => void;
  onJobsChanged: () => void;
}) {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [isConfirmingDisconnect, setIsConfirmingDisconnect] = useState(false);

  const disconnect = async () => {
    if (!isOwner || pending) return;
    setPending(true);
    setError("");
    try {
      await disconnectJenkins(workspaceId);
      setIsConfirmingDisconnect(false);
      onDisconnected();
    } catch (cause) {
      setError(jenkinsErrorMessage(cause));
      setPending(false);
    }
  };

  const injectedCount = jobs.filter((job) => job.injected || job.recorded).length;

  return (
    <div className="mt-4">
      <dl className="space-y-1 font-mono text-xs">
        <div className="flex gap-2">
          <dt className="w-24 shrink-0 text-content-muted">URL</dt>
          <dd className="min-w-0 break-all font-black">{connection.jenkinsUrl}</dd>
        </div>
        <div className="flex gap-2">
          <dt className="w-24 shrink-0 text-content-muted">Credential</dt>
          <dd className="min-w-0 break-all">{connection.jenkinsCredentialId}</dd>
        </div>
        <div className="flex gap-2">
          <dt className="w-24 shrink-0 text-content-muted">상태</dt>
          <dd>{connection.connectionStatus}</dd>
        </div>
      </dl>

      <div className="mt-4 flex items-center gap-2">
        <button
          type="button"
          disabled={!isOwner || pending}
          title={isOwner ? undefined : OWNER_ONLY_TITLE}
          onClick={() => setIsConfirmingDisconnect(true)}
          className="border-2 border-line px-3 py-2 font-mono text-xs font-black hover:bg-danger-surface disabled:cursor-not-allowed disabled:opacity-50"
        >
          {pending ? "해제 중..." : "연동 끊기"}
        </button>
        {!isOwner ? (
          <span className="text-xs text-content-muted">
            연동 해제는 Workspace OWNER만 할 수 있습니다.
          </span>
        ) : null}
      </div>

      {error ? (
        <p role="alert" className="mt-2 text-xs font-bold text-danger-content">
          {error}
        </p>
      ) : null}

      <JenkinsWebhookManager
        workspaceId={workspaceId}
        jobs={jobs}
        isOwner={isOwner}
        onChanged={onJobsChanged}
      />

      {isConfirmingDisconnect ? (
        <DisconnectConfirmModal
          jenkinsUrl={connection.jenkinsUrl}
          injectedCount={injectedCount}
          pending={pending}
          onClose={() => setIsConfirmingDisconnect(false)}
          onConfirm={() => void disconnect()}
        />
      ) : null}
    </div>
  );
}

/**
 * 연동 해제 확인.
 *
 * Why 확인을 받는가: 해제는 연동 레코드뿐 아니라 **웹훅 주입 기록 전부**를 함께 지운다
 * (JenkinsConnectionService.disconnect). 복구에는 Jenkins API 토큰 재입력이 필요해 한 번의
 * 클릭으로 되돌릴 수 없다. ADR-007 도 삭제는 확인 모달로 정한다.
 *
 * Jenkins 쪽 엔드포인트는 해제로 지워지지 않으므로 정상 경로는 먼저 웹훅을 제거하는 것이다.
 */
function DisconnectConfirmModal({
  jenkinsUrl,
  injectedCount,
  pending,
  onClose,
  onConfirm,
}: {
  jenkinsUrl: string | null;
  injectedCount: number;
  pending: boolean;
  onClose: () => void;
  onConfirm: () => void;
}) {
  useEffect(() => {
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
      className="fixed inset-0 z-[80] grid place-items-center bg-overlay p-4"
    >
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="jenkins-disconnect-title"
        className="w-full max-w-md border-2 border-line bg-canvas p-5 shadow-[7px_7px_0_var(--theme-line)]"
      >
        <h2 id="jenkins-disconnect-title" className="font-mono text-lg font-black">
          Jenkins 연동을 끊겠습니까?
        </h2>
        <p className="mt-2 break-all text-xs text-content-muted">{jenkinsUrl}</p>

        <ul className="mt-4 space-y-1.5 border-2 border-line bg-danger-surface px-3 py-2 text-xs font-bold leading-5 text-danger-content">
          <li>
            웹훅 주입 기록 <strong>{injectedCount}건</strong>이 함께 삭제됩니다.
          </li>
          <li>Jenkins에 설정된 알림 엔드포인트는 그대로 남습니다.</li>
          <li>다시 연동하려면 Jenkins API 토큰을 새로 입력해야 합니다.</li>
        </ul>

        <p className="mt-3 text-xs text-content-muted">
          Jenkins 쪽 설정까지 정리하려면 먼저 아래 목록에서 웹훅을 제거해 주세요.
        </p>

        <div className="mt-5 flex justify-end gap-2">
          <button
            type="button"
            autoFocus
            onClick={onClose}
            className="border-2 border-line px-4 py-2 font-mono text-xs font-black hover:bg-highlight"
          >
            취소
          </button>
          <button
            type="button"
            disabled={pending}
            onClick={onConfirm}
            className="border-2 border-line bg-danger px-4 py-2 font-mono text-xs font-black text-on-strong hover:bg-danger-muted disabled:cursor-not-allowed disabled:opacity-60"
          >
            {pending ? "해제 중..." : "연동 끊기"}
          </button>
        </div>
      </section>
    </div>
  );
}

function Field({
  label,
  hint,
  value,
  onChange,
  type = "text",
  disabled,
}: {
  label: string;
  hint: string;
  value: string;
  onChange: (value: string) => void;
  type?: string;
  disabled: boolean;
}) {
  const inputId = `jenkins-connect-${label.replace(/\s+/g, "-").toLowerCase()}`;

  return (
    <div>
      <label htmlFor={inputId} className="block text-xs font-black">
        {label}
      </label>
      <p id={`${inputId}-hint`} className="mt-0.5 text-[11px] text-content-muted">
        {hint}
      </p>
      <input
        id={inputId}
        type={type}
        value={value}
        disabled={disabled}
        aria-describedby={`${inputId}-hint`}
        autoComplete="off"
        onChange={(event) => onChange(event.target.value)}
        className="mt-1.5 w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent disabled:cursor-not-allowed disabled:opacity-60"
      />
    </div>
  );
}
