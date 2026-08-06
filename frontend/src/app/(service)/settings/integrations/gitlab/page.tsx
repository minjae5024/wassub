import { IntegrationNotice } from "@/features/settings/integrations/IntegrationNotice";

export default function GitLabIntegrationPage() {
  return <IntegrationNotice service="GitLab" title="로그인 계정으로 연결됨" description="GitLab은 WASSUB 로그인 계정과 함께 연결됩니다. 현재 계정 정보는 계정 및 보안에서 확인할 수 있습니다." />;
}
