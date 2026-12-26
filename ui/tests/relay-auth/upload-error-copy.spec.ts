import { expect, test } from '@playwright/test';
import { describeUploadRejection } from '../../src/app/lib/upload/uploadErrors';
import { classifyRequestFailure } from '../../src/app-v2/lib/requestState';

// Device evidence 2026-12-07: a sleeping phone produced "Chunk 0 was rejected (HTTP 502)" and a
// duplicate re-upload produced "(HTTP 409)". Each rejection must map to a specific error screen.
const cases: Array<[number, string | undefined, string, RegExp]> = [
  [502, 'NODE_DISCONNECTED', 'phone-unavailable', /went offline/],
  [503, 'node_disconnected', 'phone-unavailable', /went offline.*NODE_DISCONNECTED/],
  [502, 'STREAM_REGISTRATION_LOST', 'phone-unavailable', /went offline/],
  [504, 'NODE_UNREACHABLE', 'phone-unavailable', /went offline/],
  [404, 'NODE_NOT_FOUND', 'phone-unavailable', /went offline/],
  [504, undefined, 'timed-out', /did not answer in time/],
  [413, 'REQUEST_BODY_TOO_LARGE', 'too-large', /larger than/],
  [503, 'UPLOAD_STORAGE_UNAVAILABLE', 'storage-disconnected', /drive could not be written to/],
  [429, 'UPLOAD_CAPACITY_REACHED', 'busy', /busy/],
  [401, undefined, 'authentication-expired', /session expired/i],
  [403, 'UPLOAD_AUTHORITY_CHANGED', 'permission-denied', /permission/],
  [404, 'UPLOAD_UNKNOWN', 'generic', /no longer has a record/],
  // A computer hosting an external drive (DESKTOP_PLAN DT2).
  [413, 'FILE_TOO_BIG_FOR_DRIVE', 'too-large', /FAT32.*under 4 GB/],
  [507, 'DRIVE_FULL', 'too-large', /enough free space/],
  [422, 'NAME_NOT_ALLOWED_ON_DRIVE', 'conflict', /Rename the file/],
  [409, 'NAME_DIFFERS_ONLY_IN_CASE', 'conflict', /capital letters/],
  [503, 'DRIVE_UNPLUGGED', 'storage-disconnected', /Plug it back in/],
  [400, 'INVALID_UPLOAD_REQUEST', 'generic', /invalid/],
];

for (const [status, code, kind, text] of cases) {
  test(`upload rejection HTTP ${status} ${code ?? '(no code)'} shows the ${kind} screen`, () => {
    const message = describeUploadRejection('chunk', status, code, 0);
    expect(message).toMatch(text);
    expect(message).toContain(`HTTP ${status}`);
    expect(classifyRequestFailure(new Error(message), { online: true }).kind).toBe(kind);
  });
}

test('a taken name is said at the beginning or the end; a part is only refused because someone pressed Stop there', () => {
  for (const stage of ['init', 'complete'] as const) {
    const message = describeUploadRejection(stage, 409, 'UPLOAD_CONFLICT');
    expect(message).toMatch(/already exists.*HTTP 409/);
    expect(classifyRequestFailure(new Error(message), { online: true }).kind).toBe('conflict');
  }
  for (const [stage, code] of [['chunk', 'UPLOAD_CONFLICT'], ['chunk', 'UPLOAD_STOPPED'], ['complete', 'UPLOAD_STOPPED']] as const) {
    expect(describeUploadRejection(stage, 409, code, 1)).toBe('This upload was stopped on the device it goes to. Nothing was saved.');
  }
});

test('rejection copy names the stage that failed', () => {
  expect(describeUploadRejection('init', 502, 'NODE_DISCONNECTED')).toContain('starting the upload');
  expect(describeUploadRejection('chunk', 502, 'NODE_DISCONNECTED', 2)).toContain('sending part 3');
  expect(describeUploadRejection('complete', 502, 'NODE_DISCONNECTED')).toContain('saving the finished file');
});
