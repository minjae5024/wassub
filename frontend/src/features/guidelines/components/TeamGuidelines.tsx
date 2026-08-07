"use client";

import { useState } from "react";

import { GuidelineBlock } from "./GuidelineBlock";

// TODO: GUIDELINE_EDITING - 편집 API와 권한 정책이 준비되면 이 상수를 서버 데이터로
// 교체하고, 선택된 가이드 영역에 편집·저장·취소 동작과 변경 이력을 연결합니다.
const guidelines = [
  {
    title: "코드 컨벤션",
    description: "일관된 구조와 읽기 쉬운 코드를 위한 기본 규칙",
    markdown: `## 기본 원칙

- TypeScript의 \`strict\` 설정을 유지하고 \`any\` 사용을 피합니다.
- 컴포넌트와 타입은 \`PascalCase\`, 함수와 변수는 \`camelCase\`를 사용합니다.
- 상호작용이 필요한 가장 작은 범위에만 \`\"use client\"\`를 선언합니다.
- 외부 API 응답은 feature 경계에서 검증하고 화면 모델로 변환합니다.
- 의미 있는 HTML 요소와 키보드·포커스 접근성을 기본으로 제공합니다.

### 폴더 배치

- 라우팅과 화면 조립: \`src/app/\`
- 서비스별 기능과 API: \`src/features/<service>/\`
- 공용 UI와 레이아웃: \`src/components/\`
- 범용 HTTP 코드: \`src/lib/api/\``,
  },
  {
    title: "Git 컨벤션",
    description: "브랜치부터 리뷰와 병합까지의 협업 흐름",
    markdown: `## 브랜치

\`<type>/<JIRA-KEY>-<short-description>\`

- 신규 기능은 \`feature/*\`, 버그 수정은 \`bugfix/*\`를 사용합니다.
- 일반 작업 브랜치는 \`develop\`에서 분기합니다.
- \`main\`과 \`develop\`에는 직접 push하지 않습니다.

## 커밋

\`<type>: [<JIRA-KEY>] <변경 내용>\`

- 하나의 커밋은 하나의 목적만 가집니다.
- prefix는 \`feat\`, \`fix\`, \`refactor\`, \`docs\`, \`test\`, \`chore\` 중 선택합니다.
- PR은 Jira 이슈 하나당 하나를 원칙으로 하고 Merge Commit으로 병합합니다.`,
  },
  {
    title: "Jira 컨벤션",
    description: "작업의 목적과 진행 상태를 모두가 동일하게 이해하기 위한 규칙",
    markdown: `## 이슈 작성

- 제목은 결과가 드러나는 동사형 문장으로 작성합니다.
- 본문에는 배경, 완료 조건, 참고 자료를 포함합니다.
- 담당자, 우선순위, 예상 작업량을 작업 시작 전에 확인합니다.
- 큰 작업은 독립적으로 검토 가능한 하위 이슈로 나눕니다.

## 상태 관리

- 작업 시작: \`TO DO → IN PROGRESS\`
- 리뷰 요청: \`IN PROGRESS → IN REVIEW\`
- 병합 및 검증 완료: \`IN REVIEW → DONE\`
- 범위가 바뀌면 이슈 설명과 완료 조건을 함께 갱신합니다.`,
  },
  {
    title: "협업 및 리뷰 가이드",
    description: "문서, 코드 리뷰, 장애 공유에 필요한 공통 약속",
    markdown: `## 코드 리뷰

- PR 설명에 작업 내용, 주요 변경, 검증 결과, 후속 작업을 남깁니다.
- 리뷰 의견은 코드가 아니라 의도와 영향에 초점을 맞춥니다.
- 변경 요청은 반영 여부와 이유를 답한 뒤 resolve합니다.

## 문서와 장애 기록

- 이후 작업에 영향을 주는 구조 결정은 \`docs/decisions/\`에 기록합니다.
- 재현 가능한 장애는 원인과 회귀 검사를 \`docs/failures/\`에 남깁니다.
- 규칙과 실제 코드가 다르면 실제 설정을 확인하고 문서를 함께 갱신합니다.

## 커뮤니케이션

- 결정 사항은 구두 합의로 끝내지 않고 Jira 또는 문서에 남깁니다.
- 블로커는 발견 즉시 영향 범위와 필요한 도움을 함께 공유합니다.`,
  }
] as const;

