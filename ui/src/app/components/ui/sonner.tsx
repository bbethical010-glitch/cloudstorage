"use client";

import { useTheme } from "next-themes";
import { Toaster as Sonner, ToasterProps } from "sonner";

const Toaster = ({ ...props }: ToasterProps) => {
  const { theme = "system" } = useTheme();

  return (
    <Sonner
      theme={theme as ToasterProps["theme"]}
      className="toaster group"
      style={
        {
          "--normal-bg": "var(--color-frost-white)",
          "--normal-text": "var(--color-charcoal-ink)",
          "--normal-border": "var(--color-charcoal-ink)",
        } as React.CSSProperties
      }
      {...props}
    />
  );
};

export { Toaster };