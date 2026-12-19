#!/usr/bin/env node
'use strict';

/**
 * image-size 2.x only accepts Buffer/Uint8Array views, while Metro's asset
 * transformer passes a file path string to get image dimensions. Restore
 * file-path input support in image-size's View.from for both CJS and ESM
 * builds. Idempotent.
 */

const fs = require('fs');
const path = require('path');

const targets = [
  {
    file: path.join(__dirname, '..', 'node_modules', 'image-size', 'dist', 'cjs', 'types', 'view.js'),
    importLine: "const fs = require('node:fs');\n",
    importAfter: '"use strict";\n',
  },
  {
    file: path.join(__dirname, '..', 'node_modules', 'image-size', 'dist', 'esm', 'types', 'view.js'),
    importLine: "import fs from 'node:fs';\n",
    importAfter: '',
  },
];

const marker = 'readFileSync(input)';
const oldBlock = `    static from(input) {
        return new View(input.buffer, input.byteOffset, input.length);
    }`;
const newBlock = `    static from(input) {
        if (typeof input === 'string') {
            input = fs.readFileSync(input);
        }
        return new View(input.buffer, input.byteOffset, input.length);
    }`;

let patched = 0;
for (const target of targets) {
  if (!fs.existsSync(target.file)) {
    console.warn(`[patch-metro-image-size] ${target.file} not found, skipping`);
    continue;
  }
  const source = fs.readFileSync(target.file, 'utf8');
  if (source.includes(marker)) {
    continue;
  }
  if (!source.includes(oldBlock)) {
    console.error(`[patch-metro-image-size] Expected View.from block not found in ${target.file}`);
    process.exit(1);
  }
  let updated = source.replace(oldBlock, newBlock);
  if (!updated.includes("node:fs")) {
    const anchor = target.importAfter;
    if (anchor && updated.includes(anchor)) {
      updated = updated.replace(anchor, anchor + target.importLine);
    } else {
      updated = target.importLine + updated;
    }
  }
  fs.writeFileSync(target.file, updated);
  patched += 1;
}
if (patched > 0) {
  console.log('[patch-metro-image-size] Patched image-size file-path compatibility');
}
