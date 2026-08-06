import {
  deleteWithoutBody,
  getJson,
  postJson,
  putJson,
} from "@/lib/api/http-client";

export type NotionConnectionStatus =
  | "ACTIVE"
  | "REAUTH_REQUIRED"
  | "DISCONNECTING"
  | "REVOKED_PENDING_DELETE";

export type NotionConnection = {
  connected: boolean;
  status: NotionConnectionStatus | null;
  notionWorkspaceId: string | null;
  workspaceName: string | null;
  workspaceIcon: string | null;
  connectedAt: string | null;
  updatedAt: string | null;
};

export type NotionPage = {
  pageId: string;
  title: string;
  url: string;
  icon: string | null;
  lastEditedTime: string;
  favorite: boolean;
  important: boolean;
};

export type NotionPageSearchResult = {
  pages: NotionPage[];
  truncated: boolean;
};

export type NotionPagePreferenceUpdate =
  | { favorite: boolean; important?: never }
  | { important: boolean; favorite?: never };

export type NotionTemplatePurpose =
  | "MEETING"
  | "DAILY_SCRUM"
  | "DECISION"
  | "TROUBLESHOOTING";

export const NOTION_TEMPLATE_PURPOSES: readonly NotionTemplatePurpose[] = [
  "MEETING",
  "DAILY_SCRUM",
  "DECISION",
  "TROUBLESHOOTING",
];

export const NOTION_PURPOSE_LABEL: Record<NotionTemplatePurpose, string> = {
  MEETING: "회의록",
  DAILY_SCRUM: "데일리 스크럼",
  DECISION: "의사결정",
  TROUBLESHOOTING: "트러블슈팅",
};

export type NotionDatabaseConfigurationStatus =
  | "NOT_CONFIGURED"
  | "PENDING"
  | "CREATING"
  | "ACTIVE"
  | "FAILED"
  | "RECONCILIATION_REQUIRED";

export type NotionDatabaseStatusItem = {
  purpose: NotionTemplatePurpose;
  databaseMappingId: number | null;
  title: string;
  parentPageId: string | null;
  notionDatabaseId: string | null;
  notionDataSourceId: string | null;
  notionUrl: string | null;
  status: NotionDatabaseConfigurationStatus;
  failureCode: string | null;
};

export type NotionDatabaseStatus = {
  overallStatus: "COMPLETED" | "PARTIAL";
  items: NotionDatabaseStatusItem[];
};

export type NotionDatabaseSetupItem = Omit<NotionDatabaseStatusItem, "parentPageId" | "status"> & {
  status: "CREATED" | "EXISTING" | "FAILED";
};

export type NotionDatabaseSetupResult = {
  overallStatus: "COMPLETED" | "PARTIAL";
  parentPage: {
    notionPageId: string;
    title: string;
    notionUrl: string;
  };
  items: NotionDatabaseSetupItem[];
  createdCount: number;
  existingCount: number;
  failedCount: number;
};

export type NotionTemplate = {
  purpose: NotionTemplatePurpose;
  title: string;
  markdown: string;
};

export type NotionDocumentCreation = {
  creationId: number;
  purpose: NotionTemplatePurpose;
  title: string;
  status: string;
  notionPageId: string;
  url: string;
  replayed: boolean;
};

export type NotionOAuthAuthorization = {
  authorizationUrl: string;
  expiresAt: string;
};

const CONNECTION_STATUSES: readonly NotionConnectionStatus[] = [
  "ACTIVE",
  "REAUTH_REQUIRED",
  "DISCONNECTING",
  "REVOKED_PENDING_DELETE",
];

const DATABASE_STATUSES: readonly NotionDatabaseConfigurationStatus[] = [
  "NOT_CONFIGURED",
  "PENDING",
  "CREATING",
  "ACTIVE",
  "FAILED",
  "RECONCILIATION_REQUIRED",
];

function asRecord(value: unknown) {
  if (!value || typeof value !== "object" || Array.isArray(value)) throw new TypeError("Expected object");
  return value as Record<string, unknown>;
}

function asString(value: unknown, field: string) {
  if (typeof value !== "string") throw new TypeError(`Invalid ${field}`);
  return value;
}

function asNumber(value: unknown, field: string) {
  if (typeof value !== "number") throw new TypeError(`Invalid ${field}`);
  return value;
}

function asBoolean(value: unknown, field: string) {
  if (typeof value !== "boolean") throw new TypeError(`Invalid ${field}`);
  return value;
}

function asNullableString(value: unknown, field: string) {
  if (value !== null && typeof value !== "string") throw new TypeError(`Invalid ${field}`);
  return value as string | null;
}

function asNullableNumber(value: unknown, field: string) {
  if (value !== null && typeof value !== "number") throw new TypeError(`Invalid ${field}`);
  return value as number | null;
}

