import Link from "next/link";
import {
  AuthShell,
} from "@/features/auth/components/AuthShell";
import { SignupForm } from "@/features/auth/components/SignupForm";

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

      <SignupForm />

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
