import { CONTACT, SERVICES } from '../config';
import { LegalLayout, Mail } from './LegalLayout';
import { link } from '../lib/paths';

const disclaimer = (
  <p>To the fullest extent the law allows, the services are provided "as is" and "as available", without warranties of any kind, express or implied, including merchantability, fitness for a particular purpose and non-infringement. Nothing in these terms limits rights you have under consumer law that can't be limited.</p>
);

/** Terms of Service: the online parts (relay, check-in service, notices, share-link pages, this website). */
export function TermsOfServicePage() {
  return (
    <LegalLayout
      weather="waiting" hint="Blow the papers about"
      title="Terms of Service"
      intro={<p>The Enablit app runs on your phone or computer. A few online services help it work from anywhere. These terms cover those services. Using the app itself is covered by the <a className="underline underline-offset-4" href={link("/conditions/")}>Terms &amp; Conditions</a>, and what we collect by the <a className="underline underline-offset-4" href={link("/privacy/")}>Privacy Policy</a>.</p>}
      sections={[
        { id: 'services', title: 'What these terms cover', body: (
          <ul>
            <li><strong>The relay</strong> ({SERVICES.relay}), which connects browsers to your phone or computer.</li>
            <li><strong>The check-in service</strong>, which tells your phone or computer about updates, maintenance and notices, and sends push notices to phones.</li>
            <li><strong>Share link and invite pages</strong> that people open in a browser.</li>
            <li><strong>This website.</strong></li>
          </ul>
        ) },
        { id: 'free', title: 'Free, and no account', body: <p>The services are free and need no account with us. You use them by running the Enablit app; you can stop at any time by turning your cloud off or uninstalling the app.</p> },
        { id: 'use', title: 'Acceptable use', body: (
          <>
            <p>You agree not to use the services to:</p>
            <ul>
              <li>store, share or send anything illegal, including child sexual abuse material, or content you don't have the right to share;</li>
              <li>send malware or phishing, or harass, threaten or harm others;</li>
              <li>attack, overload, scrape or probe the services, or get around their limits or security;</li>
              <li>run the relay as a general-purpose proxy or hosting service for anything other than your own Enablit cloud.</li>
            </ul>
            <p>You are responsible for what you store and share, and for the people you invite or send links to.</p>
          </>
        ) },
        { id: 'enforcement', title: 'What we may do to keep the services safe', body: (
          <>
            <p>To protect people and keep the services running, we may, without notice where needed:</p>
            <ul>
              <li>limit how much a phone or computer can send, or how often;</li>
              <li>stop a reported share link from working, or stop the code of a phone or computer from using the relay;</li>
              <li>pause remote access for everyone during an incident, or show a maintenance notice;</li>
              <li>ask you to update the app before the services work with it again.</li>
            </ul>
            <p>None of these touch your files; they only affect reaching it through our services.</p>
          </>
        ) },
        { id: 'availability', title: 'Availability', body: <p>The services run on free and low-cost hosting. After a quiet spell the relay can take up to a minute to wake up, and there may be outages. We don't promise any level of uptime, and we may change, limit or stop any service. If we plan to stop the relay for good, we'll give notice in the app where we can.</p> },
        { id: 'providers', title: 'Service providers', body: <p>The services run on {SERVICES.relayHost} (relay), {SERVICES.controlHost} (check-in service), {SERVICES.turnHost} (connection helper), {SERVICES.push} (push notices) and {SERVICES.siteHost} (this website and downloads). Their terms apply to their part.</p> },
        { id: 'reports', title: 'Reporting misuse', body: <p>If a share link or invite is being misused, email <Mail /> with the link and what's wrong. We review reports and may stop the link or the phone code behind it.</p> },
        { id: 'disclaimer', title: 'No warranty', body: disclaimer },
        { id: 'liability', title: 'Limitation of liability', body: <p>To the fullest extent the law allows, we are not liable for any indirect, incidental, special or consequential damages, or for any loss of data, profits or use, arising from the services, and our total liability for any claim about the services is limited to the amount you paid us for them, which is zero.</p> },
        { id: 'changes', title: 'Changes', body: <p>We may update these terms. We'll change the date at the top, and for important changes we'll tell you in the app. If you keep using the services after a change, the new terms apply.</p> },
        { id: 'law', title: 'Governing law', body: <p>These terms are governed by the laws of {CONTACT.jurisdiction}, without regard to its conflict-of-law rules, except where your local consumer law says otherwise.</p> },
        { id: 'contact', title: 'Contact', body: <p>Enablit is published by {CONTACT.publisher}. Questions: <Mail />.</p> },
      ]}
    />
  );
}

/** Terms & Conditions: the licence and rules for installing and using the app. */
export function ConditionsPage() {
  return (
    <LegalLayout
      weather="local" hint="Pull the cloud off the sun"
      title="Terms & Conditions"
      intro={<p>These conditions are the agreement between you and {CONTACT.publisher} for installing and using the Enablit app. The online services the app uses are covered by the <a className="underline underline-offset-4" href={link("/terms/")}>Terms of Service</a>. By installing or using Enablit you accept both.</p>}
      sections={[
        { id: 'licence', title: 'Your licence', body: (
          <>
            <p>We give you a free, personal, non-exclusive, non-transferable licence to install and use Enablit on phones and computers you own or control, for as long as you follow these conditions.</p>
            <p>You may not sell, rent or redistribute the app, remove its notices, or reverse engineer it except where the law allows that regardless of this licence.</p>
          </>
        ) },
        { id: 'content', title: 'Your files are yours', body: <p>You keep all rights to your files. Using Enablit gives us no rights to them, and we don't have access to them.</p> },
        { id: 'backup', title: 'Enablit is not a backup', body: <p>Your cloud lives on one phone, computer or drive. If it is lost, stolen, broken or reset, files on it can be lost too. Keep a separate copy of anything you can't afford to lose. Deleted files wait 30 days in the Bin; after that, or once erased from the Bin, they are gone.</p> },
        { id: 'you', title: 'Your responsibilities', body: (
          <ul>
            <li>Keep your phone or computer locked and your password private. We can't recover a forgotten password, because we never have it; on a phone you can set a new one.</li>
            <li>Only invite people you trust, and choose what each can do. You are responsible for their use of your cloud.</li>
            <li>Use Enablit lawfully, and only with files you have the right to store and share.</li>
            <li>Keep the app updated. Older versions may stop working with the online services.</li>
          </ul>
        ) },
        { id: 'battery', title: 'Your device and its data', body: <p>Running a cloud keeps the phone or computer working in the background and uses its internet connection and power. Mobile data charges from your carrier are your responsibility. We recommend a phone on a charger and Wi-Fi.</p> },
        { id: 'beta', title: 'Test versions', body: <p>Enablit for Mac and Windows is a test version (beta). It may have mistakes, may change, and isn't signed by Apple or Microsoft yet. Keep a copy of anything important.</p> },
        { id: 'thirdparty', title: 'Third-party components', body: <p>Enablit includes open-source components under their own licences. Those licences apply to those components.</p> },
        { id: 'updates', title: 'Updates and changes', body: <p>We may update the app to add features, fix problems or meet store rules, and may stop offering it. We'll change the date at the top when these conditions change, and tell you in the app about important changes.</p> },
        { id: 'ending', title: 'Ending this agreement', body: <p>You can stop at any time by uninstalling the app. Your licence ends automatically if you break these conditions.</p> },
        { id: 'warranty', title: 'No warranty', body: disclaimer },
        { id: 'liability', title: 'Limitation of liability', body: <p>To the fullest extent the law allows, we are not liable for any loss of files or data, or any indirect, incidental, special or consequential damages, arising from your use of the app. Where liability can't be excluded, it is limited to the amount you paid for the app, which is zero.</p> },
        { id: 'law', title: 'Governing law', body: <p>These conditions are governed by the laws of {CONTACT.jurisdiction}, except where your local consumer law says otherwise.</p> },
        { id: 'contact', title: 'Contact', body: <p>Questions about these conditions: <Mail />.</p> },
      ]}
    />
  );
}