function parsePurpose(value: unknown) {
  const purpose = asString(value, "purpose") as NotionTemplatePurpose;
  if (!NOTION_TEMPLATE_PURPOSES.includes(purpose)) throw new TypeError("Invalid purpose");
  return purpose;
}

function parseNotionConnection(value: unknown): NotionConnection {
  const connection = asRecord(value);
  const connected = asBoolean(connection.connected, "connected");
  const statusValue = asNullableString(connection.status, "status");
  if (statusValue !== null && !CONNECTION_STATUSES.includes(statusValue as NotionConnectionStatus)) {
    throw new TypeError("Invalid connection status");
  }
  if (connected && statusValue === null) throw new TypeError("Connected response has no status");
  return {
    connected,
    status: statusValue as NotionConnectionStatus | null,
    notionWorkspaceId: asNullableString(connection.workspaceId, "workspaceId"),
    workspaceName: asNullableString(connection.workspaceName, "workspaceName"),
    workspaceIcon: asNullableString(connection.workspaceIcon, "workspaceIcon"),
    connectedAt: asNullableString(connection.connectedAt, "connectedAt"),
    updatedAt: asNullableString(connection.updatedAt, "updatedAt"),
  };
}

function parsePage(value: unknown): NotionPage {
  const page = asRecord(value);
  return {
    pageId: asString(page.pageId, "pageId"),
    title: asString(page.title, "title"),
    url: asString(page.url, "url"),
    icon: asNullableString(page.icon, "icon"),
    lastEditedTime: asString(page.lastEditedTime, "lastEditedTime"),
    favorite: asBoolean(page.favorite, "favorite"),
    important: asBoolean(page.important, "important"),
  };
}

function parsePageSearchResult(value: unknown): NotionPageSearchResult {
  const result = asRecord(value);
  if (!Array.isArray(result.pages)) throw new TypeError("Invalid pages");
  return { pages: result.pages.map(parsePage), truncated: asBoolean(result.truncated, "truncated") };
}

function parsePages(value: unknown) {
  if (!Array.isArray(value)) throw new TypeError("Invalid pages");
  return value.map(parsePage);
}

function parseDatabaseStatusItem(value: unknown): NotionDatabaseStatusItem {
  const item = asRecord(value);
  const status = asString(item.status, "status") as NotionDatabaseConfigurationStatus;
  if (!DATABASE_STATUSES.includes(status)) throw new TypeError("Invalid database status");
  return {
    purpose: parsePurpose(item.purpose),
    databaseMappingId: asNullableNumber(item.databaseMappingId, "databaseMappingId"),
    title: asString(item.title, "title"),
    parentPageId: asNullableString(item.parentPageId, "parentPageId"),
    notionDatabaseId: asNullableString(item.notionDatabaseId, "notionDatabaseId"),
    notionDataSourceId: asNullableString(item.notionDataSourceId, "notionDataSourceId"),
    notionUrl: asNullableString(item.notionUrl, "notionUrl"),
    status,
    failureCode: asNullableString(item.failureCode, "failureCode"),
  };
}

function parseDatabaseStatus(value: unknown): NotionDatabaseStatus {
  const status = asRecord(value);
  const overallStatus = asString(status.overallStatus, "overallStatus");
  if (overallStatus !== "COMPLETED" && overallStatus !== "PARTIAL") throw new TypeError("Invalid overall status");
  if (!Array.isArray(status.items)) throw new TypeError("Invalid database items");
  return { overallStatus, items: status.items.map(parseDatabaseStatusItem) };
}

function parseDatabaseSetupItem(value: unknown): NotionDatabaseSetupItem {
  const item = asRecord(value);
  const status = asString(item.status, "status");
  if (status !== "CREATED" && status !== "EXISTING" && status !== "FAILED") {
    throw new TypeError("Invalid setup item status");
  }
  return {
    purpose: parsePurpose(item.purpose),
    databaseMappingId: asNullableNumber(item.databaseMappingId, "databaseMappingId"),
    title: asString(item.title, "title"),
    notionDatabaseId: asNullableString(item.notionDatabaseId, "notionDatabaseId"),
    notionDataSourceId: asNullableString(item.notionDataSourceId, "notionDataSourceId"),
    notionUrl: asNullableString(item.notionUrl, "notionUrl"),
    status,
    failureCode: asNullableString(item.failureCode, "failureCode"),
  };
}

function parseDatabaseSetup(value: unknown): NotionDatabaseSetupResult {
  const result = asRecord(value);
  const overallStatus = asString(result.overallStatus, "overallStatus");
  if (overallStatus !== "COMPLETED" && overallStatus !== "PARTIAL") throw new TypeError("Invalid overall status");
  const parent = asRecord(result.parentPage);
  if (!Array.isArray(result.items)) throw new TypeError("Invalid database items");
  return {
    overallStatus,
    parentPage: {
      notionPageId: asString(parent.notionPageId, "parentPage.notionPageId"),
      title: asString(parent.title, "parentPage.title"),
      notionUrl: asString(parent.notionUrl, "parentPage.notionUrl"),
    },
    items: result.items.map(parseDatabaseSetupItem),
    createdCount: asNumber(result.createdCount, "createdCount"),
    existingCount: asNumber(result.existingCount, "existingCount"),
    failedCount: asNumber(result.failedCount, "failedCount"),
  };
}

