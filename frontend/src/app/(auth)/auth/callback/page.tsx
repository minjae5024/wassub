import { AuthShell } from "@/features/auth/components/AuthShell";
import { OAuthCallback } from "@/features/auth/components/OAuthCallback";

type CallbackPageProps = {
  searchParams: Promise<{
    code?: string | string[];
    error?: string | string[];
    setupTicket?: string | string[];
  }>;
};

function firstValue(value?: string | string[]) {
  return Array.isArray(value) ? value[0] : value;
}

export default async function CallbackPage({ searchParams }: CallbackPageProps) {
  const params = await searchParams;

  return (
    <AuthShell
      eyebrow="GitLab OAuth"
      title="로그인을 마무리하고 있어요."
      description="인증 결과와 워크스페이스 접근 상태를 안전하게 확인한 뒤 다음 화면으로 이동합니다."
      step="LOGIN / 02"
    >
      <OAuthCallback
        code={firstValue(params.code)}
        error={firstValue(params.error)}
        setupTicket={firstValue(params.setupTicket)}
      />
    </AuthShell>
  );
}
