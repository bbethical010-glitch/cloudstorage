# Computer app 1.0.7 offered to everyone (owner: "make the version 1.0.7 available to the users now")

- **Installers** (uploaded earlier the same evening, owner-approved), built by [run 51953948318](https://github.com/bbethical010-glitch/cloudstorage/actions/runs/51953948318) from `main` at `124e543b`:
  `Enablit-1.0.7-mac-arm64.dmg`, 102,720,279 bytes, sha256 `72e76e771a32fb8591fab0006735d3a1ee507e56e8f731c4fdc98b86a892d56a`;
  `Enablit-1.0.7-windows-x64.msi`, 95,068,747 bytes, sha256 `43fd20ba917b06d523f5b7bc6ec717e9aaffb9b0b62ee2e7a8dab57e7839eebf`. Both downloaded again and the same.
- **Website:** first the unchanged site was built and compared with the live one: all 66 files the same. Then only `website/src/releases.ts` changed, and the live site is again the same as the build. `/download/` names 1.0.7 only.
- "macOS 11 or newer" on the page still holds: every Apple-silicon program and library in the disk image asks for 11.0 at most.
- **Not done:** the dashboard's "Newest Mac app" and "Newest Windows app". People who already have the app aren't told until those are set; that needs its own yes.
- **Until this branch is merged, `main` still says 1.0.0:** publishing the website from there would bring 1.0.0 back.
- PR 83 (Cancel and Stop of an upload, the order in Activity) was merged after 1.0.7 was built and isn't in it. The next installer has to be 1.0.8, because `main` still says 1.0.7.
- Nobody has tried 1.0.7 by hand on a Mac or a PC.
