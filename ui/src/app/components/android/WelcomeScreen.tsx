import React from "react";
import { useNavigate } from "react-router";

interface WelcomeScreenProps {
  onStart?: () => void;
  onSkip?: () => void;
}

export function WelcomeScreen({ onStart, onSkip }: WelcomeScreenProps) {
  const navigate = useNavigate();

  const handleStart = () => {
    if (onStart) onStart();
    else navigate("/onboarding");
  };

  const handleSkip = () => {
    if (onSkip) onSkip();
    else {
      localStorage.setItem("hasSeenTutorial", "true");
      navigate("/");
    }
  };

  return (
    <div className="min-h-screen flex flex-col items-center justify-center p-6 text-center space-y-8">
      <div className="space-y-4 max-w-md w-full">
        <div className="w-24 h-24 mx-auto rounded-3xl bg-white/10 animate-pulse" />
        <div className="h-8 w-64 mx-auto bg-white/15 rounded-xl animate-pulse" />
        <div className="h-4 w-48 mx-auto bg-white/5 rounded-lg animate-pulse" />
      </div>

      <div className="flex gap-4 w-full max-w-xs">
        <button
          onClick={handleSkip}
          className="flex-1 h-11 rounded-xl bg-white/5 hover:bg-white/10 text-white/70 transition"
        >
          Skip
        </button>
        <button
          onClick={handleStart}
          className="flex-1 h-11 rounded-xl bg-white/15 hover:bg-white/20 text-white font-medium transition"
        >
          Start
        </button>
      </div>
    </div>
  );
}
