# Easy Storage Cloud — UI Element & Screen Requirements

## 1. Purpose

This document defines the UI requirements for a complete redesign of the Easy Storage Cloud web console and Android application.

The objective is to create two clients of the same product:

- **Web Console:** dense, powerful, desktop-first, keyboard/mouse optimized.
- **Android App:** touch-first, simplified, contextual, mobile optimized.

Both platforms must share the same Easy Storage Cloud visual language, design tokens, terminology, permissions model, status language, and interaction principles.

---

## 2. Product-Wide Design Principles

### Visual Language

Use the existing Easy Storage Cloud neo-brutalist design system:

- Solid surfaces.
- Clear visible borders.
- Deliberate shadows.
- Monospace-first typography.
- Systematic spacing.
- Strong visual hierarchy.
- Minimal/no glassmorphism.
- No unnecessary transparency or blur.
- Consistent focus states.
- Accessible contrast.

### Core Design Tokens

- Canvas: `#F4EFEA`
- Surface: `#FFFFFF`
- Primary: `#6FC2FF`
- Accent: `#FFDE00`
- Success: `#38C1B0`
- Warning: `#F5B161`
- Error: `#F38E84`
- Info: `#B291DE`
- Primary text: `#383838`
- Primary font: Aeonik Mono
- Secondary/code font: JetBrains Mono
- 4px-based spacing system.
- Tokenized border radii.
- Tokenized borders and shadows.

All components must consume design tokens rather than introducing arbitrary visual values.

---

# 3. Shared Component Foundation

## 3.1 Buttons

Required variants:

- Primary
- Secondary
- Outline
- Ghost
- Destructive
- Icon-only
- Text/link
- Loading
- Disabled

Requirements:

- Hover state on web.
- Pressed state on Android.
- Disabled state.
- Loading state.
- Keyboard focus state.
- Approximately 48dp minimum touch target on Android.
- Consistent icon/text spacing.
- Destructive actions visually distinguishable.

## 3.2 Inputs

Required:

- Text input
- Password input
- Search input
- Number input
- OTP/code input
- Multiline input
- Read-only input
- Disabled input

States:

- Default
- Hover
- Focus
- Filled
- Error
- Disabled
- Success

Requirements:

- Visible labels.
- Supporting descriptions where useful.
- Inline validation.
- Clear error messages.
- Password visibility toggle.
- Accessible focus indicator.

## 3.3 Selectors

Required:

- Dropdown
- Role selector
- Sort selector
- Filter selector
- Storage selector
- Profile selector
- Permission selector

Android should generally use bottom sheets or native-feeling selection surfaces where appropriate.

## 3.4 Cards

Required variants:

- Standard card
- Metric card
- Storage card
- Activity card
- Transfer card
- User/profile card
- Health/status card
- Warning card
- Empty-state card

Cards require consistent tokenized padding, borders, radius, and shadows.

## 3.5 Badges

Required:

- Role badge
- Status badge
- File type badge
- Transfer status
- Expiration status
- Online/offline status
- Permission badge

Semantic states:

- Success
- Warning
- Error
- Info
- Neutral

## 3.6 Dialogs

Required:

- Confirmation
- Delete confirmation
- Rename
- Create folder
- Share
- Profile creation
- Profile edit
- Error
- Authentication

Requirements:

- Escape to close on web.
- Back dismissal where appropriate on Android.
- Loading state.
- Validation.
- Destructive-action confirmation.

## 3.7 Drawers and Bottom Sheets

Web:

- Side drawer
- Transfer drawer
- Details drawer
- Mobile navigation drawer

Android:

- File action sheet
- Sort/filter sheet
- Share sheet
- Move/copy sheet
- Folder picker

---

# 4. Global Web Console

## 4.1 Sidebar

Required:

- Product logo/name
- Dashboard
- Files/browser
- Transfers
- Shared files
- Vault
- Activity
- Users/profiles where permitted
- Settings
- Help/about
- Storage indicator
- Device/node status
- Collapse control

Requirements:

- Active route indication.
- Hover state.
- Keyboard navigation.
- Nested navigation support.
- Collapsed icon-only mode.
- Responsive mobile drawer.

## 4.2 Top Bar

Required:

- Breadcrumbs
- Global search
- Command palette trigger
- Notifications
- Connection status
- Current-user/profile indicator
- Role badge
- User menu
- Contextual actions

Current-user indicator must show display name and role.

