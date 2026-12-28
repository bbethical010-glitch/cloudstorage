import { CONTACT } from '../config';
import { LegalLayout, Mail } from './LegalLayout';
import { link } from '../lib/paths';

/** One set of terms for the apps, the online services and this website. */
export function TermsOfServicePage() {
  return (
    <LegalLayout
      weather="waiting" hint="Blow the papers about"
      title="Terms of Service"
      intro={<p>These terms cover the Enablit apps for Android, Mac and Windows, the web console, the online services behind them and the website. The <a className="underline underline-offset-4" href={link("/privacy/")}>Privacy Policy</a> explains what information we handle.</p>}
      sections={[
        { id: 'who', title: '1. Who we are', body: (
          <>
            <table>
              <tbody>
                <tr><td>Publisher (legal name)</td><td>{CONTACT.publisher}</td></tr>
                <tr><td>Postal address</td><td>{CONTACT.address}</td></tr>
                <tr><td>Contact (email)</td><td><Mail /></td></tr>
                <tr><td>Governing law and courts</td><td>The laws of India, and the courts in India that have jurisdiction</td></tr>
              </tbody>
            </table>
          </>
        ) },
        { id: 'agreeing', title: '2. Agreeing to these terms', body: (
          <>
            <p>These terms apply when you install or use Enablit. If you don't agree, don't use it. You can use Enablit if you are under 18, but a parent or guardian must agree to these terms for you, allow you to use it, and look after how you use it.</p>
          </>
        ) },
        { id: 'what', title: '3. What Enablit does', body: (
          <>
            <p>Enablit runs on your phone or computer and lets you, and people you choose, reach a drive or folder of yours over the internet. The files stay on your drive. Our online services connect browsers and devices to it, check versions and send notices. We don't store your files and can't restore them.</p>
            <p>Enablit is free. There is nothing to buy in the app, and no account with us.</p>
          </>
        ) },
        { id: 'licence', title: '4. Your licence', body: (
          <>
            <p>You may install and use Enablit, free of charge, on devices you own or control. You may not sell or rent it, remove its notices, or take it apart, except where the law allows this anyway. Open-source parts are covered by their own licences.</p>
          </>
        ) },
        { id: 'files', title: '5. Your files', body: (
          <>
            <p>Your files stay yours. You give us only the permission needed to pass them between your device and the people you let in. You are responsible for having the right to store and share them.</p>
          </>
        ) },
        { id: 'people', title: '6. People you let in', body: (
          <>
            <ul>
              <li><strong>Invites</strong> give a person a role on your cloud. An invite can last up to a year; a sign-in lasts 24 hours.</li>
              <li><strong>Share links</strong> open one file or folder and end by themselves, after 30 days at most. You can set a password and stop a link at any time.</li>
              <li><strong>Anyone who has a share link without a password can use it.</strong></li>
            </ul>
            <p>If you invite someone under 18, make sure their parent or guardian agrees. You choose who gets in and what they may do. You are responsible for that choice, and for telling them that your cloud can keep a history of what they do.</p>
          </>
        ) },
        { id: 'care', title: '7. Looking after your cloud', body: (
          <>
            <ul>
              <li>Keep your device locked and your password private. We can't recover it. On a phone you can reset it. On a computer you can remove Enablit's data and set it up again.</li>
              <li><strong>Enablit is not a backup.</strong> If the drive is lost, broken or unplugged, so is access to the files. Keep another copy.</li>
              <li>Deleted files wait in the Bin for 30 days. Enablit then erases them the next time it runs its clean-up. Emptying the Bin erases them at once.</li>
              <li>Enablit doesn't encrypt the files on your drive.</li>
              <li>Your cloud uses power and internet data. Your provider may charge you for data.</li>
            </ul>
          </>
        ) },
        { id: 'use', title: "8. What isn't allowed", body: (
          <>
            <p>Don't use Enablit to:</p>
            <ul>
              <li>store or share anything illegal, including child sexual abuse material;</li>
              <li>share work you have no right to share;</li>
              <li>spread malware, run phishing, or harass or threaten people;</li>
              <li>attack, overload or get around the limits of the services, or run them as a general proxy.</li>
            </ul>
          </>
        ) },
        { id: 'enforcement', title: '9. Reporting and blocking', body: (
          <>
            <p>Anyone can report a shared link on the website's Report page. We look at what is reported; we don't scan files.</p>
            <p>To protect people and the services we can:</p>
            <ul>
              <li>stop a share link, or a device, from being reached through our relay;</li>
              <li>pause remote access for everyone during an incident;</li>
              <li>limit how much or how often something is sent;</li>
              <li>require an update before the app can be used.</li>
            </ul>
            <p>This can happen without warning when it's urgent. None of it deletes files on your drive. If you think we made a mistake, write to us and we'll look again.</p>
          </>
        ) },
        { id: 'availability', title: '10. Availability and changes to the service', body: (
          <>
            <p>The relay has limits on connections and size. After a quiet time it can take up to a minute to wake up. There can be interruptions, and we don't promise that the services are always available. We may change or stop them. If we plan to end the relay, we'll announce it on the website, and in the app on devices that still check in.</p>
            <p><strong>Test versions.</strong> Enablit for Mac and Windows is a test version and isn't signed by Apple or Microsoft. It can have mistakes.</p>
          </>
        ) },
        { id: 'providers', title: '11. Other services', body: (
          <>
            <p>Enablit depends on Cloudflare, Render, Microsoft Azure and Google. Google Play's own terms apply when you get the app there. You can set another online address in the phone app; we aren't responsible for a server run by someone else.</p>
          </>
        ) },
        { id: 'ending', title: '12. Ending', body: (
          <>
            <p>You can stop at any time by turning your cloud off and uninstalling Enablit. Your files stay on your drive. To delete what we keep, follow section 10 of the Privacy Policy, before you uninstall. Your licence ends if you seriously break these terms.</p>
          </>
        ) },
        { id: 'warranty', title: '13. No warranty', body: (
          <>
            <p>As far as the law allows, Enablit is provided as it is and as available, without warranties of any kind, including fitness for a particular purpose. Rights that the law doesn't let us exclude, such as consumer rights, still apply.</p>
          </>
        ) },
        { id: 'liability', title: '14. Liability', body: (
          <>
            <p>As far as the law allows, we aren't liable for lost files or data, lost profits, or indirect or consequential loss from using Enablit. Nothing here limits liability that can't be limited by law, such as for fraud, or for death or injury caused by negligence.</p>
          </>
        ) },
        { id: 'law', title: '15. Law and disputes', body: (
          <>
            <p>The law and courts in section 1 apply. If you are a consumer, you keep the protection of the mandatory laws where you live, and any right to go to your local courts. Please write to us first; most problems can be solved that way.</p>
          </>
        ) },
        { id: 'changes', title: '16. Changes to these terms', body: (
          <>
            <p>We'll change the date on this page when the terms change, and announce important changes before they apply: on this page, and in the app on devices that still check in. If you don't agree, you can stop using Enablit.</p>
          </>
        ) },
        { id: 'rest', title: '17. The rest', body: (
          <>
            <p>If a part of these terms isn't valid, the other parts still apply. Not acting on a breach doesn't mean we accept it.</p>
          </>
        ) },
      ]}
    />
  );
}

/** The separate conditions for the app are now part of the Terms of Service. The address stays, as links to it exist. */
export function ConditionsPage() {
  return (
    <LegalLayout
      weather="local" hint="Pull the cloud off the sun"
      title="Terms & Conditions"
      intro={<p>These conditions have moved. They are now part of the <a className="underline underline-offset-4" href={link("/terms/")}>Terms of Service</a>, which cover the apps, the online services and this website.</p>}
      sections={[]}
    />
  );
}
