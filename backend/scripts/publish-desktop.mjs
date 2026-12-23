#!/usr/bin/env node
// Puts installers where people download them, and checks what comes back.
//
//   npm --prefix backend run publish:desktop -- <folder>            for everyone
//   npm --prefix backend run publish:desktop -- <folder> --local    against `npm --prefix backend run dev:downloads`
//
// <folder> is what `./gradlew :desktop:release` leaves in desktop/build/release, or an unpacked artifact of the Desktop
// workflow. A version that is out is never replaced: someone may have checked its checksum already. Raise the version.
// Telling computers about it is a step of its own, on the dashboard, once the website has it too.
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const backend = join(dirname(fileURLToPath(import.meta.url)), '..');
const args = process.argv.slice(2);
const local = args.includes('--local');
const folder = args.find((arg) => !arg.startsWith('--'));
const BASE = local ? 'http://127.0.0.1:8790' : 'https://enablit-downloads.pratham07work.workers.dev';
const BUCKET = 'enablit-installers';
const NAMES = {
  macos: (version) => `Enablit-${version}-mac-arm64.dmg`,
  windows: (version) => `Enablit-${version}-windows-x64.msi`,
};

const stop = (why) => {
  console.error(`Stopped: ${why}`);
  process.exit(1);
};
const sha256 = (bytes) => createHash('sha256').update(bytes).digest('hex');

if (!folder) stop('name the folder with the installers, for example desktop/build/release');
// npm runs this in backend/, while the folder is typed where npm was started.
const from = resolve(process.env.INIT_CWD ?? process.cwd(), folder);
if (!existsSync(from)) stop(`${from} isn't there`);
const records = readdirSync(from).filter((name) => /^release-(macos|windows)\.json$/.test(name));
if (!records.length) stop(`there is no release-macos.json or release-windows.json in ${from}`);

/** What is on the disk must be what its record says, before anything leaves this computer. */
const releases = records.map((record) => {
  const release = JSON.parse(readFileSync(join(from, record), 'utf8'));
  if (!/^[1-9]\d{0,2}\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,4})$/.test(release.version)) stop(`${record}: ${release.version} is not a version`);
  if (release.file !== NAMES[release.platform]?.(release.version)) stop(`${record}: ${release.file} isn't offered (Apple silicon Macs and 64-bit Windows only)`);
  const path = join(from, release.file);
  if (!existsSync(path)) stop(`${release.file} is missing`);
  const bytes = readFileSync(path);
  if (bytes.length !== release.bytes || sha256(bytes) !== release.sha256) stop(`${release.file} is not the file its record describes`);
  if (readFileSync(`${path}.sha256`, 'utf8') !== `${release.sha256}  ${release.file}\n`) stop(`${release.file}.sha256 says something else`);
  return { ...release, path };
});

async function ask(name) {
  const res = await fetch(`${BASE}/${name}`, { cache: 'no-store', signal: AbortSignal.timeout(300_000) }).catch((error) => stop(`the download service doesn't answer (${error.cause?.code ?? error.name})`));
  if (res.status === 404) return null;
  if (res.status !== 200) stop(`the download service answered ${res.status} for ${name}`);
  return Buffer.from(await res.arrayBuffer());
}
const put = (name, path, type) =>
  execFileSync('npx', ['wrangler', 'r2', 'object', 'put', `${BUCKET}/${name}`, '--file', path, '--content-type', type, '-c', 'wrangler.downloads.jsonc', ...(local ? ['--local', '--persist-to', process.env.PERSIST_TO ?? '.wrangler/state'] : ['--remote'])], {
    cwd: backend,
    env: { ...process.env, WRANGLER_HIDE_BANNER: 'true' },
    stdio: ['ignore', 'ignore', 'inherit'],
  });

for (const { file, path, version, platform, sha256: sum } of releases) {
  const there = await ask(file);
  if (there && sha256(there) !== sum) stop(`${file} is already published, and it is another file. Raise enablit.desktop.version and build again.`);
  if (there) console.log(`${file} is there already, and it is this one.`);
  else {
    console.log(`Sending ${file} (${(statSync(path).size / 1e6).toFixed(0)} MB)…`);
    put(file, path, 'application/octet-stream');
  }
  const note = await ask(`${file}.sha256`);
  if (note && note.toString() !== `${sum}  ${file}\n`) stop(`${file}.sha256 is already published and says something else`);
  if (!note) put(`${file}.sha256`, `${path}.sha256`, 'text/plain; charset=utf-8');

  const back = await ask(file);
  if (!back || sha256(back) !== sum) stop(`what comes back for ${file} is not what was sent`);
  if ((await ask(`${file}.sha256`))?.toString() !== `${sum}  ${file}\n`) stop(`the checksum that comes back for ${file} is wrong`);
  console.log(`ok  ${BASE}/${file}\n    sha256 ${sum}`);
  console.log(`    Next: the website (website/src/releases.ts), then "Newest ${platform === 'macos' ? 'Mac' : 'Windows'} app" = ${version} on the dashboard.`);
}
