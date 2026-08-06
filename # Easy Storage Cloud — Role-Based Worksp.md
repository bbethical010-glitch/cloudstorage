# Easy Storage Cloud — Role-Based Workspace System Enhancement

## Objective

The multi-profile authentication system is implemented and working, but it currently provides almost no practical value because every profile sees nearly the same application.

I want to transform this from **multiple login accounts** into a true **Role-Based Workspace System**.

### Important Constraints

Do **NOT** redesign authentication.

Do **NOT** modify PBKDF2.

Do **NOT** modify relay networking.

Do **NOT** modify WebRTC.

Do **NOT** replace the existing RBAC implementation.

Instead, build a complete role-aware experience where each user type has a clearly different UI, different capabilities, different dashboards, and different workflows.

---

# Overall Goal

Every profile should immediately feel different after login.

A **Viewer** should instantly recognize they are a Viewer.

A **Contributor** should immediately understand what they can contribute.

A **Manager** should have moderation and collaboration tools.

The **Owner** should have complete administrative control.

The application should feel similar to **Google Workspace**, **GitHub Organizations**, **Dropbox Business**, or **Notion Teams**, where every role experiences a different product.

---

# Role Responsibilities

## OWNER

Complete system administrator.

### Permissions

- Manage storage
- Create folders
- Delete folders
- Delete files
- Rename files
- Move files
- Share files
- Revoke shares
- Generate share links
- Manage users
- Create users
- Delete users
- Change roles
- Reset passwords
- View activity logs
- View analytics
- View diagnostics
- View relay status
- View node status
- Manage storage
- View storage usage
- Manage vault
- Manage settings
- Manage permissions
- View every upload
- View every download
- View audit logs
- View login history
- View device history
- View security alerts

### Dashboard

The Owner dashboard should contain:

- Storage Analytics
- Connected Users
- Recent Activity
- Node Health
- Relay Status
- Quick Actions
- Security Alerts
- Transfer Overview
- Pending Invitations
- System Health

---

## MANAGER

Managers can manage content but cannot manage the Owner.

### Permissions

Can:

- Upload
- Download
- Rename
- Move
- Delete files
- Create folders
- Approve shared content
- Manage Contributors
- Invite Contributors
- Generate links
- Manage permissions on files they own
- View activity logs
- View uploads
- View downloads

Cannot:

- Delete Owner
- Change Owner role
- Modify system settings
- Modify relay
- Modify diagnostics

### Dashboard

Should emphasize:

- Team Activity
- Pending Uploads
- Pending Shares
- Storage Health
- Contributor Activity
- Quick Moderation

---

## CONTRIBUTOR

Contributors can contribute content.

### Permissions

Can:

- Upload
- Download
- Edit
- Rename their own files
- Share files they own
- Create folders inside allowed locations
- Comment
- View activity

Cannot:

- Delete storage
- Delete system folders
- Manage users
- Access diagnostics
- Change settings

### Dashboard

Should emphasize:

- Recent Files
- Assigned Work
- My Uploads
- My Shares
- Quick Upload
- Recent Activity
- Storage Quota

---

## VIEWER

Read-only experience.

### Permissions

Can:

- Browse
- Preview
- Download
- Search
- Favorite

Cannot:

- Upload
- Delete
- Rename
- Move
- Create folders
- Share
- Settings
- Diagnostics

### Dashboard

Should emphasize:

- Recent Files
- Shared With Me
- Favorites
- Recent Activity
- Quick Search

---

# Personal Workspaces

Each non-owner profile may optionally have:

```
/private/{profileId}
```

Only:

- That profile
- Owner

can access this directory.

Managers cannot browse another user's private workspace.

Contributors cannot browse another user's workspace.

Viewers only see their own private folder.

The File Browser should expose logical sections instead of raw folders:

- Workspace
- Shared
- Team
- Public

---

# Shared Spaces

Introduce logical views:

- Public
- Team
- Private
- Shared With Me
- Favorites
- Recent

These are **logical views**.

