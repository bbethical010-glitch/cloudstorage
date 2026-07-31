import * as React from 'react';
import { Checkbox as PrimitiveCheckbox } from '@radix-ui/react-checkbox';
import { Slot } from '@radix-ui/react-slot';
import { cva, type VariantProps } from 'class-variance-authority';

const checkboxVariants = cva(
  'inline-flex h-4 w-4 items-center justify-center rounded-sm border border-input bg-background text-primary-foreground shadow-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-50 data-[state=checked]:bg-primary data-[state=checked]:border-primary',
  {
    variants: {
      variant: {
        default: '',
      },
      size: {
        default: '',
        sm: 'h-3 w-3',
        lg: 'h-5 w-5',
      },
    },
    defaultVariants: {
      variant: 'default',
      size: 'default',
    }
  }
);

interface CheckboxProps extends React.ComponentPropsWithoutRef<typeof PrimitiveCheckbox>,
  VariantProps<typeof checkboxVariants> {
  asChild?: boolean;
}

const Checkbox = React.forwardRef<HTMLInputElement, CheckboxProps>(
  ({ className, variant, size, asChild = false, ...props }, ref) => {
    const Component = asChild ? Slot : 'span';
    return (
      <Component
        className={checkboxVariants({ variant, size, className })}
        {...props}
        ref={ref}
      />
    );
  }
);
Checkbox.displayName = 'Checkbox';

export { Checkbox, checkboxVariants };