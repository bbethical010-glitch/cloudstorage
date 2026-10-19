import React from 'react';

interface ErrorStateV2Props {
  title?: string;
  message?: string;
  onRetry?: () => void;
}

export const ErrorStateV2: React.FC<ErrorStateV2Props> = ({
  title = 'Something went wrong',
  message = 'An unexpected error occurred while communicating with your phone.',
  onRetry,
}) => {
  return (
    <div role="alert" className="w-full py-16 px-6 flex flex-col items-center justify-center text-center">
      <div className="w-16 h-16 bg-error-container border-2 border-primary shadow-[4px_4px_0px_#1a1a1a] flex items-center justify-center mb-6 text-error">
        <span className="material-symbols-outlined text-3xl">error</span>
      </div>
      <h3 className="font-headline font-extrabold text-2xl uppercase tracking-tight text-on-surface mb-2">
        {title}
      </h3>
      <p className="font-body text-sm text-on-surface-variant max-w-md mb-6 leading-relaxed">
        {message}
      </p>
      {onRetry && (
        <button
          onClick={onRetry}
          className="flex items-center gap-2 px-5 py-2.5 bg-primary text-on-primary border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider shadow-[4px_4px_0px_#1a1a1a] hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5"
        >
          <span className="material-symbols-outlined text-[18px]">refresh</span>
          <span>Try Again</span>
        </button>
      )}
    </div>
  );
};