export function TeamGuidelines() {
  const [selectedIndex, setSelectedIndex] = useState(0);
  const [copyStatus, setCopyStatus] = useState<"idle" | "copied" | "error">(
    "idle",
  );
  const selectedGuideline = guidelines[selectedIndex];

  async function handleCopy() {
    try {
      await navigator.clipboard.writeText(selectedGuideline.markdown);
      setCopyStatus("copied");
    } catch {
      setCopyStatus("error");
    }
  }

  return (
    <div className="mt-8 grid items-start gap-7 md:grid-cols-[14rem_minmax(0,1fr)] lg:gap-10">
      <nav
        aria-label="팀 가이드 메뉴"
        className="border-2 border-line bg-surface-subtle p-3 font-mono"
      >
        <p className="mb-3 hidden border-b-2 border-line px-2 pb-3 text-[11px] font-black uppercase tracking-[0.18em] text-content-subtle md:block">
          Guide menu
        </p>
        <div
          role="tablist"
          aria-label="가이드 선택"
          className="flex gap-2 overflow-x-auto pb-1 md:flex-col md:overflow-visible md:pb-0"
        >
          {guidelines.map((guideline, index) => {
            const isSelected = selectedIndex === index;

            return (
              <button
                key={guideline.title}
                type="button"
                role="tab"
                id={`guideline-tab-${index}`}
                aria-controls="guideline-panel"
                aria-selected={isSelected}
                onClick={() => {
                  setSelectedIndex(index);
                  setCopyStatus("idle");
                }}
                className={`flex h-11 shrink-0 items-center gap-3 border-2 px-3 text-left text-sm font-black transition-all focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent-bright ${
                  isSelected
                    ? "border-line bg-line text-on-strong shadow-[4px_4px_0_var(--theme-accent-bright)]"
                    : "border-transparent bg-transparent text-content hover:border-line hover:bg-surface"
                }`}
              >
                <span
                  aria-hidden="true"
                  className={`text-[10px] ${
                    isSelected ? "text-highlight" : "text-content-subtle"
                  }`}
                >
                  {String(index + 1).padStart(2, "0")}
                </span>
                <span className="whitespace-nowrap">{guideline.title}</span>
              </button>
            );
          })}
          {/* TODO: GUIDELINE_EDITING - 생성 API가 준비되면 disabled를 제거하고
              새 컨벤션 작성 화면 또는 편집 패널을 여는 동작을 연결합니다. */}
          <button
            type="button"
            disabled
            title="컨벤션 추가 기능 준비 중"
            className="flex h-11 shrink-0 cursor-not-allowed items-center gap-3 border-2 border-dashed border-line px-3 text-left text-sm font-black text-content-muted opacity-70 md:mt-2"
          >
            <span
              aria-hidden="true"
              className="grid size-5 place-items-center bg-highlight text-sm text-content"
            >
              +
            </span>
            <span className="whitespace-nowrap">새 컨벤션 추가</span>
          </button>
        </div>
      </nav>

      <div
        id="guideline-panel"
        role="tabpanel"
        aria-labelledby={`guideline-tab-${selectedIndex}`}
        className="min-w-0"
      >
        <GuidelineBlock
          index={String(selectedIndex + 1).padStart(2, "0")}
          copyStatus={copyStatus}
          onCopy={handleCopy}
          {...selectedGuideline}
        />
      </div>
    </div>
  );
}
