import { postJson } from "@/lib/api/http-client";
import {
  parseNotionOAuthAuthorization,
  type NotionOAuthAuthorization,
} from "@/features/notion/start-notion-connection";

const RETURN_PATH = "/settings/integrations";

export const notionRepository = {
  async startOAuth(workspaceId: number): Promise<NotionOAuthAuthorization> {
    const response = await postJson(
      `/api/workspaces/${workspaceId}/integrations/notion/oauth/authorize`,
      { returnPath: RETURN_PATH },
      parseNotionOAuthAuthorization,
      { credentials: "include" },
    );
    return response.data;
  },
};
