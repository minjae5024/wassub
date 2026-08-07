import { NotionConnectionTestCard } from "@/features/notion/components/NotionConnectionTestCard";
import { NotionDatabaseSetupCard } from "@/features/notion/components/NotionDatabaseSetupCard";
import { NotionTemplateSettingsCard } from "@/features/notion/components/NotionTemplateSettingsCard";

export default function NotionIntegrationPage() {
  return <><NotionConnectionTestCard /><NotionDatabaseSetupCard /><NotionTemplateSettingsCard /></>;
}
