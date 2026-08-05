import React, { useState } from 'react';

interface CollapsibleSidebarProps {
  defaultCollapsed?: boolean;
}

export const CollapsibleSidebar = ({
  defaultCollapsed = false
}: CollapsibleSidebarProps) => {
  const [isCollapsed, setIsCollapsed] = useState(defaultCollapsed);

  const toggleSidebar = () => {
    setIsCollapsed(!isCollapsed);
  };

  return (
    <aside className={`flex-shrink-0 w-64 overflow-hidden border-r border-divider
                       ${isCollapsed ? 'w-16' : ''}
                       transition-all duration-300
                       bg-panel`}>
      {/* Sidebar Header */}
      <div className="flex h-16 items-center justify-between px-4 border-b border-divider">
        <div className="flex items-center gap-2">
          {!isCollapsed && (
            <span className="text-xs font-medium text-muted-foreground uppercase tracking-wider">
              Drive
            </span>
          )}
          <button
            onClick={toggleSidebar}
            className="p-2 rounded hover:bg-muted/50 transition-colors"
            aria-label="Toggle sidebar"
          >
            <svg className={`h-4 w-4 ${isCollapsed ? 'rotate-90' : ''}`}
                 fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                    d="M19 9l-7 7-7-7" />
            </svg>
          </button>
        </div>

        {/* Profile/Avatar Section (collapsed shows only avatar) */}
        {(!isCollapsed) ? (
          <div className="flex items-center gap-2">
            <div className="h-8 w-8 bg-muted rounded">
              {/* Avatar or initials would go here */}
              <span className="text-xs font-medium text-muted-foreground flex items-center justify-center">
                U
              </span>
            </div>
            <span className="text-xs font-medium text-muted-foreground">User</span>
          </div>
        ) : (
          <div className="h-8 w-8 bg-muted rounded flex items-center justify-center">
            <span className="text-xs font-medium text-muted-foreground">U</span>
          </div>
        )}
      </div>

      {/* Sidebar Content */}
      <div className="flex-1 overflow-y-auto py-4">
        {!isCollapsed && (
          <>
            {/* Navigation */}
            <nav className="space-y-1 mb-6">
              <header className="px-2 py-1 text-xs font-medium text-muted-foreground uppercase tracking-wider">
                Navigation
              </header>

              {/* Navigation items would go here */}
              <a href="#" className="flex items-center px-3 py-2 rounded-md text-sm font-medium
                                 hover:bg-muted hover:text-foreground">
                <span className="flex-shrink-0 h-6 w-6 flex items-center justify-center">
                  {/* Icon would go here */}
                  <span className="block h-4 w-4 bg-primary/20 rounded">
                    <span className="text-xs text-primary flex items-center justify-center">F</span>
                  </span>
                </span>
                <span className="ml-3 hidden md:inline">Files</span>
              </a>

              <a href="#" className="flex items-center px-3 py-2 rounded-md text-sm font-medium
                                 hover:bg-muted hover:text-foreground">
                <span className="flex-shrink-0 h-6 w-6 flex items-center justify-center">
                  <span className="block h-4 w-4 bg-accent/20 rounded">
                    <span className="text-xs text-accent flex items-center justify-center">S</span>
                  </span>
                </span>
                <span className="ml-3 hidden md:inline">Shares</span>
              </a>

              <a href="#nodes" className="flex items-center px-3 py-2 rounded-md text-sm font-medium hover:bg-muted hover:text-foreground">
                <span className="flex-shrink-0 h-6 w-6 flex items-center justify-center">
                  <span className="block h-4 w-4 bg-emerald-200/20 rounded">
                    <span className="text-xs text-emerald-400 flex items-center justify-center">N</span>
                  </span>
                </span>
                <span className="ml-3 hidden md:inline">Nodes</span>
              </a>
            </nav>

            {/* Storage Info */}
            <div className="space-y-4">
              <header className="px-2 py-1 text-xs font-medium text-muted-foreground uppercase tracking-wider">
                Storage
              </header>

              <div className="space-y-2">
                <div className="flex items-center justify-between text-xs">
                  <span className="font-medium">Used</span>
                  <span className="font-mono text-muted-foreground">12.3 GB</span>
                </div>
                <div className="flex items-center justify-between text-xs">
                  <span className="font-medium">Total</span>
                  <span className="font-mono text-muted-foreground">50.0 GB</span>
                </div>

                {/* Progress Bar */}
                <div className="w-full h-1.5 bg-muted rounded overflow-hidden">
                  <div className="h-full bg-primary transition-width duration-300"
                       style={{ width: '24.6%' }}></div>
                </div>
              </div>
            </div>
          </>
        )}

        {/* Collapsed mode shows only icons */}
        {isCollapsed && (
          <div className="space-y-2">
            <a href="#" className="flex h-10 w-full items-center justify-center rounded-md
                               hover:bg-muted/50 transition-colors"
               title="Files">
              <span className="h-5 w-5 flex items-center justify-center">
                <span className="block h-3 w-3 bg-primary/20 rounded">
                  <span className="text-xs text-primary flex items-center justify-center">F</span>
                </span>
              </span>
            </a>

            <a href="#" className="flex h-10 w-full items-center justify-center rounded-md
                               hover:bg-muted/50 transition-colors"
               title="Shares">
              <span className="h-5 w-5 flex items-center justify-center">
                <span className="block h-3 w-3 bg-accent/20 rounded">
                  <span className="text-xs text-accent flex items-center justify-center">S</span>
                </span>
              </span>
            </a>
          </div>
        )}
      </div>

      {/* Bottom Section */}
      <div className="pt-4 border-t border-divider">
        {!isCollapsed && (
          <>
            {/* Activity Section */}
            <div className="space-y-2">
              <header className="px-2 py-1 text-xs font-medium text-muted-foreground uppercase tracking-wider">
                Activity
              </header>

              <div className="space-y-1">
                {/* Activity items would go here */}
                <div className="flex items-start gap-2 text-xs">
                  <div className="h-3 w-3 bg-success/20 rounded flex-shrink-0">
                    <span className="text-xs text-success flex items-center justify-center">✓</span>
                  </div>
                  <div className="flex-1">
                    <p className="line-clamp1">File uploaded successfully</p>
                    <span className="text-xs text-muted-foreground">2 min ago</span>
                  </div>
                </div>
              </div>
            </div>
          </>
        )}

        {/* Connection Status */}
        <div className="flex items-center px-3 py-2 text-xs">
          <div className="h-3 w-3 bg-success/20 rounded flex-shrink-0">
            <span className="text-xs text-success flex items-center justify-center">●</span>
          </div>
          <span className={!isCollapsed ? 'ml-2' : 'sr-only'}>,
            Connected
          </span>
        </div>
      </div>
    </aside>
  );
};