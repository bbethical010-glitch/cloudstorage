import re

color_map = {
    r'#08090E': 'var(--background)',
    r'#0B0E16': 'var(--background)',
    r'#0F1117': 'var(--card)',
    r'#0D1018': 'var(--card)',
    r'#161B26': 'var(--muted)',
    r'#141C2E': 'var(--muted)',
    r'#1C2035': 'var(--border)',
    r'#252A3F': 'var(--border)',
    r'#2A3045': 'var(--border)',
    r'#E2E5F0': 'var(--foreground)',
    r'#4B5E7A': 'var(--muted-foreground)',
    r'#5B6578': 'var(--muted-foreground)',
    r'#7C8798': 'var(--muted-foreground)',
    r'#B0BAC9': 'var(--muted-foreground)',
    r'#2563EB': 'var(--primary)',
    r'#1d4ed8': 'var(--primary)',
    r'#3B82F6': 'var(--primary)',
    r'#60A5FA': 'var(--primary)',
    r'#22c55e': 'var(--success)',
    r'#f59e0b': 'var(--warning)',
    r'#EF4444': 'var(--destructive)',
    r'rgba\(37, 99, 235': 'rgba(var(--primary-rgb)',
    r'rgba\(37,99,235': 'rgba(var(--primary-rgb)'
}

with open('ui/src/styles/console.css', 'r') as f:
    content = f.read()

for old_color, new_color in color_map.items():
    content = re.sub(old_color, new_color, content, flags=re.IGNORECASE)

with open('ui/src/styles/console.css', 'w') as f:
    f.write(content)

print("Colors replaced successfully.")
