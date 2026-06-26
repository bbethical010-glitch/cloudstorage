import * as React from "react";
import { Slot } from "@radix-ui/react-slot";
import { cva, type VariantProps } from "class-variance-authority";

import { cn } from "./utils";

const badgeVariants = cva(
  "inline-flex items-center justify-center rounded-md border px-2 py-0.5 text-xs font-medium w-fit whitespace-nowrap shrink-0 [&>svg]:size-3 gap-1 [&>svg]:pointer-events-none focus-visible:border-sky-crayon focus-visible:ring-0 focus-visible:ring-[3px] aria-invalid:border-destructive/20 dark:aria-invalid:border-destructive/40 transition-[color,box-shadow] overflow-hidden",
  {
    variants: {
      variant: {
        default:
          "border-transparent bg-sky-crayon text-frost-white [a&]:hover:bg-sky-crayon/90",
        secondary:
          "border-transparent bg-ice-wash text-charcoal-ink [a&]:hover:bg-ice-wash/90",
        destructive:
          "border-transparent bg-destructive text-white [a&]:hover:bg-destructive/90 focus-visible:border-destructive/20 dark:focus-visible:border-destructive/40 dark:bg-destructive/60",
        outline:
          "border-border text-charcoal-ink [a&]:hover:bg-ice-wash [a&]:hover:text-charcoal-ink",
      },
    },
    defaultVariants: {
      variant: "default",
    },
  },
);

function Badge({
  className,
  variant,
  asChild = false,
  ...props
}: React.ComponentProps<"span"> &
  VariantProps<typeof badgeVariants> & { asChild?: boolean }) {
  const Comp = asChild ? Slot : "span";

  return (
    <Comp
      data-slot="badge"
      className={cn(badgeVariants({ variant }), className)}
      {...props}
    />
  );
}

export { Badge, badgeVariants };