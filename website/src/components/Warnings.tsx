import type { ReactNode } from 'react';
import { link } from '../lib/paths';

/**
 * What a computer shows about an app without a certificate, drawn here so that people recognise it and see which button
 * to press. Apple's words are from macOS 27, Microsoft's from Windows 11. They are drawings, not screenshots: no marks of
 * Apple or Microsoft, and the same in light and dark. When the installers are signed, these and their steps can go.
 */
function Drawing({ label, children }: { label: string; children: ReactNode }) {
  return <div role="img" aria-label={label} className="en-shot">{children}</div>;
}
const Here = ({ children }: { children: ReactNode }) => <span className="en-shot-here">{children}<b>Press this</b></span>;
const AppIcon = () => <img src={link('/favicon.svg')} alt="" width={44} height={44} />;

export const MacNotOpened = () => (
  <Drawing label="Drawing of the message “Enablit” Not Opened. The button to press is Done, not Move to Trash.">
    <div className="en-shot-mac"><AppIcon /><strong className="en-hang">“Enablit” Not Opened</strong>
      <p>Apple could not verify “Enablit” is free of malware that may harm your Mac or compromise your privacy.</p>
      <div className="en-shot-row"><span className="en-shot-btn">Move to Trash</span><Here><span className="en-shot-btn">Done</span></Here></div></div>
  </Drawing>
);
export const MacSettings = () => (
  <Drawing label="Drawing of Privacy & Security in System Settings. Under Security it says “Enablit” was blocked to protect your Mac. The button to press is Open Anyway.">
    <div className="en-shot-mac en-shot-left"><strong>Security</strong>
      <div className="en-shot-line"><p className="en-hang">“Enablit” was blocked to protect your Mac.</p><Here><span className="en-shot-btn">Open Anyway</span></Here></div></div>
  </Drawing>
);
export const MacOpen = () => (
  <Drawing label="Drawing of the question Open “Enablit”? The button to press is Open Anyway.">
    <div className="en-shot-mac"><AppIcon /><strong>Open “Enablit”?</strong>
      <p>Apple is not able to verify that it is free from malware that could harm your Mac or compromise your privacy. Don’t open this unless you are certain it is from a trustworthy source.</p>
      <div className="en-shot-row"><Here><span className="en-shot-btn">Open Anyway</span></Here><span className="en-shot-btn">Done</span></div></div>
  </Drawing>
);
export const WindowsProtected = () => (
  <Drawing label="Drawing of the blue message Windows protected your PC. The words to press are More info, not the button Don’t run.">
    <div className="en-shot-blue"><strong>Windows protected your PC</strong>
      <p>Microsoft Defender SmartScreen prevented an unrecognized app from starting. Running this app might put your PC at risk.</p>
      <p><Here><u>More info</u></Here></p>
      <div className="en-shot-end"><span className="en-shot-btn">Don’t run</span></div></div>
  </Drawing>
);
export const WindowsRunAnyway = ({ file }: { file: string }) => (
  <Drawing label="Drawing of the same blue message after More info. It names the file and an unknown publisher. The button to press is Run anyway.">
    <div className="en-shot-blue"><strong>Windows protected your PC</strong>
      <p className="en-shot-facts"><span>App:</span><span>{file}</span><span>Publisher:</span><span>Unknown publisher</span></p>
      <div className="en-shot-end"><Here><span className="en-shot-btn">Run anyway</span></Here><span className="en-shot-btn">Don’t run</span></div></div>
  </Drawing>
);
export const WindowsBlocked = () => (
  <Drawing label="Drawing of the message Smart App Control blocked an app that may be unsafe. It has the buttons Get apps from the Store and Okay, and none to run the app.">
    <div className="en-shot-win"><strong>Smart App Control blocked an app that may be unsafe</strong>
      <div className="en-shot-end"><span className="en-shot-btn">Get apps from the Store</span><span className="en-shot-btn">Okay</span></div></div>
  </Drawing>
);
