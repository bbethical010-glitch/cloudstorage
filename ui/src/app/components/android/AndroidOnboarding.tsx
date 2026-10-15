import React from "react";

interface AndroidOnboardingProps {
  onComplete?: () => void;
}

export function AndroidOnboarding({ onComplete }: AndroidOnboardingProps) {
  return (
    <div className="p-8 max-w-lg mx-auto min-h-screen flex flex-col justify-center space-y-8">
      <div className="space-y-4 text-center">
        <div className="h-16 w-16 mx-auto bg-white/10 rounded-2xl animate-pulse" />
        <div className="h-7 w-56 mx-auto bg-white/15 rounded-lg animate-pulse" />
        <div className="h-4 w-72 mx-auto bg-white/5 rounded-md animate-pulse" />
      </div>

      <div className="p-6 rounded-2xl bg-white/[0.03] border border-white/10 space-y-4">
        <div className="h-4 w-full bg-white/5 rounded animate-pulse" />
        <div className="h-4 w-4/5 bg-white/5 rounded animate-pulse" />
        <div className="h-4 w-3/5 bg-white/5 rounded animate-pulse" />
      </div>

      <div className="space-y-3">
        <button
          onClick={() => {
            localStorage.setItem("hasSeenTutorial", "true");
            if (onComplete) onComplete();
            else window.location.hash = window.Android ? "#/" : "#/console";
          }}
          className="w-full h-12 bg-white/10 hover:bg-white/15 text-white font-medium rounded-xl transition"
        >
          Continue
        </button>
      </div>
    </div>
  );
}
