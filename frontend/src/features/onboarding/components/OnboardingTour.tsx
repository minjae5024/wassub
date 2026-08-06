"use client";

import { usePathname } from "next/navigation";
import {
  useCallback,
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type CSSProperties,
} from "react";
import {
  getTourTargetSelector,
  TOUR_TARGETS,
  type TourTarget,
} from "@/features/onboarding/model/tour-targets";

export const START_ONBOARDING_TOUR_EVENT = "wassub:start-onboarding-tour";

const TOUR_VERSION = 2;
const TOUR_STORAGE_KEY = "wassub:onboarding-tour-progress";
const LEGACY_TOUR_STORAGE_KEY = "wassub:onboarding-tour-completed:v1";
const SPOTLIGHT_PADDING = 8;
const VIEWPORT_MARGIN = 16;
const POPOVER_GAP = 16;

type TourStep = {
  id: string;
  target: TourTarget;
  eyebrow: string;
  title: string;
  description: string;
};

type TourProgress = {
  version: number;
  status: "in_progress" | "dismissed" | "completed";
  currentStepId: string;
  completedStepIds: string[];
};

type SpotlightRect = {
  top: number;
  left: number;
  width: number;
  height: number;
  right: number;
  bottom: number;
};

type PopoverSize = { width: number; height: number };

const TOUR_STEPS: TourStep[] = [
  {
    id: "dashboard-overview",
    target: TOUR_TARGETS.dashboard,
    eyebrow: "가장 먼저",
    title: "팀의 오늘을 한 화면에서 확인하세요",
    description:
      "연결된 협업 도구의 핵심 정보가 이 대시보드에 모입니다. 각 카드를 누르면 더 자세한 내용을 볼 수 있어요.",
  },
  {
    id: "jira-work",
    target: TOUR_TARGETS.jiraWidget,
    eyebrow: "핵심 업무",
    title: "Jira에서 할 일을 놓치지 마세요",
    description:
      "진행 중인 스프린트와 내 이슈, 마감 일정을 확인하세요. 카드를 선택하면 상태와 상세 정보도 볼 수 있습니다.",
  },
  {
    id: "gitlab-flow",
    target: TOUR_TARGETS.gitlabWidget,
    eyebrow: "개발 흐름",
    title: "GitLab 활동을 빠르게 훑어보세요",
    description:
      "최근 커밋과 Merge Request, 파이프라인 상태를 확인하고 필요한 작업으로 바로 이동할 수 있습니다.",
  },
  {
    id: "notion-documents",
    target: TOUR_TARGETS.notionWidget,
    eyebrow: "팀 문서",
    title: "중요한 Notion 문서에 바로 접근하세요",
    description:
      "팀이 공유한 주요 페이지를 확인하고 문서 상세 내용이나 원본 Notion 페이지로 이동할 수 있습니다.",
  },
  {
    id: "team-tools",
    target: TOUR_TARGETS.teamTools,
    eyebrow: "빠른 협업",
    title: "헤더에서 팀 도구를 빠르게 사용하세요",
    description:
      "팀 링크, Jenkins·EC2 현황, 할 일과 투표 등 자주 쓰는 협업 기능에 어느 화면에서든 접근할 수 있습니다.",
  },
  {
    id: "settings",
    target: TOUR_TARGETS.settings,
    eyebrow: "마지막 단계",
    title: "연동과 화면 설정을 관리하세요",
    description:
      "설정에서 외부 서비스 연동과 계정 정보를 관리할 수 있습니다.",
  },
];

