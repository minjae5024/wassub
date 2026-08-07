import type { ReactNode } from "react";

const teamConventions = [
  {
    category: "Git",
    title: "브랜치 & 커밋 컨벤션",
    detail: "브랜치 전략과 커밋 메시지 작성 규칙",
    updatedAt: "2일 전 수정",
  },
  {
    category: "Code",
    title: "코드 스타일 가이드",
    detail: "코드 리뷰와 파일 구조에 대한 팀 규칙",
    updatedAt: "5일 전 수정",
  },
  {
    category: "Team",
    title: "우리 팀 그라운드 룰",
    detail: "협업 방식과 데일리 스크럼 운영 원칙",
    updatedAt: "1주 전 수정",
  },
] as const;

const recentDocuments = [
  {
    icon: "🧭",
    title: "Sprint 3 회고",
    author: "김싸피",
    createdAt: "오늘 14:32",
  },
  {
    icon: "🧩",
    title: "대시보드 위젯 API 명세",
    author: "이싸피",
    createdAt: "어제 18:10",
  },
  {
    icon: "📝",
    title: "7월 4주차 데일리 스크럼",
    author: "박싸피",
    createdAt: "7월 25일",
  },
  {
    icon: "🔎",
    title: "사용자 인터뷰 정리",
    author: "최싸피",
    createdAt: "7월 24일",
  },
] as const;

const notices = [
  {
    label: "필독",
    title: "중간 발표 자료 제출 안내",
    detail: "7월 30일 18시까지 발표 자료를 팀 드라이브에 올려주세요.",
    date: "07.26",
    isPinned: true,
  },
  {
    label: "일정",
    title: "이번 주 코드 리뷰 일정",
    detail: "월·수·금 오후 5시에 공용 회의실에서 진행합니다.",
    date: "07.25",
    isPinned: false,
  },
  {
    label: "공유",
    title: "팀 노션 문서 정리 기준",
    detail: "완료된 회의록은 월별 아카이브로 이동해주세요.",
    date: "07.23",
    isPinned: false,
  },
] as const;

export function NotionDetailSections() {
  return (
    <div className="grid flex-1 gap-6 py-6 lg:grid-cols-12">
      <section
        aria-labelledby="notion-notices-title"
        className="lg:col-span-12"
      >
        <SectionHeading
          id="notion-notices-title"
          eyebrow="NOTICE BOARD"
          title="공지사항"
          description="놓치면 안 되는 팀 소식과 일정을 확인하세요."
        />
        <ul className="mt-4 grid gap-4 md:grid-cols-3">
          {notices.map((notice) => (
            <li
              key={notice.title}
              className={`relative border-2 border-line p-5 shadow-[4px_4px_0_var(--theme-line)] ${
                notice.isPinned ? "bg-highlight" : "bg-surface"
              }`}
            >
              <div className="flex items-center justify-between gap-3">
                <span className="border-2 border-line bg-line px-2 py-1 font-mono text-[10px] font-black tracking-[0.12em] text-on-strong">
                  {notice.label}
                </span>
                <time className="font-mono text-xs font-black text-content-muted">
                  {notice.date}
                </time>
              </div>
              <strong className="mt-5 block font-mono text-lg font-black leading-tight tracking-[-0.03em]">
                {notice.title}
              </strong>
              <p className="mt-2 text-xs leading-5 text-content-muted">
                {notice.detail}
              </p>
            </li>
          ))}
        </ul>
      </section>

      <section
        aria-labelledby="notion-conventions-title"
        className="lg:col-span-7"
      >
        <SectionHeading
          id="notion-conventions-title"
          eyebrow="TEAM RULES"
          title="팀 컨벤션"
          description="팀원이 함께 약속한 업무·개발 규칙을 확인하세요."
        />
        <div className="mt-4 grid gap-4 sm:grid-cols-3">
          {teamConventions.map((convention, index) => (
            <button
              key={convention.title}
              type="button"
              className="group flex min-h-52 flex-col border-2 border-line bg-surface p-5 text-left shadow-[4px_4px_0_var(--theme-line)] transition-transform hover:-translate-y-1 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-accent"
            >
              <span className="flex items-start justify-between gap-3">
                <span className="border-2 border-line bg-highlight px-2 py-1 font-mono text-[10px] font-black uppercase tracking-[0.12em]">
                  {convention.category}
                </span>
                <span className="font-mono text-xs font-black text-content-subtle">
                  0{index + 1}
                </span>
              </span>
              <strong className="mt-6 font-mono text-lg font-black leading-tight tracking-[-0.04em] group-hover:text-accent">
                {convention.title}
              </strong>
              <span className="mt-2 text-xs leading-5 text-content-muted">
                {convention.detail}
              </span>
              <span className="mt-auto border-t border-line-subtle pt-4 text-[11px] font-bold text-content-subtle">
                {convention.updatedAt}
              </span>
            </button>
          ))}
        </div>
      </section>

      <section
        aria-labelledby="notion-recent-title"
        className="lg:col-span-5"
      >
        <SectionHeading
          id="notion-recent-title"
          eyebrow="NEW PAGES"
          title="최근 생성 문서"
          description="팀 스페이스에 새로 등록된 문서입니다."
        />
        <ol className="mt-4 divide-y-2 divide-line border-2 border-line bg-surface shadow-[4px_4px_0_var(--theme-line)]">
          {recentDocuments.map((document) => (
            <li key={document.title}>
              <button
                type="button"
                className="group flex w-full items-center gap-4 p-4 text-left hover:bg-surface-subtle focus-visible:bg-highlight focus-visible:outline-none"
              >
                <span
                  aria-hidden="true"
                  className="grid size-11 shrink-0 place-items-center border-2 border-line bg-canvas text-lg"
                >
                  {document.icon}
                </span>
                <span className="min-w-0 flex-1">
                  <strong className="block truncate text-sm font-black group-hover:text-accent">
                    {document.title}
                  </strong>
                  <span className="mt-1 block text-xs text-content-subtle">
                    {document.author} · {document.createdAt}
                  </span>
                </span>
                <ArrowIcon />
              </button>
            </li>
          ))}
        </ol>
      </section>

    </div>
  );
}

function SectionHeading({
  id,
  eyebrow,
  title,
  description,
}: {
  id: string;
  eyebrow: string;
  title: string;
  description: string;
}) {
  return (
    <div className="flex flex-wrap items-end justify-between gap-x-5 gap-y-2">
      <div>
        <p className="font-mono text-xs font-black tracking-[0.14em] text-accent">
          {eyebrow}
        </p>
        <h3
          id={id}
          className="mt-1 font-mono text-2xl font-black tracking-[-0.05em]"
        >
          {title}
        </h3>
      </div>
      <p className="max-w-sm text-xs leading-5 text-content-muted">
        {description}
      </p>
    </div>
  );
}

function ArrowIcon(): ReactNode {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="square"
      className="size-4 shrink-0 text-content-subtle transition-transform group-hover:translate-x-1"
    >
      <path d="M5 12h14M13 6l6 6-6 6" />
    </svg>
  );
}
