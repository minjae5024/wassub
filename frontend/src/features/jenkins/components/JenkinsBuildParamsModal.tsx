"use client";

import { useEffect, useState } from "react";
import type { JenkinsJobParameter } from "@/features/jenkins/api/jenkins-api";
import { buildJenkinsJob } from "@/features/jenkins/api/jenkins-api";
import { jenkinsErrorMessage } from "@/features/jenkins/hooks/use-jenkins-jobs";
import {
  parameterControl,
  toJobDisplayName,
} from "@/features/jenkins/model/jenkins-build";

export function JenkinsBuildParamsModal({
  workspaceId,
  jobName,
  parameters,
  onClose,
  onRequested,
}: {
  workspaceId: number;
  jobName: string;
  parameters: JenkinsJobParameter[];
  onClose: () => void;
  onRequested: () => void;
}) {
  const [values, setValues] = useState<Record<string, string>>({});
  const [isSending, setIsSending] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    const close = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      event.stopPropagation();
      onClose();
    };
    document.addEventListener("keydown", close, true);
    return () => document.removeEventListener("keydown", close, true);
  }, [onClose]);

  const submit = async (event: React.FormEvent) => {
    event.preventDefault();
    setIsSending(true);
    setError("");
    try {
      // Why 빈 값을 빼는가: 정의에 있는데 보내지 않은 파라미터는 Jenkins 가 기본값으로 채운다.
      // 빈 문자열을 보내면 기본값이 아니라 "빈 값"이 적용된다.
      const filled = Object.fromEntries(
        Object.entries(values).filter(([, value]) => value !== ""),
      );
      await buildJenkinsJob(workspaceId, jobName, filled);
      onRequested();
    } catch (cause) {
      setError(jenkinsErrorMessage(cause));
      setIsSending(false);
    }
  };

  return (
    <div
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
      className="fixed inset-0 z-[80] grid place-items-center bg-overlay p-4"
    >
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="jenkins-params-title"
        className="max-h-[85vh] w-full max-w-md overflow-y-auto border-2 border-line bg-canvas p-5 shadow-[7px_7px_0_var(--theme-line)]"
      >
        <h2 id="jenkins-params-title" className="font-mono text-lg font-black">
          빌드 파라미터
        </h2>
        <p
          className="mt-1 truncate text-xs text-content-muted"
          title={toJobDisplayName(jobName)}
        >
          {toJobDisplayName(jobName)}
        </p>

        <form onSubmit={(event) => void submit(event)} className="mt-4 space-y-4">
          {parameters.map((parameter) => (
            <ParameterField
              key={parameter.name}
              parameter={parameter}
              value={values[parameter.name] ?? ""}
              onChange={(value) =>
                setValues((current) => ({ ...current, [parameter.name]: value }))
              }
            />
          ))}

          <p className="border-2 border-line bg-surface-subtle px-3 py-2 text-xs text-content-muted">
            미입력 시 디폴트 값이 적용됩니다.
          </p>

          {error ? (
            <p role="alert" className="text-xs font-bold text-danger-content">
              {error}
            </p>
          ) : null}

          <div className="flex justify-end gap-2">
            <button
              type="button"
              onClick={onClose}
              className="border-2 border-line px-4 py-2 font-mono text-xs font-black hover:bg-highlight"
            >
              취소
            </button>
            <button
              type="submit"
              disabled={isSending}
              className="border-2 border-line bg-highlight px-4 py-2 font-mono text-xs font-black shadow-[2px_2px_0_var(--theme-line)] hover:bg-accent-bright disabled:cursor-not-allowed disabled:opacity-60"
            >
              {isSending ? "요청 중..." : "빌드 실행"}
            </button>
          </div>
        </form>
      </section>
    </div>
  );
}

function ParameterField({
  parameter,
  value,
  onChange,
}: {
  parameter: JenkinsJobParameter;
  value: string;
  onChange: (value: string) => void;
}) {
  const control = parameterControl(parameter);
  const inputId = `jenkins-param-${parameter.name}`;
  const describedBy = parameter.description ? `${inputId}-desc` : undefined;

  return (
    <div>
      <label htmlFor={inputId} className="block font-mono text-xs font-black">
        {parameter.name}
      </label>
      {parameter.description ? (
        <p id={describedBy} className="mt-0.5 text-[11px] text-content-muted">
          {parameter.description}
        </p>
      ) : null}

      <div className="mt-1.5">
        {control === "choice" ? (
          <select
            id={inputId}
            aria-describedby={describedBy}
            value={value}
            onChange={(event) => onChange(event.target.value)}
            className="w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent"
          >
            {/* 선택지 밖 값은 서버가 400 이다. 드롭다운으로 제한해 예방한다. */}
            <option value="">기본값 ({parameter.defaultValue ?? "없음"})</option>
            {parameter.choices?.map((choice) => (
              <option key={choice} value={choice}>
                {choice}
              </option>
            ))}
          </select>
        ) : null}

        {control === "boolean" ? (
          <select
            id={inputId}
            aria-describedby={describedBy}
            value={value}
            onChange={(event) => onChange(event.target.value)}
            className="w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent"
          >
            {/* Why 체크박스가 아닌가: 체크박스는 "미입력"을 표현할 수 없어 기본값 위임이 불가능하다. */}
            <option value="">기본값 ({parameter.defaultValue ?? "없음"})</option>
            <option value="true">true</option>
            <option value="false">false</option>
          </select>
        ) : null}

        {control === "text" ? (
          <input
            id={inputId}
            aria-describedby={describedBy}
            value={value}
            placeholder={parameter.defaultValue ?? ""}
            onChange={(event) => onChange(event.target.value)}
            className="w-full border-2 border-line bg-surface px-3 py-2 text-sm outline-none focus:border-accent"
          />
        ) : null}
      </div>
    </div>
  );
}
