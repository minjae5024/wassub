import { JenkinsIntegrationSettings } from "@/features/jenkins/components/JenkinsIntegrationSettings";
import { JiraIntegrationSettings } from "@/features/jira/components/JiraIntegrationSettings";
import { NotionConnectionTestCard } from "@/features/notion/components/NotionConnectionTestCard";
import { NotionDatabaseSetupCard } from "@/features/notion/components/NotionDatabaseSetupCard";
import { NotionTemplateSettingsCard } from "@/features/notion/components/NotionTemplateSettingsCard";

export default function IntegrationsSettingsPage() {
  return (
    <div>
      <header className="border-b-2 border-line pb-6">
        <p className="text-[11px] font-black uppercase tracking-[0.18em] text-accent">
          Integrations
        </p>
        <h2 className="mt-2 text-2xl font-black tracking-[-0.05em]">연동 관리</h2>
        <p className="mt-2 font-sans text-sm leading-6 text-content-muted">
          외부 협업 서비스의 연결 상태와 연동 범위를 관리합니다.
        </p>
      </header>
      <JiraIntegrationSettings />
      <NotionConnectionTestCard />
      <NotionDatabaseSetupCard />
      <NotionTemplateSettingsCard />
      <JenkinsIntegrationSettings />
    </div>
  );
}
