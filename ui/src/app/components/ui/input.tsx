import * as React from "react";

import { cn } from "./utils";

function Input({ className, type, ...props }: React.ComponentProps<"input">) {
  return (
    <input
      type={type}
      data-slot="input"
      className={cn(
        "file:text-charcoal-ink placeholder:text-pencil-gray selection:bg-sky-crayon selection:text-frost-white bg-transparent border-b-2 border-charcoal-ink px-3 py-2 text-base disabled:opacity-50 disabled:cursor-not-allowed",
        "focus-visible:border-sky-crayon focus-visible:ring-0",
        "aria-invalid:border-destructive/20 dark:aria-invalid:border-destructive/40",
        className,
      )}
      {...props}
    />
  );
}

export { Input };