---

# 5. Dashboard

## Storage Overview

Display:

- Total storage
- Used storage
- Free storage
- Percentage used
- Storage progress visualization
- File-type breakdown

Optional:

- Storage trend
- Largest files
- Storage recommendations

## Storage Breakdown

Categories may include:

- Documents
- Images
- Videos
- Audio
- Archives
- Other

Use consistent file-type colors.

## System Health

Display:

- Android node status
- Storage status
- P2P status
- Relay status
- Last heartbeat
- Connection status

States:

- Online
- Offline
- Connecting
- Reconnecting
- Storage unavailable
- Degraded

## Recent Activity

Each activity item supports:

- User/profile
- Action
- File/folder
- Timestamp
- Status
- Optional device/node
- Optional technical detail

Examples:

- File uploaded
- File downloaded
- Folder created
- File shared
- Profile added
- Permission changed
- Device connected
- Transfer failed

## Transfer Summary

Display:

- Active transfers
- Completed transfers
- Failed transfers
- Current transfer speed
- Total transferred data
- Optional ETA

---

# 6. File Browser

This is a primary product screen and should receive the highest UI refinement.

## Breadcrumb Navigation

Required:

- Root/home
- Folder hierarchy
- Current folder
- Clickable ancestor folders
- Back navigation

Android:

- Top app bar
- Back button
- Compact path where useful

## File Toolbar

Required:

- Upload file
- Upload folder
- New folder
- Search
- Sort
- Filter
- Grid/list toggle
- Select
- More actions

Toolbar must adapt to selection state.

## File Table

Columns may include:

- File/folder icon
- Name
- Type
- Size
- Modified date
- Owner/profile
- Sharing status
- Favorite/status
- Actions

Requirements:

- Row hover.
- Row selection.
- Multi-select.
- Select all.
- Context menu.
- Keyboard navigation.
- Responsive columns.

## File Grid

Each card supports:

- Thumbnail/file icon
- Filename
- File type
- Size
- Modified date
- Selection
- Favorite
- Context menu

## File Context Menu

Required:

- Open
- Preview
- Download
- Share
- Copy
- Move
- Rename
- Favorite
- Details
- Delete

Only show actions permitted by the current user's role.

## Multi-Selection Toolbar

When files are selected:

- Selection count
- Download
- Share
- Move
- Copy
- Delete
- Favorite
- More actions

---

# 7. File Preview

Support appropriate previews for:

- Images
- Videos
- Audio
- PDFs
- Text/documents
- Archives where supported

Desktop:

- Large preview area
- File title
- Download
- Share
- More actions
- Close
- Optional metadata panel

Mobile:

- Full-screen viewer
- Compact top bar
- Bottom actions
- Swipe/navigation where appropriate

---

# 8. File Details

Display:

- Filename
- File type
- Size
- Created date
- Modified date
- Owner
- Location/path
- Sharing status
- Permissions
- Link status
- Technical metadata where appropriate

Use a drawer on web and a bottom sheet/full-screen details page on Android.

---

# 9. Upload System

## Upload Entry Points

Support:

- Upload button
- Web drag-and-drop
- File picker
- Folder picker
- Android file picker

## Upload Queue

Each transfer shows:

- Filename
- File size
- Progress
- Percentage
- Transfer speed
- ETA
- Current state
- Pause/resume
- Cancel
- Retry

States:

- Queued
- Uploading
- Paused
- Completed
- Failed
- Cancelled
- Retrying

## Conflict Handling

Provide:

- Replace
- Keep both
- Skip
- Rename automatically

Never silently overwrite files.

---

# 10. Transfer Manager

Create a dedicated transfer surface.

Sections:

- Active
- Queued
- Completed
- Failed

Display:

- Upload/download direction
- Filename
- Progress
- Speed
- ETA
- Source/destination
- P2P/relay transport status where useful
- Retry controls

Web may use a persistent transfer drawer or transfer center.

Android should have a Transfers screen plus compact progress indicators.

---

# 11. Sharing

## Share Dialog

Required:

- File/folder name
- Recipient/profile where applicable
- Permission
- Link expiration
- Optional password
- Download permission
- Copy link

## Permission Selector

### Viewer

- View
- Download where permitted

### Contributor

- Viewer capabilities
- Upload
- Modify where permitted

### Manager

- Contributor capabilities
- File management
- Sharing management

### Owner

- Full access
- User/profile management
- System-level controls

