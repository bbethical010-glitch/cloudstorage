# DESIGN TOKEN AUDIT REPORT

## 1. Hardcoded Pixel Values

ui/src/app/App.tsx:576:            <div className="absolute top-[-20%] left-[-10%] w-[50%] h-[50%] bg-primary/20 blur-[120px] rounded-full pointer-events-none" />
ui/src/app/App.tsx:577:            <div className="absolute bottom-[-20%] right-[-10%] w-[50%] h-[50%] bg-purple-500/20 blur-[120px] rounded-full pointer-events-none" />
ui/src/app/App.tsx:633:            <div className="absolute top-[-20%] left-[-10%] w-[50%] h-[50%] bg-[#2563EB]/20 blur-[120px] rounded-full pointer-events-none" />
ui/src/app/App.tsx:634:            <div className="absolute bottom-[-20%] right-[-10%] w-[50%] h-[50%] bg-[#A855F7]/20 blur-[120px] rounded-full pointer-events-none" />
ui/src/styles/animated-inputs.css:4:  margin: 24px 0 32px;
ui/src/styles/animated-inputs.css:14:  padding: 12px 0;
ui/src/styles/animated-inputs.css:15:  font-size: 16px;
ui/src/styles/animated-inputs.css:33:  top: 12px;
ui/src/styles/animated-inputs.css:40:  font-size: 15px;
ui/src/styles/animated-inputs.css:42:  min-width: 4px;
ui/src/styles/animated-inputs.css:50:  transform: translateY(-28px);
ui/src/styles/animated-inputs.css:51:  font-size: 13px;
ui/src/styles/animated-inputs.css:57:  margin-top: -12px;
ui/src/styles/animated-inputs.css:58:  margin-bottom: 16px;
ui/src/styles/theme.css:5:  --font-size: 16px;
ui/src/styles/theme.css:39:  --text-display: 40px;
ui/src/styles/theme.css:40:  --text-h1: 32px;
ui/src/styles/theme.css:41:  --text-h2: 24px;
ui/src/styles/theme.css:42:  --text-h3: 20px;
ui/src/styles/theme.css:43:  --text-body: 16px;
ui/src/styles/theme.css:44:  --text-caption: 14px;
ui/src/styles/index.css:38:  --text-caption: 11px;
ui/src/styles/index.css:40:  --tracking-caption: 0.22px;
ui/src/styles/index.css:41:  --text-body: 14px;
ui/src/styles/index.css:43:  --tracking-body: 0.28px;
ui/src/styles/index.css:44:  --text-body-lg: 16px;
ui/src/styles/index.css:46:  --tracking-body-lg: 0.32px;
ui/src/styles/index.css:47:  --text-subheading: 18px;
ui/src/styles/index.css:49:  --tracking-subheading: 0.36px;
ui/src/styles/index.css:50:  --text-heading-sm: 24px;
ui/src/styles/index.css:52:  --tracking-heading-sm: 0.48px;
ui/src/styles/index.css:53:  --text-heading: 32px;
ui/src/styles/index.css:55:  --tracking-heading: 0.64px;
ui/src/styles/index.css:56:  --text-heading-lg: 40px;
ui/src/styles/index.css:58:  --tracking-heading-lg: 0.8px;
ui/src/styles/index.css:59:  --text-display: 56px;
ui/src/styles/index.css:61:  --tracking-display: 1.12px;
ui/src/styles/index.css:71:  --spacing-unit: 4px;
ui/src/styles/index.css:72:  --spacing-2: 2px;
ui/src/styles/index.css:73:  --spacing-4: 4px;
ui/src/styles/index.css:74:  --spacing-6: 6px;
ui/src/styles/index.css:75:  --spacing-8: 8px;
ui/src/styles/index.css:76:  --spacing-10: 10px;
ui/src/styles/index.css:77:  --spacing-12: 12px;
ui/src/styles/index.css:78:  --spacing-14: 14px;
ui/src/styles/index.css:79:  --spacing-16: 16px;
ui/src/styles/index.css:80:  --spacing-20: 20px;
ui/src/styles/index.css:81:  --spacing-24: 24px;
ui/src/styles/index.css:82:  --spacing-28: 28px;
ui/src/styles/index.css:83:  --spacing-32: 32px;
ui/src/styles/index.css:84:  --spacing-36: 36px;
ui/src/styles/index.css:85:  --spacing-40: 40px;
ui/src/styles/index.css:86:  --spacing-48: 48px;
ui/src/styles/index.css:87:  --spacing-56: 56px;
ui/src/styles/index.css:88:  --spacing-64: 64px;
ui/src/styles/index.css:89:  --spacing-72: 72px;
ui/src/styles/index.css:90:  --spacing-80: 80px;
ui/src/styles/index.css:91:  --spacing-96: 96px;
ui/src/styles/index.css:92:  --spacing-112: 112px;
ui/src/styles/index.css:93:  --spacing-128: 128px;
ui/src/styles/index.css:96:  --page-max-width: 1200px;
ui/src/styles/index.css:97:  --section-gap: 80px;
ui/src/styles/index.css:98:  --card-padding: 40px;
ui/src/styles/index.css:99:  --element-gap: 8px;
ui/src/styles/index.css:101:  /* Border Radius - 2px everywhere as per MotherDuck */
ui/src/styles/index.css:102:  --radius-xs: 2px;
ui/src/styles/index.css:103:  --radius-sm: 2px;
ui/src/styles/index.css:104:  --radius-md: 2px;
ui/src/styles/index.css:105:  --radius-lg: 2px;
ui/src/styles/index.css:106:  --radius-xl: 2px;
ui/src/styles/index.css:107:  --radius-2xl: 2px;
ui/src/styles/index.css:108:  --radius-3xl: 2px;
ui/src/styles/index.css:109:  --radius-full: 2px; /* For consistency, though typically 50% for pills */
ui/src/styles/index.css:111:  /* Named Radii - all 2px */
ui/src/styles/index.css:112:  --radius-nav: 2px;
ui/src/styles/index.css:113:  --radius-tags: 2px;
ui/src/styles/index.css:114:  --radius-cards: 2px;
ui/src/styles/index.css:115:  --radius-inputs: 2px;
ui/src/styles/index.css:116:  --radius-buttons: 2px;
ui/src/styles/index.css:119:  --shadow-subtle: rgb(56, 56, 56) -6px 6px 0px 0px;
ui/src/styles/index.css:139:    outline-width: 1px;
ui/src/styles/tailwind.css:37:  --text-caption: 11px;
ui/src/styles/tailwind.css:39:  --tracking-caption: 0.22px;
ui/src/styles/tailwind.css:40:  --text-body: 14px;
ui/src/styles/tailwind.css:42:  --tracking-body: 0.28px;
ui/src/styles/tailwind.css:43:  --text-body-lg: 16px;
ui/src/styles/tailwind.css:45:  --tracking-body-lg: 0.32px;
ui/src/styles/tailwind.css:46:  --text-subheading: 18px;
ui/src/styles/tailwind.css:48:  --tracking-subheading: 0.36px;
ui/src/styles/tailwind.css:49:  --text-heading-sm: 24px;
ui/src/styles/tailwind.css:51:  --tracking-heading-sm: 0.48px;
ui/src/styles/tailwind.css:52:  --text-heading: 32px;
ui/src/styles/tailwind.css:54:  --tracking-heading: 0.64px;
ui/src/styles/tailwind.css:55:  --text-heading-lg: 40px;
ui/src/styles/tailwind.css:57:  --tracking-heading-lg: 0.8px;
ui/src/styles/tailwind.css:58:  --text-display: 56px;
ui/src/styles/tailwind.css:60:  --tracking-display: -0.05px;
ui/src/styles/tailwind.css:63:  --spacing-unit: 4px;
ui/src/styles/tailwind.css:64:  --spacing-2: 2px;
ui/src/styles/tailwind.css:65:  --spacing-4: 4px;

