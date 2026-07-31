import { getJson } from "@/lib/api/http-client";

export type GitLabProject = {
  projectId: number;
  name: string;
  pathWithNamespace: string;
  webUrl: string;
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === "object";
}

function parseGitLabProject(value: unknown): GitLabProject {
  if (
    !isRecord(value) ||
    typeof value.projectId !== "number" ||
    typeof value.name !== "string" ||
    typeof value.pathWithNamespace !== "string" ||
    typeof value.webUrl !== "string"
  ) {
    throw new TypeError("Invalid GitLab project response");
  }

  const webUrl = new URL(value.webUrl);
  if (webUrl.protocol !== "https:" && webUrl.protocol !== "http:") {
    throw new TypeError("Invalid GitLab project URL");
  }

  return {
    projectId: value.projectId,
    name: value.name,
    pathWithNamespace: value.pathWithNamespace,
    webUrl: webUrl.toString(),
  };
}

export async function getGitLabProject(
  workspaceId: number,
  signal?: AbortSignal,
) {
  const response = await getJson(
    `/api/workspaces/${workspaceId}/gitlab/project`,
    parseGitLabProject,
    { signal },
  );
  return response.data;
}
