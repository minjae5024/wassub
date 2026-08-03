import { beforeEach, describe, expect, it, vi } from "vitest";

const { postJson } = vi.hoisted(() => ({ postJson: vi.fn() }));

vi.mock("@/lib/api/http-client", () => ({ postJson }));

import { notionRepository } from "./notion-api";

describe("notionRepository.startOAuth", () => {
  beforeEach(() => postJson.mockReset());

  it("승인 endpoint에 복귀 경로와 쿠키 포함 옵션을 전송한다", async () => {
    const authorization = {
      authorizationUrl: "https://api.notion.com/v1/oauth/authorize?state=state",
      expiresAt: "2026-07-31T10:00:00Z",
    };
    postJson.mockResolvedValue({ data: authorization });

    await expect(notionRepository.startOAuth(42)).resolves.toEqual(authorization);

    expect(postJson).toHaveBeenCalledWith(
      "/api/workspaces/42/integrations/notion/oauth/authorize",
      { returnPath: "/settings/integrations" },
      expect.any(Function),
      { credentials: "include" },
    );
  });
});