export function OnboardingTour() {
  const pathname = usePathname();
  const [steps, setSteps] = useState<TourStep[]>([]);
  const [isOpen, setIsOpen] = useState(false);
  const [stepIndex, setStepIndex] = useState(0);
  const [spotlight, setSpotlight] = useState<SpotlightRect | null>(null);
  const [popoverSize, setPopoverSize] = useState<PopoverSize>({ width: 368, height: 280 });
  const popoverRef = useRef<HTMLElement>(null);
  const nextButtonRef = useRef<HTMLButtonElement>(null);
  const previousFocusRef = useRef<HTMLElement | null>(null);

  const saveProgress = useCallback(
    (status: TourProgress["status"], index = stepIndex) => {
      const currentStep = steps[index];
      if (!currentStep) return;
      const completedStepIds = steps.slice(0, status === "completed" ? steps.length : index).map((step) => step.id);
      const progress: TourProgress = {
        version: TOUR_VERSION,
        status,
        currentStepId: currentStep.id,
        completedStepIds,
      };
      window.localStorage.setItem(TOUR_STORAGE_KEY, JSON.stringify(progress));
    },
    [stepIndex, steps],
  );

  const closeTour = useCallback(
    (status: TourProgress["status"]) => {
      saveProgress(status);
      setIsOpen(false);
      setSpotlight(null);
      window.requestAnimationFrame(() => previousFocusRef.current?.focus());
    },
    [saveProgress],
  );

  const openTour = useCallback((resume: boolean) => {
    const availableSteps = getAvailableSteps();
    if (availableSteps.length === 0) return;
    const progress = readProgress();
    const resumeIndex = resume && progress?.status === "in_progress"
      ? Math.max(0, availableSteps.findIndex((step) => step.id === progress.currentStepId))
      : 0;
    previousFocusRef.current = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    setSteps(availableSteps);
    setStepIndex(resumeIndex);
    setIsOpen(true);
  }, []);

  const startTour = useCallback(() => {
    if (window.location.pathname !== "/dashboard") {
      window.location.assign("/dashboard?tour=1");
      return;
    }
    openTour(false);
  }, [openTour]);

  useEffect(() => {
    const handleStart = () => startTour();
    window.addEventListener(START_ONBOARDING_TOUR_EVENT, handleStart);

    const requestedByUrl = new URLSearchParams(window.location.search).get("tour") === "1";
    const progress = readProgress();
    const shouldAutoStart = !progress || progress.status === "in_progress";
    let startFrame: number | undefined;
    if (pathname === "/dashboard" && (requestedByUrl || shouldAutoStart)) {
      startFrame = window.requestAnimationFrame(() => openTour(!requestedByUrl));
      if (requestedByUrl) window.history.replaceState(null, "", "/dashboard");
    }

    return () => {
      window.removeEventListener(START_ONBOARDING_TOUR_EVENT, handleStart);
      if (startFrame !== undefined) window.cancelAnimationFrame(startFrame);
    };
  }, [openTour, pathname, startTour]);

  const updateSpotlight = useCallback(() => {
    if (!isOpen) return;
    const step = steps[stepIndex];
    if (!step) return;
    const target = getTargetElement(step);
    if (!target) {
      const nextSteps = steps.filter((candidate) => getTargetElement(candidate));
      if (nextSteps.length === 0) {
        closeTour("dismissed");
        return;
      }
      setSteps(nextSteps);
      setStepIndex((current) => Math.min(current, nextSteps.length - 1));
      return;
    }
    const rect = target.getBoundingClientRect();
    const top = Math.max(0, rect.top - SPOTLIGHT_PADDING);
    const left = Math.max(0, rect.left - SPOTLIGHT_PADDING);
    const right = Math.min(window.innerWidth, rect.right + SPOTLIGHT_PADDING);
    const bottom = Math.min(window.innerHeight, rect.bottom + SPOTLIGHT_PADDING);
    setSpotlight({ top, left, right, bottom, width: right - left, height: bottom - top });
  }, [closeTour, isOpen, stepIndex, steps]);

  useLayoutEffect(() => {
    if (!isOpen) return;
    const step = steps[stepIndex];
    const target = step ? getTargetElement(step) : null;
    const reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    target?.scrollIntoView({ behavior: reduceMotion ? "auto" : "smooth", block: "center", inline: "center" });
    const frame = window.requestAnimationFrame(updateSpotlight);
    const observer = new ResizeObserver(updateSpotlight);
    if (target) observer.observe(target);
    window.addEventListener("resize", updateSpotlight);
    window.addEventListener("scroll", updateSpotlight, true);
    return () => {
      window.cancelAnimationFrame(frame);
      observer.disconnect();
      window.removeEventListener("resize", updateSpotlight);
      window.removeEventListener("scroll", updateSpotlight, true);
    };
  }, [isOpen, stepIndex, steps, updateSpotlight]);

  useLayoutEffect(() => {
    if (!isOpen || !popoverRef.current) return;
    const popover = popoverRef.current;
    const observer = new ResizeObserver(() => {
      const rect = popover.getBoundingClientRect();
      setPopoverSize({ width: rect.width, height: rect.height });
    });
    observer.observe(popover);
    return () => observer.disconnect();
  }, [isOpen]);

  const moveToStep = useCallback(
    (nextIndex: number) => {
      const boundedIndex = Math.max(0, Math.min(nextIndex, steps.length - 1));
      setStepIndex(boundedIndex);
      const step = steps[boundedIndex];
      if (step) {
        const progress: TourProgress = {
          version: TOUR_VERSION,
          status: "in_progress",
          currentStepId: step.id,
          completedStepIds: steps.slice(0, boundedIndex).map((item) => item.id),
        };
        window.localStorage.setItem(TOUR_STORAGE_KEY, JSON.stringify(progress));
      }
    },
    [steps],
  );

  useEffect(() => {
    if (!isOpen) return;
    nextButtonRef.current?.focus();
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        closeTour("dismissed");
      } else if (event.key === "ArrowLeft" && stepIndex > 0) {
        moveToStep(stepIndex - 1);
      } else if (event.key === "ArrowRight") {
        if (stepIndex === steps.length - 1) closeTour("completed");
        else moveToStep(stepIndex + 1);
      } else if (event.key === "Tab") {
        trapFocus(event, popoverRef.current);
      }
    };
    document.addEventListener("keydown", handleKeyDown);
    return () => document.removeEventListener("keydown", handleKeyDown);
  }, [closeTour, isOpen, moveToStep, stepIndex, steps.length]);

  if (!isOpen || steps.length === 0) return null;

  const step = steps[stepIndex];
  const isLastStep = stepIndex === steps.length - 1;
  const popoverStyle = getPopoverStyle(spotlight, popoverSize);

  return (
    <div className="fixed inset-0 z-[100]" aria-live="polite">
      {spotlight ? <SpotlightOverlay rect={spotlight} /> : <div className="absolute inset-0 bg-black/70" />}
      {spotlight ? (
        <>
          <div aria-hidden="true" className="fixed" style={{ top: spotlight.top, left: spotlight.left, width: spotlight.width, height: spotlight.height }} />
          <div
            aria-hidden="true"
            className="pointer-events-none fixed rounded-sm border-[3px] border-highlight shadow-[0_0_0_2px_var(--theme-line),0_0_28px_var(--theme-highlight)]"
            style={{ top: spotlight.top, left: spotlight.left, width: spotlight.width, height: spotlight.height }}
          />
        </>
      ) : null}

      <section
        ref={popoverRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby="onboarding-tour-title"
        aria-describedby="onboarding-tour-description"
        className="fixed max-h-[calc(100dvh-2rem)] w-[min(23rem,calc(100vw-2rem))] overflow-y-auto border-2 border-line bg-surface p-5 text-content shadow-[7px_7px_0_var(--theme-highlight)] max-sm:bottom-4 max-sm:left-4 max-sm:top-auto max-sm:transform-none"
        style={popoverStyle}
      >
        <div className="flex items-start justify-between gap-4">
          <div>
            <p className="font-mono text-[10px] font-black uppercase tracking-[0.16em] text-accent">{step.eyebrow}</p>
            <h2 id="onboarding-tour-title" className="mt-1 font-mono text-lg font-black leading-snug">{step.title}</h2>
          </div>
          <button type="button" onClick={() => closeTour("dismissed")} aria-label="튜토리얼 닫기" className="-mr-2 -mt-2 grid size-8 shrink-0 place-items-center text-xl font-black hover:bg-surface-subtle focus-visible:outline-2 focus-visible:outline-accent">×</button>
        </div>
        <p id="onboarding-tour-description" className="mt-3 text-sm leading-6 text-content-muted">{step.description}</p>

        <div className="mt-5 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <span className="font-mono text-xs font-black text-content-subtle">{stepIndex + 1} / {steps.length}</span>
            <button type="button" onClick={() => closeTour("in_progress")} className="text-xs font-bold text-content-muted underline-offset-4 hover:underline">나중에 보기</button>
          </div>
          <div className="flex gap-2">
            <button type="button" disabled={stepIndex === 0} onClick={() => moveToStep(stepIndex - 1)} className="border-2 border-line bg-surface px-3 py-2 font-mono text-xs font-black disabled:cursor-not-allowed disabled:opacity-35">이전</button>
            <button ref={nextButtonRef} type="button" onClick={() => isLastStep ? closeTour("completed") : moveToStep(stepIndex + 1)} className="border-2 border-line bg-highlight px-4 py-2 font-mono text-xs font-black shadow-[2px_2px_0_var(--theme-line)] active:translate-x-0.5 active:translate-y-0.5 active:shadow-none">{isLastStep ? "완료" : "다음"}</button>
          </div>
        </div>
      </section>
    </div>
  );
}