No backend rewrite required.

They can map onto existing folders.

---

# Dynamic Navigation

The sidebar should change based on role.

## Viewer

- Dashboard
- Browse
- Recent
- Favorites
- Downloads
- Profile

## Contributor

- Dashboard
- Workspace
- Shared
- Uploads
- Activity
- Profile

## Manager

- Dashboard
- Workspace
- Team
- Uploads
- Sharing
- Activity
- Moderation
- Profile

## Owner

- Dashboard
- Workspace
- Users
- Storage
- Transfers
- Diagnostics
- Analytics
- Security
- Settings
- Activity

---

# Role-Aware Dashboards

Build four separate dashboards.

Do **NOT** simply hide buttons.

Actually redesign each dashboard.

Each dashboard should answer:

> **"What does this user need today?"**

---

# Role-Aware Empty States

### Viewer

> Nothing has been shared with you.

### Contributor

> Upload your first project.

### Manager

> No pending moderation.

### Owner

> System operating normally.

---

# File Browser Permissions

Disable unavailable actions.

Do **NOT** simply hide them.

Examples:

Rename

> Only Contributors or above can rename.

Delete

> Only Managers or Owners can delete.

Share

> Viewer accounts cannot create shares.

---

# Context Menus

Generate menus dynamically.

## Viewer

- Open
- Preview
- Download
- Favorite

## Contributor

- Open
- Preview
- Rename
- Move
- Share
- Download

## Manager

Everything above plus:

- Delete
- Manage Permissions

## Owner

Everything.

---

# Activity Feed

## Viewer

- Own downloads

## Contributor

- Own uploads
- Own shares

## Manager

- Team activity

## Owner

- Entire organization

---

# Notifications

## Viewer

- New shared files

## Contributor

- Upload complete
- Share accepted

## Manager

- Moderation alerts

## Owner

- Security
- Users
- Relay
- Diagnostics
- System alerts

---

# User Management

The Owner gets a dedicated page.

Features:

- Users
- Roles
- Storage Quotas
- Last Login
- Status
- Sessions
- Invite User
- Reset Password
- Disable User
- Delete User

Managers only see Contributors they manage.

---

# Visual Identity

Each role should have its own accent color.

| Role | Accent |
|-------|---------|
| Owner | Purple |
| Manager | Orange |
| Contributor | Blue |
| Viewer | Green |

Role badges should appear in:

- Topbar
- Profile Menu
- Dashboard
- Activity
- User Cards
- Sharing Dialog

---

# UX Goal

Switching from **Owner** to **Viewer** should immediately feel like opening an entirely different application.

The following should all change appropriately:

- Navigation
- Dashboard
- Available Actions
- Quick Actions
- Widgets
- Notifications
- Workflows

---

# Technical Requirements

Reuse the existing RBAC system.

Reuse existing session tokens.

Reuse the existing `VaultRole` enum.

Do **NOT** duplicate permission logic.

Permission checks must come from a centralized authorization layer.

Avoid scattering role checks throughout the UI.

Implement reusable permission-aware components:

- `<RoleGuard>`
- `<PermissionButton>`
- `<PermissionMenu>`
- `<PermissionRoute>`
- `<PermissionSection>`

Future permissions should require minimal code changes.

---

# Deliverables

- Complete role-aware navigation
- Four unique dashboards
- Role-aware file browser
- Dynamic context menus
- Permission-aware buttons
- Permission-aware dialogs
- Personal workspaces
- Shared spaces
- Role-based notifications
- User management interface
- Consistent permission enforcement across Android and Web

---

# Validation

Verify that every restricted action is enforced:

- In the UI
- On the backend

There should never be a UI-only permission check.

---

# Success Criteria

Logging in as each role should provide a clearly different experience.

- A **Viewer** should feel like a consumer of content.
- A **Contributor** should feel like a creator.
- A **Manager** should feel like a team lead.
- An **Owner** should feel like a system administrator.

The application should make these differences obvious within the first **30 seconds** of use.