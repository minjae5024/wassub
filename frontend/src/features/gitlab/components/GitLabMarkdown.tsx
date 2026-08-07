import type { ReactNode } from "react";
import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";

export function GitLabMarkdown({ markdown }: { markdown: string }) {
  return (
    <div className="mt-2 min-w-0 break-words text-xs leading-6 text-content">
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        skipHtml
        components={{
          h1: ({ children }) => <Heading>{children}</Heading>,
          h2: ({ children }) => <Heading>{children}</Heading>,
          h3: ({ children }) => <Heading>{children}</Heading>,
          h4: ({ children }) => <Heading>{children}</Heading>,
          p: ({ children }) => <p className="my-2 first:mt-0 last:mb-0">{children}</p>,
          ul: ({ children }) => <ul className="my-2 list-disc space-y-1 pl-5">{children}</ul>,
          ol: ({ children }) => <ol className="my-2 list-decimal space-y-1 pl-5">{children}</ol>,
          blockquote: ({ children }) => (
            <blockquote className="my-3 border-l-4 border-accent bg-surface-subtle px-3 py-1 text-content-muted">
              {children}
            </blockquote>
          ),
          pre: ({ children }) => (
            <pre className="my-3 overflow-x-auto border border-line bg-surface-subtle p-3 font-mono text-[11px] leading-5 [tab-size:2]">
              {children}
            </pre>
          ),
          code: ({ className, children }) =>
            className ? (
              <code className={`${className} font-mono`}>{children}</code>
            ) : (
              <code className="rounded-sm bg-surface-subtle px-1 py-0.5 font-mono text-[0.9em]">
                {children}
              </code>
            ),
          table: ({ children }) => (
            <div className="my-3 overflow-x-auto">
              <table className="w-full border-collapse border border-line">{children}</table>
            </div>
          ),
          th: ({ children }) => (
            <th className="border border-line bg-surface-subtle px-2 py-1 text-left font-black">
              {children}
            </th>
          ),
          td: ({ children }) => <td className="border border-line px-2 py-1">{children}</td>,
          a: ({ href, children }) =>
            isSafeLink(href) ? (
              <a
                href={href}
                target="_blank"
                rel="noopener noreferrer"
                className="font-bold text-accent underline underline-offset-2 hover:no-underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
              >
                {children}
              </a>
            ) : (
              <span>{children}</span>
            ),
          img: ({ alt }) => <span className="text-content-muted">[이미지: {alt || "설명 없음"}]</span>,
          hr: () => <hr className="my-4 border-line-subtle" />,
        }}
      >
        {markdown}
      </ReactMarkdown>
    </div>
  );
}

function Heading({ children }: { children: ReactNode }) {
  return <h5 className="mb-2 mt-4 font-mono text-sm font-black first:mt-0">{children}</h5>;
}

function isSafeLink(href: string | undefined) {
  if (!href) return false;
  return /^(?:https?:|mailto:)/i.test(href);
}