function getAvailableSteps() {
  return TOUR_STEPS.filter((step) => getTargetElement(step));
}

function getTargetElement(step: TourStep) {
  return document.querySelector<HTMLElement>(getTourTargetSelector(step.target));
}

function readProgress(): TourProgress | null {
  try {
    const stored = window.localStorage.getItem(TOUR_STORAGE_KEY);
    if (stored) {
      const parsed = JSON.parse(stored) as Partial<TourProgress>;
      if (
        parsed.version === TOUR_VERSION &&
        (parsed.status === "in_progress" || parsed.status === "dismissed" || parsed.status === "completed") &&
        typeof parsed.currentStepId === "string" &&
        Array.isArray(parsed.completedStepIds)
      ) {
        return parsed as TourProgress;
      }
    }
    if (window.localStorage.getItem(LEGACY_TOUR_STORAGE_KEY) === "true") {
      return {
        version: TOUR_VERSION,
        status: "completed",
        currentStepId: TOUR_STEPS.at(-1)?.id ?? "settings",
        completedStepIds: TOUR_STEPS.map((step) => step.id),
      };
    }
  } catch {
    return null;
  }
  return null;
}

function trapFocus(event: KeyboardEvent, container: HTMLElement | null) {
  if (!container) return;
  const focusable = Array.from(
    container.querySelectorAll<HTMLElement>('button:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])'),
  );
  if (focusable.length === 0) return;
  const first = focusable[0];
  const last = focusable.at(-1)!;
  if (event.shiftKey && document.activeElement === first) {
    event.preventDefault();
    last.focus();
  } else if (!event.shiftKey && document.activeElement === last) {
    event.preventDefault();
    first.focus();
  }
}