The UI must explain permissions rather than only displaying role names.

## Share Link Management

Display:

- Link
- Target file/folder
- Created by
- Permission
- Created date
- Expiration
- Status
- Copy
- Revoke

Statuses:

- Active
- Expiring soon
- Expired
- Revoked

---

# 12. User Profiles / RBAC

This feature must create visible functional differentiation between users.

## Profile List

Display:

- Display name
- Role badge
- Status
- Created date
- Storage allocation if applicable
- Edit
- Revoke/delete

## Add Profile

Fields:

- Display name
- Role
- Password
- Confirm password
- Optional personal storage configuration

Validation:

- Required display name
- Strong password
- Password confirmation
- Valid role
- Duplicate profile handling

## Edit Profile

OWNER may:

- Change display name
- Change role
- Change password
- Adjust personal storage if supported
- Revoke access

Restrictions:

- Owner role cannot be changed.
- Owner cannot be deleted.
- Non-owner users cannot access owner-only controls.

## Role-Based UI

### Viewer

Can:

- Browse allowed files
- Preview
- Download
- View permitted shares

Cannot:

- Upload
- Delete
- Rename
- Move
- Manage profiles
- Change settings
- Create shares unless explicitly allowed

### Contributor

Can additionally:

- Upload
- Create folders where permitted
- Modify files
- Rename files where permitted

Cannot:

- Manage profiles
- Change server settings

### Manager

Can additionally:

- Manage files
- Manage sharing
- View activity
- Manage appropriate operational settings

Cannot:

- Change owner credentials
- Delete owner
- Perform owner-only system actions

### Owner

Full access.

The UI must actually change by role. Merely changing the displayed profile name or badge is insufficient.

---

# 13. Authentication

## Web

Support:

- Profile selector
- Display name
- Password
- Login
- Authentication error
- Loading state

After authentication:

- Load role permissions.
- Show current user.
- Render role-specific navigation/actions.

## Android

Support:

- Profile selection where appropriate
- Authentication
- Role-aware navigation
- Secure session handling

---

# 14. Search

Global search should support:

- Files
- Folders
- Profiles where permitted
- Actions

UI:

- Search input
- Recent searches
- Suggestions
- Filters
- Results
- Empty state
- Keyboard navigation on web

Filters:

- File type
- Date
- Owner
- Folder/location
- Shared status

---

# 15. Command Palette

Web-first feature.

Trigger via:

- Keyboard shortcut
- Search button

Actions:

- Search files
- Upload
- Upload folder
- New folder
- Download selection
- Share
- Move
- Delete
- Open transfers
- Open settings
- Switch profile
- View activity

All commands must respect RBAC.

---

# 16. Settings

Recommended categories:

- General
- Appearance
- Storage
- Transfers
- Sharing
- Users & Roles
- Security
- Notifications
- Network
- Advanced
- About

Each setting row should have:

- Title
- Description
- Control
- Current state
- Optional reset

---

# 17. Android Settings

Use mobile-native patterns.

Required:

- Profile management
- Storage selection
- Transfer settings
- Sharing settings
- Security
- Notifications
- Network/connection
- Appearance
- About

Controls:

- Switch
- Radio selection
- Dropdown/bottom sheet
- Text input
- Slider
- Navigation row

---

# 18. Android Navigation

The Android app must not be a shrunken web console.

Recommended:

- Top app bar
- Bottom navigation or navigation rail depending on width
- Contextual action bar
- Floating action button where useful
- Bottom sheets
- Full-screen pages for complex flows

Primary destinations:

- Dashboard/home
- Files
- Transfers
- Shared
- Vault
- Settings

Role-based destinations should be hidden or disabled when inaccessible.

---

# 19. Android File Interaction

Required:

- Tap to open
- Long press to select
- Multi-select
- Contextual toolbar
- File action bottom sheet
- Pull-to-refresh where useful
- Discoverable non-destructive gestures

Long-press selection toolbar:

- Selection count
- Share
- Download
- Move
- Delete
- More

---

# 20. Pairing / Device Setup

Create a dedicated pairing experience.

Support:

- QR code
- Share code
- Waiting state
- Connected state
- Failure state
- Retry
- Reconnecting
- Device identity

Display:

- Device name
- Node ID where appropriate
- Connection status
- Last heartbeat

---

# 21. Connection Health

Expose:

