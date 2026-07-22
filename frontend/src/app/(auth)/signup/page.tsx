import Link from "next/link";
import {
  AuthField,
  AuthShell,
  submitButtonClassName,
} from "@/features/auth/components/AuthShell";

export default function SignupPage() {
  return (
    <AuthShell
      eyebrow="Create identity"
      title="협업의 시작을 더 가볍게."
      description="한 번의 가입으로 팀의 Jira, GitLab, Notion, Mattermost 흐름을 연결할 준비를 시작하세요."
      step="SIGN UP / 02"
    >
      <div className="mb-7">
        <p className="text-2xl font-black tracking-[-0.05em]">회원가입</p>
        <p className="mt-2 font-sans text-sm text-content-subtle">
          팀 대시보드에서 사용할 정보를 입력하세요.
        </p>
      </div>

      <form className="space-y-4">
        <AuthField
          id="name"
          label="이름"
          placeholder="홍길동"
          autoComplete="name"
        />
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
          autoComplete="new-password"
          hint="영문, 숫자를 포함해 8자 이상 입력해 주세요."
        />
        <AuthField
          id="password-confirm"
          label="비밀번호 확인"
          type="password"
          placeholder="비밀번호를 다시 입력하세요"
          autoComplete="new-password"
        />
        <label className="flex cursor-pointer items-start gap-2 pt-1 font-sans text-sm leading-5 text-content-muted">
          <input
            type="checkbox"
            name="terms"
            required
            className="mt-0.5 size-4 shrink-0 accent-accent-bright"
          />
          <span>
            서비스 이용약관과 개인정보 처리방침에 동의합니다.{" "}
            <span aria-hidden="true" className="font-bold text-accent">
              *
            </span>
          </span>
        </label>
        <button type="submit" className={submitButtonClassName}>
          계정 만들기 →
        </button>
      </form>

      <p className="mt-7 border-t-2 border-dashed border-line-subtle pt-5 text-center font-sans text-sm text-content-muted">
        이미 계정이 있나요?{" "}
        <Link
          href="/login"
          className="font-bold text-content underline decoration-accent-bright decoration-2 underline-offset-4"
        >
          로그인
        </Link>
      </p>
    </AuthShell>
  );
}