## 2. Hardcoded Colors

ui/src/app/App.tsx:632:          <div className="h-full w-full bg-[#0B1220] flex flex-col items-center justify-center p-6 text-[#E5E7EB] relative overflow-hidden">
ui/src/app/App.tsx:633:            <div className="absolute top-[-20%] left-[-10%] w-[50%] h-[50%] bg-[#2563EB]/20 blur-[120px] rounded-full pointer-events-none" />
ui/src/app/App.tsx:634:            <div className="absolute bottom-[-20%] right-[-10%] w-[50%] h-[50%] bg-[#A855F7]/20 blur-[120px] rounded-full pointer-events-none" />
ui/src/app/App.tsx:637:              <Card className="bg-[#111827]/80 backdrop-blur-xl border-[#1F2937] p-8 shadow-2xl rounded-3xl mx-auto">
ui/src/app/App.tsx:639:                  <div className="w-16 h-16 bg-[#2563EB] rounded-2xl flex items-center justify-center">
ui/src/app/App.tsx:646:                <p className="text-xs text-[#9CA3AF] text-center mb-6">
ui/src/app/App.tsx:658:                    className="bg-[#0B1220] border-[#374151] text-white h-12 rounded-xl" 
ui/src/app/App.tsx:666:                    className="bg-[#0B1220] border-[#374151] text-white h-12 rounded-xl" 
ui/src/app/App.tsx:669:                  <Button type="submit" className="w-full h-12 bg-[#2563EB] hover:bg-[#1d4ed8] text-white font-bold rounded-xl">
ui/src/styles/theme.css:6:  --background: #0B1220;
ui/src/styles/theme.css:7:  --foreground: #E5E7EB;
ui/src/styles/theme.css:8:  --card: #111827;
ui/src/styles/theme.css:9:  --card-foreground: #E5E7EB;
ui/src/styles/theme.css:10:  --popover: #1F2937;
ui/src/styles/theme.css:11:  --popover-foreground: #E5E7EB;
ui/src/styles/theme.css:12:  --primary: #3B82F6;
ui/src/styles/theme.css:14:  --primary-foreground: #ffffff;
ui/src/styles/theme.css:15:  --secondary: #1F2937;
ui/src/styles/theme.css:16:  --secondary-foreground: #E5E7EB;
ui/src/styles/theme.css:17:  --muted: #374151;
ui/src/styles/theme.css:18:  --muted-foreground: #9CA3AF;
ui/src/styles/theme.css:19:  --accent: #22C55E;
ui/src/styles/theme.css:20:  --accent-foreground: #0B1220;
ui/src/styles/theme.css:21:  --highlight: #A855F7;
ui/src/styles/theme.css:22:  --destructive: #EF4444;
ui/src/styles/theme.css:23:  --destructive-foreground: #ffffff;
ui/src/styles/theme.css:24:  --success: #10B981;
ui/src/styles/theme.css:25:  --success-foreground: #ffffff;
ui/src/styles/theme.css:26:  --warning: #F59E0B;
ui/src/styles/theme.css:27:  --warning-foreground: #0B1220;
ui/src/styles/theme.css:28:  --border: #1F2937;
ui/src/styles/theme.css:29:  --input: #1F2937;
ui/src/styles/theme.css:30:  --input-background: #0B1220;
ui/src/styles/theme.css:31:  --switch-background: #374151;
ui/src/styles/theme.css:32:  --ring: #2563EB;
ui/src/styles/theme.css:51:  --chart-1: #2563EB;
ui/src/styles/theme.css:52:  --chart-2: #22C55E;
ui/src/styles/theme.css:53:  --chart-3: #A855F7;
ui/src/styles/theme.css:54:  --chart-4: #F59E0B;
ui/src/styles/theme.css:55:  --chart-5: #EF4444;
ui/src/styles/theme.css:57:  --sidebar: #111827;
ui/src/styles/theme.css:58:  --sidebar-foreground: #E5E7EB;
ui/src/styles/theme.css:59:  --sidebar-primary: #2563EB;
ui/src/styles/theme.css:60:  --sidebar-primary-foreground: #E5E7EB;
ui/src/styles/theme.css:61:  --sidebar-accent: #1F2937;
ui/src/styles/theme.css:62:  --sidebar-accent-foreground: #E5E7EB;
ui/src/styles/theme.css:63:  --sidebar-border: #1F2937;
ui/src/styles/theme.css:64:  --sidebar-ring: #2563EB;
ui/src/styles/theme.css:68:  --background: #0B1220;
ui/src/styles/theme.css:69:  --foreground: #E5E7EB;

