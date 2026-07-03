import * as React from "react";
import { Slot } from "@radix-ui/react-slot";
import { cva, type VariantProps } from "class-variance-authority";

import { cn } from "./utils";

const buttonVariants = cva(
  "inline-flex items-center justify-center gap-2 whitespace-nowrap rounded-md text-sm font-medium transition-all disabled:pointer-events-none disabled:opacity-50 [&_svg]:pointer-none [&_svg:not([class*='size-'])]:size-4 shrink-0 [&_svg]:shrink-0 outline-none focus-visible:border-ring focus-visible:ring-ring/50 focus-visible:ring-[3px] aria-invalid:ring-destructive/20 dark:aria-invalid:ring-destructive/40 aria-invalid:border-destructive",
  {
    variants: {
      variant: {
        default: "bg-[var(--color-sky-crayon)] text-[var(--color-charcoal-ink)] font-bold hover:bg-[var(--color-sky-crayon)]/90 focus-visible:border-[var(--color-charcoal-ink)] focus-visible:ring-[var(--color-charcoal-ink)]/20",
        destructive:
          "bg-[var(--color-coral-sketch)] text-[var(--color-frost-white)] hover:bg-[var(--color-coral-sketch)]/90 focus-visible:ring-[var(--color-coral-sketch)]/20",
        outline:
          "border-[var(--color-charcoal-ink)] border-transparent text-[var(--color-charcoal-ink)] hover:bg-[var(--color-chalk-gray)] hover:text-[var(--color-charcoal-ink)]",
        secondary:
          "bg-transparent text-[var(--color-charcoal-ink)] hover:bg-[var(--color-chalk-gray)] hover:text-[var(--color-charcoal-ink)]",
        ghost:
          "hover:bg-[var(--color-chalk-gray)] hover:text-[var(--color-charcoal-ink)]",
        link: "text-[var(--color-sky-crayon)] underline-offset-4 hover:underline",
      },
      size: {
        default: "h-9 px-4 py-2 has-[>svg]:px-3",
        sm: "h-8 rounded-md gap-1.5 px-3 has-[>svg]:px-2.5",
        lg: "h-10 rounded-md px-6 has-[>svg]:px-4",
        icon: "size-9 rounded-md",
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