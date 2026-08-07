#!/usr/bin/env node

import { access, readFile, readdir } from "node:fs/promises";
import { dirname, isAbsolute, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const docs = [];
const ignoredPrefixes = [
  "http:",
  "https:",
  "mailto:",
  "#",
  "feature/",
  "fix/",
  "chore/",
  "refactor/",
  "views/",
  "/gitlab/",
];
const optional = new Set([
  ".next/",
  "build/",
  "coverage/",
  "node_modules/",
  "out/",
  "next/font",
  "server/",
  "src/components/",
  "src/features/",
  "src/features/<service>/",
  "src/features/<service>/api/",
  "src/lib/api/",
  "src/components/ui/",
  "src/app/(auth)/",
  "src/app/(service)/",
  "src/types/",
  "pnpm test",
]);

async function collectMarkdown(directory) {
  for (const entry of await readdir(directory, { withFileTypes: true })) {
    const path = join(directory, entry.name);
    if (entry.isDirectory()) {
      await collectMarkdown(path);
    } else if (entry.name.endsWith(".md")) {
      docs.push(path);
    }
  }
}

for (const name of ["README.md", "AGENTS.md"]) {
  try {
    await access(join(root, name));
    docs.push(join(root, name));
  } catch {}
}
await collectMarkdown(join(root, "docs"));

function candidates(text) {
  const values = [];
  for (const match of text.matchAll(/(?<!!)\[[^\]\n]+\]\(([^)\n]+)\)/g)) {
    values.push(match[1].trim().split(/\s+/)[0]);
  }
  for (const match of text.matchAll(/`([^`\n]+)`/g)) {
    values.push(match[1].trim());
  }
  return values;
}

function looksLikePath(value) {
  if (
    !value ||
    value.includes("*") ||
    value.includes("...") ||
    value.includes("{{") ||
    value.includes("}}") ||
    /<[^>]+>/.test(value) ||
    ignoredPrefixes.some((prefix) => value.startsWith(prefix)) ||
    optional.has(value)
  ) {
    return false;
  }
  if (value.includes(" ") || /^[a-z]+$/i.test(value)) {
    return false;
  }
  return value.includes("/") || /\.(md|json|ts|tsx|mjs)$/.test(value);
}

const missing = [];
for (const doc of docs) {
  const text = await readFile(doc, "utf8");
  for (const value of candidates(text)) {
    if (!looksLikePath(value)) {
      continue;
    }
    const clean = value.replace(/^\.?\//, "");
    const paths = [
      isAbsolute(clean) ? clean : resolve(root, clean),
      resolve(dirname(doc), clean),
    ];
    let exists = false;
    for (const path of paths) {
      try {
        await access(path);
        exists = true;
        break;
      } catch {}
    }
    if (!exists) {
      missing.push(`${doc.slice(root.length + 1)}: ${value}`);
    }
  }
}

for (const item of [...new Set(missing)].sort()) {
  console.error(`Missing referenced path in ${item}`);
}

process.exitCode = missing.length > 0 ? 1 : 0;
