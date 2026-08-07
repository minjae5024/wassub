"use client";

import { useState } from "react";
import { getGitLabOAuthLoginUrl } from "../api/auth-api";
import { submitButtonClassName } from "./AuthShell";

export function LoginForm() {
  const [isRedirecting, setIsRedirecting] = useState(false);

  const startGitLabLogin = () => {
    if (isRedirecting) {
      return;
    }

    setIsRedirecting(true);
    window.location.assign(getGitLabOAuthLoginUrl());
  };

  return (
    <div className="space-y-4">
      <button
        type="button"
        onClick={startGitLabLogin}
        disabled={isRedirecting}
        aria-busy={isRedirecting}
        className={`${submitButtonClassName} disabled:cursor-wait disabled:opacity-60`}
      >
        {isRedirecting ? "GitLab로 이동 중..." : "GitLab으로 로그인 →"}
      </button>
      <p className="font-sans text-xs leading-5 text-content-subtle">
        SSAFY GitLab 계정으로 인증합니다. 이메일과 비밀번호는 WASSUB에
        저장되지 않습니다.
      </p>
    </div>
  );
}