function parseTemplate(value: unknown): NotionTemplate {
  const template = asRecord(value);
  return {
    purpose: parsePurpose(template.purpose),
    title: asString(template.title, "title"),
    markdown: asString(template.markdown, "markdown"),
  };
}

function parseTemplates(value: unknown) {
  if (!Array.isArray(value)) throw new TypeError("Invalid templates");
  return value.map(parseTemplate);
}

function parseDocumentCreation(value: unknown): NotionDocumentCreation {
  const document = asRecord(value);
  return {
    creationId: asNumber(document.creationId, "creationId"),
    purpose: parsePurpose(document.purpose),
    title: asString(document.title, "title"),
    status: asString(document.status, "status"),
    notionPageId: asString(document.notionPageId, "notionPageId"),
    url: asString(document.url, "url"),
    replayed: asBoolean(document.replayed, "replayed"),
  };
}

function parseNotionOAuthAuthorization(value: unknown): NotionOAuthAuthorization {
  const authorization = asRecord(value);
  return {
    authorizationUrl: asString(authorization.authorizationUrl, "authorizationUrl"),
    expiresAt: asString(authorization.expiresAt, "expiresAt"),
  };
}

export async function getNotionConnection(workspaceId: number, signal?: AbortSignal) {
  return (await getJson(`/api/workspaces/${workspaceId}/integrations/notion/connection`, parseNotionConnection, { signal })).data;
}

export async function startNotionOAuth(workspaceId: number) {
  return (await postJson(
    `/api/workspaces/${workspaceId}/integrations/notion/oauth/authorize`,
    { returnPath: "/settings/integrations" },
    parseNotionOAuthAuthorization,
    { credentials: "include" },
  )).data;
}

export async function disconnectNotion(workspaceId: number) {
  await deleteWithoutBody(`/api/workspaces/${workspaceId}/integrations/notion/connection`);
}

export async function getNotionPages(workspaceId: number, signal?: AbortSignal) {
  return (await getJson(`/api/workspaces/${workspaceId}/integrations/notion/pages`, parsePageSearchResult, { signal })).data;
}

export async function getRegisteredNotionPages(
  workspaceId: number,
  category: "ALL" | "FAVORITE" | "IMPORTANT" = "ALL",
  signal?: AbortSignal,
) {
  return (await getJson(
    `/api/workspaces/${workspaceId}/integrations/notion/pages/registered?category=${category}`,
    parsePages,
    { signal },
  )).data;
}

export async function updateNotionPagePreference(
  workspaceId: number,
  pageId: string,
  preference: NotionPagePreferenceUpdate,
) {
  return (await putJson(
    `/api/workspaces/${workspaceId}/integrations/notion/pages/${encodeURIComponent(pageId)}/preference`,
    preference,
    parsePage,
  )).data;
}

export async function getNotionPageMarkdown(workspaceId: number, pageId: string, signal?: AbortSignal) {
  return (await getJson(
    `/api/workspaces/${workspaceId}/integrations/notion/pages/${encodeURIComponent(pageId)}/markdown`,
    (value) => asString(asRecord(value).markdown, "markdown"),
    { signal },
  )).data;
}

export async function getNotionDatabaseStatus(workspaceId: number, signal?: AbortSignal) {
  return (await getJson(
    `/api/workspaces/${workspaceId}/integrations/notion/databases`,
    parseDatabaseStatus,
    { signal },
  )).data;
}

export async function createNotionDatabases(workspaceId: number, parentPageId: string) {
  return (await postJson(
    `/api/workspaces/${workspaceId}/integrations/notion/databases`,
    { parentPageId },
    parseDatabaseSetup,
  )).data;
}

export async function getNotionTemplates(workspaceId: number, signal?: AbortSignal) {
  return (await getJson(
    `/api/workspaces/${workspaceId}/integrations/notion/templates`,
    parseTemplates,
    { signal },
  )).data;
}

export async function saveNotionTemplate(workspaceId: number, template: NotionTemplate) {
  return (await putJson(
    `/api/workspaces/${workspaceId}/integrations/notion/templates`,
    template,
    parseTemplate,
  )).data;
}

export async function createNotionDocument(
  workspaceId: number,
  purpose: NotionTemplatePurpose,
  idempotencyKey: string,
) {
  return (await postJson(
    `/api/workspaces/${workspaceId}/integrations/notion/documents`,
    { purpose },
    parseDocumentCreation,
    { headers: { "Idempotency-Key": idempotencyKey } },
  )).data;
}
