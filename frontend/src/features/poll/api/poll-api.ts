import { deleteJson, getJson, postJson } from "@/lib/api/http-client";

export type PollSummary = {
  id: number;
  title: string;
  multiSelect: boolean;
  anonymous: boolean;
  closesAt: string;
  closed: boolean;
  participantCount: number;
  myVoted: boolean;
};

export type PollOptionResult = {
  optionId: number;
  content: string;
  voteCount: number;
  voters: string[];
};

export type PollDetail = {
  id: number;
  title: string;
  multiSelect: boolean;
  anonymous: boolean;
  closesAt: string;
  closed: boolean;
  creatorUserId: number;
  options: PollOptionResult[];
  mySelectedOptionIds: number[];
};

export type PollList = {
  results: PollSummary[];
  ongoing: PollSummary[];
};

export type PollCreateInput = {
  title: string;
  options: string[];
  multiSelect: boolean;
  anonymous: boolean;
  closesAt: string;
};

function asRecord(value: unknown): Record<string, unknown> {
  if (!value || typeof value !== "object" || Array.isArray(value)) {
    throw new TypeError("Expected object");
  }
  return value as Record<string, unknown>;
}

function asString(value: unknown): string {
  if (typeof value !== "string") throw new TypeError("Expected string");
  return value;
}

function asNumber(value: unknown): number {
  if (typeof value !== "number") throw new TypeError("Expected number");
  return value;
}

function asBoolean(value: unknown): boolean {
  if (typeof value !== "boolean") throw new TypeError("Expected boolean");
  return value;
}

function asArray(value: unknown): unknown[] {
  if (!Array.isArray(value)) throw new TypeError("Expected array");
  return value;
}

function parseSummary(value: unknown): PollSummary {
  const poll = asRecord(value);
  return {
    id: asNumber(poll.id),
    title: asString(poll.title),
    multiSelect: asBoolean(poll.multiSelect),
    anonymous: asBoolean(poll.anonymous),
    closesAt: asString(poll.closesAt),
    closed: asBoolean(poll.closed),
    participantCount: asNumber(poll.participantCount),
    myVoted: asBoolean(poll.myVoted),
  };
}

function parseOptionResult(value: unknown): PollOptionResult {
  const option = asRecord(value);
  return {
    optionId: asNumber(option.optionId),
    content: asString(option.content),
    voteCount: asNumber(option.voteCount),
    voters: asArray(option.voters).map(asString),
  };
}

function parseDetail(value: unknown): PollDetail {
  const poll = asRecord(value);
  return {
    id: asNumber(poll.id),
    title: asString(poll.title),
    multiSelect: asBoolean(poll.multiSelect),
    anonymous: asBoolean(poll.anonymous),
    closesAt: asString(poll.closesAt),
    closed: asBoolean(poll.closed),
    creatorUserId: asNumber(poll.creatorUserId),
    options: asArray(poll.options).map(parseOptionResult),
    mySelectedOptionIds: asArray(poll.mySelectedOptionIds).map(asNumber),
  };
}

function parseList(value: unknown): PollList {
  const list = asRecord(value);
  return {
    results: asArray(list.results).map(parseSummary),
    ongoing: asArray(list.ongoing).map(parseSummary),
  };
}

function parseEmpty(value: unknown): null {
  if (value !== null && value !== undefined) {
    throw new TypeError("Invalid poll deletion response");
  }
  return null;
}

function basePath(workspaceId: number) {
  return `/api/workspaces/${workspaceId}/polls`;
}

export async function getPolls(workspaceId: number, signal?: AbortSignal) {
  const response = await getJson(basePath(workspaceId), parseList, { signal });
  return response.data;
}

export async function getPoll(
  workspaceId: number,
  pollId: number,
  signal?: AbortSignal,
) {
  const response = await getJson(
    `${basePath(workspaceId)}/${pollId}`,
    parseDetail,
    { signal },
  );
  return response.data;
}

export async function createPoll(workspaceId: number, input: PollCreateInput) {
  const response = await postJson(basePath(workspaceId), input, parseDetail);
  return response.data;
}

export async function votePoll(
  workspaceId: number,
  pollId: number,
  optionIds: number[],
) {
  const response = await postJson(
    `${basePath(workspaceId)}/${pollId}/votes`,
    { optionIds },
    parseDetail,
  );
  return response.data;
}

export async function deletePoll(workspaceId: number, pollId: number) {
  const response = await deleteJson(
    `${basePath(workspaceId)}/${pollId}`,
    parseEmpty,
  );
  return response.data;
}
