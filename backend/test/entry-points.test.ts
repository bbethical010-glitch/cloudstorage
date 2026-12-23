import { expect, it } from 'vitest';
import * as admin from '../src/admin/index';
import * as api from '../src/api/index';
import * as downloads from '../src/downloads/index';

// The Workers runtime refuses to start a Worker whose main file exports anything but functions and handler objects.
// Neither these tests nor `wrangler deploy --dry-run` start one, so an exported text went unseen until 12-23.
it('exports nothing from a main file that stops the Worker from starting', () => {
  for (const module of [api, admin, downloads]) {
    for (const [name, value] of Object.entries(module)) expect(['function', 'object'], name).toContain(typeof value);
  }
});
