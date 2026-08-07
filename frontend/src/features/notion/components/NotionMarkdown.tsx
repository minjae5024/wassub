import type { ReactNode } from "react";
import ReactMarkdown from "react-markdown";
import rehypeRaw from "rehype-raw";
import rehypeSanitize, { defaultSchema } from "rehype-sanitize";
import remarkGfm from "remark-gfm";

function normalizeNotionMarkdown(markdown: string) {
  return markdown
    .replace(/\r\n?/g, "\n")
    // Notion places Markdown directly inside raw HTML details blocks. A blank
    // line is required for remark to leave the HTML block and parse its body.
    .replace(/(<details\b[^>]*>)[ \t]*\n?/gi, "$1\n")
    .replace(/(<summary\b[^>]*>[\s\S]*?<\/summary>)[ \t]*\n?/gi, "$1\n\n")
    .replace(/[ \t]*<\/details>/gi, "\n\n</details>")
    // A tab before a fence turns it into indented code instead of a fenced
    // code block. Notion can emit this indentation inside toggle blocks.
    .replace(/^[\t ]+(`{3,}|~{3,})/gm, "$1")
    .replace(/<page\s+url="([^"]+)"[^>]*>([\s\S]*?)<\/page>/gi, "\n\n[$2]($1)\n\n")
    .replace(/<database\s+url="([^"]+)"[^>]*>([\s\S]*?)<\/database>/gi, "\n\n**데이터베이스:** [$2]($1)\n\n")
    .replace(/<file\s+src="([^"]*)"[^>]*><\/file>/gi, (_match, source: string) => {
      const decoded = safeDecode(source);
      const name = decoded.split(":").at(-1)?.replace(/["}]+$/g, "") || "첨부 파일";
      return `\n\n> 📎 ${name} — 첨부 파일은 Notion 원문에서 확인해 주세요.\n\n`;
    })
    .replace(/<empty-block\s*\/>/gi, "\n\n")
    .replace(/\n{3,}/g, "\n\n");
}

function safeDecode(value: string) {
  try {
    return decodeURIComponent(value);
  } catch {
    return value;
  }
}

export function NotionMarkdown({ markdown }: { markdown: string }) {
  return (
    <article className="space-y-4 text-sm leading-7">
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        rehypePlugins={[rehypeRaw, [rehypeSanitize, defaultSchema]]}
        components={{
          h1: ({ children }) => <h1 className="mt-8 font-mono text-2xl font-black first:mt-0">{children}</h1>,
          h2: ({ children }) => <h2 className="mt-7 border-b-2 border-line pb-2 font-mono text-xl font-black">{children}</h2>,
          h3: ({ children }) => <h3 className="mt-6 font-mono text-lg font-black">{children}</h3>,
          ul: ({ children }) => <ul className="list-disc space-y-1 pl-6">{children}</ul>,
          ol: ({ children }) => <ol className="list-decimal space-y-1 pl-6">{children}</ol>,
          blockquote: ({ children }) => <blockquote className="border-l-4 border-accent bg-surface-subtle px-4 py-2 text-content-muted">{children}</blockquote>,
          pre: ({ children }) => <CodeBlock>{children}</CodeBlock>,
          code: ({ className, children }) => className?.startsWith("language-")
            ? <code className={`${className} font-mono text-[13px] leading-6 text-content`}>{children}</code>
            : <code className="rounded-sm bg-surface-subtle px-1.5 py-0.5 font-mono text-[0.9em]">{children}</code>,
          table: ({ children }) => <div className="overflow-x-auto"><table className="w-full border-collapse border-2 border-line">{children}</table></div>,
          th: ({ children }) => <th className="border border-line bg-surface-subtle px-3 py-2 text-left font-black">{children}</th>,
          td: ({ children }) => <td className="border border-line px-3 py-2">{children}</td>,
          a: ({ href, children }) => isSafeLink(href)
            ? <a href={href} target="_blank" rel="noopener noreferrer" className="break-words font-bold text-accent underline underline-offset-2 hover:no-underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent">{children}</a>
            : <span>{children}</span>,
        }}
      >
        {normalizeNotionMarkdown(markdown)}
      </ReactMarkdown>
    </article>
  );
}

function CodeBlock({ children }: { children: ReactNode }) {
  const language = getCodeLanguage(children);

  return (
    <div className="my-5 overflow-hidden border-2 border-line bg-surface-subtle shadow-[3px_3px_0_var(--theme-line)]">
      {language ? (
        <div className="border-b-2 border-line px-3 py-1 font-mono text-[10px] font-black uppercase tracking-wider text-content-muted">
          {language}
        </div>
      ) : null}
      <pre className="overflow-x-auto p-4 text-left [tab-size:2]">{children}</pre>
    </div>
  );
}

function getCodeLanguage(children: ReactNode) {
  if (!children || typeof children !== "object" || !("props" in children)) return null;
  const props = children.props as { className?: unknown };
  if (typeof props.className !== "string") return null;
  return props.className.match(/(?:^|\s)language-([^\s]+)/)?.[1] ?? null;
}

function isSafeLink(href: string | undefined) {
  if (!href) return false;
  return /^(?:https?:|mailto:)/i.test(href);
}
