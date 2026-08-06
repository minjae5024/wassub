"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { getMe, logout, type CurrentUser } from "@/features/auth/api/auth-api";
import { authTokenStore } from "@/features/auth/storage/auth-token-store";
import { ThemeSettings } from "@/features/settings/theme/ThemeSettings";
import { workspaceSetupStore } from "@/features/workspace/storage/workspace-setup-store";

type AccountState =
  | { status: "loading" }
  | { status: "ready"; user: CurrentUser }
  | { status: "error"; message: string };

export function AccountSettings() {
  const router = useRouter();
  const [state, setState] = useState<AccountState>({ status: "loading" });
  const [isLoggingOut, setIsLoggingOut] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    void getMe(controller.signal)
      .then((user) => setState({ status: "ready", user }))
      .catch((error: unknown) => {
        if (error instanceof DOMException && error.name === "AbortError") return;
        setState({
          status: "error",
          message: error instanceof Error ? error.message : "계정 정보를 불러오지 못했습니다.",
        });
      });
    return () => controller.abort();
  }, []);

  const handleLogout = async () => {
    if (isLoggingOut) return;
    setIsLoggingOut(true);
    try {
      await logout();
    } finally {
      authTokenStore.clear();
      workspaceSetupStore.clear();
      router.replace("/login");
    }
  };

  return (
    <div>
      <section aria-labelledby="account-profile-heading" className="mt-8">
        <div className="border-b-2 border-line pb-5">
          <p className="text-[11px] font-black uppercase tracking-[0.18em] text-accent">My account</p>
          <h3 id="account-profile-heading" className="mt-2 text-xl font-black">내 계정</h3>
        </div>
        {state.status === "loading" ? <p role="status" className="mt-5 text-sm text-content-muted">계정 정보를 확인하는 중입니다.</p> : null}
        {state.status === "error" ? <p role="alert" className="mt-5 border-l-4 border-danger bg-danger-surface px-3 py-2 text-sm text-danger-content">{state.message}</p> : null}
        {state.status === "ready" ? <AccountProfile user={state.user} /> : null}
      </section>

      <ThemeSettings />

      <section aria-labelledby="session-heading" className="mt-10 border-2 border-line bg-surface-subtle p-5 sm:p-6">
        <p className="text-[11px] font-black uppercase tracking-[0.18em] text-accent">Session</p>
        <h3 id="session-heading" className="mt-2 text-xl font-black">로그인 세션</h3>
        <p className="mt-3 font-sans text-sm leading-6 text-content-muted">WASSUB은 비밀번호를 별도로 저장하지 않습니다. 비밀번호 변경은 SSAFY GitLab에서 진행해 주세요.</p>
        <button type="button" disabled={isLoggingOut} onClick={() => void handleLogout()} className="mt-5 border-2 border-line bg-highlight px-4 py-2 text-sm font-black shadow-[3px_3px_0_var(--theme-line)] hover:bg-accent-bright disabled:cursor-wait disabled:opacity-60">
          {isLoggingOut ? "로그아웃 중…" : "로그아웃"}
        </button>
      </section>
    </div>
  );
}

function AccountProfile({ user }: { user: CurrentUser }) {
  const initials = (user.gitlabName ?? user.name).trim().slice(0, 2).toUpperCase();
  return (
    <div className="mt-5 flex flex-col gap-5 border-2 border-line-subtle bg-surface-subtle p-5 sm:flex-row sm:items-center">
      <span aria-hidden="true" className="grid size-14 shrink-0 place-items-center rounded-full border-2 border-line bg-highlight text-sm font-black shadow-[3px_3px_0_var(--theme-line)]">{initials}</span>
      <dl className="grid min-w-0 flex-1 gap-x-6 gap-y-3 text-sm sm:grid-cols-[7rem_minmax(0,1fr)]">
        <dt className="font-sans text-content-muted">이름</dt><dd className="min-w-0 break-words font-black">{user.name}</dd>
        <dt className="font-sans text-content-muted">이메일</dt><dd className="min-w-0 break-all">{user.email}</dd>
        <dt className="font-sans text-content-muted">GitLab 계정</dt><dd className="min-w-0 break-all">{user.gitlabUsername ? `@${user.gitlabUsername}` : "연결 정보 없음"}</dd>
      </dl>
    </div>
  );
}
