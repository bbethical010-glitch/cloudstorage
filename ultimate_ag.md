
# EASY STORAGE CLOUD
# ENTERPRISE REDESIGN PRD + ANTIGRAVITY IMPLEMENTATION SPECIFICATION
# VERSION 2.0 — CODEBASE SAFE EDITION

## CRITICAL DIRECTIVE

THIS IS A NON-DESTRUCTIVE REDESIGN.

Antigravity MUST preserve:

- WebRTC architecture
- Relay fallback architecture
- Zustand stores
- Android bridge contract
- Existing API endpoints
- Existing transport abstractions
- Existing authentication model
- Existing SAF storage model
- Existing role model

UI improvements MUST be implemented as a presentation-layer refactor.

Do NOT rewrite backend architecture unless explicitly required.

----------------------------------------------------------------------
# SECTION 1 — IMPLEMENTATION STRATEGY
----------------------------------------------------------------------

RULE #1

Do not replace working business logic.

RULE #2

Create new UI components around existing hooks.

RULE #3

Continue using:

useWebRTC()
useFileBrowser()
useFileActions()
useUIStore()
useFileStore()
useWebRTCStore()

RULE #4

Never bypass apiFetch().

Never call fetch() directly.

RULE #5

Preserve Android Bridge compatibility.

----------------------------------------------------------------------
# SECTION 2 — TARGET PRODUCT
----------------------------------------------------------------------

The finished product should feel like:

Google Drive simplicity
+
Dropbox usability
+
Synology observability
+
Tailscale connectivity transparency
+
Linear design quality

----------------------------------------------------------------------
# SECTION 3 — COMPLETE SCREEN INVENTORY
----------------------------------------------------------------------

ANDROID

1. Welcome
2. Storage Selection
3. Permissions
4. Verification
5. Ready Screen
6. Dashboard
7. Files
8. Transfers
9. Share Center
10. Health Center
11. Diagnostics Center
12. Settings

WEB

1. Dashboard
2. Files
3. Shared
4. Transfers
5. Activity
6. Security
7. Settings
8. Help

----------------------------------------------------------------------
# SECTION 4 — DASHBOARD WIREFRAME
----------------------------------------------------------------------

+------------------------------------------------------+
| CLOUD STATUS                                         |
| READY FOR ACCESS                                     |
| 3 USERS • 148 GB FREE                                |
| [START] [STOP] [SHARE]                               |
+------------------------------------------------------+

+--------------------+-------------------------------+
| HEALTH SCORE       | STORAGE                       |
| 96/100             | 148 GB FREE                   |
+--------------------+-------------------------------+

+------------------------------------------------------+
| ACTIVE TRANSFERS                                     |
+------------------------------------------------------+

+------------------------------------------------------+
| RECENT ACTIVITY                                      |
+------------------------------------------------------+

RULES

Status must always be visible.

No scrolling required to understand system state.

----------------------------------------------------------------------
# SECTION 5 — DASHBOARD COMPONENTS
----------------------------------------------------------------------

HeroStatusCard

Props:

status
users
storage
lastActivity

HealthCard

Props:

score
issues

TransferPreviewCard

Props:

activeTransfers

ActivityPreviewCard

Props:

recentEvents

----------------------------------------------------------------------
# SECTION 6 — FILE BROWSER SPECIFICATION
----------------------------------------------------------------------

LEFT SIDEBAR

Recent
Favorites
Shared
Downloads
Trash

CENTER

Files

RIGHT

Metadata

Preview

History

Permissions

----------------------------------------------------------------------
# SECTION 7 — FILE OPERATIONS UX
----------------------------------------------------------------------

Every action requires:

Loading State

Success State

Failure State

Recovery State

Example:

Delete File

Loading:
Deleting...

Success:
File deleted

Failure:
Unable to delete file

Recovery:
Retry

----------------------------------------------------------------------
# SECTION 8 — TRANSFER CENTER
----------------------------------------------------------------------

Replace bottom transfer strip.

Create full transfer workspace.

Tabs:

Active
Queued
Completed
Failed

