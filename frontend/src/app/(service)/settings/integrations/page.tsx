import { redirect } from "next/navigation";

type IntegrationsSettingsPageProps = {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
};

export default async function IntegrationsSettingsPage({ searchParams }: IntegrationsSettingsPageProps) {
  const params = await searchParams;
  const notion = typeof params.notion === "string" ? params.notion : null;
  const reason = typeof params.reason === "string" ? params.reason : null;

  if (notion) {
    const query = new URLSearchParams({ notion });
    if (reason) query.set("reason", reason);
    redirect(`/settings/integrations/notion?${query.toString()}`);
  }
  redirect("/settings/integrations/jira");
}
