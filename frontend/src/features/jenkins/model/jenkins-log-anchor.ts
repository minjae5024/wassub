/**
 * 전송될 로그 전문에서 에러로 보이는 줄을 찾는다.
 *
 * Why 클라이언트에서: 동의 화면은 "무엇이 전송되는가"를 사용자가 눈으로 확인하는 유일한 안전판이다
 * (ADR-0018). 그런데 실측 최대 543줄이라 처음부터 읽을 사람이 없다. 에러 지점으로 자동 스크롤하고
 * 그 줄을 강조하면 접힌 채로도 실질적인 확인이 가능하다. 백엔드 변경이 필요 없다.
 *
 * Why 뒤에서부터: 빌드 로그의 실제 실패 원인은 끝에 가깝다. 앞쪽 경고나 무해한 "error" 문자열보다
 * 마지막 것이 원인일 확률이 높다.
 */
// Why "FAILURE" 가 없는가: `Finished: FAILURE` 는 실패한 모든 빌드의 마지막 줄이라 항상 여기에
// 걸린다. 실제 원인 줄(그 직전의 `ERROR: ...`)을 덮어버려 강조가 무의미해진다 — 실측으로 확인했다.
const ERROR_PATTERNS = [
  "Exception",
  "Error:",
  "error:",
  "ERROR:",
  "Caused by:",
  "not found",
];

export type JenkinsLogLine = {
  /** 1부터 시작하는 줄 번호 */
  number: number;
  text: string;
  isAnchor: boolean;
};

export type JenkinsLogView = {
  lines: JenkinsLogLine[];
  /** 강조된 줄 번호. 못 찾으면 null */
  anchorLine: number | null;
};

export function toLogView(logSnippet: string): JenkinsLogView {
  const texts = logSnippet.split("\n");
  const anchorIndex = findAnchorIndex(texts);

  return {
    lines: texts.map((text, index) => ({
      number: index + 1,
      text,
      isAnchor: index === anchorIndex,
    })),
    anchorLine: anchorIndex === -1 ? null : anchorIndex + 1,
  };
}

function findAnchorIndex(texts: string[]) {
  for (let index = texts.length - 1; index >= 0; index -= 1) {
    if (ERROR_PATTERNS.some((pattern) => texts[index].includes(pattern))) {
      return index;
    }
  }
  return -1;
}

/** 전송량. 줄 수는 서버가 세어 주고 바이트는 화면에서 계산한다. */
export function formatSnippetSize(logSnippet: string) {
  const bytes = new TextEncoder().encode(logSnippet).length;
  if (bytes < 1024) return `${bytes} B`;
  return `${(bytes / 1024).toFixed(1)} KB`;
}

export type JenkinsSnippetModeNotice = {
  tone: "safe" | "caution" | "warning";
  label: string;
  message: string | null;
};

const MODE_NOTICES: Record<string, JenkinsSnippetModeNotice> = {
  FULL: { tone: "safe", label: "전문", message: null },
  ANCHORED: {
    tone: "caution",
    label: "에러 지점 기준",
    message: "로그가 상한을 넘어 에러 지점 주변만 전송됩니다.",
  },
  TAIL: {
    tone: "warning",
    label: "꼬리만",
    message:
      "로그가 상한을 넘었고 에러 지점을 찾지 못해 마지막 부분만 전송됩니다. 원인이 안 담겼을 수 있습니다.",
  },
};

export function snippetModeNotice(mode: string): JenkinsSnippetModeNotice {
  return (
    MODE_NOTICES[mode] ?? {
      tone: "caution",
      label: mode,
      message: "전송 범위를 확인할 수 없습니다.",
    }
  );
}
