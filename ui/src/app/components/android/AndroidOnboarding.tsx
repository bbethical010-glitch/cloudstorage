import { useState } from "react";
import { motion, AnimatePresence } from "motion/react";
import { Folder, Globe, QrCode, Shield, ShieldAlert } from "lucide-react";
import { Button } from "../ui/button";

const onboardingSteps = [
  {
    title: "Your files stay on your device",
    description: "Choose any folder, SD card, or drive you want to access.",
    icon: Folder,
    color: "text-primary",
    bgColor: "bg-primary/10",
  },
  {
    title: "Access from anywhere",
    description: "Open your files from any browser while your device is online.",
    icon: Globe,
    color: "text-success",
    bgColor: "bg-success/10",
  },
  {
    title: "Share securely",
    description: "Generate secure links and QR codes to share files with others.",
    icon: QrCode,
    color: "text-highlight",
    bgColor: "bg-highlight/10",
  },
  {
    title: "No cloud copy required",
    description: "Your files remain on your device. We don't store them for you.",
    icon: Shield,
    color: "text-warning",
    bgColor: "bg-warning/10",
  },
  {
    title: "Important to know",
    description: "Files remain available while this device is online. Keep a separate backup of important files.",
    icon: ShieldAlert,
    color: "text-destructive",
    bgColor: "bg-destructive/10",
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
    handleComplete();
  };

  const step = onboardingSteps[currentStep];
  const Icon = step.icon;

  return (
    <div className="min-h-screen bg-background flex flex-col items-center justify-between p-6">
      <div className="w-full flex justify-end z-50">
        <Button 
          variant="ghost" 
          onClick={handleSkip}
          className="text-muted-foreground font-mono text-xs tracking-widest hover:text-foreground hover:bg-muted/50"
        >
          SKIP
        </Button>
      </div>

      <div className="flex-1 flex flex-col items-center justify-center w-full max-w-sm relative z-10">
        <AnimatePresence mode="wait">
          <motion.div
            key={currentStep}
            initial={{ opacity: 0, x: 50 }}
            animate={{ opacity: 1, x: 0 }}
            exit={{ opacity: 0, x: -50 }}
            transition={{ duration: 0.3 }}
            className="w-full text-center"
          >
            <div className={`inline-flex p-8 rounded-[32px] ${step.bgColor} mb-12 relative`}>
              <Icon className={`w-16 h-16 ${step.color}`} />
              <motion.div 
                className="absolute inset-0 rounded-[32px] bg-foreground/5"
                animate={{ scale: [1, 1.1, 1], opacity: [0, 0.5, 0] }}
                transition={{ duration: 3, repeat: Infinity }}
              />
            </div>

            <h2 className="text-3xl font-bold text-foreground mb-4 tracking-tight">
              {step.title}
            </h2>
            <p className="text-muted-foreground text-base leading-relaxed px-4">
              {step.description}
            </p>

            {step.isDisclosure && (
              <div className="mt-8 mx-4 p-5 bg-destructive/10 border border-destructive/20 rounded-xl text-left">
                <label className="flex items-center gap-3 cursor-pointer">
                  <input 
                    type="checkbox" 
                    className="w-6 h-6 rounded border-border bg-background text-destructive focus:ring-destructive focus:ring-offset-0"
                    checked={hasAcceptedBackup}
                    onChange={(e) => setHasAcceptedBackup(e.target.checked)}
                  />
                  <span className="text-base font-medium text-foreground">I understand</span>
                </label>
              </div>
            )}
          </motion.div>
        </AnimatePresence>
      </div>

      <div className="w-full max-w-sm flex flex-col items-center gap-8 pb-8 z-10">
        {/* Progress Dots */}
        <div className="flex gap-3">
          {onboardingSteps.map((_, i) => (
            <div 
              key={i}
              className={`h-2 rounded-full transition-all duration-300 ${
                i === currentStep ? "w-10 bg-primary" : "w-2 bg-muted"
              }`}
            />
          ))}
        </div>

        <Button 
          onClick={handleNext}
          disabled={currentStep === onboardingSteps.length - 1 && !hasAcceptedBackup}
          className="w-full h-14 bg-primary hover:bg-primary/90 disabled:opacity-50 disabled:cursor-not-allowed rounded-2xl text-lg font-bold shadow-xl shadow-primary/20 text-primary-foreground"
        >
          {currentStep === onboardingSteps.length - 1 ? "Finish" : "Continue"}
        </Button>
      </div>
    </div>
  );
}