function SpotlightOverlay({ rect }: { rect: SpotlightRect }) {
  const overlayClass = "fixed bg-black/70";
  return (
    <div aria-hidden="true">
      <div className={overlayClass} style={{ inset: `0 0 auto 0`, height: rect.top }} />
      <div className={overlayClass} style={{ top: rect.top, left: 0, width: rect.left, height: rect.height }} />
      <div className={overlayClass} style={{ top: rect.top, left: rect.right, right: 0, height: rect.height }} />
      <div className={overlayClass} style={{ inset: `${rect.bottom}px 0 0 0` }} />
    </div>
  );
}

function getPopoverStyle(rect: SpotlightRect | null, size: PopoverSize): CSSProperties {
  if (typeof window === "undefined" || window.innerWidth < 640) return {};
  if (!rect) return { left: "50%", top: "50%", transform: "translate(-50%, -50%)" };

  const maxLeft = Math.max(VIEWPORT_MARGIN, window.innerWidth - size.width - VIEWPORT_MARGIN);
  const maxTop = Math.max(VIEWPORT_MARGIN, window.innerHeight - size.height - VIEWPORT_MARGIN);

  const placements = [
    { top: rect.bottom + POPOVER_GAP, left: rect.left + rect.width / 2 - size.width / 2, fits: window.innerHeight - rect.bottom >= size.height + POPOVER_GAP },
    { top: rect.top - size.height - POPOVER_GAP, left: rect.left + rect.width / 2 - size.width / 2, fits: rect.top >= size.height + POPOVER_GAP },
    { top: rect.top + rect.height / 2 - size.height / 2, left: rect.right + POPOVER_GAP, fits: window.innerWidth - rect.right >= size.width + POPOVER_GAP },
    { top: rect.top + rect.height / 2 - size.height / 2, left: rect.left - size.width - POPOVER_GAP, fits: rect.left >= size.width + POPOVER_GAP },
  ];
  const placement = placements.find((item) => item.fits) ?? placements[0];
  return {
    top: clamp(placement.top, VIEWPORT_MARGIN, maxTop),
    left: clamp(placement.left, VIEWPORT_MARGIN, maxLeft),
  };
}

function clamp(value: number, min: number, max: number) {
  return Math.min(max, Math.max(min, value));
}
