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
      className={cn("flex flex-col items-center justify-center py-12 text-center", className)}
    >
      <div className="w-16 h-16 bg-muted/50 rounded-2xl flex items-center justify-center mb-4 text-muted-foreground border border-border/50">
        {icon || <Search className="w-8 h-8 opacity-50" />}
      </div>
      <h3 className="text-lg font-bold text-foreground mb-1">{title}</h3>
      <p className="text-sm text-muted-foreground max-w-sm mx-auto mb-6">
        {description}
      </p>
      {action}
    </motion.div>
  );
}
