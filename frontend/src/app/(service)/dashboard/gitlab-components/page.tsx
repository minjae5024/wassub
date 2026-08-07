import { GitLabDashboardWidgetContent } from "@/features/gitlab/components/GitLabDashboardWidgetContent";

export default function GitLabComponentsPreviewPage() {
  return (
    <main className="mx-auto w-full max-w-3xl">
      <header className="mb-6">
        <p className="font-mono text-xs font-black uppercase tracking-[0.2em] text-accent">
          Component preview
        </p>
        <h1 className="mt-2 font-mono text-3xl font-black tracking-[-0.05em]">
          GitLab 대시보드 컴포넌트
        </h1>
        <p className="mt-2 text-sm text-content-muted">
          목업 없이 현재 워크스페이스의 실제 GitLab 데이터를 표시합니다.
        </p>
      </header>
      <div className="h-96 border-2 border-line bg-surface p-4">
        <GitLabDashboardWidgetContent />
      </div>
    </main>
  );
}
