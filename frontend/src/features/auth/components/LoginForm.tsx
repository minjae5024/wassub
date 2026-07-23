"use client";

import { useRouter } from "next/navigation";
import { useState, type SubmitEvent as ReactSubmitEvent } from "react";
import { ApiRequestError } from "@/lib/api/http-client";
import { login } from "../api/auth-api";
import { authTokenStore } from "../storage/auth-token-store";
import { AuthField, submitButtonClassName } from "./AuthShell";

export function LoginForm() {
  const router = useRouter();
  const [error, setError] = useState<string>();
  const [isSubmitting, setIsSubmitting] = useState(false);

  const handleSubmit = async (event: ReactSubmitEvent<HTMLFormElement>) => {
    event.preventDefault();
    setError(undefined);
    setIsSubmitting(true);

    const form = event.currentTarget;
    const data = new FormData(form);

    try {
      const tokens = await login({
        email: String(data.get("email") ?? "").trim(),
        password: String(data.get("password") ?? ""),
      });
      authTokenStore.save(
        tokens,
        data.get("remember") ? "persistent" : "session",
      );
      router.replace("/dashboard");
    } catch (requestError) {
      setError(
        requestError instanceof ApiRequestError
          ? requestError.message
          : "로그인 중 오류가 발생했습니다.",
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <form className="space-y-5" onSubmit={handleSubmit}>
      <fieldset disabled={isSubmitting} className="contents">
        <AuthField
          id="email"
          label="이메일"
          type="email"
          placeholder="name@example.com"
          autoComplete="email"
        />
        <AuthField
          id="password"
          label="비밀번호"
          type="password"
          placeholder="비밀번호를 입력하세요"
          autoComplete="current-password"
        />
        <label className="flex cursor-pointer items-center gap-2 font-sans text-sm">
          <input
            type="checkbox"
            name="remember"
            className="size-4 accent-accent-bright"
          />
          로그인 유지
        </label>
      </fieldset>

      {error ? (
        <p role="alert" className="font-sans text-sm font-bold text-danger-content">
          {error}
        </p>
      ) : null}

      <button
        type="submit"
        disabled={isSubmitting}
        aria-busy={isSubmitting}
        className={`${submitButtonClassName} disabled:cursor-wait disabled:opacity-60`}
      >
        {isSubmitting ? "로그인 중..." : "로그인 →"}
      </button>
    </form>
  );
}
