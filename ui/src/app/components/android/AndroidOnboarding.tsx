import { useState } from "react";
import { motion, AnimatePresence } from "motion/react";
import { Folder, Globe, QrCode, Shield, ShieldAlert } from "lucide-react";
import { Button } from "../ui/button";

const onboardingSteps = [
  {
    title: "Your files stay on your device",
    description: "Choose any folder, SD card, or drive you want to access.",
    icon: Folder,
    color: "text-[#2563EB]",
    bgColor: "bg-blue-500/10",
  },
  {
    title: "Access from anywhere",
    description: "Open your files from any browser while your device is online.",
    icon: Globe,
    color: "text-[#10B981]",
    bgColor: "bg-green-500/10",
  },
  {
    title: "Share securely",
    description: "Generate secure links and QR codes to share files with others.",
    icon: QrCode,
    color: "text-[#A855F7]",
    bgColor: "bg-purple-500/10",
  },
  {
    title: "No cloud copy required",
    description: "Your files remain on your device. We don't store them for you.",
    icon: Shield,
    color: "text-[#F59E0B]",
    bgColor: "bg-orange-500/10",
  },
  {
    title: "Important to know",
    description: "Files remain available while this device is online. Keep a separate backup of important files.",
    icon: ShieldAlert,
    color: "text-[#EF4444]",
    bgColor: "bg-red-500/10",
    isDisclosure: true
  }
];

interface AndroidOnboardingProps {
  onComplete?: () => void;
}

export function AndroidOnboarding({ onComplete }: AndroidOnboardingProps) {
  const [currentStep, setCurrentStep] = useState(0);
  const [hasAcceptedBackup, setHasAcceptedBackup] = useState(false);

  const handleComplete = () => {
    localStorage.setItem("hasSeenTutorial", "true");
    if (onComplete) {
      onComplete();
    } else {
      window.location.hash = window.Android ? "#/" : "#/console";
    }
  };

  const handleNext = () => {
    if (currentStep < onboardingSteps.length - 1) {
      setCurrentStep(currentStep + 1);
    } else {
      if (!hasAcceptedBackup) return; // Prevent completion if not accepted
      localStorage.setItem("hasAcceptedBackup", "true");
      handleComplete();
    }
  };

  const handleSkip = () => {
    // If we skip, we still need to show the disclosure later or force it now.
    // The instructions say "Add before first activation." so Dashboard will catch it if skipped.
    handleComplete();
  };

  const step = onboardingSteps[currentStep];
  const Icon = step.icon;

  return (
    <div className="min-h-screen bg-[#0B1220] flex flex-col items-center justify-between p-6">
      <div className="w-full flex justify-end">
        <Button 
          variant="ghost" 
          onClick={handleSkip}
          className="text-[#9CA3AF] font-mono text-xs tracking-widest"
        >
          SKIP
        </Button>
      </div>

      <div className="flex-1 flex flex-col items-center justify-center w-full max-w-sm">
        <AnimatePresence mode="wait">
          <motion.div
            key={currentStep}
            initial={{ opacity: 0, x: 50 }}
            animate={{ opacity: 1, x: 0 }}
            exit={{ opacity: 0, x: -50 }}
            className="w-full text-center"
          >
            <div className={`inline-flex p-8 rounded-[32px] ${step.bgColor} mb-12 relative`}>
              <Icon className={`w-16 h-16 ${step.color}`} />
              <motion.div 
                className="absolute inset-0 rounded-[32px] bg-white/5"
                animate={{ scale: [1, 1.1, 1], opacity: [0, 0.5, 0] }}
                transition={{ duration: 3, repeat: Infinity }}
              />
            </div>

            <h2 className="text-2xl font-bold text-[#E5E7EB] mb-4">
              {step.title}
            </h2>
            <p className="text-[#9CA3AF] text-sm leading-relaxed px-4">
              {step.description}
            </p>

            {step.isDisclosure && (
              <div className="mt-8 mx-4 p-4 bg-red-500/10 border border-red-500/20 rounded-xl text-left">
                <label className="flex items-center gap-3 cursor-pointer">
                  <input 
                    type="checkbox" 
                    className="w-5 h-5 rounded border-[#1F2937] bg-[#0B1220] text-[#2563EB] focus:ring-[#2563EB] focus:ring-offset-0"
                    checked={hasAcceptedBackup}
                    onChange={(e) => setHasAcceptedBackup(e.target.checked)}
                  />
                  <span className="text-sm font-medium text-[#E5E7EB]">I understand</span>
                </label>
              </div>
            )}
          </motion.div>
        </AnimatePresence>
      </div>

      <div className="w-full max-w-sm flex flex-col items-center gap-8 pb-8">
        {/* Progress Dots */}
        <div className="flex gap-2">
          {onboardingSteps.map((_, i) => (
            <div 
              key={i}
              className={`h-1.5 rounded-full transition-all duration-300 ${
                i === currentStep ? "w-8 bg-[#2563EB]" : "w-1.5 bg-[#1F2937]"
              }`}
            />
          ))}
        </div>

        <Button 
          onClick={handleNext}
          disabled={currentStep === onboardingSteps.length - 1 && !hasAcceptedBackup}
          className="w-full h-14 bg-[#2563EB] hover:bg-[#2563EB]/90 disabled:opacity-50 disabled:cursor-not-allowed rounded-2xl text-lg font-bold shadow-xl shadow-blue-900/20"
        >
          {currentStep === onboardingSteps.length - 1 ? "Finish" : "Continue"}
        </Button>
      </div>
    </div>
  );
}
