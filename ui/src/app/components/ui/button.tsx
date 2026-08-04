import * as React from "react";
import { Slot } from "@radix-ui/react-slot";
import { cva, type VariantProps } from "class-variance-authority";

import { cn } from "./utils";

const buttonVariants = cva(
  "inline-flex items-center justify-center gap-2 whitespace-nowrap rounded-[var(--radius-buttons)] text-sm font-medium transition-all duration-300 ease-in-out cursor-pointer disabled:pointer-events-none disabled:opacity-50 [&_svg]:pointer-none [&_svg:not([class*='size-'])]:size-4 shrink-0 [&_svg]:shrink-0 outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2",
  {
    variants: {
      variant: {
        default: "bg-[var(--color-primary)] text-white hover:bg-[var(--color-secondary)] shadow-[var(--shadow-subtle)]",
        destructive:
          "bg-red-500 text-white hover:bg-red-600 shadow-[var(--shadow-subtle)]",
        outline:
          "border border-[var(--color-glass-border)] bg-[var(--color-glass)] text-[var(--color-text)] hover:bg-[var(--color-glass-hover)] backdrop-blur-md",
        secondary:
          "bg-[var(--color-secondary)] text-white hover:bg-[var(--color-primary)]",
        ghost:
          "hover:bg-[var(--color-glass)] hover:text-[var(--color-text)]",
        link: "text-[var(--color-accent)] underline-offset-4 hover:underline",
        accent: "bg-[var(--color-accent)] text-white hover:brightness-110 shadow-[var(--shadow-subtle)]",
      },
      size: {
        default: "h-10 px-5 py-2",
        sm: "h-8 rounded-md px-3 text-xs",
        lg: "h-12 rounded-lg px-8 text-base",
        icon: "size-10 rounded-full",
      },
    },
    defaultVariants: {
      variant: "default",
      size: "default",
    },
  },
);

function Button({
  className,
  variant,
  size,
  asChild = false,
  ...props
}: React.ComponentProps<"button"> &
  VariantProps<typeof buttonVariants> & {
    asChild?: boolean;
  }) {
  const Comp = asChild ? Slot : "button";

  return (
    <Comp
      data-slot="button"
      className={cn(buttonVariants({ variant, size, className }))}
      {...props}
    />
  );
}

export { Button, buttonVariants };