- Online
- Connecting
- Connected
- Reconnecting
- Offline
- Storage unavailable
- Relay unavailable
- P2P unavailable

Do not expose raw technical errors by default.

Provide:

- Human-readable explanation
- Retry
- Expandable technical details where appropriate

---

# 22. Vault

Required:

- Vault lock state
- Unlock screen
- Password/PIN input
- Biometric support if implemented
- Locked file list
- File preview
- Add to vault
- Remove from vault
- Auto-lock status

---

# 23. Notifications

Required:

- Toast
- Inline notification
- Persistent banner
- Notification center
- Activity entry

Types:

- Upload completed
- Upload failed
- Download completed
- Storage nearly full
- Device connected
- Device disconnected
- Share created
- Share expired
- Profile created
- Permission changed

Messages must be human-readable.

---

# 24. Empty States

Create dedicated empty states for:

- Empty root
- Empty folder
- No search results
- No transfers
- No shared files
- No profiles
- No activity
- Empty vault

Each meaningful empty state should contain:

1. Icon/illustration.
2. Short heading.
3. Explanation.
4. Primary action.
5. Optional secondary action.

---

# 25. Error States

Required:

- Network failure
- Relay unavailable
- Android node offline
- Storage unavailable
- Authentication failure
- Permission denied
- File not found
- Upload failure
- Download failure
- Share failure
- Invalid link
- Expired link

Use human-readable messages. Technical details should be expandable.

---

# 26. Loading States

Required:

- Skeleton
- Spinner
- Progress bar
- Button loading
- Page loading
- File loading
- Preview loading

Avoid unnecessary full-screen spinners. Prefer skeletons for predictable content layouts.

---

# 27. Accessibility

## Web

- Keyboard navigation.
- Visible focus rings.
- Logical tab order.
- Escape handling.
- Semantic HTML.
- ARIA labels where required.
- Accessible dialogs.
- Screen-reader-friendly status messages.
- Sufficient contrast.

## Android

- Approximately 48dp minimum touch targets.
- Content descriptions.
- TalkBack support.
- Text scaling.
- Sufficient contrast.
- Never rely on color alone.

---

# 28. Responsive Web Behavior

Support:

- Large desktop
- Standard desktop
- Tablet
- Small tablet
- Mobile

Do not merely scale down the desktop UI.

On smaller screens:

- Sidebar becomes drawer.
- Tables become cards/list layouts.
- Toolbars collapse.
- Secondary actions move into menus.
- Details move into drawers.
- Multi-column layouts stack.

---

# 29. Web Keyboard Interaction

Implement where appropriate:

- Search shortcut
- Command palette shortcut
- Escape to close
- Enter to activate
- Arrow navigation in menus
- Shift selection
- Ctrl/Cmd+A selection
- Delete confirmation
- Keyboard file navigation

---

# 30. Micro-interactions

Useful interactions include:

- Button press
- Hover
- Focus
- Selection
- Upload start
- Upload progress
- Upload completion
- File deletion
- Share creation
- Connection established
- Connection lost
- Profile switching

Animations must be short, purposeful, non-blocking, and compatible with reduced-motion preferences.

---

# 31. Design System Compliance

Every new component must:

- Use design tokens.
- Avoid hardcoded colors.
- Avoid arbitrary spacing.
- Avoid arbitrary typography.
- Avoid arbitrary radius values.
- Avoid arbitrary shadows.
- Avoid prohibited glassmorphism.
- Reuse shared components where possible.
- Use semantic color tokens.

If a needed value does not exist:

1. Add a semantic token.
2. Document it.
3. Reuse it consistently.

Never add one-off visual values directly to a component.

---

# 32. Component Naming

Use a consistent Easy Storage Cloud naming scheme.

Examples:

- `ESCButton`
- `ESCInput`
- `ESCCard`
- `ESCBadge`
- `ESCDialog`
- `ESCBottomSheet`
- `ESCFileRow`
- `ESCFileCard`
- `ESCFileToolbar`
- `ESCTransferItem`
- `ESCProfileCard`
- `ESCStatusIndicator`
- `ESCEmptyState`
- `ESCErrorState`

Web and Android equivalents should share conceptual naming where practical.

---

# 33. Web Screen Inventory

Minimum required screens:

1. Login/Profile Selection
2. Dashboard
3. File Browser
4. File Preview
5. File Details
6. Transfers
7. Shared Files
8. Share Link Management
9. User Profiles/RBAC
10. Activity
11. Vault
12. Settings
13. Connection/Device Status
14. Search Results
15. Error/Offline states

