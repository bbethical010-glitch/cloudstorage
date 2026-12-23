-- Computers (Mac and Windows) check in beside phones. They send no app_version_code: that number, the minimum version and
-- the Google Play releases are Android's, and a missing one keeps a computer out of all of them.
ALTER TABLE nodes ADD COLUMN platform TEXT NOT NULL DEFAULT 'android' CHECK (platform IN ('android', 'macos', 'windows'));
ALTER TABLE nodes ADD COLUMN os_name TEXT;      -- computers only, e.g. "Windows 11"
ALTER TABLE nodes ADD COLUMN os_version TEXT;   -- computers only
-- What a problem report came from. NULL on reports from before computers, which are all from phones.
ALTER TABLE problem_reports ADD COLUMN platform TEXT;
