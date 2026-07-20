#!/usr/bin/env node

import { readFile, readdir } from "node:fs/promises";
import { dirname, join, relative } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const rules = JSON.parse(
  await readFile(join(root, ".harness", "structure-rules.json"), "utf8"),
);
const ignored = new Set(rules.ignoredDirectories);
const forbidden = [
  /^temp_/,
  /_new\.[^.]+$/,
  /_old\.[^.]+$/,
  /_backup\.[^.]+$/,
  /_fix\.[^.]+$/,
  /\.bak$/,
];
const violations = [];

async function walk(directory) {
  for (const entry of await readdir(directory, { withFileTypes: true })) {
    if (entry.isDirectory() && ignored.has(entry.name)) {
      continue;
    }

    const path = join(directory, entry.name);
    if (entry.isDirectory()) {
      await walk(path);
    } else if (forbidden.some((pattern) => pattern.test(entry.name))) {
      violations.push(relative(root, path));
    }
  }
}

await walk(root);

for (const path of violations.sort()) {
  console.error(`Forbidden drift-prone file: ${path}`);
}

process.exitCode = violations.length > 0 ? 1 : 0;

