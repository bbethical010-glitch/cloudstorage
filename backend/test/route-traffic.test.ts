import { env } from 'cloudflare:test';
import { beforeEach, describe, expect, it } from 'vitest';
import { runHousekeeping } from '../src/jobs/housekeeping';
import { call, makeNode, seedSession, signedCheckin } from './helpers';

const db = env.CONTROL_DB;
const DAY = 24 * 60 * 60 * 1000;
const body = (traffic?: unknown) => ({ appVersionName: '1.20', appVersionCode: 20, androidSdk: 35, notificationsEnabled: false, traffic });
const counted = (nodeId: string) => db.prepare('SELECT direct, turn, relay FROM node_traffic WHERE node_id = ?1').bind(nodeId).all().then((r) => r.results);

describe('how data travels', () => {
  beforeEach(() => db.prepare('DELETE FROM node_traffic').run());

  it('adds up what moved between check-ins, across a new installation', async () => {
    const phone = await makeNode();
    // The first totals are only the starting point: when they came about is unknown.
    await signedCheckin(phone, body({ direct: 1000, turn: 100, relay: 10 }));
    expect(await counted(phone.nodeId)).toEqual([]);
    await signedCheckin(phone, body({ direct: 1500, turn: 100, relay: 30 }));
    await signedCheckin(phone, body({ direct: 1600, turn: 105, relay: 30 }));
    expect(await counted(phone.nodeId)).toEqual([{ direct: 600, turn: 5, relay: 20 }]);
    // Installed again: every total starts at zero, also the one that is already higher than before.
    await signedCheckin(phone, body({ direct: 7, turn: 200, relay: 0 }));
    expect(await counted(phone.nodeId)).toEqual([{ direct: 607, turn: 205, relay: 20 }]);
  });

  it('takes a check-in without amounts, or with nonsense, and counts nothing', async () => {
    const old = await makeNode();
    for (const traffic of [undefined, null, 'lots', {}, { direct: -1, turn: 0, relay: 0 }, { direct: 1.5, turn: 0, relay: 0 }, { direct: '9', turn: 0, relay: 0 }])
      expect((await signedCheckin(old, body(traffic))).status).toBe(200);
    expect(await counted(old.nodeId)).toEqual([]);
    expect(await db.prepare('SELECT traffic_direct AS t FROM nodes WHERE node_id = ?1').bind(old.nodeId).first()).toEqual({ t: null });
  });

  it('a made-up total can’t drown the real ones', async () => {
    const liar = await makeNode();
    await signedCheckin(liar, body({ direct: 0, turn: 0, relay: 0 }));
    await signedCheckin(liar, body({ direct: Number.MAX_SAFE_INTEGER, turn: 0, relay: 0 }));
    expect(await counted(liar.nodeId)).toEqual([{ direct: 5e12, turn: 0, relay: 0 }]);
  });

  it('shows the last 30 days on the overview, and goes with the device', async () => {
    const [a, b] = await Promise.all([makeNode(), makeNode()]);
    for (const node of [a, b]) {
      await signedCheckin(node, body({ direct: 0, turn: 0, relay: 0 }));
      await signedCheckin(node, body({ direct: 90, turn: 6, relay: 4 }));
    }
    await db.prepare('INSERT INTO node_traffic (day, node_id, direct, turn, relay) VALUES (?1, ?2, 5, 5, 5)').bind(Date.now() - 40 * DAY, a.nodeId).run();
    const session = await seedSession();
    const overview = async () => (await call('/api/overview', { session })).json.traffic;
    expect(await overview()).toEqual({ direct: 180, turn: 12, relay: 8, devices: 2 });
    expect((await signedCheckin(a, { forget: true }, {}, undefined, '/v1/node/forget')).status).toBe(200);
    expect(await counted(a.nodeId)).toEqual([]);
    expect(await overview()).toEqual({ direct: 90, turn: 6, relay: 4, devices: 1 });
  });

  it('is kept for 90 days', async () => {
    const now = Date.now();
    for (const age of [10, 100]) await db.prepare("INSERT INTO node_traffic (day, node_id) VALUES (?1, 'x')").bind(now - age * DAY).run();
    await runHousekeeping(db, now);
    expect((await db.prepare('SELECT COUNT(*) AS n FROM node_traffic').first<{ n: number }>())?.n).toBe(1);
  });
});