## 3. Hardcoded Border Radii

ui/src/styles/node-switch.css:11:  border-radius: 50px;
ui/src/styles/console.css:62:  border-radius: var(--spacing-8);
ui/src/styles/console.css:89:    border-radius: var(--spacing-8);
ui/src/styles/console.css:118:  border-radius: var(--radius-xs);
ui/src/styles/console.css:137:  border-radius: var(--radius-xs);
ui/src/styles/console.css:202:  border-radius: var(--radius-xs);
ui/src/styles/console.css:269:  border-radius: var(--radius-xs);
ui/src/styles/console.css:304:  border-radius: var(--radius-xs);
ui/src/styles/console.css:365:  border-radius: var(--radius-xs);
ui/src/styles/console.css:371:  border-radius: var(--radius-xs);
ui/src/styles/console.css:422:  border-radius: var(--radius-xs);
ui/src/styles/console.css:436:  border-radius: var(--radius-xs);
ui/src/styles/console.css:448:  border-radius: var(--radius-xs);
ui/src/styles/console.css:561:  border-radius: var(--radius-xs);
ui/src/styles/console.css:603:  border-radius: var(--radius-xs);
ui/src/styles/console.css:650:  border-radius: var(--spacing-12);
ui/src/styles/console.css:672:  border-radius: var(--spacing-10);
ui/src/styles/console.css:737:  border-radius: var(--spacing-16);
ui/src/styles/console.css:789:  border-radius: var(--spacing-16);
ui/src/styles/console.css:809:  border-radius: var(--spacing-12);
ui/src/styles/console.css:869:  border-radius: 8px;
ui/src/styles/console.css:890:  border-radius: 8px;
ui/src/styles/console.css:915:  border-radius: 999px;
ui/src/styles/console.css:928:  border-radius: 999px;
ui/src/styles/console.css:998:  border-radius: 16px;
ui/src/styles/console.css:1031:  border-radius: 6px;
ui/src/styles/console.css:1057:  border-radius: 14px;
ui/src/styles/console.css:1099:  border-radius: var(--spacing-6);
ui/src/styles/console.css:1131:  border-radius: var(--radius-lg);
ui/src/styles/console.css:1199:  border-radius: var(--radius-xs);
ui/src/styles/console.css:1377:  border-radius: 4px;
ui/src/styles/console.css:1399:  border-radius: var(--spacing-12);
ui/src/app/components/web/animated-folder.css:36:  border-radius: 4px;
ui/src/app/components/web/animated-folder.css:69:  border-radius: 3px;
ui/src/app/components/web/animated-folder.css:86:  border-radius: 4px;
ui/src/app/components/web/node-skeleton.css:41:  border-radius: 12px;
ui/src/app/components/web/node-skeleton.css:74:  border-radius: 20px;
ui/src/app/components/web/node-skeleton.css:178:  border-radius: 50%;

