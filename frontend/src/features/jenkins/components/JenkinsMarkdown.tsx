import ReactMarkdown from "react-markdown";
import rehypeSanitize, { defaultSchema } from "rehype-sanitize";
import remarkGfm from "remark-gfm";

/**
 * AI 분석 본문 렌더러.
 *
 * Why rehypeRaw 를 쓰지 않는가: 본문은 LLM 이 임의의 빌드 로그를 읽고 만든 문자열이다. 원시 HTML 을
 * 허용할 이유가 없다. react-markdown 은 rehypeRaw 없이는 HTML 을 이스케이프하며, sanitize 는 방어를
 * 한 겹 더 둔 것이다.
 *
 * Why NotionMarkdown 을 재사용하지 않는가: 그쪽은 Notion 이 내보내는 details/summary·file 태그 정규화가
 * 들어 있어 이 용도에 불필요하고, 다른 feature 의 파일이다.
 *
 * 실측 문법 범위: `##`·`###` 헤딩, `**bold**`, `` `code` ``, 목록.
 */
export function JenkinsMarkdown({ markdown }: { markdown: string }) {
  return (
    <div className="space-y-3 text-sm leading-6">
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        rehypePlugins={[[rehypeSanitize, defaultSchema]]}
        components={{
          h1: ({ children }) => (
            <h4 className="mt-4 font-mono text-base font-black first:mt-0">{children}</h4>
          ),
          h2: ({ children }) => (
            <h4 className="mt-4 border-b-2 border-line pb-1 font-mono text-sm font-black first:mt-0">
              {children}
            </h4>
          ),
          h3: ({ children }) => (
            <h5 className="mt-3 font-mono text-sm font-black first:mt-0">{children}</h5>
          ),
          p: ({ children }) => <p className="break-words">{children}</p>,
          ul: ({ children }) => <ul className="list-disc space-y-1 pl-5">{children}</ul>,
          ol: ({ children }) => <ol className="list-decimal space-y-1 pl-5">{children}</ol>,
          strong: ({ children }) => <strong className="font-black">{children}</strong>,
          code: ({ children }) => (
            <code className="break-words rounded-sm bg-surface-subtle px-1.5 py-0.5 font-mono text-[0.9em]">
              {children}
            </code>
          ),
          pre: ({ children }) => (
            <pre className="overflow-x-auto border-2 border-line bg-surface-subtle p-3 font-mono text-xs">
              {children}
            </pre>
          ),
          a: ({ href, children }) =>
            href && /^https?:/i.test(href) ? (
              <a
                href={href}
                target="_blank"
                rel="noopener noreferrer"
                className="break-words font-bold text-accent underline underline-offset-2"
              >
                {children}
              </a>
            ) : (
              <span>{children}</span>
            ),
        }}
      >
        {markdown}
      </ReactMarkdown>
    </div>
  );
}
