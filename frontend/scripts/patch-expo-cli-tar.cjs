#!/usr/bin/env node
'use strict';

/**
 * tar 8 changed extract() to accept input via options and return a Promise.
 * @expo/cli 54.0.28 still uses the tar 7 streaming API in npm.js, which breaks
 * `expo prebuild` with "extract needs input or file". Patch the installed
 * @expo/cli file to the equivalent tar 8 call. Idempotent.
 */

const fs = require('fs');
const path = require('path');

const target = path.join(
  __dirname,
  '..',
  'node_modules',
  '@expo',
  'cli',
  'build',
  'src',
  'utils',
  'npm.js',
);
const marker = 'input: transformStream';

if (!fs.existsSync(target)) {
  console.warn('[patch-expo-cli-tar] @expo/cli npm.js not found, skipping');
  process.exit(0);
}

const source = fs.readFileSync(target, 'utf8');
if (source.includes(marker)) {
  process.exit(0);
}

const oldBlock = `    const transformStream = new (_stream()).PassThrough();
    transformStream.on('data', (chunk)=>{
        hash.update(chunk);
    });
    await pipeline(stream, transformStream, (0, _tar().extract)({
        cwd,
        filter,
        onentry: (0, _createFileTransform.createEntryResolver)(name),
        strip: strip ?? 1
    }, fileList));
    return hash.digest('hex');`;

const newBlock = `    const transformStream = new (_stream()).PassThrough();
    transformStream.on('data', (chunk)=>{
        hash.update(chunk);
    });
    // jarvis tar 8 compatibility: extract() takes a stream via input and returns a Promise
    const extractPromise = (0, _tar().extract)({
        input: transformStream,
        cwd,
        filter,
        onEntry: (0, _createFileTransform.createEntryResolver)(name),
        strip: strip ?? 1
    }, fileList);
    try {
        await pipeline(stream, transformStream);
    } catch (error) {
        transformStream.destroy(error);
        await extractPromise.catch(()=>{});
        throw error;
    }
    await extractPromise;
    return hash.digest('hex');`;

if (!source.includes(oldBlock)) {
  console.error('[patch-expo-cli-tar] Expected @expo/cli tar extraction block was not found');
  process.exit(1);
}

fs.writeFileSync(target, source.replace(oldBlock, newBlock));
console.log('[patch-expo-cli-tar] Patched @expo/cli tar extraction for tar 8');
