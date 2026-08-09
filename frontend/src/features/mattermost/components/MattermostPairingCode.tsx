"use client";

import { useCallback, useState } from "react";
import { issueMattermostLinkCode } from "@/features/mattermost/api/mattermost-api";
import { ApiRequestError } from "@/lib/api/http-client";

type IssueState =
  | { status: "idle" }
  | { status: "issuing" }
  | { status: "issued"; code: string }
  | { status: "error"; message: string };

/**
 * Mattermost 페어링 코드 발급 + 안내.
 * - 발급은 POST(재발급)라 사용자 클릭으로만 호출한다(진입 시 자동 호출 금지).
 * - 코드는 이 응답에서만 볼 수 있다(서버는 해시만 저장) — "다시 보기"는 불가, 복사 버튼 제공.
 * - 연결됨/현재 채널 상태 조회 API가 없으므로 상태 표시는 하지 않는다(발급 + 안내만).
 */
export function MattermostPairingCode() {
  const [state, setState] = useState<IssueState>({ status: "idle" });
  const [copied, setCopied] = useState(false);

  const issue = useCallback(async () => {
    setState({ status: "issuing" });
    setCopied(false);
    try {
      const { linkCode } = await issueMattermostLinkCode();
      setState({ status: "issued", code: linkCode });
    } catch (error) {
      const message =
        error instanceof ApiRequestError
          ? error.message
          : "코드 발급에 실패했습니다. 잠시 후 다시 시도해 주세요.";
      setState({ status: "error", message });
    }
  }, []);

  const copy = useCallback(async () => {
    if (state.status !== "issued") return;
    try {
      // 코드만이 아니라 채널에 바로 붙여넣을 수 있는 명령어 전체를 복사한다.
      await navigator.clipboard.writeText(`/on ${state.code}`);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  }, [state]);

  const issued = state.status === "issued";

  return (
    <div className="space-y-4">
      <div>
        <p className="font-mono text-[10px] font-black tracking-[0.16em] text-content-muted">
          MATTERMOST 연동
        </p>
        <h3 className="mt-1 text-base font-black">이슈 알림 채널 연결</h3>
        <p className="mt-1 text-xs font-medium leading-5 text-content-muted">
          페어링 코드를 발급받아 알림을 받을 Mattermost 채널에서{" "}
          <code className="bg-surface-subtle px-1 font-mono font-black">
            /on &lt;코드&gt;
          </code>{" "}
          를 입력하세요.
        </p>
      </div>

      {issued ? (
        <div className="space-y-3 border-2 border-line bg-highlight p-4 shadow-[4px_4px_0_var(--theme-line)]">
          <p className="font-mono text-[10px] font-black tracking-[0.16em] text-content-muted">
            채널에 입력할 명령어
          </p>
          <div className="flex items-center gap-2">
            <code className="flex-1 select-all break-all border-2 border-line bg-surface px-3 py-2 font-mono text-sm font-black">
              /on {state.code}
            </code>
            <button
              type="button"
              onClick={copy}
              className="shrink-0 border-2 border-line bg-surface px-3 py-2 font-mono text-[10px] font-black shadow-[2px_2px_0_var(--theme-line)]"
            >
              {copied ? "복사됨" : "복사"}
            </button>
          </div>
          <p className="text-[11px] font-bold leading-5 text-danger-content">
            이 코드는 지금 한 번만 볼 수 있습니다. 화면을 벗어나면 다시 확인할 수
            없으니 반드시 복사해 두세요.
          </p>
          <button
            type="button"
            onClick={issue}
            className="font-mono text-[10px] font-black text-content-muted underline"
          >
            새 코드 재발급 (이전 코드는 무효화됩니다)
          </button>
        </div>
      ) : (
        <button
          type="button"
          onClick={issue}
          disabled={state.status === "issuing"}
          className="border-2 border-line bg-accent-bright px-4 py-2.5 font-mono text-xs font-black text-on-strong shadow-[3px_3px_0_var(--theme-line)] transition-transform hover:-translate-y-0.5 disabled:cursor-default disabled:opacity-60"
        >
          {state.status === "issuing" ? "발급 중…" : "페어링 코드 발급"}
        </button>
      )}

      {state.status === "error" ? (
        <p className="text-xs font-bold text-danger-content">{state.message}</p>
      ) : null}

      <ul className="space-y-1.5 border-t-2 border-line pt-3 text-[11px] font-medium leading-5 text-content-muted">
        <li>· 코드를 입력한 채널이 그대로 알림 채널이 됩니다.</li>
        <li>
          · 반드시 일반 채널(공개/비공개)에서 입력하세요. DM·그룹 메시지에서는
          알림 발송이 동작하지 않습니다.
        </li>
        <li>· 이미 연결된 경우 다른 채널에서 입력하면 알림 채널이 바뀝니다.</li>
      </ul>
    </div>
  );
}
