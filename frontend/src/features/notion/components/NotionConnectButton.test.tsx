import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { NotionConnectButton } from "./NotionConnectButton";

afterEach(cleanup);

describe("NotionConnectButton", () => {
  it("클릭하면 현재 workspace의 승인 URL을 요청하고 그 URL로 이동한다", async () => {
    const authorize = vi.fn().mockResolvedValue({
      authorizationUrl:
        "https://api.notion.com/v1/oauth/authorize?state=one-time-state",
      expiresAt: "2026-07-31T10:00:00Z",
    });
    const navigate = vi.fn();

    render(
      <NotionConnectButton
        workspaceId={42}
        authorize={authorize}
        navigate={navigate}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Notion 연결하기" }));

    await waitFor(() => expect(authorize).toHaveBeenCalledWith(42));
    expect(navigate).toHaveBeenCalledWith(
      "https://api.notion.com/v1/oauth/authorize?state=one-time-state",
    );
  });

  it("승인 URL 요청이 실패하면 오류를 보여주고 다시 누를 수 있다", async () => {
    const authorize = vi.fn().mockRejectedValue(new Error("network error"));

    render(
      <NotionConnectButton
        workspaceId={42}
        authorize={authorize}
        navigate={vi.fn()}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Notion 연결하기" }));

    expect((await screen.findByRole("alert")).textContent).toContain(
      "Notion 연결을 시작하지 못했습니다.",
    );
    expect(
      (screen.getByRole("button", {
        name: "Notion 연결하기",
      }) as HTMLButtonElement).disabled,
    ).toBe(false);
  });
});