---

# 34. Android Screen Inventory

Minimum required screens:

1. Onboarding
2. Device/Storage Setup
3. Pairing
4. Login/Profile Selection where required
5. Dashboard
6. File Browser
7. File Preview
8. File Details
9. Upload/Transfer Manager
10. Shared Files
11. Share creation
12. Vault
13. User Profiles/RBAC
14. Settings
15. Connection Health
16. Notifications/activity
17. Empty/error/offline states

---

# 35. Feature Parity Matrix

| Feature | Web | Android |
|---|---|---|
| Dashboard | Required | Required |
| File browser | Required | Required |
| Grid/list view | Required | Recommended |
| Upload | Required | Required |
| Download | Required | Required |
| Transfers | Required | Required |
| Preview | Required | Required |
| Sharing | Required | Required |
| Share links | Required | Required |
| RBAC | Required | Required |
| Profile management | Required | Required |
| Search | Required | Required |
| Command palette | Required | Not required |
| Keyboard shortcuts | Required | Not applicable |
| Vault | Required | Required |
| Settings | Required | Required |
| Pairing | Required | Required |
| Connection health | Required | Required |
| Activity | Required | Required |
| Notifications | Required | Required |
| Drag/drop | Required | Not applicable |
| Bottom sheets | Optional | Required |
| Contextual toolbar | Required | Required |

---

# 36. RBAC UI Enforcement

RBAC must be enforced by the UI while the backend remains authoritative.

The frontend should:

- Hide inaccessible navigation items.
- Disable inaccessible actions where appropriate.
- Remove destructive controls for restricted roles.
- Show read-only states.
- Display current role.
- Explain permissions where useful.

Never rely on frontend visibility as the security boundary.

---

# 37. Security-Sensitive UI

Never display:

- Password hashes.
- Password salts.
- Session secrets.
- Raw authentication tokens.

Technical diagnostics must never expose credentials or secrets.

---

# 39. Implementation Priority

## Phase 1 — Foundation

- Design tokens
- Typography
- Colors
- Spacing
- Borders
- Radius
- Shadows
- Buttons
- Inputs
- Cards
- Badges
- Dialogs
- Sheets

## Phase 2 — Navigation

- Web sidebar
- Web top bar
- Android navigation
- Breadcrumbs
- Profile indicator
- Connection indicator

## Phase 3 — Core Storage

- Dashboard
- File browser
- File rows
- File cards
- Toolbar
- Context menus
- Preview
- Details

## Phase 4 — Transfers

- Upload
- Download
- Queue
- Progress
- Retry
- Transfer manager

## Phase 5 — Sharing

- Share dialog
- Permissions
- Share links
- Expiration
- Link management

## Phase 6 — Profiles/RBAC

- Profile list
- Add profile
- Edit profile
- Role management
- Role-specific UI
- Current-user indicator

## Phase 7 — Android UX

- Bottom sheets
- Long-press selection
- Contextual toolbar
- Mobile file actions
- Pairing
- Device setup

## Phase 8 — Settings/Security

- Settings
- Vault
- Security
- Notifications
- Network/connection

## Phase 9 — States

- Empty states
- Loading states
- Error states
- Offline states
- Reconnecting states

## Phase 10 — Polish

- Accessibility
- Keyboard navigation
- Responsive behavior
- Micro-interactions
- Reduced-motion support
- Performance
- Final design-system audit

---

# 40. Definition of Done

The redesign is complete only when:

- Web console and Android app use the same design language.
- Every major feature has a dedicated UI.
- Every role has visibly different capabilities.
- Unauthorized actions are hidden or disabled.
- File management works in appropriate desktop and mobile layouts.
- Upload/download progress is clearly visible.
- Sharing and expiration states are clear.
- Profile management is functional.
- Connection health is understandable.
- Empty/error/loading states exist.
- Android uses touch-first interactions rather than a shrunken desktop layout.
- Web supports keyboard/mouse interactions.
- Interactive controls have accessible focus/selection states.
- No prohibited glassmorphism remains.
- Components consume design tokens.
- Unnecessary hardcoded visual values are removed.
- UI changes do not break existing storage, authentication, relay, P2P, WebRTC, or transfer functionality.
- Backend authorization remains authoritative.
- Android APK and web console build successfully.
- UI is tested across desktop and Android screen sizes.
