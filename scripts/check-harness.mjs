#!/usr/bin/env node

import { spawnSync } from "node:child_process";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const commands = [
  ["pnpm", ["lint"]],
  ["pnpm", ["typecheck"]],
  ["pnpm", ["build"]],
  ["node", ["scripts/check-docs-drift.mjs"]],
  ["node", ["scripts/check-structure.mjs"]],
];

for (const [command, args] of commands) {
  console.log(`\n>>> ${command} ${args.join(" ")}`);
  const result = spawnSync(command, args, {
    cwd: root,
    shell: process.platform === "win32",
    stdio: "inherit",
  });
  if (result.status !== 0) {
    process.exit(result.status ?? 1);
  }
}

console.log("\nAll frontend Agent checks passed.");

