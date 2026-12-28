/**
 * What the device hosting an external drive says about the drive itself (DESKTOP_PLAN DT2; codes from `StorageRefusal`,
 * `DriveStorage` and `SafHostStorage` in the Kotlin code). A phone only sends DRIVE_UNPLUGGED, so the words fit both.
 */
export interface DriveProblem { title: string; message: string; kind: 'storage-disconnected' | 'too-large' | 'conflict' }

const PROBLEMS: Record<string, DriveProblem> = {
  DRIVE_UNPLUGGED: { kind: 'storage-disconnected', title: "The drive isn't plugged in",
    message: 'The drive was unplugged or ejected. Plug it back in, then try again.' },
  FILE_TOO_BIG_FOR_DRIVE: { kind: 'too-large', title: "That file is too big for this drive",
    message: "This drive's format (FAT32) only holds files under 4 GB. Send a smaller file, or use a drive formatted as exFAT." },
  DRIVE_FULL: { kind: 'too-large', title: 'The drive is full',
    message: "There isn't enough free space on the drive for this file. Make some room, then try again." },
  NAME_NOT_ALLOWED_ON_DRIVE: { kind: 'conflict', title: "The drive can't use that name",
    message: 'Rename the file, then try again. Leave out \\ / : * ? " < > | and don’t end the name with a dot or a space.' },
  NAME_DIFFERS_ONLY_IN_CASE: { kind: 'conflict', title: 'That name is taken',
    message: 'The drive already has this name with different capital letters, and it treats both as the same. Rename the file, then try again.' },
};

/** The problem behind a server code. */
export function driveProblem(code: string | undefined | null): DriveProblem | undefined {
  return code && Object.hasOwn(PROBLEMS, code) ? PROBLEMS[code] : undefined;
}

/** The problem an error message was made from: messages start with the problem's own sentence. */
export function driveProblemIn(message: string | undefined | null): DriveProblem | undefined {
  return message ? Object.values(PROBLEMS).find(problem => message.startsWith(problem.message)) : undefined;
}

/** The problem a reply reports; leaves the reply readable for others. */
export async function driveProblemOf(response: Response): Promise<DriveProblem | undefined> {
  if (response.ok) return undefined;
  const body = await response.clone().json().catch(() => null);
  return typeof body?.error === 'string' ? driveProblem(body.error) : undefined;
}