## 4. Hardcoded Shadows

ui/src/styles/node-switch.css:23:  box-shadow: 0 4px 6px -1px rgba(0, 0, 0, 0.1), 0 2px 4px -1px rgba(0, 0, 0, 0.06);
ui/src/styles/node-switch.css:38:  box-shadow: 0px 0px 30px rgba(111, 194, 255, 0.4);
ui/src/styles/console.css:66:  box-shadow: 0 var(--spacing-4) var(--spacing-12) rgba(111, 194, 255, 0.2);
ui/src/styles/console.css:99:    box-shadow: 0 0 0 3px rgba(111, 194, 255, 0.1);
ui/src/styles/console.css:518:  box-shadow: inset 2px 0 0 var(--color-sky-crayon);
ui/src/styles/console.css:1056:  box-shadow: 0 20px 50px rgba(0, 0, 0, 0.6), 0 0 0 1px rgba(255,255,255,0.05);
ui/src/styles/console.css:1102:  box-shadow: 0 0 15px rgba(111, 194, 255, 0.2);
ui/src/styles/console.css:1133:  box-shadow: var(--shadow-subtle);
ui/src/styles/console.css:1140:  box-shadow: var(--shadow-subtle);
ui/src/styles/console.css:1185:  box-shadow: var(--spacing-20) 0 var(--spacing-60) rgba(0, 0, 0, 0.5);
ui/src/styles/console.css:1400:  box-shadow: 0 var(--spacing-20) var(--spacing-50) rgba(0, 0, 0, 0.5);
ui/src/app/components/web/animated-folder.css:120:  box-shadow: 0 4px 10px rgba(0,0,0,0.3);
ui/src/app/components/web/animated-folder.css:127:  box-shadow: inset 0 10px 20px rgba(96, 165, 250, 0.3);
ui/src/app/components/web/node-skeleton.css:49:  box-shadow: 0 0 20px rgba(37, 99, 235, 0.1);
ui/src/app/components/web/node-skeleton.css:78:  box-shadow: 0 25px 50px -12px rgba(0, 0, 0, 0.5);

## 5. Typography Values Not Using Tokens

ui/src/styles/animated-inputs.css:15:  font-size: 16px;
ui/src/styles/animated-inputs.css:40:  font-size: 15px;
ui/src/styles/animated-inputs.css:51:  font-size: 13px;
ui/src/styles/theme.css:5:  --font-size: 16px;
ui/src/styles/node-switch.css:19:  font-size: 0.95em;
ui/src/styles/console.css:870:  font-size: 13px;
ui/src/styles/console.css:891:  font-size: 12px;
ui/src/styles/console.css:917:  font-size: 10px;
ui/src/styles/console.css:972:  font-size: 18px;
ui/src/styles/console.css:979:  font-size: 13px;
ui/src/app/components/web/node-skeleton.css:59:  font-size: 10px;
ui/src/app/components/web/node-skeleton.css:108:  font-size: 7px;
ui/src/app/components/web/node-skeleton.css:121:  font-size: 8px;
ui/src/app/components/web/node-skeleton.css:159:  font-size: 11px;

