import type { JenkinsBuildAnalysis } from "@/features/jenkins/api/jenkins-api";
import { JenkinsMarkdown } from "@/features/jenkins/components/JenkinsMarkdown";
import {
  analysisFacts,
  analysisPhase,
} from "@/features/jenkins/model/jenkins-build";

export function JenkinsAnalysisPanel({
  analysis,
  onRequest,
}: {
  analysis: JenkinsBuildAnalysis | null;
  onRequest: () => void;
}) {
  const phase = analysisPhase(analysis);

  return (
    <section className="mt-5 border-t-2 border-line pt-4">
      <div className="flex items-center justify-between gap-3">
        <h3 className="font-mono text-sm font-black">AI 로그 분석</h3>
        {phase === "idle" ? (
          <button
            type="button"
            onClick={onRequest}
            className="shrink-0 border-2 border-line bg-highlight px-3 py-1.5 font-mono text-xs font-black shadow-[2px_2px_0_var(--theme-line)] hover:bg-accent-bright focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
          >
            AI 요약
          </button>
        ) : null}
        {phase === "failed" ? (
          <button
            type="button"
            onClick={onRequest}
            className="shrink-0 border-2 border-line px-3 py-1.5 font-mono text-xs font-black hover:bg-highlight focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
          >
            다시 분석 요청
          </button>
        ) : null}
      </div>

      {phase === "idle" ? (
        <p className="mt-2 text-xs text-content-muted">
          실패 원인을 AI가 요약해 줍니다. 전송 전에 어떤 내용이 전송되는지 확인할 수 있습니다.
        </p>
      ) : null}

      {phase === "running" ? (
        <p
          role="status"
          className="mt-3 border-2 border-line bg-surface-subtle px-3 py-4 text-center text-sm text-content-muted"
        >
          AI가 로그를 분석 중입니다. 잠시만 기다려주세요.
        </p>
      ) : null}

      {phase === "failed" && analysis ? (
        <div className="mt-3 border-2 border-line bg-danger-surface px-3 py-2">
          <p role="alert" className="text-xs font-bold text-danger-content">
            분석에 실패했습니다.
            {analysis.errorCode ? (
              <code className="ml-1 font-mono">{analysis.errorCode}</code>
            ) : null}
          </p>
          {analysis.skipReason ? (
            <p className="mt-1 text-xs text-danger-content">{analysis.skipReason}</p>
          ) : null}
        </div>
      ) : null}

      {phase === "done" && analysis ? (
        <AnalysisResult analysis={analysis} />
      ) : null}
    </section>
  );
}

function AnalysisResult({ analysis }: { analysis: JenkinsBuildAnalysis }) {
  const facts = analysisFacts(analysis.data);

  return (
    <div className="mt-3">
      {facts.length > 0 ? (
        <dl className="mb-4 space-y-2 border-2 border-line bg-surface-subtle p-3">
          {facts.map((fact) => (
            <div key={fact.label} className="grid grid-cols-[4.5rem_1fr] gap-2 text-xs">
              <dt className="font-mono font-black text-content-muted">{fact.label}</dt>
              <dd className="min-w-0 break-words">{fact.value}</dd>
            </div>
          ))}
        </dl>
      ) : null}

      {analysis.markdown ? (
        <JenkinsMarkdown markdown={analysis.markdown} />
      ) : (
        // Why: status 는 결과 있음인데 본문이 비어 오는 경우가 실제로 있다(백엔드가 jsonb 를
        // 되읽어 모양이 어긋나면 비운다). 빈 화면을 남기지 않는다.
        <p className="text-xs text-content-muted">분석 본문이 비어 있습니다.</p>
      )}
    </div>
  );
}
