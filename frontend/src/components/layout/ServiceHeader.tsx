"use client";

import Link from "next/link";
import { WorkspaceLinksMenu } from "@/features/workspace/components/WorkspaceLinksMenu";
import { MattermostNotificationMenu } from "@/features/mattermost/components/MattermostNotificationMenu";
import { PollMenu } from "@/features/poll/components/PollMenu";
import { Ec2MonitorMenu } from "@/features/agent/components/Ec2MonitorMenu";
import { TodoMenu } from "@/features/todo/components/TodoMenu";
import { JenkinsMenu } from "@/features/jenkins/components/JenkinsMenu";
import { START_ONBOARDING_TOUR_EVENT } from "@/features/onboarding/components/OnboardingTour";
import { TOUR_TARGETS } from "@/features/onboarding/model/tour-targets";

export function ServiceHeader() {
  return (
    <header data-tour={TOUR_TARGETS.teamTools} className="relative z-40 flex h-14 shrink-0 items-center justify-between border-b-2 border-line bg-surface-subtle px-4 sm:px-6">
      <div className="flex min-w-0 items-center gap-2 sm:gap-3">
        <Link
          href="/dashboard"
          className="group flex min-w-0 items-center gap-3 font-mono font-black tracking-[-0.06em]"
          aria-label="WASSUB 대시보드"
        >
        <span className="grid size-8 shrink-0 grid-cols-2 gap-0.5 border-2 border-line bg-surface p-1 shadow-[3px_3px_0_var(--theme-line)] transition-transform group-hover:-translate-y-0.5">
          <span className="bg-accent-bright" />
          <span className="bg-line" />
          <span className="bg-line" />
          <span className="bg-highlight" />
        </span>
        <span className="hidden text-base sm:inline">WASSUB</span>
        </Link>
        <span className="hidden h-6 border-l-2 border-line sm:block" aria-hidden="true" />
        <WorkspaceLinksMenu />
        <JenkinsMenu />
        <Ec2MonitorMenu />
      </div>

      <div className="flex min-w-0 items-center gap-2">
        <MattermostNotificationMenu />
        <TodoMenu />
        <PollMenu />
        <button
          type="button"
          aria-label="튜토리얼 다시 보기"
          title="튜토리얼 다시 보기"
          onClick={() => window.dispatchEvent(new Event(START_ONBOARDING_TOUR_EVENT))}
          className="grid size-9 place-items-center border-2 border-line bg-surface font-mono text-sm font-black shadow-[2px_2px_0_var(--theme-line)] hover:bg-highlight"
        >
          ?
        </button>

        <div className="group relative">
          <button
            type="button"
            aria-haspopup="menu"
            className="flex h-9 max-w-48 items-center gap-2 border-2 border-line bg-surface px-3 font-mono text-xs font-black shadow-[2px_2px_0_var(--theme-line)]"
          >
            <WorkspaceIcon />
            <span className="hidden truncate sm:inline">SSAFY TEAM</span>
            <ChevronDownIcon />
          </button>
          <div
            role="menu"
            aria-label="워크스페이스 선택"
            className="invisible absolute right-0 top-full z-50 mt-2 w-48 border-2 border-line bg-surface p-2 opacity-0 shadow-[4px_4px_0_var(--theme-line)] transition-[opacity,visibility] group-hover:visible group-hover:opacity-100 group-focus-within:visible group-focus-within:opacity-100"
          >
            <button
              type="button"
              role="menuitem"
              className="flex w-full items-center justify-between bg-highlight px-3 py-2 text-left font-mono text-xs font-black"
            >
              SSAFY TEAM
              <span className="size-2 rounded-full bg-success" />
            </button>
          </div>
        </div>

        <Link
          data-tour={TOUR_TARGETS.settings}
          href="/settings"
          aria-label="설정"
          title="설정"
          className="grid size-9 place-items-center border-2 border-line bg-highlight text-content shadow-[2px_2px_0_var(--theme-line)] transition-transform hover:-translate-y-0.5 hover:bg-accent-bright focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent-bright active:translate-x-0.5 active:translate-y-0.5 active:shadow-none"
        >
          <SettingsIcon />
        </Link>
      </div>
    </header>
  );
}

function WorkspaceIcon() {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="size-4 shrink-0">
      <path d="M4 6h16M4 12h16M4 18h16" />
    </svg>
  );
}

function ChevronDownIcon() {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="size-3 shrink-0">
      <path d="m7 10 5 5 5-5" />
    </svg>
  );
}

function SettingsIcon() {
  return (
    <svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" className="size-4">
      <circle cx="12" cy="12" r="3" />
      <path d="M19.4 15a1.7 1.7 0 0 0 .34 1.88l-2.86 2.86A1.7 1.7 0 0 0 15 19.4 1.7 1.7 0 0 0 14 21h-4a1.7 1.7 0 0 0-1-1.6 1.7 1.7 0 0 0-1.88.34l-2.86-2.86A1.7 1.7 0 0 0 4.6 15 1.7 1.7 0 0 0 3 14v-4a1.7 1.7 0 0 0 1.6-1 1.7 1.7 0 0 0-.34-1.88l2.86-2.86A1.7 1.7 0 0 0 9 4.6 1.7 1.7 0 0 0 10 3h4a1.7 1.7 0 0 0 1 1.6 1.7 1.7 0 0 0 1.88-.34l2.86 2.86A1.7 1.7 0 0 0 19.4 9 1.7 1.7 0 0 0 21 10v4a1.7 1.7 0 0 0-1.6 1Z" />
    </svg>
  );
}
