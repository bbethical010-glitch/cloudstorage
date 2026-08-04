import re

with open('ui/src/app/components/android/AndroidBrowser.tsx', 'r') as f:
    content = f.read()

# Replace hardcoded colors with tailwind variables
replacements = {
    r'text-\[\#E5E7EB\]': 'text-foreground',
    r'bg-\[\#1F2937\]': 'bg-secondary',
    r'hover:bg-\[\#1F2937\]': 'hover:bg-secondary',
    r'hover:bg-\[\#374151\]': 'hover:bg-secondary/80',
    r'border-\[\#374151\]': 'border-white/10 dark:border-white/5',
    r'text-\[\#6fc2ff\]': 'text-primary',
    r'bg-\[\#6fc2ff\]': 'bg-primary',
    r'text-\[\#38c1b0\]': 'text-success',
    r'bg-\[\#38c1b0\]': 'bg-success',
    r'text-\[\#9CA3AF\]': 'text-muted-foreground',
    r'text-white': 'text-foreground',
    r'bg-gradient-to-br from-\[\#6fc2ff\] to-\[\#A855F7\]': 'bg-primary shadow-[0_4px_20px_rgba(var(--primary),0.4)]',
    r'shadow-blue-500/30': 'shadow-primary/30',
    r'text-\[\#374151\]': 'text-muted-foreground',
    r'text-red-500': 'text-destructive',
    r'bg-red-500': 'bg-destructive',
    r'bg-\[var\(--surface-frost-white\)\]': 'glass-panel backdrop-blur-md',
}

for old, new in replacements.items():
    content = re.sub(old, new, content)

with open('ui/src/app/components/android/AndroidBrowser.tsx', 'w') as f:
    f.write(content)
