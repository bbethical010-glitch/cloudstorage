import fs from 'node:fs/promises';
import path from 'node:path';
import { execFile } from 'node:child_process';
import { promisify } from 'node:util';

const execFileAsync = promisify(execFile);

const PROJECT_ID = '13725165804679534973';
const SCREEN_IDS = [
  '0ba25bb54e194f2ca119786c32285b62',
  'd59949bfd4974f88ad058ecbd44c3ea2',
  'ca09eaa899864b58bb039050231a0243',
  'aea06aee3b064fcab48cdd5dde966b3d',
  'bf7ce78c64e84dc4a1eb6b9f04583b3f',
  '8efaf7d044bf42189c4236f829cad29c',
  'bdd30191a0e046ed94888957bcc9af8a',
  '4ad793ab32244ed492a2507817276a5b',
  '53e88472bff24c17ac0d11c3b171f8b9',
  'efef085418a3405f95f1451db526de3f',
  '7cab4e4a58694c789941cb5881a85555',
  '5a97377f3f044c41ac827473e2cd0f0d',
  '6bbd84779a954d5085d8498f287190d1',
  'c0ff259ccc4d4311b6cbf2fb3bf81b7a',
  '84491090f1d84056b6644a36a9281804',
  '4868cc2d5515446683afb4ec642e04e5'
];

const OUTPUT_DIR = path.resolve('stitch_screens');

async function getAccessToken() {
  const gcloudBin = path.join(process.env.HOME, '.stitch-mcp/google-cloud-sdk/bin/gcloud');
  const configDir = path.join(process.env.HOME, '.stitch-mcp/config');
  const { stdout } = await execFileAsync(gcloudBin, ['auth', 'print-access-token'], {
    env: { ...process.env, CLOUDSDK_CONFIG: configDir }
  });
  return stdout.trim();
}

async function getScreenData(screenId, token) {
  const name = `projects/${PROJECT_ID}/screens/${screenId}`;
  const env = {
    ...process.env,
    STITCH_ACCESS_TOKEN: token,
    GOOGLE_CLOUD_PROJECT: 'easy-storage-cloud'
  };
  const { stdout } = await execFileAsync(
    'npx',
    ['-y', '@_davideast/stitch-mcp', 'tool', 'get_screen', '-d', JSON.stringify({ name }), '-o', 'json'],
    { env, maxBuffer: 10 * 1024 * 1024 }
  );
  return JSON.parse(stdout.trim());
}

function sanitize(name) {
  return name.toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '');
}

async function main() {
  console.log('Obtaining access token...');
  const token = await getAccessToken();
  console.log('Access token acquired.');

  await fs.mkdir(OUTPUT_DIR, { recursive: true });

  const summary = [];

  for (let i = 0; i < SCREEN_IDS.length; i++) {
    const screenId = SCREEN_IDS[i];
    const indexStr = String(i + 1).padStart(2, '0');
    console.log(`[${indexStr}/${SCREEN_IDS.length}] Fetching screen: ${screenId}...`);

    try {
      const data = await getScreenData(screenId, token);
      const title = data.title || `screen_${screenId.slice(0, 8)}`;
      const safeTitle = sanitize(title);
      const folderName = `${indexStr}_${safeTitle}_${screenId.slice(0, 8)}`;
      const screenDir = path.join(OUTPUT_DIR, folderName);

      await fs.mkdir(screenDir, { recursive: true });

      // Save metadata
      await fs.writeFile(
        path.join(screenDir, 'metadata.json'),
        JSON.stringify(data, null, 2),
        'utf-8'
      );

      // Download HTML code
      let htmlPath = null;
      if (data.htmlCode?.downloadUrl) {
        console.log(`  Downloading HTML code...`);
        const res = await fetch(data.htmlCode.downloadUrl);
        if (res.ok) {
          const html = await res.text();
          htmlPath = path.join(screenDir, 'code.html');
          await fs.writeFile(htmlPath, html, 'utf-8');
          console.log(`  HTML saved (${html.length} bytes).`);
        } else {
          console.error(`  Failed to fetch HTML: ${res.status} ${res.statusText}`);
        }
      }

      // Download screenshot image
      let imgPath = null;
      if (data.screenshot?.downloadUrl) {
        console.log(`  Downloading screenshot image...`);
        const res = await fetch(data.screenshot.downloadUrl);
        if (res.ok) {
          const buffer = Buffer.from(await res.arrayBuffer());
          imgPath = path.join(screenDir, 'screen.png');
          await fs.writeFile(imgPath, buffer);
          console.log(`  Screenshot saved (${buffer.length} bytes).`);
        } else {
          console.error(`  Failed to fetch screenshot: ${res.status} ${res.statusText}`);
        }
      }

      summary.push({
        index: i + 1,
        title,
        screenId,
        folderName,
        width: data.width,
        height: data.height,
        deviceType: data.deviceType,
        hasHtml: !!htmlPath,
        hasImage: !!imgPath
      });
    } catch (err) {
      console.error(`  Error processing screen ${screenId}:`, err.message);
      summary.push({
        index: i + 1,
        title: 'Error',
        screenId,
        error: err.message
      });
    }
  }

  // Create README.md
  let readme = `# Android App UI Design — Stitch Screens\n\n`;
  readme += `**Project:** Android App UI Design\n`;
  readme += `**Project ID:** \`${PROJECT_ID}\`\n\n`;
  readme += `| # | Title | Screen ID | Dimensions | Preview | Code |\n`;
  readme += `|---|-------|-----------|------------|---------|------|\n`;

  for (const s of summary) {
    if (s.error) {
      readme += `| ${s.index} | *Error* | \`${s.screenId}\` | - | - | ${s.error} |\n`;
    } else {
      const relImg = `${s.folderName}/screen.png`;
      const relHtml = `${s.folderName}/code.html`;
      readme += `| ${s.index} | **${s.title}** | \`${s.screenId}\` | ${s.width}x${s.height} | [Screenshot](${relImg}) | [HTML Code](${relHtml}) |\n`;
    }
  }

  await fs.writeFile(path.join(OUTPUT_DIR, 'README.md'), readme, 'utf-8');
  console.log(`\nSuccessfully processed ${summary.length} screens! Manifest written to stitch_screens/README.md`);
}

main().catch(err => {
  console.error('Fatal error:', err);
  process.exit(1);
});
