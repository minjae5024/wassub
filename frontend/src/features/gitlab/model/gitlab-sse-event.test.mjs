import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  isAiReviewCompletedEvent,
  isGitLabMergeRequestEvent,
  isGitLabNoteEvent,
} from "./gitlab-sse-event.ts";

function event(type, data) {
  return {
    type,
    workspaceId: 5,
    occurredAt: "2026-08-04T12:34:56Z",
    data,
  };
}

describe("GitLab SSE event guards", () => {
  it("accepts merge request actions without restricting their values", () => {
    assert.equal(
      isGitLabMergeRequestEvent(
        event("gitlab.merge_request", {
          projectId: 17,
          mrIid: 42,
          action: "future_gitlab_action",
        }),
      ),
      true,
    );
  });

  it("accepts valid human note events", () => {
    assert.equal(
      isGitLabNoteEvent(
        event("gitlab.note", { projectId: 17, mrIid: 42, action: "create" }),
      ),
      true,
    );
  });

  it("accepts valid AI review completion events", () => {
    assert.equal(
      isAiReviewCompletedEvent(
        event("ai.review.completed", { jobId: "job-id", mrIid: 42 }),
      ),
      true,
    );
  });

  it("rejects malformed payloads", () => {
    const malformed = [
      event("gitlab.merge_request", {
        projectId: 17,
        mrIid: "42",
        action: "update",
      }),
      event("gitlab.note", {
        projectId: Number.NaN,
        mrIid: 42,
        action: "create",
      }),
      event("ai.review.completed", { jobId: 100, mrIid: 42 }),
    ];

    for (const value of malformed) {
      assert.equal(
        isGitLabMergeRequestEvent(value) ||
          isGitLabNoteEvent(value) ||
          isAiReviewCompletedEvent(value),
        false,
      );
    }
  });
});
