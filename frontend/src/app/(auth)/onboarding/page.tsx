import { AuthShell } from "@/features/auth/components/AuthShell";
import { WorkspaceOnboarding } from "@/features/workspace/components/WorkspaceOnboarding";

export default function OnboardingPage() {
  return (
    <AuthShell
      eyebrow="Workspace setup"
      title="함께할 워크스페이스를 연결하세요."
      description="GitLab 프로젝트를 기준으로 기존 팀에 참여하거나 새 워크스페이스를 만들 수 있습니다."
      step="SETUP / 03"
    >
      <WorkspaceOnboarding />
    </AuthShell>
  );
}