Transfer Card

Filename

Size

Speed

ETA

Progress

Connection Route

Pause

Resume

Retry

Cancel

----------------------------------------------------------------------
# SECTION 9 — SHARE CENTER
----------------------------------------------------------------------

Page Layout

Share Link Card

QR Code Card

Sessions Card

Analytics Card

Permissions Card

----------------------------------------------------------------------
# SECTION 10 — HEALTH CENTER
----------------------------------------------------------------------

Health Score Formula

Storage 20%
Network 20%
Permissions 20%
Service 20%
Reachability 20%

Every issue:

Problem

Impact

Fix

Action Button

----------------------------------------------------------------------
# SECTION 11 — DIAGNOSTICS CENTER
----------------------------------------------------------------------

Checks

Storage Access

Folder Access

Notification Permission

Battery Optimization

Foreground Service

Tunnel Reachability

Direct Connectivity

Fallback Connectivity

Each check:

PASS

WARNING

FAIL

----------------------------------------------------------------------
# SECTION 12 — SECURITY CENTER
----------------------------------------------------------------------

Sections

Sessions

Permissions

Audit Log

Alerts

Encryption

Session Card

Device

Browser

Location

Duration

Disconnect

----------------------------------------------------------------------
# SECTION 13 — ACTIVITY CENTER
----------------------------------------------------------------------

Timeline View

Upload

Delete

Rename

Move

Share

Role Change

User Connect

User Disconnect

Each item expandable.

----------------------------------------------------------------------
# SECTION 14 — SEARCH
----------------------------------------------------------------------

Global Search

CMD+K

Search:

Files

Folders

Users

Transfers

Activity

Settings

----------------------------------------------------------------------
# SECTION 15 — DESIGN TOKENS
----------------------------------------------------------------------

Background:
#0B1220

Surface:
#111827

Border:
#1F2937

Primary:
#2563EB

Success:
#10B981

Warning:
#F59E0B

Danger:
#EF4444

Typography:

Display 40

H1 32

H2 24

H3 20

Body 16

Caption 14

----------------------------------------------------------------------
# SECTION 16 — MOTION SYSTEM
----------------------------------------------------------------------

150ms
250ms
350ms

Allowed

Fade

Slide

Scale

Avoid excessive animation.

----------------------------------------------------------------------
# SECTION 17 — EMPTY STATES
----------------------------------------------------------------------

No Files

Illustration
Upload Button

No Activity

Illustration
Learn More

No Transfers

Illustration
Upload Files

----------------------------------------------------------------------
# SECTION 18 — ACCESSIBILITY
----------------------------------------------------------------------

WCAG 2.2 AA

Keyboard Support

Screen Readers

Reduced Motion

High Contrast

Focus States

----------------------------------------------------------------------
# SECTION 19 — RESPONSIVE RULES
----------------------------------------------------------------------

Mobile

Single Column

Tablet

Two Column

Desktop

Three Column

----------------------------------------------------------------------
# SECTION 20 — ANTIGRAVITY EXECUTION RULES
----------------------------------------------------------------------

PHASE 1

Create Design System

PHASE 2

Create New Components

PHASE 3

Replace Existing Screens Incrementally

PHASE 4

Remove Deprecated Components

PHASE 5

Accessibility Audit

PHASE 6

Production QA

IMPORTANT

Never perform large-scale rewrites.

Use feature flags where possible.

Maintain backwards compatibility.

Existing hooks and APIs remain source of truth.

----------------------------------------------------------------------
# SECTION 21 — ACCEPTANCE CRITERIA
----------------------------------------------------------------------

A redesign is accepted only if:

1. Existing file operations continue functioning.
2. Existing WebRTC transport continues functioning.
3. Existing relay fallback continues functioning.
4. Existing Android bridge continues functioning.
5. No API contracts are changed.
6. Dashboard communicates state within 3 seconds.
7. Sharing requires under 2 actions.
8. Diagnostics explain all failures.
9. Accessibility passes WCAG AA.
10. UX quality is comparable to top cloud products.

END OF DOCUMENT
