import {
  deleteJson,
  getJson,
  patchJson,
  postJson,
} from "@/lib/api/http-client";

export type WorkspaceLink = {
  id: number;
  label: string;
  url: string;
  sortOrder: number;
};

export type WorkspaceLinkInput = {
  label: string;
  url: string;
};

function isRecord(value: unknown): value is Record<string, unknown> {
  return Boolean(value) && typeof value === "object";
}

function parseWorkspaceLink(value: unknown): WorkspaceLink {
  if (
    !isRecord(value) ||
    typeof value.id !== "number" ||
    typeof value.label !== "string" ||
    typeof value.url !== "string" ||
    typeof value.sortOrder !== "number"
  ) {
    throw new TypeError("Invalid workspace link");
  }

  const url = new URL(value.url);
  if (url.protocol !== "http:" && url.protocol !== "https:") {
    throw new TypeError("Invalid workspace link URL");
  }

  return {
    id: value.id,
    label: value.label,
    url: value.url,
    sortOrder: value.sortOrder,
  };
}

function parseWorkspaceLinks(value: unknown) {
  if (!Array.isArray(value)) {
    throw new TypeError("Invalid workspace links");
  }
  return value.map(parseWorkspaceLink).sort((a, b) => a.sortOrder - b.sortOrder);
}

function parseEmpty(value: unknown) {
  if (value !== null && value !== undefined) {
    throw new TypeError("Invalid workspace link deletion response");
  }
  return null;
}

function basePath(workspaceId: number) {
  return `/api/workspaces/${workspaceId}/links`;
}

export async function getWorkspaceLinks(workspaceId: number, signal?: AbortSignal) {
  const response = await getJson(basePath(workspaceId), parseWorkspaceLinks, { signal });
  return response.data;
}

export async function createWorkspaceLink(
  workspaceId: number,
  input: WorkspaceLinkInput,
) {
  const response = await postJson(basePath(workspaceId), input, parseWorkspaceLink);
  return response.data;
}

export async function updateWorkspaceLink(
  workspaceId: number,
  linkId: number,
  input: WorkspaceLinkInput,
) {
  const response = await patchJson(
    `${basePath(workspaceId)}/${linkId}`,
    input,
    parseWorkspaceLink,
  );
  return response.data;
}

export async function deleteWorkspaceLink(workspaceId: number, linkId: number) {
  const response = await deleteJson(`${basePath(workspaceId)}/${linkId}`, parseEmpty);
  return response.data;
}

export async function reorderWorkspaceLinks(
  workspaceId: number,
  orderedIds: number[],
) {
  const response = await patchJson(
    `${basePath(workspaceId)}/order`,
    { orderedIds },
    parseWorkspaceLinks,
  );
  return response.data;
}
