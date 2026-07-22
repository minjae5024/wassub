import Link from "next/link";
import {
  AuthField,
  AuthShell,
  submitButtonClassName,
} from "@/features/auth/components/AuthShell";

export default function LoginPage() {
  return (
    <AuthShell
      eyebrow="Welcome back"
      title="팀의 모든 흐름을 한곳에서."
      description="흩어진 협업 도구를 오가는 대신, Syncly에서 오늘의 이슈와 변경 사항을 바로 확인하세요."
      step="LOGIN / 01"
    >
      <div className="mb-7">
        <p className="text-2xl font-black tracking-[-0.05em]">로그인</p>
        <p className="mt-2 font-sans text-sm text-content-subtle">
          등록한 계정으로 계속하세요.
        </p>
      </div>

      <form className="space-y-5">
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
        <div className="flex items-center justify-between gap-4 font-sans text-sm">
          <label className="flex cursor-pointer items-center gap-2">
            <input
              type="checkbox"
              name="remember"
              className="size-4 accent-accent-bright"
            />
            로그인 유지
          </label>
          <Link
            href="/login"
            className="font-bold underline decoration-accent-bright decoration-2 underline-offset-4"
          >
            비밀번호 찾기
          </Link>
        </div>
        <button type="submit" className={submitButtonClassName}>
          로그인 →
        </button>
      </form>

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