## 6. Spacing Values Not Using Tokens

ui/src/styles/index.css:97:  --section-gap: 80px;
ui/src/styles/index.css:99:  --element-gap: 8px;
ui/src/styles/node-switch.css:17:  gap: 12px;
ui/src/styles/console.css:876:  gap: 8px;
ui/src/styles/console.css:897:  gap: 8px;
ui/src/styles/console.css:913:  gap: 6px;
ui/src/styles/console.css:1052:  gap: 8px;
ui/src/styles/console.css:1290:    gap: 8px;
ui/src/styles/console.css:1323:    gap: 8px;
ui/src/styles/console.css:1330:    gap: 4px;
ui/src/styles/console.css:1349:    gap: 0;
ui/src/app/components/web/node-skeleton.css:47:  gap: 12px;
ui/src/app/components/web/node-skeleton.css:141:  gap: 12px;
ui/src/app/components/shared/FileTable.tsx:72:            <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
ui/src/app/components/shared/FileTable.tsx:124:                  <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
ui/src/app/components/web/console/FileTable.tsx:83:              <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
ui/src/app/components/web/console/FileTable.tsx:141:                    <div style={{ display: "flex", alignItems: "center", gap: 8 }}>

ui/src/styles/animated-inputs.css:14:  padding: 12px 0;
ui/src/styles/theme.css:219:    padding: 0;
ui/src/styles/index.css:98:  --card-padding: 40px;
ui/src/styles/index.css:160:    padding: 0;
ui/src/styles/node-switch.css:9:  padding: 12px 28px;
ui/src/styles/console.css:38:    padding: 0;
ui/src/styles/console.css:42:    padding: 0 var(--spacing-16);
ui/src/styles/console.css:77:    padding: 0 var(--spacing-20);
ui/src/styles/console.css:103:    padding: 0 var(--spacing-16);
ui/src/styles/console.css:260:  padding: 0 var(--spacing-1.5);
ui/src/styles/console.css:268:  padding: 0 var(--spacing-3);
ui/src/styles/console.css:522:  padding: 0 var(--spacing-5);
ui/src/styles/console.css:728:  padding: 40px 24px;
ui/src/styles/console.css:914:  padding: 6px 12px;
ui/src/styles/console.css:959:  padding: 80px 24px;
ui/src/styles/console.css:1020:  padding: 24px;
ui/src/styles/console.css:1058:  padding: 8px 18px;
ui/src/styles/console.css:1272:    padding: 0 8px 0 12px;
ui/src/styles/console.css:1281:    padding: 0 8px;
ui/src/styles/console.css:1289:    padding: 0 8px;

ui/src/styles/animated-inputs.css:4:  margin: 24px 0 32px;
ui/src/styles/theme.css:218:    margin: 0;
ui/src/styles/index.css:159:    margin: 0;
ui/src/styles/console.css:412:  margin: 0;
ui/src/styles/console.css:748:  margin: 0 0 var(--spacing-8) 0;
ui/src/styles/console.css:754:  margin: 0;
ui/src/styles/console.css:975:  margin: 0 0 8px 0;
ui/src/styles/console.css:982:  margin: 0;
ui/src/styles/console.css:997:  margin: 12px;

## 8. Radius System

ui/src/styles/node-switch.css:11:  border-radius: 50px;
ui/src/styles/console.css:869:  border-radius: 8px;
ui/src/styles/console.css:890:  border-radius: 8px;
ui/src/styles/console.css:915:  border-radius: 999px;
ui/src/styles/console.css:928:  border-radius: 999px;
ui/src/styles/console.css:998:  border-radius: 16px;
ui/src/styles/console.css:1031:  border-radius: 6px;
ui/src/styles/console.css:1057:  border-radius: 14px;
ui/src/styles/console.css:1377:  border-radius: 4px;
ui/src/app/components/web/animated-folder.css:36:  border-radius: 4px;
ui/src/app/components/web/animated-folder.css:69:  border-radius: 3px;
ui/src/app/components/web/animated-folder.css:86:  border-radius: 4px;
ui/src/app/components/web/node-skeleton.css:41:  border-radius: 12px;
ui/src/app/components/web/node-skeleton.css:74:  border-radius: 20px;
ui/src/app/components/web/node-skeleton.css:178:  border-radius: 50%;

## 9. Missing Tokens

Check for referenced tokens that may not be defined in tailwind.css or console.css
