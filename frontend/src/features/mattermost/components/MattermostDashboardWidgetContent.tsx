"use client";

import { NoticeList } from "@/features/mattermost/components/NoticeList";

const WIDGET_PREVIEW_LIMIT = 4;

/**
 * 대시보드 Mattermost 위젯(compact 슬롯). 최근 공지를 보여주고, 카드 클릭 시 상세 모달을 연다.
 * 공지가 없으면 안내 문구만 표시한다.
 */
export function MattermostDashboardWidgetContent() {
  return (
    <div className="mt-9 border-t-2 border-line pt-5">
      <p className="font-mono text-[10px] font-black tracking-[0.16em] text-content-muted">
        최근 공지
      </p>
      <div className="mt-3">
        <NoticeList
          limit={WIDGET_PREVIEW_LIMIT}
          emptyState={
            <p className="py-2 text-sm font-bold text-content-muted">
              아직 도착한 공지가 없습니다.
            </p>
          }
        />
      </div>
    </div>
  );
}
