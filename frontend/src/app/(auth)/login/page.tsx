import Link from "next/link";
import { AuthShell } from "@/features/auth/components/AuthShell";
import { LoginForm } from "@/features/auth/components/LoginForm";

export default function LoginPage() {
  return (
    <AuthShell
      eyebrow="Welcome back"
      title="팀의 모든 흐름을 한곳에서."
      description="흩어진 협업 도구를 오가는 대신, WASSUB에서 오늘의 이슈와 변경 사항을 바로 확인하세요."
      step="LOGIN / 01"
    >
      <div className="mb-7">
        <p className="text-2xl font-black tracking-[-0.05em]">로그인</p>
        <p className="mt-2 font-sans text-sm text-content-subtle">
          등록한 계정으로 계속하세요.
        </p>
      </div>

      <LoginForm />

      <p className="mt-7 border-t-2 border-dashed border-line-subtle pt-5 text-center font-sans text-sm text-content-muted">
        아직 계정이 없나요?{" "}
        <Link
          href="/signup"
          className="font-bold text-content underline decoration-accent-bright decoration-2 underline-offset-4"
        >
          회원가입
        </Link>
      </p>
    </AuthShell>
  );
}
