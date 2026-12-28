# Computer app 1.0.8 offered to everyone (owner: "put 1.0.8 on the website as well")

- **Installers**, built by [run 52146155469](https://github.com/bbethical010-glitch/cloudstorage/actions/runs/52146155469) from `main` at `fff1cf2c` (PR 92 merged):
  `Enablit-1.0.8-mac-arm64.dmg`, 122,663,622 bytes, sha256 `cc55439312cc226bcff90aeb082f17732031a332904ce127f35c1206481abab0`;
  `Enablit-1.0.8-windows-x64.msi`, 125,523,738 bytes, sha256 `5938053ea9dbc1b93f30a75594109f4421a39ef4f17f64d621e0a0c066f7b7d7`. Both downloaded again and the same.
- **Website:** first the unchanged site was built and compared with the live one: all 67 files the same. Then only `website/src/releases.ts` changed, and the live site is again the same as the build. `/download/` names 1.0.8 only.
- "macOS 11 or newer" on the page still holds: every Apple-silicon program and library in the disk image asks for 11.0 at most.
- **Not done:** the dashboard's "Newest Mac app" and "Newest Windows app". People who already have the app aren't told until those are set; that needs its own yes.
- **Until this branch is merged, `main` still says 1.0.7:** publishing the website from there would bring 1.0.7 back, and take the fitting to phones away.
- The online service on Render was suspended that day (503), so a freshly installed app couldn't get a cloud online.
- Nobody has tried the published 1.0.8 by hand on a PC.
