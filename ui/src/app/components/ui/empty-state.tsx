import { ReactNode } from "react";
import { cn } from "./utils";
import { Search } from "lucide-react";
import { motion } from "motion/react";

interface EmptyStateProps {
  icon?: ReactNode;
  title: string;
  description: string;
  action?: ReactNode;
  className?: string;
}

export function EmptyState({ icon, title, description, action, className }: EmptyStateProps) {
  return (
    <motion.div
      initial={{ opacity: 0, scale: 0.95 }}
      animate={{ opacity: 1, scale: 1 }}
      className={cn("flex flex-col items-center justify-center py-8 text-center", className)}
    >
      <div className="w-12 h-12 bg-[var(--color-chalk-gray)]/50 rounded-md flex items-center justify-center mb-4 text-[var(--color-pencil-gray)] border border-[var(--color-charcoal-ink)]/50">
        {icon || <Search className="w-6 h-6 text-[var(--color-pencil-gray)]/50" />}
      </div>
      <h3 className="font-semibold text-[var(--color-charcoal-ink)] mb-2">{title}</h3>
      <p className="text-[var(--color-pencil-gray)] max-w-sm mx-auto mb-4">
        {description}
      </p>
      {action}
    </motion.div>
  );
}