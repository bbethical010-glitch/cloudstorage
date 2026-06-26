# Easy Storage Cloud Design System

## Overview
This design system provides a consistent visual language for the Easy Storage Cloud application. It implements a neo-brutalist design language with monospace typography as requested, replacing any glassmorphism effects with solid surfaces, clear borders, and shadows.

## File Structure
```
/src/design-system/
├── tokens.css       # Design tokens (colors, typography, spacing, etc.)
├── base.css         # Global styles applying the design tokens
└── README.md        # This file
```

## Design Tokens

### Colors
- **Canvas**: `--color-canvas: #f4efea` (cream paper)
- **Surface**: `--color-surface: #ffffff` (frost white)
- **Text Primary**: `--color-text-primary: #383838` (charcoal ink)
- **Primary**: `--color-primary: #6fc2ff` (sky crayon)
- **Accent**: `--color-accent: #ffde00` (canary banner)
- **Success**: `--color-success: #38c1b0` (mint sketch)
- **Warning**: `--color-warning: #f5b161` (peach sketch)
- **Error**: `--color-error: #f38e84` (coral sketch)
- **Info**: `--color-info: #b291de` (lilac sketch)

### Typography
- **Primary Font**: `--font-family-primary: 'Aeonik Mono', ui-monospace, ...`
- **Secondary Font**: `--font-family-secondary: 'JetBrains Mono', ui-monospace, ...`
- **Base Size**: `--text-base: 14px`
- **Scale**: From `--text-xs: 10px` to `--text-6xl: 56px`

### Spacing
- **Base Unit**: `--spacing-unit: 4px`
- **Scale**: From `0px` to `256px` in 4px increments (with additional intermediate values)

### Border Radius
- **Scale**: From `0px` to `9999px` (full)
- **Common Values**: `--radius-xs: 2px`, `--radius-sm: 4px`, `--radius-md: 6px`, etc.

### Shadows
- **Scale**: `--shadow-xs` through `--shadow-2xl`
- **Inner Shadow**: `--shadow-inner`
- **None**: `--shadow-none`

## Usage

### In CSS/SCSS
```css
/* Using color tokens */
.button-primary {
  background-color: var(--color-primary);
  color: var(--color-surface);
  border: var(--border-width) solid var(--color-primary);
}

.button-primary:hover {
  background-color: var(--color-primary-hover);
}

/* Using spacing utilities */
.card {
  padding: var(--spacing-4);
  margin-bottom: var(--spacing-6);
  border-radius: var(--radius-md);
}

/* Using typography */
.heading-large {
  font-size: var(--text-3xl);
  font-weight: var(--font-weight-bold);
  line-height: var(--leading-snug);
}
```

### In HTML/JSX
```jsx
<div className="p-4 mb-6 rounded-md bg-surface border border-border-color shadow-md">
  <h2 className="text-3xl font-bold mb-2">Heading</h2>
  <p className="text-base">Content</p>
</div>

<button className="bg-primary text-surface px-4 py-2 rounded-md hover:bg-primary/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary/50">
  Action Button
</button>
```

## Migration Guidelines

1. **Replace Hardcoded Values**: 
   - Replace `#f4efea` with `var(--color-canvas)`
   - Replace `#ffffff` with `var(--color-surface)`
   - Replace `#383838` with `var(--color-text-primary)`
   - Replace `#6fc2ff` with `var(--color-primary)`
   - Replace `#ffde00` with `var(--color-accent)`

2. **Replace Font Families**:
   - Replace any font declarations with `var(--font-family-primary)`
   - Use `var(--font-family-secondary)` for fallback/code contexts

3. **Replace Spacing Values**:
   - Replace `4px` with `var(--spacing-1)` or `var(--spacing-4)` etc.
   - Replace `8px` with `var(--spacing-2)`
   - Replace `16px` with `var(--spacing-4)`

4. **Replace Border Radius**:
   - Replace `2px` with `var(--radius-xs)`
   - Replace `4px` with `var(--radius-sm)`
   - Replace `6px` with `var(--radius-md)`

5. **Remove Glassmorphism**:
   - Remove `backdrop-filter` and `background: rgba(...)` patterns
   - Replace with solid backgrounds and proper borders/shadows

6. **Add Focus Rings**:
   - Add `focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary/50` to interactive elements

## Neo-Brutalist Principles Applied
- **Solid Surfaces**: No transparency/blur effects
- **Clear Borders**: Visible borders defining elements
- **Consistent Shadows**: Unified shadow depth system
- **Monospace Typography**: Aeonik Mono as primary voice
- **Intentional Spacing**: Systematic 4px-based spacing scale
- **Accessible Contrast**: WCAG compliant color combinations
- **Focus Visibility**: Clear keyboard focus indicators

## Implementation Notes
- All components should consume tokens exclusively
- No hardcoded color, typography, or spacing values allowed
- The design system is the single source of truth for visual styling
- Updates to tokens propagate throughout the application