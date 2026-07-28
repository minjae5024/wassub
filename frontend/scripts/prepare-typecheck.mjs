#!/usr/bin/env node

import { rm } from "node:fs/promises";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const generatedTypePaths = [
  join(root, ".next", "types"),
  join(root, ".next", "dev", "types"),
  join(root, "tsconfig.tsbuildinfo"),
];

await Promise.all(
  generatedTypePaths.map((path) =>
    rm(path, {
      force: true,
      recursive: true,
    }),
  ),
);
