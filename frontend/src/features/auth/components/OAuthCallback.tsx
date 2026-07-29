"use client";

import { useRouter } from "next/navigation";
import { useEffect, useRef, useState } from "react";
import { ApiRequestError } from "@/lib/api/http-client";
import { getWorkspaceAccess } from "@/features/workspace/api/workspace-api";
import { workspaceSetupStore } from "@/features/workspace/storage/workspace-setup-store";
import { exchangeOAuthCode, getMe } from "../api/auth-api";
import { authTokenStore } from "../storage/auth-token-store";

type OAuthCallbackProps = {
  code?: string;
  error?: string;
  setupTicket?: string;
};

type CallbackState =
  | { status: "loading"; message: string }
  | { status: "error"; message: string };

function getErrorMessage(error: unknown) {
  if (!(error instanceof ApiRequestError)) {
    return "로그인 처리 중 오류가 발생했습니다.";
  }
  if (error.status === 401) {
    return "인증 코드가 만료되었거나 이미 사용되었습니다. 다시 로그인해 주세요.";
  }
  if (error.status === 503) {
    return "인증 서버가 일시적으로 응답하지 않습니다. 잠시 후 다시 시도해 주세요.";
  }
  if (error.status === 0) {
    return "서버에 연결할 수 없습니다. 네트워크 상태를 확인해 주세요.";
  }
  return error.message;
}

export function OAuthCallback({
  code,
  error,
  setupTicket,
}: OAuthCallbackProps) {
  const router = useRouter();
  const started = useRef(false);
  const [state, setState] = useState<CallbackState>(() => {
    if (error) {
      return {
        status: "error",
        message:
          "GitLab 로그인을 완료하지 못했습니다. 권한 승인 여부를 확인하고 다시 시도해 주세요.",
      };
    }
    if (!code) {
      return {
        status: "error",
        message: "인증 코드가 없습니다. 로그인부터 다시 진행해 주세요.",
      };
    }
    return {
      status: "loading",
      message: "GitLab 인증 결과를 확인하고 있습니다.",
    };
  });

  useEffect(() => {
    if (started.current) {
      return;
    }
    started.current = true;

    if (error || !code) {
      return;
    }

    const completeLogin = async () => {
      try {
        setState({
          status: "loading",
          message: "서비스 로그인 토큰을 발급하고 있습니다.",
        });
        const tokens = await exchangeOAuthCode(code);
        authTokenStore.save(tokens);

        if (setupTicket) {
          workspaceSetupStore.save(setupTicket);
        } else {
          workspaceSetupStore.clear();
        }

        setState({
          status: "loading",
          message: "사용자와 워크스페이스 정보를 확인하고 있습니다.",
        });
        await getMe();
        const access = await getWorkspaceAccess();
        router.replace(access.status === "JOINED" ? "/dashboard" : "/onboarding");
      } catch (requestError) {
        authTokenStore.clear();
        workspaceSetupStore.clear();
        setState({
          status: "error",
          message: getErrorMessage(requestError),
        });
      }
    };

    void completeLogin();
  }, [code, error, router, setupTicket]);

  return (
    <div className="space-y-5 text-center">
      <div
        aria-hidden="true"
        className={`mx-auto grid size-14 place-items-center border-2 border-line text-2xl font-black shadow-[4px_4px_0_var(--theme-line)] ${
          state.status === "error" ? "bg-highlight" : "animate-pulse bg-accent-bright"
        }`}
      >
        {state.status === "error" ? "!" : "…"}
      </div>
      <p
        role={state.status === "error" ? "alert" : "status"}
        className="font-sans text-sm leading-6 text-content-muted"
      >
        {state.message}
      </p>
      {state.status === "error" ? (
        <button
          type="button"
          onClick={() => router.replace("/login")}
          className="h-12 w-full border-2 border-line bg-line px-5 text-sm font-black text-on-strong shadow-[4px_4px_0_var(--theme-accent-bright)]"
        >
          로그인으로 돌아가기
        </button>
      ) : null}
    </div>
  );
}
